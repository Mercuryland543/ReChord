package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.motion.ScrollStage
import com.music.bitchord.ui.components.motion.coverSpot
import com.music.bitchord.ui.components.motion.depthArt
import com.music.bitchord.ui.components.motion.depthCard
import com.music.bitchord.ui.components.motion.edgeArt
import com.music.bitchord.ui.components.motion.edgeCard
import com.music.bitchord.ui.components.motion.rememberDepthMotion
import com.music.bitchord.ui.components.motion.rememberEdgeMotion
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.motionSubject
import com.music.bitchord.ui.components.MotionCover
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.graphics.rememberBrowseArtworkRequest
import org.jetbrains.compose.resources.stringResource

/** The albums, artists and genres on this device whose names match a search. */
data class LocalSearchGroups(
    val albums: List<BrowseItem> = emptyList(),
    val artists: List<BrowseItem> = emptyList(),
    val genres: List<BrowseItem> = emptyList(),
) {
    val isEmpty: Boolean get() = albums.isEmpty() && artists.isEmpty() && genres.isEmpty()
}

/** Which kind of match the Local page is showing; [ALL] is the overview. */
enum class LocalSearchTab { ALL, SONGS, ALBUMS, ARTISTS, GENRES }

/**
 * The tabs worth offering, each with how many it holds. A kind with no match
 * has no tab, and a search that matched only one kind needs none at all.
 */
fun localSearchTabs(groups: LocalSearchGroups, songCount: Int): List<Pair<LocalSearchTab, Int>> {
    val kinds = listOf(
        LocalSearchTab.SONGS to songCount,
        LocalSearchTab.ALBUMS to groups.albums.size,
        LocalSearchTab.ARTISTS to groups.artists.size,
        LocalSearchTab.GENRES to groups.genres.size,
    ).filter { it.second > 0 }
    return if (kinds.size < 2) emptyList() else listOf(LocalSearchTab.ALL to 0) + kinds
}

/** The tab to draw for a wish: typing on can empty the kind that was picked. */
fun shownLocalSearchTab(wanted: LocalSearchTab, tabs: List<Pair<LocalSearchTab, Int>>): LocalSearchTab =
    if (tabs.any { it.first == wanted }) wanted else LocalSearchTab.ALL

@Composable
internal fun LocalSearchTabs(
    tabs: List<Pair<LocalSearchTab, Int>>,
    selected: LocalSearchTab,
    onSelect: (LocalSearchTab) -> Unit,
) {
    PillSegmentedControl(
        options = tabs.map { (tab, count) ->
            if (tab == LocalSearchTab.ALL) tab.label() else "${tab.label()} $count"
        },
        selectedIndex = tabs.indexOfFirst { it.first == selected },
        onSelect = { onSelect(tabs[it].first) },
        modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 6.dp),
    )
}

@Composable
private fun LocalSearchTab.label(): String = stringResource(
    when (this) {
        LocalSearchTab.ALL -> Res.string.search_local_all
        LocalSearchTab.SONGS -> Res.string.songs
        LocalSearchTab.ALBUMS -> Res.string.albums
        LocalSearchTab.ARTISTS -> Res.string.artists
        LocalSearchTab.GENRES -> Res.string.genres
    },
)

/** Everything above the matching songs: the overview's shelves, or one kind as a full list. */
internal fun LazyListScope.localSearchGroupItems(
    groups: LocalSearchGroups,
    tab: LocalSearchTab,
    onClick: (BrowseItem) -> Unit,
    onShowAll: (LocalSearchTab) -> Unit,
) {
    when (tab) {
        LocalSearchTab.ALL -> {
            localSearchShelf(LocalSearchTab.ALBUMS, groups.albums, onShowAll) { AlbumHit(it, onClick) }
            localSearchShelf(LocalSearchTab.ARTISTS, groups.artists, onShowAll) { ArtistHit(it, onClick) }
            localSearchShelf(LocalSearchTab.GENRES, groups.genres, onShowAll) { GenreHit(it, onClick) }
        }
        LocalSearchTab.ALBUMS -> localSearchRows("album", groups.albums, onClick)
        LocalSearchTab.ARTISTS -> localSearchRows("artist", groups.artists, onClick)
        LocalSearchTab.GENRES -> localSearchRows("genre", groups.genres, onClick)
        LocalSearchTab.SONGS -> Unit
    }
}

