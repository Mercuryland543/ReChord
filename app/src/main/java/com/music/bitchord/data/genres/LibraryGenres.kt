package com.music.bitchord.data.genres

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
import com.music.bitchord.data.genres.LibraryGenresModel.State
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Checks the genres of the listener's own files against Apple Music, a few at
 * a time and at the pace of [com.music.bitchord.data.canvas.LibraryCovers],
 * for the same reason: the service is not ours to lean on.
 *
 * Nothing here opens an audio file, and nothing it finds is used until the
 * listener says so. What they accept is a [GenreFix] in the app's settings,
 * which [LocalLibraryIndex] lists songs by and which can always be taken back.
 */
internal object LibraryGenres {

    private const val TAG = "LibraryGenres"
    private const val PERIODIC_WORK = "library-genres"
    private const val NOW_WORK = "library-genres-now"

    /** A worker gets ten minutes. */
    private const val BATCH_MS = 7L * 60 * 1000
    private val GAP_MS = 10_000L..20_000L

    enum class Phase { OFF, LOCAL_ONLY, SEARCHING, SCHEDULED, RESTING, DONE_TODAY, COMPLETE }

    data class Row(
        val key: String,
        val title: String,
        val artist: String,
        val songs: Int,
        val state: State,
        /** What the files say, on the short list; empty when they say nothing. */
        val before: List<MainGenre>,
        /** Proposed or applied. */
        val after: MainGenre?,
        /** Apple Music's own, narrower name for [after]. */
        val detail: String?,
        val lacksGenre: Boolean,
    )

    data class Overview(
        val phase: Phase = Phase.OFF,
        val enabled: Boolean = false,
        val songs: Int = 0,
        val songsWithGenre: Int = 0,
        val items: Int = 0,
        val itemsChecked: Int = 0,
        /** Only what there is something to do about: to review, applied and not found. */
        val rows: List<Row> = emptyList(),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }

    private val batch = Mutex()
    private val writing = Mutex()

    private var app: Context? = null
    private val loaded = MutableStateFlow(false)
    private val library = MutableStateFlow<List<GenreSong>>(emptyList())
    private val items = MutableStateFlow<List<GenreItem>>(emptyList())
    private val progress = MutableStateFlow(GenreProgress())
    private val searching = MutableStateFlow(false)

    private val _overview = MutableStateFlow(Overview())
    val overview: StateFlow<Overview> = _overview.asStateFlow()

    private fun libraryFile(context: Context) = File(context.filesDir, "library-genres/library.json")
    private fun progressFile(context: Context) = File(context.filesDir, "library-genres/progress.json")

    /** After [AppSettings]. Returns at once. */
    @OptIn(FlowPreview::class)
    fun init(context: Context) {
        val app = context.applicationContext
        this.app = app
        scope.launch {
            // The index reads these settings as it loads; after that it has to be told.
            combine(AppSettings.localGenreFixes, AppSettings.groupLocalGenres) { fixes, grouped -> fixes to grouped }
                .drop(1)
                .collect { LocalLibraryIndex.relistGenres() }
        }
        scope.launch {
            withContext(Dispatchers.IO) { load(app) }
            loaded.value = true
            if (progress.value.enabled) schedule(app)
            launch {
                combine(
                    items, progress, searching, AppSettings.localGenreFixes, AppSettings.appMode,
                ) { _, _, _, _, _ -> }
                    .conflate()
                    .collect {
                        _overview.value = describe()
                        // Enough to follow by eye; each one goes through the whole library.
                        delay(300)
                    }
            }
            launch {
                combine(LocalLibraryIndex.songs, LocalLibraryIndex.progress) { songs, scan -> songs to scan.isActive }
                    .debounce(3_000)
                    // Empty is what every library looks like before it has loaded.
                    .collect { (songs, scanning) ->
                        if (!scanning && songs.isNotEmpty()) follow(songs.map(LibraryGenresModel::songOf))
                    }
            }
        }
    }

