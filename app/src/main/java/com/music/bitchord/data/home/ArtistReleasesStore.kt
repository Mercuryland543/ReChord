package com.music.bitchord.data.home

import android.content.Context
import android.net.ConnectivityManager
import android.util.AtomicFile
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
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.deezer.DeezerCatalog
import com.music.bitchord.data.deezer.DeezerException
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.isExactArtistMatch
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.ui.app.homeSections
import com.music.bitchord.ui.screens.LibraryHomeSection
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Follows the artists of the device's own library: about once a day each is
 * looked up on YouTube Music and then on Deezer, which finds what the first
 * missed and says what day it came out. Off Wi-Fi only Deezer is asked, whose
 * answers are a tenth of the size.
 */
internal object ArtistReleasesStore {
    private const val TAG = "ArtistReleases"
    private const val FILE = "artist_releases_v1.json"
    private const val PERIODIC_WORK = "artist-releases"
    private const val NOW_WORK = "artist-releases-now"

    /** A worker gets ten minutes; what is left over is the next run's. */
    private const val RUN_MS = 7L * 60 * 1000

    /** Between artists: Deezer takes fifty questions every five seconds. */
    private const val PAUSE_MS = 250L
    private const val QUOTA_PAUSE_MS = 5_000L

    /** How many of an artist's songs are tried to find them on a service. */
    private const val SEEDS = 3
    private const val MAX_FAILURES = 3
    private const val SAVE_EVERY = 15
    private const val LOOKUPS = 4

    /** What a run may go on for past [RUN_MS] to find the pages still missing. */
    private const val PAGES_MS = 90L * 1000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private val running = Mutex()
    private val loading = Mutex()
    private val stored = MutableStateFlow<StoredReleases?>(null)
    private var app: Context? = null

    private val _checking = MutableStateFlow(false)

    /** Whether a run is on, for a list that has nothing in it yet. */
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    /** The list, newest first. Null until it has been read; empty in local-only mode. */
    val releases: StateFlow<List<ArtistRelease>?> =
        combine(stored, LocalLibraryIndex.songs, AppSettings.appMode) { kept, library, mode ->
            when {
                mode == AppMode.LOCAL_ONLY -> emptyList()
                kept == null -> null
                else -> ArtistReleases.list(kept, ArtistReleases.artists(library), LocalDate.now())
            }
        }.onStart {
            app?.let { context ->
                load(context)
                LocalLibraryIndex.get(context)
            }
        }.conflate().stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** After [AppSettings]. Returns at once. */
    fun init(context: Context) {
        val app = context.applicationContext
        this.app = app
        scope.launch(Dispatchers.IO) {
            combine(AppSettings.appMode, AppSettings.releaseAlerts, AppSettings.homeArrangement) { _, _, _ -> isWanted() }
                .distinctUntilChanged()
                .collect { wanted ->
                    runCatching {
                        val work = WorkManager.getInstance(app)
                        if (wanted) {
                            work.enqueueUniquePeriodicWork(
                                PERIODIC_WORK,
                                ExistingPeriodicWorkPolicy.KEEP,
                                PeriodicWorkRequestBuilder<ArtistReleasesWorker>(1, TimeUnit.DAYS)
                                    .setConstraints(constraints()).build(),
                            )
                        } else {
                            work.cancelUniqueWork(PERIODIC_WORK)
                            work.cancelUniqueWork(NOW_WORK)
                        }
                    }.onFailure { Log.w(TAG, "could not schedule: ${it.message}") }
                }
        }
    }

    /** Someone has to be reading the list or waiting for the notification. */
    private fun isWanted(): Boolean = AppSettings.appMode.value != AppMode.LOCAL_ONLY &&
        (
            AppSettings.releaseAlerts.value ||
                homeSections(AppSettings.homeArrangement.value, localOnly = false)
                    .any { it.item == LibraryHomeSection.RELEASES && it.visible }
            )

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    /** While the list is on screen: artists nobody has asked about for a day, new ones among them, are looked up now. */
    @OptIn(FlowPreview::class)
    suspend fun keepFresh() = withContext(Dispatchers.Default) {
        val context = app ?: return@withContext
        load(context)
        combine(LocalLibraryIndex.songs, AppSettings.appMode) { songs, mode -> songs to mode }
            .debounce(3_000)
            .collect { (songs, mode) ->
                if (mode == AppMode.LOCAL_ONLY || songs.isEmpty()) return@collect
                val state = stored.value ?: return@collect
                val now = System.currentTimeMillis()
                val artists = ArtistReleases.artists(songs)
                val due = artists.any { ArtistReleases.isDue(state.artists[it.key]?.deezer, now) } ||
                    ArtistReleases.list(state, artists, LocalDate.now()).any { ArtistReleases.needsPage(it, now) }
                if (!due) return@collect
                runCatching {
                    WorkManager.getInstance(context).enqueueUniqueWork(
                        NOW_WORK,
                        ExistingWorkPolicy.KEEP,
                        OneTimeWorkRequestBuilder<ArtistReleasesWorker>().setConstraints(constraints()).build(),
                    )
                }.onFailure { Log.w(TAG, "could not start: ${it.message}") }
            }
    }

