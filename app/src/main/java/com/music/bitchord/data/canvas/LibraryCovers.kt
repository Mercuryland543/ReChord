package com.music.bitchord.data.canvas

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.download.Downloads
import com.music.bitchord.ui.screens.primaryArtistForArtworkLookup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Finds and saves the animated covers of the listener's whole library, a few
 * at a time, where [CanvasLibrary] on its own saves only what gets played.
 *
 * Slow on purpose. None of the services asked is ours, and hundreds of
 * searches in a row is how an address gets turned away from all of them, for
 * the player too. So: one lookup every [GAP_MS], a batch an hour, a ceiling a
 * day, and a longer rest each time a source stops answering. The library and
 * how far this has got are both on disk, so a batch can run without the app
 * having been opened, and picks up where the last one stopped.
 */
internal object LibraryCovers {

    private const val TAG = "LibraryCovers"
    private const val PERIODIC_WORK = "library-covers"
    private const val NOW_WORK = "library-covers-now"

    /** A worker gets ten minutes; this leaves the last download room to finish. */
    private const val BATCH_MS = 7L * 60 * 1000
    private val GAP_MS = 15_000L..30_000L

    enum class Phase { OFF, SEARCHING, SCHEDULED, NO_NETWORK, RESTING, DONE_TODAY, FULL, COMPLETE }

    enum class RowState { SAVED, QUEUED, MISSING }

    data class Row(
        val key: String,
        val title: String,
        val artist: String,
        val songs: Int,
        val state: RowState,
        val isNew: Boolean,
        /** Null for the community index, and for anything not saved. */
        val source: String?,
    )