    private suspend fun follow(songs: List<GenreSong>) = writing.withLock {
        if (library.value == songs) return@withLock
        library.value = songs
        items.value = LibraryGenresModel.items(songs)
        write(::libraryFile, ListSerializer(GenreSong.serializer()), songs)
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

    /** What has been asked and decided so far, for a backup. */
    suspend fun saved(): GenreProgress {
        loaded.first { it }
        return progress.value
    }

    /** Carries on from where [saved] was on another phone. The library itself is listed afresh. */
    fun restore(saved: GenreProgress) = change({
        saved.copy(day = 0L, doneToday = 0, pausedUntil = 0L, failuresInARow = 0)
    }) { if (saved.enabled) schedule(it) }

    /** [edit] on every key something was asked under. */
    fun rewriteKeys(edit: (String) -> String) = change({ state ->
        state.copy(checks = state.checks.entries.associate { (key, check) -> edit(key) to check })
    })

    fun searchNow() = change({ it.copy(pausedUntil = 0L) }, ::runSoon)

    /** Accepts every proposal, or only those for songs that had no genre. */
    fun applyAll(onlyMissing: Boolean) {
        val checks = progress.value.checks
        val fixes = AppSettings.localGenreFixes.value
        val now = System.currentTimeMillis()
        val accepted = items.value.mapNotNull { item ->
            val check = checks[item.key]
            if (LibraryGenresModel.state(item, check, fixes) != State.REVIEW || (onlyMissing && !item.lacksGenre)) null
            else item.key to LibraryGenresModel.fixOf(item, check?.found ?: return@mapNotNull null, now)
        }
        if (accepted.isNotEmpty()) AppSettings.updateLocalGenreFixes { it + accepted }
    }

    /** Lists [key]'s songs under [genre]: Apple Music's wording, or a [MainGenre.label] picked by hand. */
    fun apply(key: String, genre: String) {
        val item = items.value.firstOrNull { it.key == key } ?: return
        AppSettings.updateLocalGenreFixes { it + (key to LibraryGenresModel.fixOf(item, genre, System.currentTimeMillis())) }
    }

    /** Keeps what the files say, and stops asking. */
    fun decline(key: String) = change({ state ->
        val check = state.checks[key] ?: return@change state
        state.copy(checks = state.checks + (key to check.copy(declined = true)))
    })

    /** Takes back what was decided about [key], so a proposal for it is up for review again. */
    fun undo(key: String) {
        AppSettings.updateLocalGenreFixes { it - key }
        change({ state ->
            val check = state.checks[key]?.takeIf(GenreCheck::declined) ?: return@change state
            state.copy(checks = state.checks + (key to check.copy(declined = false)))
        })
    }

    fun undoLast() = AppSettings.updateLocalGenreFixes(LibraryGenresModel::withoutLast)

    fun undoAll() = AppSettings.updateLocalGenreFixes { emptyMap() }

    /** One batch, on [LibraryGenresWorker]. Does nothing while another is running. */
    suspend fun runBatch() {
        loaded.first { it }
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
        val queue = LibraryGenresModel.queue(items.value, state, AppSettings.localGenreFixes.value, now)
        val item = LibraryGenresModel.next(queue, state, now) ?: return false
        val answer = AppleGenres.find(item)
        writing.withLock {
            progress.update { LibraryGenresModel.record(it, item.key, answer, System.currentTimeMillis()) }
            writeProgress()
        }
        return true
    }

    /** Why nothing may be looked up right now, or null when it may. */
    private fun blocker(state: GenreProgress, now: Long): Phase? = when {
        !state.enabled -> Phase.OFF
        AppSettings.appMode.value == AppMode.LOCAL_ONLY -> Phase.LOCAL_ONLY
        LibraryGenresModel.leftToday(state, now) == 0 -> Phase.DONE_TODAY
        state.pausedUntil > now -> Phase.RESTING
        else -> null
    }

    private fun describe(): Overview {
        val now = System.currentTimeMillis()
        val state = progress.value
        val fixes = AppSettings.localGenreFixes.value
        val all = items.value
        val rows = all.mapNotNull { item ->
            val check = state.checks[item.key]
            val itemState = LibraryGenresModel.state(item, check, fixes)
            val name = when (itemState) {
                State.REVIEW -> check?.found
                State.DECLINED -> null
                State.APPLIED -> fixes[item.key]?.genre
                State.NOT_FOUND -> null
                State.WAITING, State.FINE -> return@mapNotNull null
            }
            val after = name?.let(MainGenre::of)
            Row(
                key = item.key,
                title = item.title,
                artist = item.artist,
                songs = item.songs.size,
                state = itemState,
                before = item.listed,
                after = after,
                detail = name?.takeIf { after != null && foldedForMatch(it) != foldedForMatch(after.label) },
                lacksGenre = item.lacksGenre,
            )
        }.sortedWith(compareByDescending<Row> { it.lacksGenre }.thenByDescending { it.songs }.thenBy { it.title.lowercase() })
        return Overview(
            phase = when {
                searching.value -> Phase.SEARCHING
                state.enabled && all.isNotEmpty() && LibraryGenresModel.queue(all, state, fixes, now).isEmpty() -> Phase.COMPLETE
                else -> blocker(state, now) ?: Phase.SCHEDULED
            },
            enabled = state.enabled,
            songs = all.sumOf { it.songs.size },
            songsWithGenre = all.sumOf { item ->
                item.songs.count { MainGenre.allOf(it.genre).isNotEmpty() || LibraryGenresModel.fixFor(it, fixes) != null }
            },
            items = all.size,
            itemsChecked = all.count { (state.checks[it.key]?.answeredAt ?: 0L) > 0L },
            rows = rows,
        )
    }

    private fun change(edit: (GenreProgress) -> GenreProgress, then: (Context) -> Unit = {}) {
        val app = app ?: return
        scope.launch {
            loaded.first { it }
            writing.withLock {
                progress.update(edit)
                writeProgress()
            }
            runCatching { then(app) }.onFailure { Log.w(TAG, "could not schedule: ${it.message}") }
        }
    }

    private fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<LibraryGenresWorker>(1, TimeUnit.HOURS)
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun runSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<LibraryGenresWorker>().setConstraints(constraints()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW_WORK, ExistingWorkPolicy.KEEP, request)
    }

