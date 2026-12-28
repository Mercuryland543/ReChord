package com.music.bitchord.data.home

import androidx.compose.runtime.Immutable
import com.music.bitchord.data.LocalArtistSplitter
import com.music.bitchord.data.LocalGroup
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.MAX_SONG_RATING
import com.music.bitchord.data.SongMark
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.parseDurationSeconds
import com.music.bitchord.data.queue.QueueGenerators
import com.music.bitchord.data.recentlyAddedTracks
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

/** What a mix is made of; [ordinal] is also the order they are shown in. */
enum class HomeMixKind { RECOMMENDED, MOST_PLAYED, SIMILAR, FAVORITES, REDISCOVER, UNPLAYED, RANDOM }

@Immutable
data class HomeMix(val kind: HomeMixKind, val songs: List<Song>, val seed: Song? = null)

/** Every song marked with one mood or, when [mood] is null, given exactly [stars]. */
@Immutable
data class HomeFeeling(val mood: SongMood?, val stars: Int, val songs: List<Song>) {
    val id: String get() = mood?.name ?: "STARS_$stars"
}

/** Something on Home and when it was last played, or added; null when that was never noted. */
@Immutable
data class Dated<T>(val item: T, val at: Long?)

@Immutable
data class HomeQueue(val id: Long, val title: String, val startedAt: Long, val songs: List<Song>, val index: Int)

@Immutable
data class LibraryHomeData(
    val mixes: List<HomeMix> = emptyList(),
    val recentSongs: List<Dated<Song>> = emptyList(),
    val queues: List<HomeQueue> = emptyList(),
    val addedSongs: List<Dated<Song>> = emptyList(),
    val recentAlbums: List<LocalGroup> = emptyList(),
    val recentArtists: List<LocalGroup> = emptyList(),
    val addedAlbums: List<Dated<LocalGroup>> = emptyList(),
) {
    /** No music on the device to make a Home from, rather than none played yet. */
    val isEmpty: Boolean
        get() = mixes.isEmpty() && recentSongs.isEmpty() && queues.isEmpty() && addedSongs.isEmpty() &&
            recentAlbums.isEmpty() && recentArtists.isEmpty() && addedAlbums.isEmpty()
}

/** Builds Home's sections out of the device's own library. Pure, so each rule can be tested without a device. */
internal object LibraryHome {
    const val ROW_LIMIT = 30
    private const val MIX_SIZE = 50
    private const val RECOMMENDED_SIZE = 30
    private const val RECOMMENDED_SEEDS = 8

    /** Fewer songs than this is not a mix. */
    private const val MIN_MIX = 5
    private const val FAVORITE_RATING = MAX_SONG_RATING - 1
    private const val REDISCOVER_AFTER_MS = 30L * 24 * 60 * 60 * 1000

    /**
     * Newest first: what [LocalPlayHistory] ordered, then whatever only the
     * listening statistics remember, which go back further.
     */
    fun recentSongs(library: List<Song>, recentKeys: List<String>, lastPlayed: Map<String, Long>, limit: Int): List<Dated<Song>> {
        val ordered = LocalPlayHistory.resolveRecentlyPlayed(library, recentKeys, limit)
        val seen = ordered.mapTo(HashSet()) { it.videoId }
        val older = library.filter { it.videoId !in seen && (lastPlayed[it.videoId] ?: 0L) > 0L }
            .sortedByDescending { lastPlayed[it.videoId] }
        return (ordered + older).take(limit).map { Dated(it, lastPlayed[it.videoId]?.takeIf { at -> at > 0L }) }
    }

    fun addedSongs(library: List<Song>, limit: Int = ROW_LIMIT): List<Dated<Song>> =
        recentlyAddedTracks(library).take(limit).map { Dated(it, it.localDateAddedSeconds?.times(1000)) }

    /** The groups [songs] belong to, in the order they were last heard. */
    fun recentGroups(songs: List<Song>, groupOf: Map<String, LocalGroup>, limit: Int = ROW_LIMIT): List<LocalGroup> =
        songs.mapNotNull { groupOf[it.videoId] }.distinctBy { it.browseId }.take(limit)

    fun addedAlbums(albums: List<LocalGroup>, limit: Int = ROW_LIMIT): List<Dated<LocalGroup>> =
        albums.mapNotNull { album ->
            val at = album.songs.maxOfOrNull { it.localDateAddedSeconds ?: 0L } ?: 0L
            if (at <= 0L) null else Dated(album, at * 1000)
        }.sortedByDescending { it.at }.take(limit)

    fun albumIndex(albums: List<LocalGroup>): Map<String, LocalGroup> = HashMap<String, LocalGroup>().apply {
        albums.forEach { album -> album.songs.forEach { putIfAbsent(it.videoId, album) } }
    }