    data class Overview(
        val phase: Phase = Phase.OFF,
        val enabled: Boolean = false,
        val limitGb: Int = LibraryCoversModel.DEFAULT_LIMIT_GB,
        val songs: Int = 0,
        val songsWithCover: Int = 0,
        val albums: Int = 0,
        val albumsWithCover: Int = 0,
        /** Queued rows come first and in the order they will be looked up. */
        val rows: List<Row> = emptyList(),
        /** Saved items by service, most first; the community index under null. */
        val sources: List<Pair<String?, Int>> = emptyList(),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private val librarySerializer = MapSerializer(String.serializer(), ListSerializer(CoverSong.serializer()))

    private val batch = Mutex()
    private val writing = Mutex()

    private var app: Context? = null
    private val loaded = MutableStateFlow(false)

    /** Every library being followed, by name, as last listed. */
    private val libraries = MutableStateFlow<Map<String, List<CoverSong>>>(emptyMap())
    private val items = MutableStateFlow<List<CoverItem>>(emptyList())
    private val progress = MutableStateFlow(CoverProgress())
    private val searching = MutableStateFlow(false)

    private val _overview = MutableStateFlow(Overview())
    val overview: StateFlow<Overview> = _overview.asStateFlow()

    private fun libraryFile(context: Context) = File(context.filesDir, "library-covers/library.json")
    private fun progressFile(context: Context) = File(context.filesDir, "library-covers/progress.json")

    /** After [AppSettings], [Downloads] and [CanvasLibrary]. Returns at once. */
    @OptIn(FlowPreview::class)
    fun init(context: Context) {
        val app = context.applicationContext
        this.app = app
        scope.launch {
            withContext(Dispatchers.IO) { load(app) }
            loaded.value = true
            if (progress.value.enabled) schedule(app)
            launch {
                combine(items, progress, searching, CanvasLibrary.usage, AppSettings.meteredConnection) { _, _, _, _, _ -> }
                    .conflate()
                    .collect {
                        _overview.value = describe()
                        // Enough to follow by eye; each one goes through the whole library.
                        delay(500)
                    }
            }
            launch {
                // Settled, not scanning: a half-read folder would make the
                // other half look like music that had just been added.
                combine(LocalLibraryIndex.songs, LocalLibraryIndex.progress) { songs, scan -> songs to scan.isActive }
                    .debounce(5_000)
                    .collect { (songs, scanning) -> if (!scanning) follow("local", songs) }
            }
            launch {
                Downloads.saved.debounce(5_000).collect {
                    follow("downloads", runCatching { Downloads.getDownloadedSongs(app) }.getOrDefault(emptyList()))
                }
            }
        }
    }

    /**
     * Takes in [songs] as the whole of the library called [name]. An empty one
     * is ignored: it is what every library looks like before it has loaded.
     */
    suspend fun follow(name: String, songs: List<Song>) {
        if (songs.isEmpty()) return
        val listed = withContext(Dispatchers.Default) {
            songs.mapNotNull { song ->
                val artist = primaryArtistForArtworkLookup(song.localAlbumArtist?.takeIf(String::isNotBlank) ?: song.artist)
                    .ifBlank { primaryArtistForArtworkLookup(song.artist) }
                if (song.videoId.isBlank() || artist.isBlank()) null
                else CoverSong(song.videoId, song.title, artist, song.albumName?.takeIf(String::isNotBlank))
            }
        }
        loaded.awaitTrue()
        writing.withLock {
            if (libraries.value[name] == listed) return
            libraries.update { it + (name to listed) }
            val keys = itemsOf(listed).map(CoverItem::key)
            progress.update { LibraryCoversModel.follow(it, name, keys, System.currentTimeMillis()) }
            items.value = itemsOf(libraries.value.values.flatten())
            write(::libraryFile, json.encodeToString(librarySerializer, libraries.value))
            writeProgress()
        }
    }

    fun setEnabled(enabled: Boolean) = change({ it.copy(enabled = enabled, pausedUntil = 0L, failuresInARow = 0) }) { app ->
        if (enabled) {
            schedule(app)
            runSoon(app)
        } else {
            WorkManager.getInstance(app).cancelUniqueWork(PERIODIC_WORK)
            WorkManager.getInstance(app).cancelUniqueWork(NOW_WORK)
        }
    }

    fun setLimitGb(limit: Int) = change({ it.copy(limitGb = limit) })

    /** What has been asked and decided so far, for a backup. */
    suspend fun saved(): CoverProgress {
        loaded.first { it }
        return progress.value
    }

    /** Carries on from where [saved] was on another phone. The library itself is listed afresh. */
    fun restore(saved: CoverProgress) = change({
        saved.copy(followed = it.followed, day = 0L, doneToday = 0, pausedUntil = 0L, failuresInARow = 0)
    }) { if (saved.enabled) schedule(it) }

    /** [edit] on every key something was asked under. */
    fun rewriteKeys(edit: (String) -> String) = change({ state ->
        state.copy(checks = state.checks.entries.associate { (key, check) -> edit(key) to check })
    })

    fun searchNow() = change({ it.copy(pausedUntil = 0L) }, ::runSoon)

    /** Puts [key] at the front of the queue, asked about again even if it was settled. */
    fun request(key: String) = change({ progress ->
        val check = progress.checks[key] ?: CoverCheck()
        progress.copy(
            checks = progress.checks + (key to check.copy(requestedAt = System.currentTimeMillis(), retryAt = 0L)),
        )
    }) { if (progress.value.enabled) runSoon(it) }

    /** One batch, on [LibraryCoversWorker]. Does nothing while another is running. */
    suspend fun runBatch() {
        loaded.awaitTrue()
        if (!batch.tryLock()) return
        try {
            searching.value = true
            withTimeoutOrNull(BATCH_MS) {
                while (step()) delay(Random.nextLong(GAP_MS.first, GAP_MS.last))
            }
        } finally {
            searching.value = false
            batch.unlock()
        }
    }

    /** Looks one item up. False when there is nothing more to do for now. */
    private suspend fun step(): Boolean {
        val now = System.currentTimeMillis()
        val state = progress.value
        if (blocker(state, now) != null) return false
        val queue = LibraryCoversModel.queue(items.value, state, now) { savedFor(it) != null }
        val item = LibraryCoversModel.next(queue, state, now) ?: return false

        val failures = CanvasHealth.failures
        val song = item.songs.first()
        val found = if (item.isAlbum) {
            CanvasRepository.canvasForAlbum(item.title, item.artist)
        } else {
            CanvasRepository.canvasFor(Song(song.id, song.title, song.artist, thumbnailUrl = null))
        }
        if (found != null) CanvasLibrary.awaitSaves()
        val outcome = when {
            savedFor(item) != null -> LibraryCoversModel.Outcome.SAVED
            found != null -> LibraryCoversModel.Outcome.NOT_KEPT
            CanvasHealth.failures != failures || AppSettings.meteredConnection.value == null ->
                LibraryCoversModel.Outcome.NO_ANSWER
            else -> LibraryCoversModel.Outcome.MISSING
        }
        writing.withLock {
            progress.update { LibraryCoversModel.record(it, item.key, outcome, System.currentTimeMillis()) }
            writeProgress()
        }
        return true
    }

    /** Why nothing may be looked up right now, or null when it may. */
    private fun blocker(state: CoverProgress, now: Long): Phase? = when {
        !state.enabled || !AppSettings.animatedCanvas.value || AppSettings.appMode.value == AppMode.LOCAL_ONLY -> Phase.OFF
        CanvasLibrary.usage.value.bytes >= state.limitGb * 1_000_000_000L || !CanvasLibrary.hasRoom() -> Phase.FULL
        LibraryCoversModel.leftToday(state, now) == 0 -> Phase.DONE_TODAY
        state.pausedUntil > now -> Phase.RESTING
        !CanvasLibrary.savingAllowed() -> Phase.NO_NETWORK
        else -> null
    }

    private fun savedFor(item: CoverItem): CanvasArtwork? = CanvasLibrary.saved(item.key)
        ?: if (item.isAlbum) {
            CanvasLibrary.savedLike(title = "", item.artist, item.title, needsPortrait = false)
        } else {
            CanvasLibrary.savedLike(item.title, item.artist, album = null, needsPortrait = false)
        }

    private fun describe(): Overview {
        val now = System.currentTimeMillis()
        val state = progress.value
        val all = items.value
        val saved = all.mapNotNull { item -> savedFor(item)?.let { item.key to it } }.toMap()
        val queue = LibraryCoversModel.queue(all, state, now) { it.key in saved }
        fun row(item: CoverItem, rowState: RowState) = Row(
            key = item.key,
            title = item.title,
            artist = item.artist,
            songs = item.songs.size,
            state = rowState,
            isNew = LibraryCoversModel.isNew(state.checks[item.key], now),
            source = saved[item.key]?.let(LibraryCoversModel::sourceName),
        )
        val queued = queue.mapTo(HashSet()) { it.key }
        val rest = all.filter { it.key !in queued }.sortedBy { it.title.lowercase() }
        return Overview(
            phase = when {
                searching.value -> Phase.SEARCHING
                queue.isEmpty() && state.enabled && all.isNotEmpty() -> Phase.COMPLETE
                else -> blocker(state, now) ?: Phase.SCHEDULED
            },
            enabled = state.enabled,
            limitGb = state.limitGb,
            songs = all.sumOf { it.songs.size },
            songsWithCover = all.sumOf { item ->
                // An album without a clip can still have songs with their own.
                if (item.key in saved) item.songs.size
                else item.songs.count { CanvasLibrary.saved("song|${it.id}") != null }
            },
            albums = all.count { it.isAlbum },
            albumsWithCover = all.count { it.isAlbum && it.key in saved },
            rows = queue.map { row(it, RowState.QUEUED) } +
                rest.map { row(it, if (it.key in saved) RowState.SAVED else RowState.MISSING) },
            sources = saved.values.groupingBy(LibraryCoversModel::sourceName).eachCount().toList()
                .sortedByDescending { it.second },
        )
    }

    private fun itemsOf(songs: List<CoverSong>): List<CoverItem> = LibraryCoversModel.items(
        songs,
        albumKey = CanvasRepository::albumKey,
        songKey = { song -> "song|${song.id}".takeIf { song.title.isNotBlank() } },
    )

    private fun change(edit: (CoverProgress) -> CoverProgress, then: (Context) -> Unit = {}) {
        val app = app ?: return
        scope.launch {
            loaded.awaitTrue()
            writing.withLock {
                progress.update(edit)
                writeProgress()
            }
            runCatching { then(app) }.onFailure { Log.w(TAG, "could not schedule: ${it.message}") }
        }
    }

    private fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<LibraryCoversWorker>(1, TimeUnit.HOURS)
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun runSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<LibraryCoversWorker>().setConstraints(constraints()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW_WORK, ExistingWorkPolicy.KEEP, request)
    }

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(
            if (AppSettings.canvasOverCellular.value) NetworkType.CONNECTED else NetworkType.UNMETERED,
        )
        .setRequiresBatteryNotLow(true)
        .build()

    private suspend fun StateFlow<Boolean>.awaitTrue() {
        first { it }
    }

    private fun load(context: Context) {
        runCatching {
            libraries.value = json.decodeFromString(librarySerializer, libraryFile(context).readText())
        }
        runCatching {
            progress.value = json.decodeFromString(CoverProgress.serializer(), progressFile(context).readText())
        }
        items.value = itemsOf(libraries.value.values.flatten())
    }

    private suspend fun writeProgress() =
        write(::progressFile, json.encodeToString(CoverProgress.serializer(), progress.value))

    private suspend fun write(file: (Context) -> File, text: String) = withContext(Dispatchers.IO) {
        val target = file(app ?: return@withContext)
        runCatching {
            target.parentFile?.mkdirs()
            val part = File(target.path + ".part")
            part.writeText(text)
            check(part.renameTo(target))
        }.onFailure { Log.w(TAG, "could not write ${target.name}: ${it.javaClass.simpleName}") }
    }
}

/** Runs [LibraryCovers.runBatch] when WorkManager says there is Wi-Fi and battery for it. */
class LibraryCoversWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        LibraryCovers.runBatch()
        return Result.success()
    }
}