    /** Any network: an answer is a few kilobytes of text. */
    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    @OptIn(ExperimentalSerializationApi::class)
    private fun load(context: Context) {
        runCatching {
            library.value = libraryFile(context).inputStream().buffered().use {
                json.decodeFromStream(ListSerializer(GenreSong.serializer()), it)
            }
            items.value = LibraryGenresModel.items(library.value)
        }
        runCatching {
            progress.value = progressFile(context).inputStream().buffered().use {
                json.decodeFromStream(GenreProgress.serializer(), it)
            }
        }
    }

    private suspend fun writeProgress() = write(::progressFile, GenreProgress.serializer(), progress.value)

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun <T> write(file: (Context) -> File, serializer: KSerializer<T>, value: T) = withContext(Dispatchers.IO) {
        val target = file(app ?: return@withContext)
        runCatching {
            target.parentFile?.mkdirs()
            val part = File(target.path + ".part")
            part.outputStream().buffered().use { json.encodeToStream(serializer, value, it) }
            check(part.renameTo(target))
        }.onFailure { Log.w(TAG, "could not write ${target.name}: ${it.javaClass.simpleName}") }
    }
}

/** Runs [LibraryGenres.runBatch] when WorkManager says there is a network and battery for it. */
class LibraryGenresWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        LibraryGenres.runBatch()
        return Result.success()
    }
}
