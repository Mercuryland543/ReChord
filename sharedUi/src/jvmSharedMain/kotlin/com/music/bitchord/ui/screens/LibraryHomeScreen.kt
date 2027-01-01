package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.motion.coverSpot
import com.music.bitchord.ui.components.motion.depthArt
import com.music.bitchord.ui.components.motion.depthCard
import com.music.bitchord.ui.components.motion.edgeArt
import com.music.bitchord.ui.components.motion.edgeCard
import com.music.bitchord.ui.components.motion.rememberDepthMotion
import com.music.bitchord.ui.components.motion.rememberEdgeMotion
import com.music.bitchord.ui.components.motion.rememberShelfState
import com.music.bitchord.ui.components.motion.revealInShelf
import com.music.bitchord.ui.components.MotionSubject
import com.music.bitchord.ui.components.MotionCover
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FiberNew
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecentActors
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.SearchPlayingBars
import com.music.bitchord.ui.components.ShelfRow
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.uniqueKeys
import com.music.bitchord.ui.graphics.rememberBrowseArtworkRequest
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.player.rememberCanvasArtwork

/** One card on the library Home. What it stands for is the caller's to look up by its place in the row. */
@Immutable
data class LibraryHomeCard(
    val id: String,
    val title: String,
    val subtitle: String,
    /** One cover, or up to four for a queue's collage. */
    val artwork: List<String?>,
    /** The small tag on the cover: how long ago, or how many songs. */
    val badge: String? = null,
    /** Set on a single track's card, for the now-playing mark. */
    val songId: String? = null,
    /** On a mix's card, the song its cover is from, whose animated cover plays over it. */
    val coverSong: Song? = null,
    /** On the other cards, what their animated cover is looked for as. */
    val motion: MotionSubject? = null,
)

/** In the order they are shown until the listener chooses another. Saved by name, so a name is for good. */
enum class LibraryHomeSection {
    YEAR, MIXES, DISCOVERIES, RELEASES, RECENT_SONGS, QUEUES, ADDED_SONGS, RECENT_ALBUMS, RECENT_ARTISTS, ADDED_ALBUMS,
    PLAYLISTS, YOUTUBE
}

@Immutable
data class LibraryHomeRow(
    val section: LibraryHomeSection,
    val title: String,
    /** Empty leaves the row out, except for [LibraryHomeSection.YEAR], which is a card of its own. */
    val cards: List<LibraryHomeCard>,
    val showAll: Boolean = false,
    /** Set on a row that holds more than one set of cards; [cards] are the selected one's. */
    val tabs: LibraryHomeTabs? = null,
)

/** The buttons a row wears for a title when it can show one of two things. */
@Immutable
data class LibraryHomeTabs(
    val labels: List<String>,
    val selected: Int,
    /** Said in place of the cards while the selected tab has none. */
    val emptyText: String? = null,
)

@Immutable
data class LibraryHomeLabels(
    val yearTitle: String,
    val yearSubtitle: String,
    val playNext: String,
    val play: String,
    val showAll: String,
)

/** What the page can ask for. The index is the card's place in its row. */
interface LibraryHomeActions {
    fun onOpen(section: LibraryHomeSection, index: Int)
    fun onHold(section: LibraryHomeSection, index: Int)

    /** The button on a cover: Play next on songs and albums, play on mixes and queues. */
    fun onQuick(section: LibraryHomeSection, index: Int)
    fun onShowAll(section: LibraryHomeSection)
    fun onTab(section: LibraryHomeSection, index: Int)
    fun onYear()
}

/**
 * Home built from the music on the device: shelves to scroll through while the
 * queue is put together, one Play next at a time, without leaving the page.
 */
