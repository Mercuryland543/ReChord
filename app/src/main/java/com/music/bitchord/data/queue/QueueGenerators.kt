package com.music.bitchord.data.queue

import com.music.bitchord.data.LocalArtistSplitter
import com.music.bitchord.data.listedGenres
import com.music.bitchord.data.SongMark
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.DayStats
import com.music.bitchord.data.stats.StoredBucket
import com.music.bitchord.data.stats.TrackEntry
import com.music.bitchord.playback.QueueBuilder
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Picks songs for the queue's "Add tracks" dialog. Pure: every input is handed
 * in, so each rule can be tested without a device, a library or a network.
 */
internal object QueueGenerators {

    /** Shorter than this and it was skipped past, not listened to. */
    private const val HEARD_MS = 30_000L

    /** What an untagged file is credited to; two of them have nothing in common. */
    private const val UNTAGGED_ARTIST = "unknown artist"

    fun random(library: List<Song>, queued: List<Song>, count: Int, random: Random = Random.Default): List<Song> =
        fresh(library.shuffled(random), queued, count)

    /** What was listened to between [from] and [to], both included, most played first. */
    fun timeRange(
        history: List<StoredBucket>,
        library: List<Song>,
        from: LocalDate,
        to: LocalDate,
        queued: List<Song>,
        count: Int,
        localOnly: Boolean,
    ): List<Song> {
        val totals = LinkedHashMap<String, DayStats>()
        val entries = HashMap<String, TrackEntry>()
        history.forEach { bucket ->
            bucket.tracks.forEach { track ->
                val heard = track.heardBetween(bucket.month, from, to)
                if (heard.plays <= 0 && heard.ms < HEARD_MS) return@forEach
                entries.putIfAbsent(track.id, track)
                totals.getOrPut(track.id) { DayStats() }.also {
                    it.ms += heard.ms
                    it.plays += heard.plays
                }
            }
        }
        val ranked = totals.entries
            .sortedWith(compareByDescending<Map.Entry<String, DayStats>> { it.value.plays }.thenByDescending { it.value.ms })
            .mapNotNull { entries[it.key] }
        return fresh(resolve(ranked, library, localOnly), queued, count)
    }

    fun mood(
        marks: Collection<SongMark>,
        library: List<Song>,
        mood: SongMood,
        queued: List<Song>,
        count: Int,
        localOnly: Boolean,
        random: Random = Random.Default,
    ): List<Song> = fresh(marked(marks.filter { mood.name in it.moods }, library, localOnly).shuffled(random), queued, count)

    /** Songs with [minimum] stars or more, best rated first and shuffled within each rating. */
    fun rating(
        marks: Collection<SongMark>,
        library: List<Song>,
        minimum: Int,
        queued: List<Song>,
        count: Int,
        localOnly: Boolean,
        random: Random = Random.Default,
    ): List<Song> = fresh(
        marked(
            marks.filter { it.rating >= minimum.coerceAtLeast(1) }.shuffled(random).sortedByDescending { it.rating },
            library,
            localOnly,
        ),
        queued,
        count,
    )

    /**
     * The device's songs closest to [seed]: same artist, album or genre, with a
     * near year only breaking ties. A shared year alone is not a likeness.
     */
    fun similar(
        seed: Song,
        library: List<Song>,
        queued: List<Song>,
        count: Int,
        random: Random = Random.Default,
    ): List<Song> {
        val tagged = library.firstOrNull { it.videoId == seed.videoId } ?: seed
        val artists = artistKeys(tagged)
        val genres = genreKeys(tagged)
        val album = tagged.albumName.key()
        val year = tagged.localYear
        val scored = library.mapNotNull { song ->
            var score = 0
            if (artists.isNotEmpty() && artistKeys(song).any { it in artists }) score += 3
            if (genres.isNotEmpty()) score += 3 * genreKeys(song).count { it in genres }.coerceAtMost(2)
            if (album != null && song.albumName.key() == album) score += 2
            if (score == 0) return@mapNotNull null
            val other = song.localYear
            if (year != null && other != null && abs(year - other) <= 3) score += 1
            song to score
        }
        return fresh(
            scored.shuffled(random).sortedByDescending { it.second }.map { it.first },
            queued + seed,
            count,
        )
    }

