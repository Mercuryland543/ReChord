package com.music.bitchord.ui.player

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.model.QueueEntryIdentity
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.durationMillis
import com.music.bitchord.playback.QueueBuilder
import com.music.bitchord.sharedui.resources.*
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

/** What the queue's broom sweeps out. The playing song always stays. */
enum class QueueCleanup {
    /** Repeats of a recording already in the queue. */
    DUPLICATES,

    /** Everything before the playing song. */
    PREVIOUS,

    /** Everything after the playing song. */
    NEXT,

    /** Everything but the playing song. */
    ALL,
    ;

    /** Whether the rest of the album or playlist still waiting to be loaded goes too. */
    val dropsWaitingTracks: Boolean get() = this == NEXT || this == ALL
}

/** Songs of the playing album or playlist that are still to come but not in the player yet. */
data class QueueWaiting(val count: Int = 0, val durationMs: Long = 0L)

/** What the queue's own actions need from the application. Absent, they are not drawn. */
interface QueueToolsHost {
    val waiting: StateFlow<QueueWaiting>

    /** Removes [entries] with the queue's usual Undo. Empty when there was nothing to sweep. */
    fun cleanUp(cleanup: QueueCleanup, entries: List<QueueEntryIdentity>)

    /** Opens the "Add tracks" dialog. */
    fun openAddTracks()
}

/**
 * Timeline indices [cleanup] removes, in ascending order.
 *
 * For duplicates the copy still to be played wins over one already played, and
 * the playing song wins over both, so nothing the listener was going to hear
 * disappears just because it also played earlier.
 */
fun queueCleanupIndices(timeline: List<Song>, currentIndex: Int, cleanup: QueueCleanup): List<Int> {
    if (currentIndex !in timeline.indices) return emptyList()
    return when (cleanup) {
        QueueCleanup.PREVIOUS -> (0 until currentIndex).toList()
        QueueCleanup.NEXT -> (currentIndex + 1 until timeline.size).toList()
        QueueCleanup.ALL -> timeline.indices.filter { it != currentIndex }
        QueueCleanup.DUPLICATES -> {
            val order = (currentIndex until timeline.size) + (currentIndex - 1 downTo 0)
            // Compared only within one title, so a long queue is not checked pair by pair.
            val keptByTitle = HashMap<String, MutableList<Song>>()
            val keptIds = HashSet<String>()
            order.filter { index ->
                val song = timeline[index]
                val sameTitle = keptByTitle.getOrPut(QueueBuilder.normalisedTitle(song.title)) { ArrayList() }
                val repeated = song.videoId in keptIds || sameTitle.any { QueueBuilder.isSameRecording(it, song) }
                if (!repeated) {
                    keptIds += song.videoId
                    sameTitle += song
                }
                repeated
            }.sorted()
        }
    }
}

/** The identities the player's removal command takes for [indices] of [timeline]. */
internal fun queueEntryIdentities(timeline: List<Song>, indices: Collection<Int>): List<QueueEntryIdentity> {
    val occurrences = HashMap<Pair<String, String?>, Int>()
    val occurrenceByIndex = IntArray(timeline.size) { index ->
        val key = timeline[index].videoId to timeline[index].queueEntryId
        val occurrence = occurrences[key] ?: 0
        occurrences[key] = occurrence + 1
        occurrence
    }
    return indices.map { index ->
        val song = timeline[index]
        QueueEntryIdentity(song.videoId, song.queueEntryId, occurrenceByIndex[index])
    }
}

/** "5/397 · 26h 04m": where the queue is, how long it is, and how much music that makes. */
internal fun queueTotalsLabel(timeline: List<Song>, currentIndex: Int, waiting: QueueWaiting): String? {
    if (currentIndex !in timeline.indices) return null
    val position = "${currentIndex + 1}/${timeline.size + waiting.count}"
    val minutes = (timeline.sumOf { it.durationMillis() } + waiting.durationMs) / 60_000L
    val duration = when {
        minutes <= 0L -> return position
        minutes < 60L -> "${minutes}m"
        else -> "${minutes / 60}h ${(minutes % 60).toString().padStart(2, '0')}m"
    }
    return "$position · $duration"
}

/** The totals line, marked as the way back to the playing song: the heading around it takes the tap. */
@Composable
internal fun QueueTotals(timeline: List<Song>, currentIndex: Int, modifier: Modifier = Modifier) {
    val tools = PlayerPlatform.host.queueTools ?: return
    val waiting by tools.waiting.collectAsStateWithLifecycle()
    val label = remember(timeline, currentIndex, waiting) { queueTotalsLabel(timeline, currentIndex, waiting) } ?: return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.Rounded.MyLocation,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(14.dp),
        )
    }
}

/** What the broom sweeps, opened from the queue's capsule in the player's bottom row. */
@Composable
internal fun QueueCleanupMenu(
    tools: QueueToolsHost,
    timeline: List<Song>,
    currentIndex: Int,
    expanded: Boolean,
    onDismiss: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = Color(0xFF282828),
    ) {
        listOf(
            QueueCleanup.DUPLICATES to Res.string.queue_clean_duplicates,
            QueueCleanup.PREVIOUS to Res.string.queue_clean_previous,
            QueueCleanup.NEXT to Res.string.queue_clean_next,
            QueueCleanup.ALL to Res.string.queue_clean_all,
        ).forEach { (cleanup, label) ->
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                    )
                },
                onClick = {
                    onDismiss()
                    val indices = queueCleanupIndices(timeline, currentIndex, cleanup)
                    tools.cleanUp(cleanup, queueEntryIdentities(timeline, indices))
                },
            )
        }
    }
}
