package com.music.bitchord.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.model.Song
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState
import org.jetbrains.compose.resources.stringResource

/**
 * What the broom sweeps, in the same drawer as the audio output. Each row says
 * how many songs it would take, so a sweep is never a guess; one with nothing
 * to take is dimmed rather than answered with a notice afterwards.
 */
@Composable
internal fun QueueCleanupSheet(
    timeline: List<Song>,
    currentIndex: Int,
    hazeState: HazeState,
    onDismiss: () -> Unit,
) {
    val tools = PlayerPlatform.host.queueTools ?: return
    val waiting by tools.waiting.collectAsStateWithLifecycle()
    PlayerBackHandler(enabled = true, onBack = onDismiss)
    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(Res.string.queue_clean_up),
        onDismiss = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            QueueCleanup.entries.forEach { cleanup ->
                val indices = remember(timeline, currentIndex) { queueCleanupIndices(timeline, currentIndex, cleanup) }
                CleanupRow(
                    icon = cleanup.icon,
                    name = stringResource(cleanup.label),
                    count = indices.size + if (cleanup.dropsWaitingTracks) waiting.count else 0,
                    // Only songs already in the player can be named to it; with none, the tap would do nothing.
                    enabled = indices.isNotEmpty(),
                ) {
                    onDismiss()
                    tools.cleanUp(cleanup, queueEntryIdentities(timeline, indices))
                }
            }
        }
    }
}

private val QueueCleanup.icon: ImageVector
    get() = when (this) {
        QueueCleanup.DUPLICATES -> Icons.Rounded.ContentCopy
        QueueCleanup.PREVIOUS -> Icons.Rounded.SkipPrevious
        QueueCleanup.NEXT -> Icons.Rounded.SkipNext
        QueueCleanup.ALL -> Icons.Rounded.DeleteSweep
    }

private val QueueCleanup.label
    get() = when (this) {
        QueueCleanup.DUPLICATES -> Res.string.queue_clean_duplicates
        QueueCleanup.PREVIOUS -> Res.string.queue_clean_previous
        QueueCleanup.NEXT -> Res.string.queue_clean_next
        QueueCleanup.ALL -> Res.string.queue_clean_all
    }

/** One row of [QueueCleanupSheet], in the lyrics provider drawer's geometry. */
@Composable
private fun CleanupRow(icon: ImageVector, name: String, count: Int, enabled: Boolean, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val ink = if (enabled) 1f else 0.4f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ROW_SHAPE)
            .background(Color.White.copy(alpha = 0.05f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
            ) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.85f * ink), modifier = Modifier.size(20.dp))
        }
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.9f * ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.55f * ink),
        )
    }
}