    /** One run over the artists that are due. False when it has to be taken up again soon. */
    suspend fun run(context: Context): Boolean = running.withLock {
        if (!isWanted()) return true
        val artists = ArtistReleases.artists(LocalLibraryIndex.get(context))
        if (artists.isEmpty()) return true
        load(context)
        _checking.value = true
        try {
            withContext(Dispatchers.Default) { Run(context).all(artists) }
        } finally {
            _checking.value = false
        }
    }

    /**
     * The page of [release] on YouTube Music, asked for now because someone
     * wants to open it. Null when it is not there, or could not be asked.
     */
    suspend fun pageOf(release: ArtistRelease): String? = withContext(Dispatchers.Default) {
        val page = findPage(release).getOrNull() ?: return@withContext null
        val context = app
        // A run has the list in hand, and finds the page by itself.
        if (context != null && running.tryLock()) {
            try {
                stored.value?.let { state ->
                    val known = state.withPages(mapOf(release.id to page))
                    stored.value = known
                    write(context, known)
                }
            } catch (e: java.io.IOException) {
                Log.w(TAG, "page not saved: ${e.message}")
            } finally {
                running.unlock()
            }
        }
        page
    }

    /** Among the albums first; the search of everything sometimes has what that leaves out. */
    private suspend fun findPage(release: ArtistRelease): Result<String?> {
        var answer = Result.success<String?>(null)
        for (filter in listOf(SearchFilter.ALBUMS, SearchFilter.ALL)) {
            answer = YtMusicRepository.search("${release.title} ${release.artist}", filter).map { rows ->
                ArtistReleases.match(release, rows.filterIsInstance<SearchResult.Browse>().map { it.item })?.browseId
            }
            if (answer.getOrNull() != null) break
        }
        return answer
    }

    /** With the pages found, by release; a null one was searched for and is not there. */
    private fun StoredReleases.withPages(pages: Map<String, String?>): StoredReleases {
        val now = System.currentTimeMillis()
        return copy(
            artists = artists.mapValues { (_, check) ->
                if (check.releases.none { it.id in pages }) check
                else check.copy(
                    releases = check.releases.map {
                        if (it.id in pages) it.copy(browseId = it.browseId ?: pages[it.id], soughtAt = now) else it
                    },
                )
            },
        )
    }

    private class Run(private val context: Context) {
        private val deezer = DeezerCatalog()
        private val startedAt = System.currentTimeMillis()
        private var state = stored.value ?: StoredReleases()

        /** Failures in a row. A service that keeps failing is left alone for the rest of the run. */
        private var deezerFailures = 0
        private var youTubeFailures = 0
        private val unmetered =
            context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false
        private val asksDeezer get() = deezerFailures < MAX_FAILURES
        private val asksYouTube get() = unmetered && youTubeFailures < MAX_FAILURES
        private var failed = false

        private val elapsed get() = System.currentTimeMillis() - startedAt
        private var findsPages = true

        suspend fun all(artists: List<ArtistReleases.Followed>): Boolean {
            var finished = false
            try {
                finished = check(artists)
                findPages(ArtistReleases.list(state, artists, LocalDate.now()), RUN_MS + PAGES_MS)
            } finally {
                // Stopped halfway, what was found is kept and the next run tells of it.
                withContext(NonCancellable) { save() }
            }
            announce()
            return finished && !failed
        }

        /** True when every artist that was due has been asked about. */
        private suspend fun check(artists: List<ArtistReleases.Followed>): Boolean {
            val due = artists.filter { isDue(it) }.sortedBy { artist ->
                state.artists[artist.key]?.let { minOf(it.youtube.at.takeIf { asksYouTube } ?: it.deezer.at, it.deezer.at) } ?: 0L
            }
            due.forEachIndexed { index, artist ->
                if (elapsed > RUN_MS) return false
                if (!asksDeezer && !asksYouTube) return false
                if (!isDue(artist)) return@forEachIndexed
                check(artist)
                if (index % SAVE_EVERY == SAVE_EVERY - 1) save()
                delay(PAUSE_MS)
            }
            return true
        }

        private fun isDue(artist: ArtistReleases.Followed): Boolean {
            val check = state.artists[artist.key]
            return asksDeezer && ArtistReleases.isDue(check?.deezer, startedAt) ||
                asksYouTube && ArtistReleases.isDue(check?.youtube, startedAt)
        }

