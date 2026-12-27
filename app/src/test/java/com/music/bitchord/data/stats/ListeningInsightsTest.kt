package com.music.bitchord.data.stats

import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.replay.calendarLevel
import com.music.bitchord.ui.replay.shareLevel
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningInsightsTest {

    private val today = LocalDate.of(2026, 12, 26)

    private fun track(id: String, vararg plays: Pair<String, Int>) = TrackEntry(
        id = id,
        title = "Song $id",
        artist = "Artist",
        ms = plays.sumOf { it.second } * 1_000L,
        plays = plays.sumOf { it.second },
        days = plays.associateTo(mutableMapOf()) { (day, count) -> day to DayStats(count * 1_000L, count) },
    )

    private fun bucket(month: String, days: List<Int>, vararg tracks: TrackEntry) =
        StoredBucket(month = month, tracks = tracks.toList(), days = days.associateWith { 60_000L })

    private fun insights(
        vararg buckets: StoredBucket,
        period: ReplayPeriod = ReplayPeriod.ALL_TIME,
        library: List<Song> = emptyList(),
        day: LocalDate = today,
    ) = buildListeningInsights(buckets.toList(), period, day, library)

    private fun song(id: String, title: String = "Song $id") = Song(id, title, "Artist", null)

    @Test
    fun streaksRunAcrossMonthsAndTodayDoesNotBreakOne() {
        val result = insights(bucket("2026-11", listOf(28, 29, 30)), bucket("2026-12", listOf(1, 24, 25)))
        assertEquals(DayStreak(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 1)), result.bestStreak)
        assertEquals(4, result.bestStreak?.days)
        assertEquals(2, result.currentStreak?.days)
        assertNull(insights(bucket("2026-12", listOf(23, 24))).currentStreak)
    }

    @Test
    fun songStreakCountsOnlyTheDaysInARow() {
        val streak = insights(
            bucket(
                "2026-12", listOf(1),
                track("a", "2026-12-01" to 9, "2026-12-10" to 1, "2026-12-11" to 2),
                track("b", "2026-12-05" to 1, "2026-12-06" to 1, "2026-12-07" to 1),
            ),
        ).songStreak
        assertEquals("b", streak?.song?.videoId)
        assertEquals(3, streak?.plays)
    }

    @Test
    fun obsessionIsTheMostPlaysInOneDay() {
        val result = insights(
            bucket(
                "2026-12", listOf(1),
                track("a", "2026-12-01" to 2, "2026-12-02" to 2, "2026-12-03" to 2),
                track("b", "2026-12-04" to 4),
                track("c", "2026-12-05" to 1),
            ),
        )
        assertEquals(listOf("b" to 4, "a" to 2), result.obsessions.map { it.song.videoId to it.plays })
        assertEquals(LocalDate.of(2026, 12, 3), result.obsessions[1].day)
    }

    @Test
    fun repeatRateAndPlayCounts() {
        val result = insights(
            bucket("2026-12", listOf(1), track("a", "2026-12-01" to 10), track("b", "2026-12-01" to 1), track("c", "2026-12-01" to 0)),
        )
        assertEquals(81, result.repeatPercent)
        assertEquals(1, result.playedOnce)
        assertEquals(1, result.playedOften)
        assertNull(insights().repeatPercent)
    }

    @Test
    fun aWeekCountsOnlyItsOwnDays() {
        val result = insights(
            bucket("2026-12", listOf(1, 22), track("a", "2026-12-01" to 5, "2026-12-22" to 1), track("b", "2026-12-02" to 3)),
            period = ReplayPeriod.THIS_WEEK,
            library = listOf(song("a"), song("b")),
        )
        assertEquals(1, result.playedOnce)
        assertEquals(1, result.libraryHeard)
        assertTrue(result.obsessions.isEmpty())
        // The calendar still turns back past the week.
        assertEquals(2, result.days.size)
    }

    @Test
    fun libraryReachMatchesAFileThatMoved() {
        val result = insights(
            bucket("2026-12", listOf(1), track("content://media/1", "2026-12-01" to 1)),
            library = listOf(song("content://media/99", "Song content://media/1"), song("content://media/2")),
        )
        assertEquals(1, result.libraryHeard)
        assertEquals(2, result.librarySize)
    }

    @Test
    fun aNightPastMidnightEndsLateRatherThanStartingADay() {
        assertEquals(today to DayEdges(1470, 1470), DayEdges.at(LocalDateTime.of(2026, 12, 27, 0, 30)))
        assertEquals(today to DayEdges(425, 425), DayEdges.at(LocalDateTime.of(2026, 12, 26, 7, 5)))
    }

    @Test
    fun hoursLandOnTheirWeekday() {
        val hours = List(24) { if (it == 7) 5_000L else 0L }
        // The 21st was a Monday.
        val result = insights(StoredBucket(month = "2026-12", dayHours = mapOf("2026-12-21" to hours)))
        assertEquals(5_000L, result.weekHours[0][7])
        assertTrue(insights(bucket("2026-12", listOf(1))).weekHours.isEmpty())
    }

    @Test
    fun hoursAndEdgesSurviveMovingBetweenPhones() {
        fun month(ms: Long, edges: DayEdges) = StoredBucket(
            month = "2026-12",
            dayHours = mapOf("2026-12-21" to List(24) { if (it == 7) ms else 0L }),
            dayEdges = mapOf("2026-12-21" to edges),
        )
        val sum = BucketMath.plus(month(5, DayEdges(400, 500)), month(3, DayEdges(300, 450)))
        assertEquals(8L, sum.dayHours?.get("2026-12-21")?.get(7))
        assertEquals(DayEdges(300, 500), sum.dayEdges?.get("2026-12-21"))
        assertEquals(5L, BucketMath.minus(sum, month(3, DayEdges(300, 450))).dayHours?.get("2026-12-21")?.get(7))
        assertEquals(sum, BucketMath.decode(BucketMath.canonicalBytes(sum)))
        // An older month is written exactly as it was, so it is not uploaded again.
        val older = BucketMath.canonicalBytes(bucket("2026-11", listOf(1))).decodeToString()
        assertFalse("dayHours" in older || "dayEdges" in older)
    }

    @Test
    fun anyListeningShows() {
        assertEquals(listOf(0, 1, 4), listOf(0L, 1L, 100L).map { shareLevel(it, 100L) })
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(0L, 1L, 20L, 60L, 120L).map { calendarLevel(it * 60_000L) })
    }
}
