package com.music.bitchord.data.stats

import androidx.compose.runtime.Immutable
import com.music.bitchord.data.model.Song
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/**
 * When a day's listening began and ended, in minutes after that day's midnight.
 *
 * A day here runs from [DAY_START_HOUR] to the same hour of the next, so a night
 * that goes past midnight ends late (over 1440) rather than starting the next
 * day at one minute past twelve.
 */
@Serializable
data class DayEdges(val first: Int, val last: Int) {
    operator fun plus(other: DayEdges) = DayEdges(minOf(first, other.first), maxOf(last, other.last))

    companion object {
        const val DAY_START_HOUR = 4

        /** The day [time] belongs to, and [time] as its only moment of listening. */
        fun at(time: LocalDateTime): Pair<LocalDate, DayEdges> {
            val day = time.minusHours(DAY_START_HOUR.toLong()).toLocalDate()
            val minute = ChronoUnit.MINUTES.between(day.atStartOfDay(), time).toInt()
            return day to DayEdges(minute, minute)
        }
    }
}

/** An unbroken run of days, both ends included. */
@Immutable
data class DayStreak(val from: LocalDate, val to: LocalDate) {
    val days: Int get() = ChronoUnit.DAYS.between(from, to).toInt() + 1
}

@Immutable
data class SongStreak(val song: Song, val streak: DayStreak, val plays: Int)

/** A song and the day it was played more than on any other. */
@Immutable
data class Obsession(val song: Song, val day: LocalDate, val plays: Int)

@Immutable
data class DayListening(val ms: Long, val plays: Int, val topSongs: List<RankedSong>)

/** What the Replay page says about how someone listens, rather than to what. */
@Immutable
data class ListeningInsights(
    /** Every day with listening, whatever the period: the calendar turns its own pages. */
    val days: Map<LocalDate, DayListening>,
    /** Milliseconds by ISO weekday (Monday first), then hour. Empty when nothing was recorded by the hour. */
    val weekHours: List<List<Long>>,
    /** Plays of a song already heard in the period, out of all its plays. Null with no plays. */
    val repeatPercent: Int?,
    val playedOnce: Int,
    val playedOften: Int,
    val librarySize: Int,
    val libraryHeard: Int,
    /** The usual start and end of a day's listening, as [DayEdges] counts minutes. */
    val usualEdges: DayEdges?,
    /** The run still going, which today has not broken until it is over. */
    val currentStreak: DayStreak?,
    val bestStreak: DayStreak?,
    val songStreak: SongStreak?,
    val obsessions: List<Obsession>,
)

/** How many plays make a song one that is played often. */
private const val OFTEN = 10
private const val DAY_TOP_SONGS = 3
private const val OBSESSIONS = 3

/** Works [ListeningInsights] out of whole months. Pure, so each rule can be tested without a device. */
internal fun buildListeningInsights(
    buckets: List<StoredBucket>,
    period: ReplayPeriod,
    today: LocalDate,
    library: List<Song>,
): ListeningInsights {
    val range = period.range(today)
    fun inPeriod(day: LocalDate) = range == null || day in range.first..range.second

    val dayMs = HashMap<LocalDate, Long>()
    val weekHours = List(7) { LongArray(24) }
    val edges = HashMap<LocalDate, DayEdges>()
    val tracks = LinkedHashMap<String, HeardTrack>()
    val heardIds = HashSet<String>()

    buckets.forEach { bucket ->
        val month = runCatching { YearMonth.parse(bucket.month) }.getOrNull() ?: return@forEach
        bucket.days.forEach { (day, ms) ->
            if (ms > 0 && month.isValidDay(day)) dayMs.merge(month.atDay(day), ms, Long::plus)
        }
        bucket.dayHours.orEmpty().forEach { (key, hours) ->
            val day = parseDay(key)?.takeIf(::inPeriod) ?: return@forEach
            val row = weekHours[day.dayOfWeek.value - 1]
            repeat(24) { row[it] += hours.getOrElse(it) { 0L } }
        }
        bucket.dayEdges.orEmpty().forEach { (key, edge) ->
            parseDay(key)?.takeIf(::inPeriod)?.let { edges.merge(it, edge, DayEdges::plus) }
        }
        val wholeMonth = !period.needsDayFilter() && period.covers(month, today)
        bucket.tracks.forEach { entry ->
            val key = ListeningStats.mergeKey(entry)
            val track = tracks.getOrPut(key) { HeardTrack(entry) }
            entry.days.forEach { (dayKey, stats) ->
                parseDay(dayKey)?.let { day -> track.days.merge(day, stats, ::added) }
            }
            // A month's own total where the month counts whole: it also covers what was recorded before days were.
            val plays = if (wholeMonth) entry.plays else {
                entry.days.entries.sumOf { (dayKey, stats) ->
                    if (parseDay(dayKey)?.let(::inPeriod) == true) stats.plays else 0
                }
            }
            track.plays += plays
            if (plays > 0) {
                heardIds += entry.id
                heardIds += key
            }
        }
    }

    val played = tracks.values.filter { it.plays > 0 }
    val totalPlays = played.sumOf { it.plays }
    val listenedDays = dayMs.keys.sorted()
    return ListeningInsights(
        days = dayListening(dayMs, tracks.values),
        weekHours = if (weekHours.all { row -> row.all { it == 0L } }) emptyList() else weekHours.map { it.toList() },
        repeatPercent = if (totalPlays == 0) null else ((totalPlays - played.size) * 100L / totalPlays).toInt(),
        playedOnce = played.count { it.plays == 1 },
        playedOften = played.count { it.plays >= OFTEN },
        librarySize = library.size,
        // By its key as well as its id, so a song played from another phone, or moved to another folder, counts.
        libraryHeard = library.count { it.videoId in heardIds || ListeningStats.mergeKey(it.asEntry()) in heardIds },
        usualEdges = if (edges.isEmpty()) null else {
            DayEdges(edges.values.map { it.first }.median(), edges.values.map { it.last }.median())
        },
        currentStreak = streaks(listenedDays).lastOrNull()?.takeIf { it.to >= today.minusDays(1) },
        bestStreak = streaks(listenedDays.filter(::inPeriod)).longest(),
        songStreak = songStreak(tracks.values, ::inPeriod),
        obsessions = obsessions(tracks.values, ::inPeriod),
    )
}

