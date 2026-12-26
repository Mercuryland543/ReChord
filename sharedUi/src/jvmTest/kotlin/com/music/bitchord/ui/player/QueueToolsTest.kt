package com.music.bitchord.ui.player

import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueToolsTest {
    private fun song(id: String, title: String = "Title $id", entry: String? = null, duration: String? = null) =
        Song(videoId = id, title = title, artist = "Artist", thumbnailUrl = null, queueEntryId = entry, durationText = duration)

    private val queue = listOf(song("a"), song("b"), song("c"), song("d"))

    @Test
    fun `every sweep keeps the playing song`() {
        assertEquals(listOf(0, 1), queueCleanupIndices(queue, 2, QueueCleanup.PREVIOUS))
        assertEquals(listOf(2, 3), queueCleanupIndices(queue, 1, QueueCleanup.NEXT))
        assertEquals(listOf(0, 1, 3), queueCleanupIndices(queue, 2, QueueCleanup.ALL))
    }

    @Test
    fun `nothing is swept while nothing plays`() {
        QueueCleanup.entries.forEach { assertEquals(emptyList<Int>(), queueCleanupIndices(queue, -1, it)) }
    }

    @Test
    fun `duplicates keep the playing copy, then the next one to play`() {
        val repeated = listOf(song("a"), song("b"), song("x"), song("a"), song("x"), song("a"))
        // x plays at 2, so its later copy goes; of the three a, the first still to come stays.
        assertEquals(listOf(0, 4, 5), queueCleanupIndices(repeated, 2, QueueCleanup.DUPLICATES))
    }

    @Test
    fun `a queue without repeats has no duplicates`() {
        assertEquals(emptyList<Int>(), queueCleanupIndices(queue, 0, QueueCleanup.DUPLICATES))
    }

    @Test
    fun `identities tell copies of one song apart`() {
        val repeated = listOf(song("a"), song("b"), song("a"))
        assertEquals(
            listOf(QueueEntryIdentity("a", null, 0), QueueEntryIdentity("a", null, 1)),
            queueEntryIdentities(repeated, listOf(0, 2)),
        )
    }

    @Test
    fun `totals count what is still waiting to load`() {
        val timeline = listOf(song("a", duration = "3:00"), song("b", duration = "4:00"))
        assertEquals("2/2 · 7m", queueTotalsLabel(timeline, 1, QueueWaiting()))
        assertEquals("1/12 · 1h 07m", queueTotalsLabel(timeline, 0, QueueWaiting(10, 3_600_000L)))
        assertNull(queueTotalsLabel(timeline, -1, QueueWaiting()))
    }

    @Test
    fun `an unknown length is left out rather than shown as zero`() {
        assertEquals("1/4", queueTotalsLabel(queue, 0, QueueWaiting()))
    }

    @Test
    fun `the playing row comes after the history heading and its rows`() {
        assertEquals(0, nowPlayingRowIndex(splitQueue(queue, 0, showHistory = true)))
        assertEquals(3, nowPlayingRowIndex(splitQueue(queue, 2, showHistory = true)))
        assertEquals(0, nowPlayingRowIndex(splitQueue(queue, 2, showHistory = false)))
    }
}
