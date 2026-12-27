package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.local_artists
import com.music.bitchord.sharedui.resources.on_device
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.icons.BitChordIcons
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** What Library shows besides the categories of the music on the device. */
@Immutable
class LibraryExtras(
    /** On Library's own tab, rather than the same page opened over another. */
    val isTab: Boolean,
    val links: List<LibraryLink>,
    /** Releases downloaded whole, and playlists brought in from elsewhere. */
    val deviceItems: List<ShelfItem>,
    val favoriteArtists: List<ShelfItem>,
    val onOpen: (ShelfItem) -> Unit,
    val onHold: (ShelfItem) -> Unit,
    val onShowAll: (HomeShelf) -> Unit,
)

/** [extras] as rows under the category tiles: the links, then a shelf for each kind there is any of. */
internal fun LazyListScope.libraryExtraItems(extras: LibraryExtras, availableWidth: Dp) {
    item(key = "library-links") {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER).padding(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val columns = if (availableWidth >= 560.dp) 2 else 1
            extras.links.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { LibraryLinkCard(it, onClick = { extras.onOpen(it.item) }, modifier = Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (extras.deviceItems.isNotEmpty()) {
        item(key = "library-device") { ExtraShelf(stringResource(Res.string.on_device), extras.deviceItems, extras) }
    }
    if (extras.favoriteArtists.isNotEmpty()) {
        item(key = "library-artists") { ExtraShelf(stringResource(Res.string.local_artists), extras.favoriteArtists, extras) }
    }
}

@Composable
private fun ExtraShelf(title: String, items: List<ShelfItem>, extras: LibraryExtras) {
    val shelf = HomeShelf(title = title, items = items)
    LibraryGridShelf(
        shelf = shelf,
        onItemClick = extras.onOpen,
        onItemLongPress = extras.onHold,
        onShowAll = { extras.onShowAll(shelf) },
    )
}

/** One of the pages Library opens: its icon, its name, and what is in it. */
@Composable
internal fun LibraryLinkCard(
    link: LibraryLink,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleMaxLines: Int = 1,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .hubCard(scheme.onBackground)
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        HubIconBadge { LinkLogo(link, scheme.primary) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = link.item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onBackground,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (link.item.subtitle.isNotBlank()) {
                Text(
                    text = link.item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = BitChordIcons.ChevronRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * The links on one line, for the layout with tabs: there the songs run on under the header, and a card
 * below them would never be reached.
 */
@Composable
internal fun LibraryLinkChips(extras: LibraryExtras) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PAGE_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        extras.links.forEach { link ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerLow)
                    .clickable { extras.onOpen(link.item) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
            ) {
                LinkLogo(link, scheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = link.item.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onBackground,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun LinkLogo(link: LibraryLink, tint: Color) {
    val logo = link.logo
    val size = Modifier.size(20.dp)
    if (logo != null) Icon(painterResource(logo), contentDescription = null, tint = tint, modifier = size)
    else Icon(link.icon, contentDescription = null, tint = tint, modifier = size)
}
