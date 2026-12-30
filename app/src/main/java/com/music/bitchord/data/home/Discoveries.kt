package com.music.bitchord.data.home

import com.music.bitchord.data.LocalArtistSplitter
import com.music.bitchord.data.deezer.DeezerTrack
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.QueueGenerators
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.playback.QueueBuilder
import java.time.LocalDate
import java.util.Locale

/**
 * Chooses the day's discoveries: songs like a few of the listener's own, by
 * artists they do not have yet where it can. Pure, so each rule can be tested
 * without a device or a network.
 */
internal object Discoveries {
    /** How many songs a day has. */
    const val COUNT = 12

    /** How many of the listener's songs a day starts from. Each costs two requests. */
    const val SEEDS = 3

    /** How many songs of each kind the seeds are drawn from. */
    const val PER_KIND = 15
    private const val PER_ARTIST = 2

    /** The songs seeds are drawn from: the most played, the newest and the best loved in turn, each once. */
    fun pool(mostPlayed: List<Song>, added: List<Song>, loved: List<Song>): List<Song> {
        val kinds = listOf(mostPlayed, added, loved).map { kind -> kind.filter { lead(it.artist) != null }.take(PER_KIND) }
        return QueueGenerators.fresh(inTurns(kinds), emptyList(), PER_KIND * kinds.size)
    }

    /**
     * [day]'s seeds: a stretch of [pool] that moves on every day, one song per
     * artist, and the rest of the pool after them to stand in for a seed that
     * turns out to be unknown to the service.
     */
    fun seeds(pool: List<Song>, day: LocalDate): List<Song> {
        if (pool.isEmpty()) return emptyList()
        val start = Math.floorMod(day.toEpochDay() * SEEDS, pool.size.toLong()).toInt()
        return (pool.drop(start) + pool.take(start)).distinctBy { lead(it.artist) }
    }

    /** The one of [found] that is [seed], or null when none of them is. */
    fun match(seed: Song, found: List<DeezerTrack>): DeezerTrack? {
        val target = TrackMatcher.targetOf(seed)
        val best = TrackMatcher.best(found.map { it.asCandidate() }, target) ?: return null
        return found.firstOrNull { it.id == best.videoId }
    }

    /**
     * [lists], one per seed, as one list without what is in [known]: a turn
     * each, no more than two songs of an artist, and artists the listener does
     * not have before those they do.
     */
    fun choose(lists: List<List<DeezerTrack>>, known: Known): List<DeezerTrack> {
        val seen = HashSet<Pair<String, String>>()
        val perArtist = HashMap<String, Int>()
        val fresh = inTurns(lists).filter { track ->
            val lead = track.artist.key()
            if (known.has(track.title, listOf(track.artist))) return@filter false
            if (!seen.add(titleKey(track.title) to lead)) return@filter false
            val count = perArtist.getOrDefault(lead, 0)
            perArtist[lead] = count + 1
            count < PER_ARTIST
        }
        return fresh.sortedBy { it.artist.key() in known.artists }
    }

    /** What the listener has or has heard, by title and by artist. */
    class Known(songs: List<Song>) {
        val artists: Set<String>
        private val byTitle: Map<String, Set<String>>

        init {
            val protectedNames = LocalArtistSplitter.protectedNamesFromLibrary(songs)
            val names = HashSet<String>()
            val titles = HashMap<String, HashSet<String>>()
            songs.forEach { song ->
                val credited = LocalArtistSplitter.split(song.artist, protectedNames).map { it.key() }
                names += credited
                titles.getOrPut(titleKey(song.title)) { HashSet() } += credited
            }
            artists = names
            byTitle = titles
        }

        fun has(title: String, artists: List<String>): Boolean {
            val credited = byTitle[titleKey(title)] ?: return false
            return artists.any { it.key() in credited }
        }

        fun has(song: Song): Boolean = has(song.title, LocalArtistSplitter.split(song.artist))
    }

    fun <T> inTurns(lists: List<List<T>>): List<T> =
        (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { turn -> lists.mapNotNull { it.getOrNull(turn) } }

    private fun lead(artist: String): String? =
        LocalArtistSplitter.split(artist).firstOrNull()?.key()?.takeIf { it !in UNTAGGED }

    /**
     * The guests a catalogue names in the title are in the artist tag of a file, or nowhere.
     * YouTube Music says "with" in the language of the app: "Surfin' (con Pharrell Williams)".
     */
    internal fun titleKey(title: String): String = QueueBuilder.normalisedTitle(title.replace(GUESTS, " "))

    private val GUESTS = Regex("""(?i)[(\[]\s*(?:feat|ft|featuring|with|con|com|avec|mit)\b[^)\]]*[)\]]|\s(?:feat|ft)\.\s.*$""")

    private fun String.key(): String = trim().lowercase(Locale.ROOT)

    private fun DeezerTrack.asCandidate() = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = null,
        durationText = (durationMs / 1000).takeIf { it > 0 }?.let { "%d:%02d".format(Locale.ROOT, it / 60, it % 60) },
    )

    /** What a file without an artist is credited to. */
    internal val UNTAGGED = setOf("unknown artist", "<unknown>")
}
