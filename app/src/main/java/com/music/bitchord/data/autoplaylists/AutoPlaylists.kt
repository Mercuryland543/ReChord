package com.music.bitchord.data.autoplaylists

import android.content.Context
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.SongMark
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.HeardSongs
import com.music.bitchord.data.stats.ListeningStats
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** An automatic playlist with the songs that fit it now. */
internal data class FilledAutoPlaylist(val playlist: AutoPlaylist, val songs: List<Song>)

/**
 * Keeps the automatic playlists filled from the device's library. Only their
 * rules are stored, in [AppSettings], which puts them in backups; the songs
 * are worked out again whenever something the rules look at changes, and only
 * while a page is there to show them.
 */
internal object AutoPlaylists {
    /** Under the device's own playlists, whose pages these share. */
    const val PREFIX = OfflinePlaylists.PREFIX + "auto:"

    /** A song counting as played touches several inputs in a row; one refill answers them all. */
    private const val SETTLE_MS = 350L
    private const val KEEP_WARM_MS = 5_000L
    private const val FIRST_FILL_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var appContext: Context

    private class Inputs(val songs: List<Song>, val playCounts: Map<String, Int>, val marks: Map<String, SongMark>)

    /** Null until they were first filled. Empty while the device has no music. */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val filled: StateFlow<List<FilledAutoPlaylist>?> by lazy {
        flow {
            LocalLibraryIndex.get(appContext)
            val inputs = combine(
                LocalLibraryIndex.songs,
                LocalPlayHistory.playCounts,
                AppSettings.songMarks,
                OfflinePlaylists.liked,
                ListeningStats.changes,
            ) { songs, counts, marks, _, _ -> Inputs(songs, counts, marks) }
            emitAll(
                // The next song starting is when one skipped halfway is known to have been heard.
                combine(inputs, AppSettings.autoPlaylists, LocalPlayHistory.recentKeys) { now, playlists, _ -> now to playlists }
                    .debounce(SETTLE_MS)
                    .mapLatest { (now, playlists) ->
                        if (now.songs.isEmpty()) return@mapLatest emptyList()
                        val library = library(now)
                        playlists.map { FilledAutoPlaylist(it, library.songsFor(it)) }
                    },
            )
        }.stateIn(scope, SharingStarted.WhileSubscribed(KEEP_WARM_MS), null)
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun isAuto(browseId: String?): Boolean = browseId?.startsWith(PREFIX) == true

    fun get(browseId: String?): AutoPlaylist? =
        if (!isAuto(browseId)) null else AppSettings.autoPlaylists.value.firstOrNull { it.browseId == browseId }

    /** The songs [browseId]'s page shows, or null when there is no such playlist. */
    suspend fun songsOf(browseId: String): List<Song>? {
        val playlist = get(browseId) ?: return null
        val ready = withTimeoutOrNull(FIRST_FILL_MS) {
            filled.filterNotNull().first { all -> all.isEmpty() || all.any { it.playlist == playlist } }
        }
        return ready?.firstOrNull { it.playlist.id == playlist.id }?.songs.orEmpty()
    }

    /** What [playlist] would hold, for the page that edits its rules. */
    suspend fun preview(playlist: AutoPlaylist): List<Song> = withContext(Dispatchers.Default) {
        val now = Inputs(LocalLibraryIndex.get(appContext), LocalPlayHistory.playCounts.value, AppSettings.songMarks.value)
        library(now).songsFor(playlist)
    }

    fun save(playlist: AutoPlaylist) {
        val all = AppSettings.autoPlaylists.value
        AppSettings.setAutoPlaylists(
            if (all.any { it.id == playlist.id }) all.map { if (it.id == playlist.id) playlist else it } else all + playlist,
        )
    }

    fun delete(browseId: String) =
        AppSettings.setAutoPlaylists(AppSettings.autoPlaylists.value.filterNot { it.browseId == browseId })

    fun draft(): AutoPlaylist = AutoPlaylist(id = "a" + System.currentTimeMillis().toString(36))

    private suspend fun library(inputs: Inputs) = AutoLibrary(
        songs = inputs.songs,
        heard = HeardSongs.all(),
        playCounts = inputs.playCounts,
        marks = inputs.marks,
        isLiked = OfflinePlaylists::isLiked,
        now = System.currentTimeMillis(),
        day = LocalDate.now(),
    )
}