private fun LazyListScope.localSearchRows(
    kind: String,
    hits: List<BrowseItem>,
    onClick: (BrowseItem) -> Unit,
) = items(hits, key = { "local-$kind:${it.browseId}" }, contentType = { "browse" }) { item ->
    BrowseRow(item = item, onClick = { onClick(item) })
}

private fun LazyListScope.localSearchShelf(
    tab: LocalSearchTab,
    hits: List<BrowseItem>,
    onShowAll: (LocalSearchTab) -> Unit,
    card: @Composable (BrowseItem) -> Unit,
) {
    if (hits.isEmpty()) return
    item(key = "local-shelf:$tab", contentType = "local-shelf") {
        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            LocalSearchHeading(tab, hits.size) {
                Text(
                    text = stringResource(Res.string.show_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onShowAll(tab) }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                )
            }
            ScrollStage(vertical = false) { track ->
                LazyRow(
                    modifier = track,
                    contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(hits.take(SHELF_HITS), key = { it.browseId }) { card(it) }
                }
            }
        }
    }
}

/** "Songs • 193", with the button that plays every one of them. */
@Composable
internal fun LocalSongsHeading(count: Int, onPlayAll: () -> Unit) {
    LocalSearchHeading(LocalSearchTab.SONGS, count) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onPlayAll)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(Res.string.search_play_results),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LocalSearchHeading(tab: LocalSearchTab, count: Int, trailing: @Composable () -> Unit) {
    Row(
        // The trailing button's own padding reaches into the gutter, so its
        // words line up with the page's edge.
        modifier = Modifier.fillMaxWidth().padding(start = PAGE_GUTTER, end = PAGE_GUTTER - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${tab.label()} • $count",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing()
    }
}

@Composable
private fun AlbumHit(item: BrowseItem, onClick: (BrowseItem) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val depth = rememberDepthMotion()
    Column(
        Modifier
            .depthCard(depth)
            .width(ALBUM_WIDTH)
            .clip(shape)
            .longPressMenuClickable(onClick = { onClick(item) }, onLongClick = null),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .thumbnailBorder(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(Modifier.matchParentSize().coverSpot(12.dp).depthArt(depth)) {
                AsyncImage(
                    model = rememberBrowseArtworkRequest(item.thumbnailUrl.artworkAt(CARD_ART_PX), CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                MotionCover(item.motionSubject(), Modifier.matchParentSize())
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = item.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ArtistHit(item: BrowseItem, onClick: (BrowseItem) -> Unit) {
    val edge = rememberEdgeMotion()
    Column(
        modifier = Modifier
            .edgeCard(edge)
            .width(ARTIST_WIDTH)
            .clip(RoundedCornerShape(12.dp))
            .longPressMenuClickable(onClick = { onClick(item) }, onLongClick = null),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .edgeArt(edge)
                .coverSpot(0.dp, round = true)
                .clip(CircleShape)
                .thumbnailBorder(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            // Under the photo rather than instead of it, so a photo that fails
            // to load leaves a person and not a blank disc.
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            if (item.thumbnailUrl != null) {
                AsyncImage(
                    model = rememberBrowseArtworkRequest(item.thumbnailUrl.artworkAt(CARD_ART_PX), CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GenreHit(item: BrowseItem, onClick: (BrowseItem) -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick(item) }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

/** A shelf is a glance; the rest are behind "Show all". */
private const val SHELF_HITS = 20
private val ALBUM_WIDTH = 132.dp
private val ARTIST_WIDTH = 104.dp
