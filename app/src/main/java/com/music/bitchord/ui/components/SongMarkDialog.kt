package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.MAX_SONG_RATING
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.model.Song

/**
 * Stars and moods for one song, saved as they are tapped. These are what the
 * queue's "Rating" and "Mood" choices draw from (see [AddTracksDialog]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SongMarkDialog(
    song: Song,
    rating: Int,
    moods: Set<SongMood>,
    onChange: (Int, Set<SongMood>) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.song_mark_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "${song.title} · ${song.artist}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for (star in 1..MAX_SONG_RATING) {
                        IconButton(
                            // Tapping the star already set takes the rating off again.
                            onClick = { onChange(if (star == rating) 0 else star, moods) },
                            modifier = Modifier.weight(1f, fill = false).size(48.dp),
                        ) {
                            Icon(
                                if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = pluralStringResource(R.plurals.song_mark_stars, star, star),
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (star <= rating) 1f else 0.5f),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.add_tracks_mood),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SongMood.entries.forEach { mood ->
                        val chosen = mood in moods
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    if (chosen) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                )
                                .clickable(role = Role.Checkbox) {
                                    onChange(rating, if (chosen) moods - mood else moods + mood)
                                }
                                .semantics { selected = chosen }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(mood.labelRes()),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (chosen) MaterialTheme.colorScheme.surface
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.done), maxLines = 1, softWrap = false) }
        },
    )
}
