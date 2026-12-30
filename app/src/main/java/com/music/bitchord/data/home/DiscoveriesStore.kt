package com.music.bitchord.data.home

import android.content.Context
import android.util.AtomicFile
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.deezer.DeezerCatalog
import com.music.bitchord.data.deezer.DeezerTrack
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.QueueGenerators
import com.music.bitchord.data.recentlyAddedTracks
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.spotify.SpotifyTrack
import com.music.bitchord.data.stats.ListeningStats
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A day's discoveries as kept on the device. [day] is an ISO date. */
@Serializable
internal data class StoredDiscoveries(val day: String, val songs: List<Song>)

/**
 * Keeps Home's Discoveries: asked of Deezer once a day, and played from
 * YouTube Music like any other song. A day that could not be asked for shows
 * the last one that could.
 */
internal object DiscoveriesStore {
    private const val TAG = "Discoveries"
    private const val FILE = "discoveries_v1.json"

    /** How often an open page looks whether the day is over, or tries again after a failure. */
    private const val RECHECK_MS = 30L * 60 * 1000
    private const val HISTORY_DAYS = 27L

    /** Songs looked up on YouTube Music at a time. */
    private const val LOOKUPS = 4

    private val json = Json { ignoreUnknownKeys = true }
    private val stored = MutableStateFlow<StoredDiscoveries?>(null)

    private val _songs = MutableStateFlow<List<Song>>(emptyList())

    /** Today's songs, without those that have joined the library since. */
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    suspend fun observe(context: Context) = withContext(Dispatchers.Default) {
        val file = AtomicFile(File(context.applicationContext.filesDir, FILE))
        // The library decides what is new, so it is read before anything is asked for.
        LocalLibraryIndex.get(context)
        if (stored.value == null) stored.value = read(file)
        val online = AppSettings.appMode.map { it != AppMode.LOCAL_ONLY }.distinctUntilChanged()
        launch {
            combine(stored, LocalLibraryIndex.songs, online) { kept, library, streams ->
                if (!streams || kept == null) return@combine emptyList()
                val known = Discoveries.Known(library)
                kept.songs.filterNot(known::has)
            }.collectLatest { _songs.value = it }
        }
        online.collectLatest { streams ->
            while (streams) {
                refresh(file)
                delay(RECHECK_MS)
            }
        }
    }

    private suspend fun refresh(file: AtomicFile) {
        val today = LocalDate.now()
        if (stored.value?.day == today.toString()) return
        try {
            val songs = discover(DeezerCatalog(), today)
            // Nothing found is asked again later rather than kept for the day.
            if (songs.isEmpty()) return
            val fresh = StoredDiscoveries(today.toString(), songs)
            write(file, fresh)
            stored.value = fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No discoveries today: ${e.message}")
        }
    }

    private suspend fun discover(deezer: DeezerCatalog, today: LocalDate): List<Song> {
        val library = LocalLibraryIndex.songs.value
        val history = ListeningStats.exportAll()
        val heard = QueueGenerators.pool(emptyList(), history, localOnly = false)
        val pool = Discoveries.pool(
            mostPlayed = QueueGenerators.timeRange(
                history, library, today.minusDays(HISTORY_DAYS), today, emptyList(), Discoveries.PER_KIND, localOnly = false,
            ),
            added = recentlyAddedTracks(library),
            loved = loved(library),
        )
        val lists = ArrayList<List<DeezerTrack>>()
        // A few spare seeds for those Deezer does not have, but not the whole pool of them.
        for (seed in Discoveries.seeds(pool, today).take(Discoveries.SEEDS * 2)) {
            if (lists.size == Discoveries.SEEDS) break
            val found = deezer.search("${seed.title} ${seed.artist}")
            val track = Discoveries.match(seed, found) ?: continue
            deezer.artistRadio(track.artistId).takeIf { it.isNotEmpty() }?.let(lists::add)
        }
        return playable(Discoveries.choose(lists, Discoveries.Known(library + heard)))
    }

    /** What the listener marked with four stars or more, then what they liked, newest first. */
    private fun loved(library: List<Song>): List<Song> {
        val rated = AppSettings.songMarks.value.values.reversed().filter { it.rating >= LibraryHome.FAVORITE_RATING }
        val liked = OfflinePlaylists.playlists.value.firstOrNull { it.isLiked }?.songs.orEmpty()
        return Discoveries.inTurns(listOf(QueueGenerators.marked(rated, library, localOnly = false), liked))
    }

    /** The first [Discoveries.COUNT] of [tracks] that YouTube Music has, in their order. */
    private suspend fun playable(tracks: List<DeezerTrack>): List<Song> = coroutineScope {
        val disliked = LikeState.dislikedIds()
        val songs = LinkedHashMap<String, Song>()
        var failure: Throwable? = null
        for (batch in tracks.chunked(LOOKUPS)) {
            if (songs.size >= Discoveries.COUNT) break
            batch.map { async { lookUp(it) } }.awaitAll().forEach { result ->
                result.onSuccess { song ->
                    if (song != null && !song.isVideo && song.videoId !in disliked) songs.putIfAbsent(song.videoId, song)
                }.onFailure { failure = it }
            }
        }
        // Half a list because the connection dropped is not the day's list.
        if (songs.size < Discoveries.COUNT) failure?.let { throw it }
        songs.values.take(Discoveries.COUNT)
    }

    private suspend fun lookUp(track: DeezerTrack): Result<Song?> = try {
        Result.success(
            SpotifyImporter.matchTrack(
                SpotifyTrack(track.id, track.title, track.artist, null, track.durationMs, null),
            ),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun read(file: AtomicFile): StoredDiscoveries? = withContext(Dispatchers.IO) {
        runCatching { json.decodeFromString<StoredDiscoveries>(file.readFully().decodeToString()) }.getOrNull()
    }

    private suspend fun write(file: AtomicFile, day: StoredDiscoveries) = withContext(Dispatchers.IO) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(day).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
