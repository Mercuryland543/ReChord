package com.music.bitchord

import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.RecentQueue
import com.music.bitchord.data.queue.RecentQueues
import com.music.bitchord.playback.QueueSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RecentQueuesTest {
    private fun song(id: String, tier: QueueTier = QueueTier.CONTEXT) =
        Song(videoId = id, title = "Title $id", artist = "A", thumbnailUrl = null, queueTier = tier)

    private fun songs(ids: String, tier: QueueTier = QueueTier.CONTEXT) = ids.map { song(it.toString(), tier) }
    private fun source(title: String) = QueueSource(title, PlaybackSourceType.HOME)
    private fun queue(ids: String, title: String = "Q", id: Long = 1, windowed: Boolean = false) =
        RecentQueues.newQueue(songs(ids), 0, source(title), windowed, id)

    private fun follow(existing: List<RecentQueue>, timeline: List<Song>, index: Int) =
        RecentQueues.followed(existing, timeline, index, now = 99) { source("found") }

    private fun RecentQueue.ids() = songs.joinToString("") { it.videoId }

    @Test
    fun `playing the same songs again moves the queue up instead of listing it twice`() {
        val list = RecentQueues.begun(RecentQueues.begun(listOf(queue("abc")), queue("xy", "R", 2)), queue("abc", id = 3))
        assertEquals(listOf(3L, 2L), list.map { it.id })
    }

    @Test
    fun `a lone song that never grew is dropped, and the list has an end`() {
        assertEquals(listOf(2L), RecentQueues.begun(listOf(queue("a")), queue("bc", id = 2)).map { it.id })
        val full = (1..40).fold(emptyList<RecentQueue>()) { list, n -> RecentQueues.begun(list, queue("ab", "Q$n", n.toLong())) }
        assertEquals(RecentQueues.MAX_QUEUES, full.size)
    }

    @Test
    fun `play next is kept and unreached autoplay is not`() {
        val timeline = songs("a") + songs("z", QueueTier.USER_QUEUE) + songs("bc") + songs("pq", QueueTier.AUTOPLAY)
        val head = follow(listOf(queue("abc")), timeline, 0).single()
        assertEquals("azbc", head.ids())
        assertEquals(1L, head.id)
        assertEquals("azbcp", follow(listOf(head), timeline, 4).single().ids())
    }

    @Test
    fun `songs the player has forgotten stay on record, without repeats after a shuffle`() {
        assertEquals("abcd", follow(listOf(queue("abcd")), songs("cd"), 0).single().ids().let { it })
        val shuffled = follow(listOf(queue("abcd")), songs("cabd"), 0)
        assertEquals("cabd", shuffled.single().ids())
        assertEquals("cabd", follow(shuffled, songs("cabd"), 1).single().ids())
    }

    @Test
    fun `a long queue seen through a window keeps its own order`() {
        val head = queue("abcdefgh", windowed = true)
        val moved = follow(listOf(head), songs("cd") + songs("z", QueueTier.USER_QUEUE) + songs("e"), 1).single()
        assertEquals("abcdzefgh", moved.ids())
        assertEquals("d", moved.currentId)
    }

    @Test
    fun `clearing the queue leaves the old one on record`() {
        val after = follow(listOf(queue("abcdef")), songs("a"), 0)
        assertEquals(listOf("a", "abcdef"), after.map { it.ids() })
    }

    @Test
    fun `a queue started elsewhere becomes its own record and an unchanged one is left alone`() {
        val before = listOf(queue("abc"))
        assertEquals(listOf("found", "Q"), follow(before, songs("xyz"), 1).map { it.title })
        assertSame(before, follow(before, songs("abc"), 0))
    }

    @Test
    fun `deleted files are left out and offline mode keeps only what is on the device`() {
        val here = song("content://1").copy(title = "Retagged", localUri = "content://1")
        val record = RecentQueues.newQueue(
            listOf(song("content://1"), song("content://gone"), song("online")), 0, source("Q"), false, 1,
        )
        val library = mapOf(here.videoId to here)
        assertEquals(listOf("Retagged", "Title online"), RecentQueues.resolve(record, library, false).map { it.title })
        assertEquals(listOf("Retagged"), RecentQueues.resolve(record, library, true).map { it.title })
    }

    @Test
    fun `a very long queue is cut around the song it starts on`() {
        val many = List(5_000) { song("s$it") }
        val record = RecentQueues.newQueue(many, 4_990, source("Q"), true, 1)
        assertEquals(RecentQueues.MAX_SONGS, record.songs.size)
        assertEquals("s4990", record.currentId)
        assert(record.songs.any { it.videoId == "s4990" })
    }
}
