package com.music.bitchord.data.backup

import android.content.Context
import android.util.AtomicFile
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.canvas.LibraryCovers
import com.music.bitchord.data.genres.LibraryGenres
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.RecentQueues
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.spotify.LocalPlaylistStore
import com.music.bitchord.data.stats.ListeningStats
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The device songs a restored backup mentions that haven't been found on this
 * phone yet, and the finding of them.
 *
 * A new phone has no library when the backup is restored: the music may still
 * be on its way from a USB stick. So this waits, over as many launches as it
 * takes, and each time the library settles it gives back to every song it
 * recognises (see [SongIdentity.match]) its place in the playlists, its stars
 * and moods, its plays and its own settings.
 */
internal object RestoredSongs {

    private const val TAG = "RestoredSongs"
    private const val FILE = "restored-songs.json"
    private const val SETTLED_MS = 3_000L

    /** Longer than any store waits before it writes. */
    private const val WRITTEN_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SavedSong.serializer())
    private val lock = Mutex()
    private val loaded = CompletableDeferred<Unit>()
    private val waiting = MutableStateFlow<List<SavedSong>>(emptyList())

    /** Counted up to look again without anything else having changed. */
    private val asked = MutableStateFlow(0)

    private fun file(context: Context) = AtomicFile(File(context.applicationContext.filesDir, FILE))

    /** After [AppSettings] and the stores it opens. Returns at once. */
    @OptIn(FlowPreview::class)
    fun init(context: Context) {
        val app = context.applicationContext
        scope.launch {
            waiting.value = runCatching { json.decodeFromString(serializer, file(app).readFully().decodeToString()) }
                .getOrDefault(emptyList())
            loaded.complete(Unit)
            // Nothing is being waited for on nearly every phone, and then the library is nobody's business here.
            waiting.first { it.isNotEmpty() }
            LocalLibraryIndex.get(app)
            combine(waiting, LocalLibraryIndex.songs, LocalLibraryIndex.progress, asked) { songs, library, scan, _ ->
                library.takeUnless { songs.isEmpty() || scan.isActive }.orEmpty()
            }
                .debounce(SETTLED_MS)
                .collect { library ->
                    if (library.isEmpty()) return@collect
                    runCatching { relink(app, library) }
                        .onFailure { Log.w(TAG, "could not relink: ${it.javaClass.simpleName}") }
                }
        }
    }

    suspend fun pending(): List<SavedSong> {
        loaded.await()
        return waiting.value
    }

    /** Waits for [songs] from now on, in place of any from an earlier restore. */
    suspend fun expect(context: Context, songs: List<SavedSong>) {
        loaded.await()
        lock.withLock { keep(context, songs) }
    }

    fun relinkSoon() = asked.update { it + 1 }

    private fun keep(context: Context, songs: List<SavedSong>) {
        val file = file(context)
        if (songs.isEmpty()) {
            file.delete()
        } else {
            val out = file.startWrite()
            try {
                out.write(json.encodeToString(serializer, songs).encodeToByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
        waiting.value = songs
    }

    private suspend fun relink(context: Context, library: List<Song>) = lock.withLock {
        val matches = SongIdentity.match(waiting.value, library)
        if (matches.isEmpty()) return@withLock
        OfflinePlaylists.loaded.first { it }
        LocalPlaylistStore.loaded.first { it }
        LocalPlayHistory.loaded.first { it }
        RecentQueues.loaded.first { it }

        val found = addresses(matches)
        val edit = { text: String -> SongIdentity.relinked(text, found) }
        OfflinePlaylists.rewriteSongs { it.relinked(edit) }
        LocalPlaylistStore.rewriteSongs { it.relinked(edit) }
        LocalPlayHistory.rewriteKeys(edit)
        RecentQueues.rewrite { queues ->
            queues.map { queue ->
                queue.copy(
                    songs = queue.songs.map { it.relinked(edit) },
                    currentId = queue.currentId?.let(edit),
                    sourceId = queue.sourceId?.let(edit),
                )
            }
        }
        ListeningStats.rewriteIds(edit)
        LibraryCovers.rewriteKeys(edit)
        LibraryGenres.rewriteKeys(edit)
        val settings = AppSettings.rewriteText { SongIdentity.rewrittenText(it, edit) }
        // Last, and once the stores above have had time to write: stopped before
        // this, the next launch does it all again and nothing is lost.
        delay(WRITTEN_MS)
        keep(context, waiting.value.filterNot { it in matches })
        // Names, covers and hidden songs set by hand are put on the library as it is listed.
        if (settings) LocalLibraryIndex.startScan(context, silent = true)
    }

    /** Placeholder to this phone's own address, for every song in [matches]. */
    internal fun addresses(matches: Map<SavedSong, Song>): Map<String, String> = buildMap {
        fun link(old: String?, new: String?) {
            if (old != null && new != null) putIfAbsent(SongIdentity.placeholder(old), new)
        }
        for ((saved, song) in matches) {
            link(saved.uri, song.localUri)
            link(saved.path, song.localPath)
            link(saved.id, song.videoId)
            link(saved.art, song.thumbnailUrl)
        }
    }

    private fun Song.relinked(edit: (String) -> String): Song {
        if (localUri == null && localPath == null && !videoId.startsWith("content://")) return this
        return copy(
            videoId = edit(videoId),
            localUri = localUri?.let(edit),
            localPath = localPath?.let(edit),
            thumbnailUrl = thumbnailUrl?.let(edit),
            localAlbumArtwork = localAlbumArtwork?.let(edit),
        )
    }
}
