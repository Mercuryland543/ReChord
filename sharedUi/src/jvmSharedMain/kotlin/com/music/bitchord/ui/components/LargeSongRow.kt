package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.bit_depth
import com.music.bitchord.sharedui.resources.selected
import java.util.Locale
import org.jetbrains.compose.resources.stringResource

/** How big a cover is in the large list: more than twice the compact row's. */
val LARGE_ROW_COVER = 120.dp

val LARGE_ROW_COVER_SHAPE = RoundedCornerShape(16.dp)

/**
 * A track in the large list: a cover big enough to look at, a title with room
 * for two lines, the artist and the album, and what the file is.
 */
@Composable
internal fun LargeSongRow(
    song: Song,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    onMore: (() -> Unit)?,
    modifier: Modifier,
    titleColor: Color,
    subtitleColor: Color,
    downloadedTint: Color?,
    playing: Boolean,
    accent: Color,
    selected: Boolean,
    matching: Boolean,
    trailing: (@Composable () -> Unit)?,
    showInPlaylistBadge: Boolean,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .longPressMenuClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                liftPadding = PaddingValues(horizontal = PAGE_GUTTER),
            )
            .contextClick(onMore ?: onLongPress)
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongRowCover(song, LARGE_ROW_COVER, CARD_ART_PX, LARGE_ROW_COVER_SHAPE, playing)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleLarge,
                color = titleColor,
                maxLines = 2,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = largeRowCredit(song),
                style = MaterialTheme.typography.bodyMedium,
                color = subtitleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val bits = song.localBitsPerSample?.takeIf { it > 0 }
            val specs = largeRowSpecs(song, bits?.let { stringResource(Res.string.bit_depth, it) })
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                if (specs.isNotEmpty()) Text(
                    text = specs.joinToString(" | "),
                    style = MaterialTheme.typography.labelMedium,
                    color = titleColor.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                // The bits already say it where they are known.
                if (bits == null && song.localUri != null && song.sourceHiRes) {
                    Spacer(Modifier.width(8.dp))
                    HiResBadge(tint = titleColor.copy(alpha = 0.88f))
                }
                if (showInPlaylistBadge) InPlaylistBadge(song = song, tint = subtitleColor)
                if (downloadedTint != null) DownloadedBadge(song.videoId, downloadedTint)
            }
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = stringResource(Res.string.selected),
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        if (matching) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = subtitleColor)
        }
        if (trailing != null) {
            Spacer(Modifier.width(4.dp))
            trailing()
        }
        if (onMore != null) RowMoreButton(onClick = onMore, tint = subtitleColor)
    }
}

/** "Billie Eilish - Happier Than Ever", or whichever of the two is known. */
internal fun largeRowCredit(song: Song): String =
    listOfNotNull(song.artist.takeIf(String::isNotBlank), song.albumName?.takeIf(String::isNotBlank)).joinToString(" - ")

/** Length, format and depth, as many as are known; [bitDepth] arrives in the listener's language. */
internal fun largeRowSpecs(song: Song, bitDepth: String?): List<String> = listOfNotNull(
    song.durationText?.takeIf(String::isNotBlank),
    song.localFormat?.trim()?.takeIf(String::isNotEmpty)?.uppercase(Locale.ROOT),
    bitDepth,
    song.downloadFormat?.takeIf(String::isNotBlank),
).distinct()