private class HeardTrack(entry: TrackEntry) {
    val song = Song(
        videoId = entry.id,
        title = entry.title,
        artist = entry.artist,
        thumbnailUrl = entry.art,
        artistId = entry.artistId,
        albumId = entry.albumId,
        albumName = entry.album,
    )
    val days = HashMap<LocalDate, DayStats>()
    var plays = 0
}

private fun dayListening(dayMs: Map<LocalDate, Long>, tracks: Collection<HeardTrack>): Map<LocalDate, DayListening> {
    val songs = HashMap<LocalDate, MutableList<RankedSong>>()
    tracks.forEach { track ->
        track.days.forEach { (day, stats) ->
            if (stats.ms > 0) songs.getOrPut(day) { ArrayList() } += RankedSong(track.song, stats.ms, stats.plays)
        }
    }
    return dayMs.mapValues { (day, ms) ->
        val heard = songs[day].orEmpty()
        DayListening(
            ms = ms,
            plays = heard.sumOf { it.plays },
            topSongs = heard.sortedWith(compareByDescending<RankedSong> { it.plays }.thenByDescending { it.ms })
                .take(DAY_TOP_SONGS),
        )
    }
}

/** The most days running that one song was played, and how often it was over them. */
private fun songStreak(tracks: Collection<HeardTrack>, inPeriod: (LocalDate) -> Boolean): SongStreak? =
    tracks.mapNotNull { track ->
        val days = track.days.filter { (day, stats) -> stats.plays > 0 && inPeriod(day) }
        val streak = streaks(days.keys.sorted()).longest()?.takeIf { it.days > 1 } ?: return@mapNotNull null
        SongStreak(track.song, streak, days.entries.sumOf { (day, stats) -> if (day in streak.from..streak.to) stats.plays else 0 })
    }.maxWithOrNull(compareBy<SongStreak> { it.streak.days }.thenBy { it.plays }.thenBy { it.streak.to })

private fun obsessions(tracks: Collection<HeardTrack>, inPeriod: (LocalDate) -> Boolean): List<Obsession> =
    tracks.mapNotNull { track ->
        track.days.entries.filter { (day, stats) -> stats.plays > 1 && inPeriod(day) }
            .maxWithOrNull(compareBy<Map.Entry<LocalDate, DayStats>> { it.value.plays }.thenBy { it.key })
            ?.let { (day, stats) -> Obsession(track.song, day, stats.plays) }
    }.sortedWith(compareByDescending<Obsession> { it.plays }.thenByDescending { it.day }).take(OBSESSIONS)

/** The unbroken runs in [days], which are in order. */
internal fun streaks(days: List<LocalDate>): List<DayStreak> {
    val runs = ArrayList<DayStreak>()
    days.forEach { day ->
        val last = runs.lastOrNull()
        if (last != null && last.to.plusDays(1) == day) runs[runs.lastIndex] = last.copy(to = day)
        else runs += DayStreak(day, day)
    }
    return runs
}

/** The longest, and the latest of those as long. */
private fun List<DayStreak>.longest(): DayStreak? = maxWithOrNull(compareBy<DayStreak> { it.days }.thenBy { it.to })

private fun added(a: DayStats, b: DayStats) = DayStats(a.ms + b.ms, a.plays + b.plays)

private fun List<Int>.median(): Int = sorted()[size / 2]

private fun Song.asEntry() = TrackEntry(id = videoId, title = title, artist = artist)

private fun parseDay(key: String): LocalDate? = runCatching { LocalDate.parse(key) }.getOrNull()
