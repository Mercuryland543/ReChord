package com.music.bitchord.playback.queue

import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.playback.QueueWindowEntry
import com.music.bitchord.playback.canonicalIndex
import com.music.bitchord.playback.contextCycleId
import com.music.bitchord.playback.queueTier
import com.music.bitchord.ui.player.QueueWaiting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How much of the playing album or playlist is still waiting outside the player.
 *
 * Only a window of a long list is ever loaded (see [SessionQueue.applyBoundedContextTopUp]),
 * so the timeline alone would report a 397-song playlist as a few dozen songs.
 */
internal object QueueWaitingFeed {
    private val _waiting = MutableStateFlow(QueueWaiting())
    val waiting: StateFlow<QueueWaiting> = _waiting.asStateFlow()

    fun publish(value: QueueWaiting) {
        _waiting.value = value
    }
}

internal fun SessionQueue.publishQueueWaiting() {
    val exoPlayer = player
    val window = boundedContextWindow
    val snapshot = boundedContextRegistry.snapshot()
    if (exoPlayer == null || window == null || snapshot == null ||
        snapshot.contextToken != boundedContextToken || ListenTogether.state.value.inParty
    ) {
        QueueWaitingFeed.publish(QueueWaiting())
        return
    }
    val loaded = HashSet<QueueWindowEntry>()
    for (index in exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount) {
        val item = exoPlayer.getMediaItemAt(index)
        val canonicalIndex = item.canonicalIndex ?: continue
        if (item.queueTier == QueueTier.CONTEXT) {
            loaded += QueueWindowEntry(canonicalIndex, item.contextCycleId ?: window.cycleId)
        }
    }
    val waiting = window.remainingThisCycle().filterNot { it in loaded }
    QueueWaitingFeed.publish(
        QueueWaiting(
            count = waiting.size,
            durationMs = waiting.sumOf { snapshot.songs.getOrNull(it.canonicalIndex)?.durationMillis() ?: 0L },
        ),
    )
}