        private suspend fun check(artist: ArtistReleases.Followed) = coroutineScope {
            val previous = state.artists[artist.key] ?: ArtistCheck()
            val onYouTube = async {
                if (!asksYouTube || !ArtistReleases.isDue(previous.youtube, startedAt)) return@async null
                attempt("YouTube Music", previous.youtube, { youTubeFailures = it(youTubeFailures) }) {
                    val id = previous.youtube.artistId ?: youTubeChannel(artist)
                    id to id?.let { ArtistReleases.releasesOf(YtMusicRepository.artistLanding(it).getOrThrow()) }
                }
            }
            val onDeezer = async {
                if (!asksDeezer || !ArtistReleases.isDue(previous.deezer, startedAt)) return@async null
                attempt("Deezer", previous.deezer, { deezerFailures = it(deezerFailures) }) {
                    val id = previous.deezer.artistId ?: deezerArtist(artist)
                    id to id?.let { withinQuota { deezer.releases(it) } }
                }
            }
            val youtube = onYouTube.await()
            val fromDeezer = onDeezer.await()
            val update = ArtistReleases.update(artist.name, previous, youtube?.second, fromDeezer?.second, LocalDate.now())
            state = state.copy(
                artists = state.artists + (
                    artist.key to update.check.copy(
                        youtube = youtube?.first ?: previous.youtube,
                        deezer = fromDeezer?.first ?: previous.deezer,
                    )
                    ),
                unannounced = state.unannounced + update.news.map { it.id },
            )
            // At once rather than after every artist: with a large library the run ends before that.
            findPages(update.check.releases, RUN_MS)
        }

        /** What a service says of an artist, by its own id for them; null in place of an answer when it fails. */
        private suspend fun <T> attempt(
            service: String,
            previous: ServiceCheck,
            count: ((Int) -> Int) -> Unit,
            ask: suspend () -> Pair<String?, T?>,
        ): Pair<ServiceCheck, T?> = try {
            val (id, answer) = ask()
            count { 0 }
            ServiceCheck(id, startedAt) to answer
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$service did not answer: ${e.message}")
            failed = true
            count { it + 1 }
            // A page that always fails waits its turn like the rest, or it would be first in line in every run.
            (if (previous.artistId != null) previous.copy(at = startedAt) else previous) to null
        }

        private suspend fun <T> withinQuota(block: suspend () -> T): T = try {
            block()
        } catch (e: DeezerException) {
            if (!e.isQuota) throw e
            delay(QUOTA_PAUSE_MS)
            block()
        }

        /** Found by songs of theirs, since a name alone can be somebody else's. */
        private suspend fun deezerArtist(artist: ArtistReleases.Followed): String? {
            for (seed in artist.songs.distinctBy { it.title }.take(SEEDS)) {
                val found = withinQuota { deezer.search("${seed.title} ${artist.name}") }
                    .filter { isExactArtistMatch(it.artist, artist.name) }
                Discoveries.match(seed, found)?.let { return it.artistId }
            }
            return null
        }

        private suspend fun youTubeChannel(artist: ArtistReleases.Followed): String? {
            for (seed in artist.songs.distinctBy { it.title }.take(SEEDS)) {
                val tracks = YtMusicRepository.search("${seed.title} ${artist.name}", SearchFilter.SONGS).getOrThrow()
                    .filterIsInstance<SearchResult.Track>().map { it.song }
                    .filter { ArtistReleases.channelOf(artist.name, it) != null }
                TrackMatcher.best(tracks, TrackMatcher.targetOf(seed))
                    ?.let { return ArtistReleases.channelOf(artist.name, it) }
            }
            return null
        }

        /** What only Deezer had is searched for on YouTube Music, which is where it is played. */
        private suspend fun findPages(releases: List<ArtistRelease>, until: Long) {
            for (batch in releases.filter { ArtistReleases.needsPage(it, startedAt) }.chunked(LOOKUPS)) {
                if (!findsPages || elapsed > until) return
                val results = coroutineScope { batch.map { async { it.id to findPage(it) } }.awaitAll() }
                val answered = results.filter { it.second.isSuccess }.associate { (id, page) -> id to page.getOrNull() }
                state = state.withPages(answered)
                if (answered.isEmpty()) findsPages = false
            }
        }

        private suspend fun announce() {
            if (state.unannounced.isEmpty()) return
            if (AppSettings.releaseAlerts.value) {
                val news = state.artists.values.flatMap { it.releases }
                    .filter { it.id in state.unannounced }
                    .distinctBy { it.id }.distinctBy { it.browseId ?: it.id }
                    .sortedByDescending { it.date }
                ReleaseNotifications.post(context, news)
            }
            state = state.copy(unannounced = emptySet())
            save()
        }

        private suspend fun save() {
            stored.value = state
            try {
                write(context, state)
            } catch (e: java.io.IOException) {
                Log.w(TAG, "not saved: ${e.message}")
            }
        }
    }

    private fun file(context: Context) = AtomicFile(File(context.applicationContext.filesDir, FILE))

    private suspend fun load(context: Context) = loading.withLock {
        if (stored.value != null) return@withLock
        stored.value = withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString<StoredReleases>(file(context).readFully().decodeToString()) }.getOrNull()
        } ?: StoredReleases()
    }

    private suspend fun write(context: Context, state: StoredReleases) = withContext(Dispatchers.IO) {
        val file = file(context)
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(state).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}

/** The scheduled half of [ArtistReleasesStore]. */
class ArtistReleasesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        // After a few tries it can wait for tomorrow's run.
        if (ArtistReleasesStore.run(applicationContext) || runAttemptCount >= MAX_ATTEMPTS) Result.success() else Result.retry()

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}
