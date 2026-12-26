package com.music.bitchord

import com.music.bitchord.data.SongMark
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.QueueGenerators
import com.music.bitchord.data.stats.DayStats
import com.music.bitchord.data.stats.StoredBucket
import com.music.bitchord.data.stats.TrackEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueGeneratorsTest {
    private fun song(id: String, artist: String = "Artist $id", genre: String? = null) =
        Song(videoId = id, title = "Title $id", artist = artist, thumbnailUrl = null, localGenre = genre)

    private fun track(id: String, vararg days: Pair<String, Int>) = TrackEntry(
        id = id,
        title = "Title $id",
        artist = "Artist $id",
        days = days.associate { (day, plays) -> day to DayStats(plays * 200_000L, plays) }.toMutableMap(),
    )

    private fun bucket(vararg tracks: TrackEntry) = listOf(StoredBucket(month = "2026-12", tracks = tracks.toList()))

    private fun ids(songs: List<Song>) = songs.map { it.videoId }

    @Test
    fun `random never repeats what is queued and respects the count`() {
        val library = ('a'..'j').map { song(it.toString()) }
        val picked = ids(QueueGenerators.random(library, library.take(3), 5))
        assertEquals(5, picked.toSet().size)
        assertTrue(picked.none { it in setOf("a", "b", "c") })
    }

    @Test
    fun `a time range counts only its own days, most played first`() {
        val history = bucket(
            track("a", "2026-12-01" to 9),
            track("b", "2026-12-10" to 1),
            track("c", "2026-12-01" to 1, "2026-12-11" to 3),
        )
        val day = { n: Int -> LocalDate.of(2026, 12, n) }
        assertEquals(
            listOf("c", "b"),
            ids(QueueGenerators.timeRange(history, emptyList(), day(10), day(11), emptyList(), 10, localOnly = false)),
        )
    }

    @Test
    fun `offline mode offers only what is on the device`() {
        val history = bucket(track("online", "2026-12-10" to 1), track("local", "2026-12-10" to 1))
        val day = LocalDate.of(2026, 12, 10)
        assertEquals(
            listOf("local"),
            ids(QueueGenerators.timeRange(history, listOf(song("local")), day, day, emptyList(), 10, localOnly = true)),
        )
    }

    @Test
    fun `mood and rating draw from the marks`() {
        val marks = listOf(
            SongMark("a", "Title a", "Artist a", rating = 5, moods = setOf(SongMood.CALM.name)),
            SongMark("b", "Title b", "Artist b", rating = 3),
            SongMark("c", "Title c", "Artist c", rating = 4),
        )
        assertEquals(listOf("a"), ids(QueueGenerators.mood(marks, emptyList(), SongMood.CALM, emptyList(), 10, false)))
        assertEquals(listOf("a", "c"), ids(QueueGenerators.rating(marks, emptyList(), 4, emptyList(), 10, false)))
    }

    @Test
    fun `similar needs an artist, album or genre in common`() {
        val seed = song("seed", artist = "Mitski", genre = "Indie")
        val library = listOf(seed, song("same", artist = "Mitski"), song("genre", genre = "Indie"), song("other", genre = "Metal"))
        val picked = ids(QueueGenerators.similar(seed, library, emptyList(), 10))
        assertEquals(setOf("same", "genre"), picked.toSet())
    }

    @Test
    fun `recommended is what plays on the same days, not what plays every day`() {
        val history = bucket(
            track("seed", "2026-12-01" to 1, "2026-12-02" to 1),
            track("friend", "2026-12-01" to 1, "2026-12-02" to 1),
            track("daily", *(1..20).map { "2026-12-%02d".format(it) to 1 }.toTypedArray()),
            track("stranger", "2026-12-09" to 1),
        )
        val picked = ids(QueueGenerators.recommended(song("seed"), history, emptyList(), emptyList(), 10, false))
        assertEquals(listOf("friend", "daily"), picked)
        assertFalse("seed" in picked)
    }
}