@Composable
fun LibraryHomeScreen(
    /** What to show, in order. Null while the library is still being read. */
    rows: List<LibraryHomeRow>?,
    labels: LibraryHomeLabels,
    actions: LibraryHomeActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /** The switch to the YouTube Music feed, and the way to rearrange the page. */
    header: (@Composable () -> Unit)? = null,
    /** Shown above the shelves while the device has no music to fill them. */
    empty: (@Composable () -> Unit)? = null,
    /** Whether the mixes' animated covers may play — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
) {
    CompositionLocalProvider(LocalArtworkMotion provides artworkMotion) {
        PausedWhileScrolling(listState) {
            LibraryHomeList(rows, labels, actions, listState, contentPadding, modifier, currentSong, isPlaying, header, empty)
        }
    }
}

@Composable
private fun LibraryHomeList(
    rows: List<LibraryHomeRow>?,
    labels: LibraryHomeLabels,
    actions: LibraryHomeActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier,
    currentSong: Song?,
    isPlaying: Boolean,
    header: (@Composable () -> Unit)?,
    empty: (@Composable () -> Unit)?,
) {
    LazyColumn(state = listState, modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
        // Always there, so the top bar's fade has a first item to measure.
        item(key = "library-home-header") { Column { header?.invoke(); Spacer(Modifier.height(4.dp)) } }
        if (empty != null) item(key = "library-home-empty") { empty() }
        rows.orEmpty().forEach { row ->
            if (row.section == LibraryHomeSection.YEAR) {
                item(key = "library-home-year") { YearCard(labels, actions::onYear) }
            } else if (row.section == LibraryHomeSection.MIXES && (row.cards.isNotEmpty() || row.tabs != null)) {
                item(key = "library-home-${row.section}", contentType = row.section) { MixesRow(row, labels, actions) }
            } else if (row.cards.isNotEmpty()) {
                libraryHomeRow(row, labels, actions, currentSong, isPlaying)
            }
        }
    }
}

private fun LazyListScope.libraryHomeRow(
    row: LibraryHomeRow,
    labels: LibraryHomeLabels,
    actions: LibraryHomeActions,
    currentSong: Song?,
    isPlaying: Boolean,
) {
    item(key = "library-home-${row.section}", contentType = row.section) {
        val section = row.section
        Column(Modifier.padding(top = 10.dp, bottom = 12.dp)) {
            HomeRowHeader(
                icon = section.icon,
                title = row.title,
                showAllLabel = labels.showAll,
                onShowAll = if (row.showAll) { { actions.onShowAll(section) } } else null,
            )
            val keys = remember(row.cards) { uniqueKeys(row.cards) { it.id } }
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                state = rememberShelfState("library-home-$section"),
            ) {
                itemsIndexed(row.cards, key = { index, _ -> keys[index] }) { index, card ->
                    val open = { actions.onOpen(section, index) }
                    val hold = { actions.onHold(section, index) }
                    val quick = { actions.onQuick(section, index) }
                    when (section) {
                        LibraryHomeSection.RECENT_ARTISTS -> ArtistCard(card, open, hold)
                        else -> CoverCard(
                            card = card,
                            quickIcon = if (section == LibraryHomeSection.QUEUES) Icons.Rounded.PlayArrow
                            else Icons.AutoMirrored.Rounded.PlaylistPlay,
                            quickLabel = if (section == LibraryHomeSection.QUEUES) labels.play else labels.playNext,
                            playing = isPlaying && card.songId != null && card.songId == currentSong?.videoId,
                            onClick = open,
                            onLongClick = hold,
                            onQuick = quick,
                        )
                    }
                }
            }
        }
    }
}

/** The mixes, one of which at a time plays the animated cover of the song it is under. */
@Composable
private fun MixesRow(row: LibraryHomeRow, labels: LibraryHomeLabels, actions: LibraryHomeActions) {
    val section = row.section
    val tabs = row.tabs
    // One each, so going back to a tab finds it where it was left.
    val firstState = rememberShelfState("library-home-$section-1")
    val secondState = rememberShelfState("library-home-$section-2")
    val rowState = if (tabs == null || tabs.selected == 0) firstState else secondState
    Column(Modifier.padding(top = 10.dp, bottom = 12.dp)) {
        if (tabs == null) {
            HomeRowHeader(icon = section.icon, title = row.title, showAllLabel = labels.showAll, onShowAll = null)
        } else {
            HomeRowTabs(icon = section.icon, tabs = tabs, onSelect = { actions.onTab(section, it) })
        }
        if (row.cards.isEmpty()) {
            tabs?.emptyText?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
                )
            }
            return@Column
        }
        val keys = remember(row.cards) { uniqueKeys(row.cards) { it.id } }
        key(rowState) {
            // A card added in front would otherwise land out of sight, before the one the row holds on to.
            val lead = row.cards.first().id
            val shown = remember { arrayOf(lead) }
            SideEffect {
                val atStart = rowState.firstVisibleItemIndex == 0 && rowState.firstVisibleItemScrollOffset == 0
                if (shown[0] != lead && atStart) rowState.requestScrollToItem(0)
                shown[0] = lead
            }
            val clips = rememberRowClips(rowState)
            PausedWhileScrolling(rowState) {
                ShelfRow(
                    contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    state = rowState,
                ) {
                    itemsIndexed(row.cards, key = { index, _ -> keys[index] }) { index, card ->
                        clips.Slot(keys[index]) {
                            MixCard(
                                card = card,
                                playLabel = labels.play,
                                onClick = { actions.onOpen(section, index) },
                                onLongClick = { actions.onHold(section, index) },
                                onPlay = { actions.onQuick(section, index) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** [HomeRowHeader] for a row with [LibraryHomeTabs]: its titles are buttons, the one showing filled in. */
@Composable
private fun HomeRowTabs(icon: ImageVector, tabs: LibraryHomeTabs, onSelect: (Int) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(10.dp))
        // Scrolls only where large text or a long language leaves no room for both.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(),
        ) {
            tabs.labels.forEachIndexed { index, label ->
                val selected = index == tabs.selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = selected,
                            interactionSource = null,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        ),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleLarge,
                        color = if (selected) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(cardFill(if (selected) 0.22f else 0.08f))
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

val LibraryHomeSection.icon: ImageVector
    get() = when (this) {
        LibraryHomeSection.YEAR -> Icons.Rounded.AutoAwesome
        LibraryHomeSection.MIXES -> Icons.Rounded.AutoAwesomeMosaic
        LibraryHomeSection.DISCOVERIES -> Icons.Rounded.Explore
        LibraryHomeSection.RELEASES -> Icons.Rounded.NewReleases
        LibraryHomeSection.RECENT_SONGS -> Icons.Rounded.History
        LibraryHomeSection.QUEUES -> Icons.AutoMirrored.Rounded.QueueMusic
        LibraryHomeSection.ADDED_SONGS -> Icons.Rounded.LibraryAdd
        LibraryHomeSection.RECENT_ALBUMS -> Icons.Rounded.Album
        LibraryHomeSection.RECENT_ARTISTS -> Icons.Rounded.RecentActors
        LibraryHomeSection.ADDED_ALBUMS -> Icons.Rounded.FiberNew
        LibraryHomeSection.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
        LibraryHomeSection.YOUTUBE -> Icons.Rounded.SmartDisplay
    }

/** The year in review's way in, at the top of the page all year round. */
@Composable
private fun YearCard(labels: LibraryHomeLabels, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardFill(0.12f))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = labels.yearTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = labels.yearSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = BitChordIcons.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun HomeRowHeader(icon: ImageVector, title: String, showAllLabel: String, onShowAll: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onShowAll != null) {
                    Modifier.clickable(onClickLabel = showAllLabel, role = Role.Button, onClick = onShowAll)
                } else {
                    Modifier
                },
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = PAGE_GUTTER),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onShowAll != null) {
            Icon(
                imageVector = BitChordIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** A wide cover with the edges of two more behind it: a stack of songs, not one. */
@Composable
private fun MixCard(card: LibraryHomeCard, playLabel: String, onClick: () -> Unit, onLongClick: () -> Unit, onPlay: () -> Unit) {
    val depth = rememberDepthMotion()
    Column(
        modifier = Modifier
            .revealInShelf()
            .depthCard(depth)
            .width(MIX_CARD_WIDTH)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongClick)
            .contextClick(onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val top = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
        Box(Modifier.fillMaxWidth(0.84f).height(4.dp).clip(top).background(cardFill(0.14f)))
        Box(Modifier.fillMaxWidth(0.92f).height(4.dp).clip(top).background(cardFill(0.26f)))
        Box(Modifier.fillMaxWidth().aspectRatio(MIX_ASPECT).clip(RoundedCornerShape(14.dp))) {
            // Twice the width of the other cards, so the thumbnail they use would be stretched to a blur.
            Box(Modifier.fillMaxSize().coverSpot(14.dp).depthArt(depth)) {
                Cover(card.artwork.firstOrNull(), Icons.Rounded.MusicNote, Modifier.fillMaxSize(), artPx = HEADER_ART_PX)
                card.coverSong?.let { CardClip(rememberCanvasArtwork(it), Modifier.fillMaxSize()) }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clickable(onClickLabel = playLabel, role = Role.Button, onClick = onPlay)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BADGE_FILL)
                    .heightIn(min = 32.dp)
                    .padding(start = 6.dp, end = 10.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, playLabel, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(4.dp))
                Text(card.badge.orEmpty(), style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
        CardText(card.title, card.subtitle, large = true)
    }
}

/** A song, an album or a queue: the cover and its two lines on one plate. */
@Composable
private fun CoverCard(
    card: LibraryHomeCard,
    quickIcon: ImageVector,
    quickLabel: String,
    playing: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQuick: () -> Unit,
) {
    val depth = rememberDepthMotion()
    Column(
        modifier = Modifier
            .revealInShelf()
            .depthCard(depth)
            .width(COVER_CARD_WIDTH)
            .clip(RoundedCornerShape(14.dp))
            .background(cardFill(0.07f))
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongClick)
            .contextClick(onLongClick),
    ) {
        Box(Modifier.padding(3.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(11.dp))) {
            Box(Modifier.fillMaxSize().coverSpot(11.dp).depthArt(depth)) {
                if (card.artwork.size >= 4) Collage(card.artwork) else {
                    Cover(card.artwork.firstOrNull(), Icons.Rounded.MusicNote, Modifier.fillMaxSize())
                    MotionCover(card.motion, Modifier.fillMaxSize())
                }
            }
            if (playing) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                SearchPlayingBars(Modifier.align(Alignment.Center))
            }
            card.badge?.let { badge ->
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(bottomStart = 8.dp))
                        .background(BADGE_FILL)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            // The mark is small enough to leave the cover alone; what can be touched is not.
            Box(
                contentAlignment = Alignment.BottomEnd,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(48.dp)
                    .clickable(onClickLabel = quickLabel, role = Role.Button, onClick = onQuick)
                    .padding(6.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(BADGE_FILL),
                ) {
                    Icon(quickIcon, quickLabel, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
        Box(Modifier.padding(start = 9.dp, end = 9.dp, top = 4.dp, bottom = 10.dp)) {
            CardText(card.title, card.subtitle, large = false)
        }
    }
}

@Composable
private fun ArtistCard(card: LibraryHomeCard, onClick: () -> Unit, onLongClick: () -> Unit) {
    val edge = rememberEdgeMotion()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .revealInShelf()
            .edgeCard(edge)
            .width(ARTIST_CARD_WIDTH)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongClick)
            .contextClick(onLongClick),
    ) {
        Cover(
            card.artwork.firstOrNull(),
            Icons.Rounded.Person,
            Modifier.fillMaxWidth().aspectRatio(1f).edgeArt(edge).coverSpot(0.dp, round = true).clip(CircleShape),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = card.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CardText(title: String, subtitle: String, large: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = if (large) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Collage(covers: List<String?>) {
    Column(Modifier.fillMaxSize()) {
        for (line in 0..1) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                for (column in 0..1) {
                    Cover(covers[line * 2 + column], Icons.Rounded.MusicNote, Modifier.weight(1f).fillMaxSize(), 20.dp)
                }
            }
        }
    }
}

@Composable
private fun Cover(url: String?, placeholder: ImageVector, modifier: Modifier, placeholderSize: Dp = 34.dp, artPx: Int = CARD_ART_PX) {
    Box(modifier.background(cardFill(0.10f)), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = placeholder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(placeholderSize),
        )
        AsyncImage(
            model = rememberBrowseArtworkRequest(url.artworkAt(artPx), artPx),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** A lift off the page that still shows on AMOLED, where every surface colour is black. */
@Composable
private fun cardFill(alpha: Float): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = alpha)

private val BADGE_FILL = Color.Black.copy(alpha = 0.72f)
private val COVER_CARD_WIDTH = 124.dp
private val ARTIST_CARD_WIDTH = 96.dp
private val MIX_CARD_WIDTH = 244.dp
private const val MIX_ASPECT = 1.7f
