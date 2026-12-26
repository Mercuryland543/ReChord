package com.music.bitchord.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.StarHalf
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.icons.SfIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.model.Song

/**
 * What the song menu can do to the queue beyond the song itself. Null callbacks
 * hide their rows; the whole of it is null while someone else runs the queue.
 */
internal class SongQueueActions(
    /** Adds the whole album, artist or folder; the id is the one its own row opens. */
    val onQueueAlbum: (String) -> Unit,
    val onQueueArtist: (String) -> Unit,
    val onQueueFolder: (() -> Unit)?,
    /** Plays the playing song that many times more. */
    val onRepeatMore: ((Int) -> Unit)?,
    val onMark: () -> Unit,
    /** A second copy of a row that is already queued. */
    val onPlayNextAgain: (() -> Unit)?,
    val onPlayLastAgain: (() -> Unit)?,
)

private const val MAX_REPEATS = 20

/** The rows [SongQueueActions] adds of its own, in the song menu's queue group. */
@Composable
internal fun SongQueueActionRows(song: Song, actions: SongQueueActions) {
    actions.onPlayNextAgain?.let {
        IosMenuRow(stringResource(R.string.play_next), SfIcons.PlayNext, onClick = it)
    }
    actions.onPlayLastAgain?.let {
        IosMenuRow(stringResource(R.string.add_to_queue), SfIcons.PlayLast, onClick = it)
    }
    actions.onRepeatMore?.let { repeat ->
        var times by remember(song.videoId) { mutableIntStateOf(1) }
        IosMenuRow(
            label = pluralStringResource(R.plurals.repeat_more_times, times, times),
            icon = Icons.Rounded.RepeatOne,
            onClick = { repeat(times) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MenuRowButton(Icons.Rounded.Remove, stringResource(R.string.repeat_fewer), enabled = times > 1) { times-- }
                    MenuRowButton(Icons.Rounded.Add, stringResource(R.string.repeat_more), enabled = times < MAX_REPEATS) { times++ }
                }
            },
        )
    }
    val marks by AppSettings.songMarks.collectAsStateWithLifecycle()
    val rating = marks[song.videoId]?.rating ?: 0
    IosMenuRow(
        label = stringResource(R.string.song_mark_title),
        icon = Icons.Rounded.StarHalf,
        onClick = actions.onMark,
        value = "★".repeat(rating).ifEmpty { null },
    )
}

/** The "+" at the end of Open album, Open artist and Open folder: queue all of it. */
@Composable
internal fun QueueAllButton(onClick: () -> Unit) =
    MenuRowButton(Icons.Rounded.Add, stringResource(R.string.queue_all_of_it), enabled = true, onClick)

@Composable
private fun MenuRowButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = iosMenuColors().label, modifier = Modifier.size(22.dp))
    }
}
