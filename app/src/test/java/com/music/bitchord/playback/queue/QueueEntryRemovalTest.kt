package com.music.bitchord.playback.queue

import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.QueueWindow
import com.music.bitchord.playback.toMediaItem
import org.junit.Assert.assertEquals
import org.junit.Test

class QueueEntryRemovalTest {

    private fun song(id: String, tier: QueueTier = QueueTier.CONTEXT) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist",
        thumbnailUrl = null,
        queueTier = tier,
        queueEntryId = "entry-$id",
    )

    private fun identities(vararg ids: String) = ids.map { QueueEntryIdentity(it, "entry-$it", 0) }

    @Test
    fun aQueueRestoredWithoutItsWindowGivesUpItsUpcomingSongs() {
        val items = listOf("played", "playing", "next", "last").map { song(it).toMediaItem() }

        assertEquals(
            listOf(0, 2, 3),
            resolveQueueEntryIndices(items, currentIndex = 1, identities("played", "next", "last"), window = null),
        )
    }

    @Test
    fun aSongItsWindowCannotExcludeStaysSoItIsNotRefilled() {
        val items = listOf(song("playing"), song("next"), song("added", QueueTier.USER_QUEUE)).map { it.toMediaItem() }

        // "next" carries no place in the window, so the window could still bring it back.
        assertEquals(
            listOf(2),
            resolveQueueEntryIndices(
                items,
                currentIndex = 0,
                identities("next", "added"),
                window = QueueWindow(3).startAt(0, shuffle = false),
            ),
        )
    }
}
