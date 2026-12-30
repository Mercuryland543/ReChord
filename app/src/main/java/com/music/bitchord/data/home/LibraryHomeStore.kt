package com.music.bitchord.data.home

import android.content.Context
import com.music.bitchord.data.LocalGroup
import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.RECENT_LIMIT
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.RecentQueue
import com.music.bitchord.data.queue.RecentQueues
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.data.stats.HeardSongs
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps Home's view of the device library, for as long as something [observe]s
 * it. Held outside the page so coming back to the tab shows it at once.
 */
internal object LibraryHomeStore {
    /** A song starting touches several of the inputs in a row; one rebuild answers them all. */
    private const val SETTLE_MS = 350L
    private const val ARTIST_PHOTO_LOOKUPS = 12

    private val _data = MutableStateFlow<LibraryHomeData?>(null)

    /** Null until the library has been read once. */
    val data: StateFlow<LibraryHomeData?> = _data.asStateFlow()

    private val _feelings = MutableStateFlow<List<HomeFeeling>?>(null)

    /** What the listener marked by mood and stars. Null until the marks have been read once. */
    val feelings: StateFlow<List<HomeFeeling>?> = _feelings.asStateFlow()

    private class Inputs(
        val library: List<Song>,
        val recentKeys: List<String>,
        val playCounts: Map<String, Int>,
        val queues: List<RecentQueue>,
        val localOnly: Boolean,
    )

    private class Groups(
        val library: List<Song>,
        val songs: Map<String, Song>,
        val albums: List<LocalGroup>,
        val albumOf: Map<String, LocalGroup>,
        val artistOf: Map<String, LocalGroup>,
    )

    private class DayMixes(val day: LocalDate, val librarySize: Int, val hadHistory: Boolean, val mixes: List<HomeMix>)

    private var groups: Groups? = null
    private var dayMixes: DayMixes? = null

    @OptIn(FlowPreview::class)
    suspend fun observe(context: Context) = withContext(Dispatchers.Default) {
        LocalLibraryIndex.get(context)
        // Apart from the rest: a mark changes no other shelf, and a song starting changes no mark.
        launch {
            combine(LocalLibraryIndex.songs, AppSettings.songMarks, AppSettings.appMode, ::Triple)
                .debounce(SETTLE_MS)
                .collectLatest { (library, marks, mode) ->
                    _feelings.value = LibraryHome.feelings(marks.values, library, mode == AppMode.LOCAL_ONLY)
                }
        }
        combine(
            LocalLibraryIndex.songs,
            LocalPlayHistory.recentKeys,
            LocalPlayHistory.playCounts,
            RecentQueues.queues,
            AppSettings.appMode,
        ) { library, recent, counts, queues, mode ->
            Inputs(library, recent, counts, queues, mode == AppMode.LOCAL_ONLY)
        }.debounce(SETTLE_MS).collectLatest { inputs ->
            val built = build(inputs)
            _data.value = built
            // Each name asked about is a request, so only for the ones at the front of the row.
            if (!inputs.localOnly) built.recentArtists.take(ARTIST_PHOTO_LOOKUPS).forEach { ArtistFacts.noticed(it.title) }
        }
    }

    private suspend fun build(inputs: Inputs): LibraryHomeData {
        val library = inputs.library
        if (library.isEmpty()) return LibraryHomeData()
        val grouped = groups?.takeIf { it.library === library } ?: group(library).also { groups = it }
        val lastPlayed = lastPlayed()
        val heard = LibraryHome.recentSongs(library, inputs.recentKeys, lastPlayed, RECENT_LIMIT)
        val heardSongs = heard.map { it.item }
        return LibraryHomeData(
            mixes = mixes(inputs, heardSongs, lastPlayed),
            recentSongs = heard.take(LibraryHome.ROW_LIMIT),
            queues = inputs.queues.mapNotNull { queue ->
                val songs = RecentQueues.resolve(queue, grouped.songs, inputs.localOnly)
                if (songs.size < RecentQueues.MIN_SHOWN) return@mapNotNull null
                HomeQueue(
                    id = queue.id,
                    title = queue.title,
                    startedAt = queue.startedAt,
                    songs = songs,
                    index = songs.indexOfFirst { it.videoId == queue.currentId }.coerceAtLeast(0),
                )
            },
            addedSongs = LibraryHome.addedSongs(library),
            recentAlbums = LibraryHome.recentGroups(heardSongs, grouped.albumOf),
            recentArtists = LibraryHome.recentGroups(heardSongs, grouped.artistOf),
            addedAlbums = LibraryHome.addedAlbums(grouped.albums),
        )
    }

    private fun group(library: List<Song>): Groups {
        val albums = LocalGroups.albumsOf("local:all", library, emptyList())
        return Groups(
            library = library,
            songs = library.associateBy { it.videoId },
            albums = albums,
            albumOf = LibraryHome.albumIndex(albums),
            artistOf = LibraryHome.artistIndex(library, LocalGroups.artistsOf("local:all", library)),
        )
    }

    /**
     * Made once a day rather than with every song played: a mix that reshuffles
     * while it is being looked at cannot be picked from.
     */
    private fun mixes(inputs: Inputs, heard: List<Song>, lastPlayed: Map<String, Long>): List<HomeMix> {
        val day = LocalDate.now()
        dayMixes?.takeIf {
            it.day == day && it.librarySize == inputs.library.size && it.hadHistory == heard.isNotEmpty()
        }?.let { return it.mixes }
        return LibraryHome.mixes(
            library = inputs.library,
            recent = heard,
            recentKeys = inputs.recentKeys,
            playCounts = inputs.playCounts,
            lastPlayed = lastPlayed,
            marks = AppSettings.songMarks.value.values,
            isLiked = OfflinePlaylists::isLiked,
            day = day,
            now = System.currentTimeMillis(),
        ).also { dayMixes = DayMixes(day, inputs.library.size, heard.isNotEmpty(), it) }
    }

    /** When each song was last heard. */
    private suspend fun lastPlayed(): Map<String, Long> = HeardSongs.all().mapValues { it.value.last }
}
