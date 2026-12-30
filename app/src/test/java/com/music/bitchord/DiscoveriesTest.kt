package com.music.bitchord

import com.music.bitchord.data.deezer.DeezerTrack
import com.music.bitchord.data.home.Discoveries
import com.music.bitchord.data.model.Song
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveriesTest {
    private fun song(title: String, artist: String, length: String? = null) =
        Song(videoId = "$title/$artist", title = title, artist = artist, thumbnailUrl = null, durationText = length)

    private fun track(title: String, artist: String, ms: Int = 200_000) =
        DeezerTrack("$title/$artist", title, artist, artist, ms)

    private val day = LocalDate.of(2026, 12, 30)

    @Test
    fun `the pool takes turns and leaves out repeats and untagged files`() {
        val pool = Discoveries.pool(
            mostPlayed = listOf(song("Alpha", "A"), song("Beta", "B")),
            added = listOf(song("Noise", "<unknown>"), song("Gamma", "C")),
            loved = listOf(song("Alpha", "A"), song("Delta", "D")),
        )
        assertEquals(listOf("Alpha", "Gamma", "Beta", "Delta"), pool.map { it.title })
    }

    @Test
    fun `seeds move on every day, one to an artist`() {
        val pool = (0 until 9).map { song("Song $it", "Artist $it") }
        val today = Discoveries.seeds(pool, day).take(Discoveries.SEEDS)
        val tomorrow = Discoveries.seeds(pool, day.plusDays(1)).take(Discoveries.SEEDS)
        assertTrue(today.none { it in tomorrow })
        assertEquals(today, Discoveries.seeds(pool, day).take(Discoveries.SEEDS))
        assertEquals(1, Discoveries.seeds(List(4) { song("Song $it", "Same") }, day).size)
        assertEquals(emptyList<Song>(), Discoveries.seeds(emptyList(), day))
    }

    @Test
    fun `a seed is matched by song, not by being first`() {
        val seed = song("Reptilia", "The Strokes", "3:39")
        val right = track("Reptilia", "The Strokes", ms = 219_000)
        assertEquals(right, Discoveries.match(seed, listOf(track("Reptilia", "Some Tribute Band", ms = 219_000), right)))
        assertNull(Discoveries.match(seed, listOf(track("Someday", "The Strokes", ms = 187_000))))
    }

    @Test
    fun `what the listener has is left out and new artists come first`() {
        val known = Discoveries.Known(listOf(song("Someday", "The Strokes"), song("Praise", "A\$AP Rocky, Skepta")))
        val chosen = Discoveries.choose(
            listOf(
                listOf(track("Someday", "The Strokes"), track("Reptilia", "The Strokes"), track("Aviation", "New Band")),
                listOf(track("Praise (feat. A\$AP Rocky)", "Skepta"), track("Aviation", "New Band"), track("Ricky", "Other")),
            ),
            known,
        )
        assertEquals(listOf("Aviation", "Ricky", "Reptilia"), chosen.map { it.title })
    }

    @Test
    fun `an artist has two songs at most`() {
        val chosen = Discoveries.choose(
            listOf(listOf(track("Uno", "A"), track("Dos", "A"), track("Tres", "A"), track("Cuatro", "B"))),
            Discoveries.Known(emptyList()),
        )
        assertEquals(listOf("Uno", "Dos", "Cuatro"), chosen.map { it.title })
    }

    @Test
    fun `a song that joined the library is known, a namesake is not`() {
        val known = Discoveries.Known(listOf(song("Aviation", "The Last Shadow Puppets")))
        assertTrue(known.has(song("Aviation", "The Last Shadow Puppets")))
        assertFalse(known.has(song("Aviation", "Someone Else")))
    }
}