    /** What is usually listened to on the same days as [seed]. */
    fun recommended(
        seed: Song,
        history: List<StoredBucket>,
        library: List<Song>,
        queued: List<Song>,
        count: Int,
        localOnly: Boolean,
    ): List<Song> {
        val daysById = HashMap<String, MutableSet<String>>()
        val entries = LinkedHashMap<String, TrackEntry>()
        history.forEach { bucket ->
            bucket.tracks.forEach { track ->
                val days = track.days.filterValues { it.plays > 0 || it.ms >= HEARD_MS }.keys
                if (days.isEmpty()) return@forEach
                entries.putIfAbsent(track.id, track)
                daysById.getOrPut(track.id) { HashSet() } += days
            }
        }
        val seedDays = entries.values
            .filter { it.id == seed.videoId || QueueBuilder.isSameRecording(it.toSong(), seed) }
            .flatMapTo(HashSet()) { daysById[it.id].orEmpty() }
        if (seedDays.isEmpty()) return emptyList()
        val ranked = entries.values.mapNotNull { track ->
            val days = daysById[track.id].orEmpty()
            val shared = days.count { it in seedDays }
            // Divided by how often it plays at all: a song heard every day goes with everything.
            if (shared == 0) null else track to shared / sqrt(days.size.toDouble())
        }.sortedByDescending { it.second }.map { it.first }
        return fresh(resolve(ranked, library, localOnly), queued + seed, count)
    }

    /** [songs] without repeats and without what is already queued, cut to [count]. */
    fun fresh(songs: List<Song>, queued: List<Song>, count: Int): List<Song> {
        val ids = queued.mapTo(HashSet()) { it.videoId }
        val byTitle = HashMap<String, MutableList<Song>>()
        queued.forEach { byTitle.getOrPut(QueueBuilder.normalisedTitle(it.title)) { ArrayList() } += it }
        val picked = ArrayList<Song>()
        for (song in songs) {
            if (picked.size >= count) break
            val sameTitle = byTitle.getOrPut(QueueBuilder.normalisedTitle(song.title)) { ArrayList() }
            if (!ids.add(song.videoId) || sameTitle.any { QueueBuilder.isSameRecording(it, song) }) continue
            sameTitle += song
            picked += song
        }
        return picked
    }

    /**
     * Everything this device knows how to play: the music stored on it, or for
     * someone who only streams, what they have listened to.
     */
    fun pool(library: List<Song>, history: List<StoredBucket>, localOnly: Boolean): List<Song> =
        library.ifEmpty { resolve(history.flatMap { it.tracks }.distinctBy { it.id }, library, localOnly) }

    /** The songs behind [marks], in the same order, without those that can no longer be played. */
    fun marked(marks: List<SongMark>, library: List<Song>, localOnly: Boolean): List<Song> {
        val byId = library.associateBy { it.videoId }
        return marks.mapNotNull { mark -> byId[mark.id] ?: mark.toSong().takeIf { playableAway(it.videoId, localOnly) } }
    }

    private fun resolve(entries: List<TrackEntry>, library: List<Song>, localOnly: Boolean): List<Song> {
        val byId = library.associateBy { it.videoId }
        return entries.mapNotNull { entry ->
            byId[entry.id] ?: entry.takeIf { it.title.isNotBlank() && playableAway(it.id, localOnly) }?.toSong()
        }
    }

    /** A device file missing from the library is gone; anything else can still be streamed. */
    private fun playableAway(id: String, localOnly: Boolean): Boolean =
        !localOnly && !id.startsWith("content://") && !id.startsWith("file://")

    private fun TrackEntry.toSong() = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = art,
        artistId = artistId,
        albumId = albumId,
        albumName = album,
    )

    private fun TrackEntry.heardBetween(month: String, from: LocalDate, to: LocalDate): DayStats {
        // Months written before days were kept count only when the range covers them whole.
        if (days.isEmpty()) {
            val whole = runCatching { YearMonth.parse(month) }.getOrNull() ?: return DayStats()
            val covered = !whole.atDay(1).isBefore(from) && !whole.atEndOfMonth().isAfter(to)
            return if (covered) DayStats(ms, plays) else DayStats()
        }
        val sum = DayStats()
        days.forEach { (key, stats) ->
            val day = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@forEach
            if (day.isBefore(from) || day.isAfter(to)) return@forEach
            sum.ms += stats.ms
            sum.plays += stats.plays
        }
        return sum
    }

    private fun artistKeys(song: Song): Set<String> =
        LocalArtistSplitter.split(song.artist).mapNotNullTo(HashSet()) { name -> name.key()?.takeIf { it != UNTAGGED_ARTIST } }

    private fun genreKeys(song: Song): Set<String> =
        song.listedGenres().mapNotNullTo(HashSet()) { it.key() }

    private fun String?.key(): String? = this?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
}