    /** Each song under the artist it is led by, not every guest on it. */
    fun artistIndex(library: List<Song>, artists: List<LocalGroup>): Map<String, LocalGroup> {
        val byName = artists.associateBy { it.title.lowercase(Locale.ROOT) }
        val protectedNames = LocalArtistSplitter.protectedNamesFromLibrary(library)
        return HashMap<String, LocalGroup>().apply {
            library.forEach { song ->
                val lead = LocalArtistSplitter.split(song.artist, protectedNames).firstOrNull() ?: return@forEach
                byName[lead.lowercase(Locale.ROOT)]?.let { put(song.videoId, it) }
            }
        }
    }

    fun lengthSeconds(songs: List<Song>): Int = songs.sumOf { parseDurationSeconds(it.durationText) ?: 0 }

    /** The day's mixes. The same day and library give the same ones back. */
    fun mixes(
        library: List<Song>,
        recent: List<Song>,
        recentKeys: List<String>,
        playCounts: Map<String, Int>,
        lastPlayed: Map<String, Long>,
        marks: Collection<SongMark>,
        isLiked: (Song) -> Boolean,
        day: LocalDate,
        now: Long,
    ): List<HomeMix> {
        if (library.isEmpty()) return emptyList()
        fun random(kind: HomeMixKind) = Random(day.toEpochDay() * 31 + kind.ordinal)
        fun played(song: Song) = (LocalPlayHistory.keyOf(song)?.let(playCounts::get) ?: 0) > 0 ||
            (lastPlayed[song.videoId] ?: 0L) > 0L

        val rated = marks.filter { it.rating >= FAVORITE_RATING }.mapTo(HashSet()) { it.id }
        val seed = recent.firstOrNull()
        return listOfNotNull(
            HomeMix(HomeMixKind.RECOMMENDED, recommended(library, recent, random(HomeMixKind.RECOMMENDED))),
            HomeMix(
                HomeMixKind.MOST_PLAYED,
                LocalPlayHistory.resolveMostPlayed(library, playCounts, recentKeys, MIX_SIZE),
            ),
            seed?.let {
                HomeMix(
                    HomeMixKind.SIMILAR,
                    QueueGenerators.similar(it, library, emptyList(), MIX_SIZE, random(HomeMixKind.SIMILAR)),
                    seed = it,
                )
            },
            HomeMix(
                HomeMixKind.FAVORITES,
                library.filter { isLiked(it) || it.videoId in rated }
                    .shuffled(random(HomeMixKind.FAVORITES)).take(MIX_SIZE),
            ),
            HomeMix(
                HomeMixKind.REDISCOVER,
                library.filter { song -> (lastPlayed[song.videoId] ?: 0L) in 1L..(now - REDISCOVER_AFTER_MS) }
                    .shuffled(random(HomeMixKind.REDISCOVER)).take(MIX_SIZE),
            ),
            // Before anything was played the whole library is unheard, and Random already is that.
            HomeMix(
                HomeMixKind.UNPLAYED,
                if (recent.isEmpty()) emptyList()
                else library.filterNot(::played).shuffled(random(HomeMixKind.UNPLAYED)).take(MIX_SIZE),
            ),
            HomeMix(HomeMixKind.RANDOM, library.shuffled(random(HomeMixKind.RANDOM)).take(MIX_SIZE)),
        ).filter { it.songs.size >= if (it.kind == HomeMixKind.RANDOM) 1 else MIN_MIX }
    }

    /**
     * The listener's marks as lists: each mood in use, then each star rating
     * from the top. The latest song to be marked leads its list.
     */
    fun feelings(marks: Collection<SongMark>, library: List<Song>, localOnly: Boolean): List<HomeFeeling> {
        val newest = marks.reversed()
        val songs = QueueGenerators.marked(newest, library, localOnly).associateBy { it.videoId }
        fun having(test: (SongMark) -> Boolean) = newest.filter(test).mapNotNull { songs[it.id] }
        val moods = SongMood.entries.map { mood -> HomeFeeling(mood, 0, having { mood.name in it.moods }) }
        val ratings = (MAX_SONG_RATING downTo 1).map { stars -> HomeFeeling(null, stars, having { it.rating == stars }) }
        return (moods + ratings).filter { it.songs.isNotEmpty() }
    }

    /** Songs like the last few played, a turn each, without the ones just heard. */
    private fun recommended(library: List<Song>, recent: List<Song>, random: Random): List<Song> {
        val seeds = recent.take(RECOMMENDED_SEEDS)
        if (seeds.isEmpty()) return emptyList()
        val lists = seeds.map { QueueGenerators.similar(it, library, seeds, RECOMMENDED_SIZE, random) }
        val turns = (0 until RECOMMENDED_SIZE).flatMap { turn -> lists.mapNotNull { it.getOrNull(turn) } }
        return QueueGenerators.fresh(turns, seeds, RECOMMENDED_SIZE)
    }
}
