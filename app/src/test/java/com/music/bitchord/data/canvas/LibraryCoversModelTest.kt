package com.music.bitchord.data.canvas

import com.music.bitchord.data.canvas.LibraryCoversModel.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCoversModelTest {
    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = 20_000 * day

    private fun items(vararg songs: CoverSong) = LibraryCoversModel.items(
        songs.toList(), CanvasRepository::albumKey, songKey = { "song|${it.id}" },
    )

    private val library = items(
        CoverSong("1", "One", "A", "Small"),
        CoverSong("2", "Two", "B", "Big"),
        CoverSong("3", "Three", "B feat. C", "Big"),
        CoverSong("3", "Three", "B feat. C", "Big"),
        CoverSong("4", "Single", "D"),
    )

    private fun followed(at: Long = now) =
        LibraryCoversModel.follow(CoverProgress(enabled = true), "local", library.map { it.key }, at)

    private fun queue(progress: CoverProgress, at: Long = now, saved: Set<String> = emptySet()) =
        LibraryCoversModel.queue(library, progress, at) { it.key in saved }.map { it.title }

    @Test
    fun songsAreGroupedByAlbum() {
        assertEquals(listOf("Small" to 1, "Big" to 2, "Single" to 1), library.map { it.title to it.songs.size })
        assertEquals(listOf(true, true, false), library.map { it.isAlbum })
    }

    @Test
    fun biggestAlbumsFirstThenNewThenRequested() {
        val start = followed()
        assertEquals("Big", queue(start).first())
        assertFalse(LibraryCoversModel.isNew(start.checks[library[0].key], now))

        val more = library + items(CoverSong("9", "Fresh", "Z"))
        val grown = LibraryCoversModel.follow(start, "local", more.map { it.key }, now + 1)
        assertTrue(LibraryCoversModel.isNew(grown.checks["song|9"], now + 2))
        assertEquals("Fresh", LibraryCoversModel.queue(more, grown, now + 2) { false }.first().title)

        val key = library[0].key
        val asked = grown.copy(checks = grown.checks + (key to CoverCheck(requestedAt = now + 3)))
        assertEquals("Small", LibraryCoversModel.queue(more, asked, now + 4) { false }.first().title)
    }

    @Test
    fun aSecondLibraryIsNotAllNew() {
        val both = LibraryCoversModel.follow(followed(), "youtube", listOf("album|x|y"), now)
        assertFalse(LibraryCoversModel.isNew(both.checks["album|x|y"], now))
    }

    @Test
    fun aMissIsSettledUntilItIsWorthAskingAgain() {
        val key = library[1].key
        val missed = LibraryCoversModel.record(followed(), key, Outcome.MISSING, now)
        assertFalse("Big" in queue(missed))
        assertTrue("Big" in queue(missed, at = now + 61 * day))
        assertFalse("Small" in queue(missed, saved = setOf(library[0].key)))
    }

    @Test
    fun noAnswerIsNotAMissAndRestsLongerEachTime() {
        val key = library[1].key
        val once = LibraryCoversModel.record(followed(), key, Outcome.NO_ANSWER, now)
        assertTrue("Big" in queue(once))
        assertEquals(now + hour / 2, once.pausedUntil)
        val next = LibraryCoversModel.next(LibraryCoversModel.queue(library, once, now) { false }, once, now)
        assertTrue(next != null && next.key != key)

        val twice = LibraryCoversModel.record(once, library[0].key, Outcome.NO_ANSWER, now)
        assertEquals(now + hour, twice.pausedUntil)
        var many = twice
        repeat(20) { many = LibraryCoversModel.record(many, key, Outcome.NO_ANSWER, now) }
        assertEquals(now + 12 * hour, many.pausedUntil)
        assertEquals(0L, LibraryCoversModel.record(many, key, Outcome.MISSING, now).pausedUntil)
    }

    @Test
    fun theDayHasACeiling() {
        var progress = followed()
        repeat(LibraryCoversModel.DAILY_LIMIT) {
            progress = LibraryCoversModel.record(progress, "k$it", Outcome.MISSING, now)
        }
        assertEquals(0, LibraryCoversModel.leftToday(progress, now))
        assertEquals(LibraryCoversModel.DAILY_LIMIT, LibraryCoversModel.leftToday(progress, now + day))
    }

    @Test
    fun sourcesAreNamed() {
        assertEquals("Apple Music", LibraryCoversModel.sourceName(CanvasArtwork("u", source = CanvasSource.APPLE)))
        assertEquals("Tidal", LibraryCoversModel.sourceName(CanvasArtwork("https://resources.tidal.com/x.mp4")))
        assertNull(LibraryCoversModel.sourceName(CanvasArtwork("https://else/x.mp4")))
    }
}
