package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.motion.coverSpot
import com.music.bitchord.ui.components.MotionSubject
import com.music.bitchord.ui.components.MotionCover
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.pinned
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.LARGE_ROW_COVER
import com.music.bitchord.ui.components.LARGE_ROW_COVER_SHAPE
import com.music.bitchord.ui.components.pinch.LocalLargeRows
import com.music.bitchord.ui.components.pinch.pinchCover
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.graphics.rememberCompactArtworkRequest
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.stringResource

/** What a shelf's card says, as one row: how a "Show all" page draws its items when it is set to a list. */
@Composable
fun ShelfListRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Drawn under the cover, so it shows where there is none. */
    placeholder: ImageVector = Icons.Rounded.LibraryMusic,
    isPinned: Boolean = false,
    /** What its animated cover is looked for as. */
    motion: MotionSubject? = null,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val large = LocalLargeRows.current
    val coverShape = if (large) LARGE_ROW_COVER_SHAPE else ROW_COVER_SHAPE
    Row(
        modifier = modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(if (large) LARGE_ROW_COVER else 56.dp)
                .pinchCover()
                .coverSpot(8.dp)
                .clip(coverShape)
                .thumbnailBorder(coverShape)
                .background(titleColor.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(placeholder, contentDescription = null, tint = subtitleColor, modifier = Modifier.size(if (large) 44.dp else 26.dp))
            if (!thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = rememberCompactArtworkRequest(thumbnailUrl.artworkAt(CARD_ART_PX), CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            MotionCover(motion, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isPinned) {
                    Icon(
                        imageVector = BitChordIcons.Pin,
                        contentDescription = stringResource(Res.string.pinned),
                        tint = subtitleColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = title,
                    style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = titleColor,
                    maxLines = if (large) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = localizeCardSubtitle(subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = subtitleColor,
                    maxLines = if (large) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val ROW_COVER_SHAPE = RoundedCornerShape(8.dp)
