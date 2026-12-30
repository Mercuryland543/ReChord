package com.music.bitchord.ui.app

import com.music.bitchord.ui.screens.motionSubject
import com.music.bitchord.ui.components.motionSubject
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.LocalGroup
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.home.ArtistRelease
import com.music.bitchord.data.home.ArtistReleasesStore
import com.music.bitchord.data.home.DiscoveriesStore
import com.music.bitchord.data.home.HomeFeeling
import com.music.bitchord.data.home.HomeMix
import com.music.bitchord.data.home.HomeMixKind
import com.music.bitchord.data.home.LibraryHome
import com.music.bitchord.data.home.LibraryHomeData
import com.music.bitchord.data.home.LibraryHomeStore
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.HomeSections
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.withoutVideos
import com.music.bitchord.data.queue.RecentQueues
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.playback.PlayerReads
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.BrowseTarget
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.components.labelRes
import com.music.bitchord.ui.components.rememberDevicePlaylistGroups
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.navigation.AppRoute
import com.music.bitchord.ui.screens.HistoryScreen
import com.music.bitchord.ui.screens.LibraryHomeActions
import com.music.bitchord.ui.screens.LibraryHomeCard
import com.music.bitchord.ui.screens.LibraryHomeLabels
import com.music.bitchord.ui.screens.LibraryHomeRow
import com.music.bitchord.ui.screens.LibraryHomeScreen
import com.music.bitchord.ui.screens.LibraryHomeSection
import com.music.bitchord.ui.screens.LibraryHomeTabs
import com.music.bitchord.ui.screens.LocalFolderTab
import com.music.bitchord.ui.screens.ReplayYearBadge
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The head of both of Home's pages: which of the two is showing, and the way to rearrange them. */
@Composable
internal fun HomeHeader(
    showsLibrary: Boolean,
    onShowLibrary: (Boolean) -> Unit,
    onCustomize: () -> Unit,
    showSwitch: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = PAGE_GUTTER, end = 8.dp),
    ) {
        if (showSwitch) {
            PillSegmentedControl(
                options = listOf(stringResource(R.string.home_my_music), stringResource(R.string.artwork_source_ytm)),
                selectedIndex = if (showsLibrary) 0 else 1,
                onSelect = { onShowLibrary(it == 0) },
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 480.dp),
            )
        } else {
            // On its own the button still sits where it does beside the switch.
            Spacer(Modifier.weight(1f))
        }
        IconButton(onClick = onCustomize) {
            Icon(
                imageVector = SfIcons.Sliders,
                contentDescription = stringResource(R.string.home_customize),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Home as the device's own library — see [LibraryHomeStore] for where its shelves come from. */
@Composable
internal fun LibraryHomeTab(
    shell: AppShellState,
    viewModel: MainViewModel,
    actions: AppPlaybackActions,
    player: PlayerReads,
    localOnly: Boolean,
    listPadding: PaddingValues,
    replayYearBadge: ReplayYearBadge?,
    localPlaylistItems: List<ShelfItem>,
    artworkMotion: Boolean,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { LibraryHomeStore.observe(context.applicationContext) }
    val data by LibraryHomeStore.data.collectAsStateWithLifecycle()
    val feelings by LibraryHomeStore.feelings.collectAsStateWithLifecycle()
    val arrangement by AppSettings.homeArrangement.collectAsStateWithLifecycle()
    val sections = remember(arrangement, localOnly) {
        homeSections(arrangement, localOnly).filter { it.visible }.map { it.item }
    }
    val showsYouTube = LibraryHomeSection.YOUTUBE in sections
    if (LibraryHomeSection.DISCOVERIES in sections) {
        LaunchedEffect(Unit) { DiscoveriesStore.observe(context.applicationContext) }
    }
    val discoveries by DiscoveriesStore.songs.collectAsStateWithLifecycle()
    if (LibraryHomeSection.RELEASES in sections) {
        LaunchedEffect(Unit) { ArtistReleasesStore.keepFresh() }
    }
    val releases by ArtistReleasesStore.releases.collectAsStateWithLifecycle()
    val devicePlaylists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val playlistGroups = rememberDevicePlaylistGroups(devicePlaylists)
    val playlists = remember(playlistGroups) { playlistGroups.filter { it.songs.isNotEmpty() } }
    val shelf = if (showsYouTube) youTubeShelf(viewModel) else null
    val year = replayYearBadge?.year ?: remember(data) { LocalDate.now().year }
    val yearTitle = stringResource(R.string.replay_year_summary_title, year.toString())
    val titles = homeSectionTitles(yearTitle)
    val mixTitles = data?.mixes.orEmpty().map { it.title() }
    val feelingTitles = feelings.orEmpty().map { it.title() }
    // Without music on the device there are no mixes, but streamed songs can still be marked.
    val showsFeelings = shell.homeShowsFeelings || data?.mixes.isNullOrEmpty()
    val mixesRow = mixesRow(data?.mixes.orEmpty(), mixTitles, feelings, feelingTitles, showsFeelings)
    val rows = libraryHomeRows(data, titles)?.let { built ->
        val playlistRow = LibraryHomeRow(
            LibraryHomeSection.PLAYLISTS,
            titles.getValue(LibraryHomeSection.PLAYLISTS),
            playlistCards(playlists) + remember(localPlaylistItems) { shelfCards(localPlaylistItems) },
        )
        val youTubeRow = LibraryHomeRow(
            LibraryHomeSection.YOUTUBE,
            titles.getValue(LibraryHomeSection.YOUTUBE),
            remember(shelf) { shelfCards(shelf?.items.orEmpty()) },
            showAll = true,
        )
        val discoveriesRow = LibraryHomeRow(
            LibraryHomeSection.DISCOVERIES,
            titles.getValue(LibraryHomeSection.DISCOVERIES),
            remember(discoveries) { songCards(discoveries) },
            showAll = true,
        )
        val releasesRow = LibraryHomeRow(
            LibraryHomeSection.RELEASES,
            titles.getValue(LibraryHomeSection.RELEASES),
            releaseCards(releases.orEmpty()),
            showAll = true,
        )
        val bySection = (built + mixesRow + discoveriesRow + releasesRow + playlistRow + youTubeRow).associateBy { it.section }
        sections.mapNotNull(bySection::get)
    }
    val labels = LibraryHomeLabels(
        yearTitle = yearTitle,
        yearSubtitle = stringResource(R.string.home_year_subtitle),
        playNext = stringResource(R.string.play_next),
        play = stringResource(R.string.play),
        showAll = stringResource(R.string.show_all),
    )
    val current by rememberUpdatedState(
        HomeActionInputs(
            data = data ?: LibraryHomeData(),
            discoveries = discoveries,
            releases = releases.orEmpty(),
            titles = titles,
            stacks = if (showsFeelings) {
                feelings.orEmpty().mapIndexed { index, it -> HomeStack(feelingTitles[index], it.songs, canSave = true) }
            } else {
                data?.mixes.orEmpty().mapIndexed { index, it -> HomeStack(mixTitles[index], it.songs) }
            },
            yearBadge = replayYearBadge,
            devicePlaylists = playlists,
            importedPlaylists = localPlaylistItems,
            shelf = shelf,
        ),
    )
    val homeActions = remember(shell, viewModel, actions) { HomeActions(shell, viewModel, actions) { current } }

    LibraryHomeScreen(
        rows = rows,
        labels = labels,
        actions = homeActions,
        listState = shell.libraryHomeListState,
        contentPadding = listPadding,
        currentSong = player.song,
        isPlaying = player.isPlaying,
        artworkMotion = artworkMotion,
        header = {
            HomeHeader(
                showsLibrary = true,
                onShowLibrary = { shell.homeShowsLibrary = it },
                onCustomize = { viewModel.navigator.push(AppRoute.CustomizeHome) },
                showSwitch = showsYouTube,
            )
        },
        empty = if (data?.isEmpty == true) ({ LibraryHomeEmpty { shell.selectedTab = TAB_LIBRARY } }) else null,
    )
}

/** The YouTube Music feed's first shelf, under the same choices the feed itself follows. */
@Composable
private fun youTubeShelf(viewModel: MainViewModel): HomeShelf? {
    val feed by viewModel.home.collectAsStateWithLifecycle()
    val hideVideos by AppSettings.hideHomeVideos.collectAsStateWithLifecycle()
    val overrides by AppSettings.homeSectionOverrides.collectAsStateWithLifecycle()
    return remember(feed, hideVideos, overrides) {
        val shelves = (feed as? UiState.Success)?.data.orEmpty()
        // Recents leads here unless it was switched off by hand; on the feed's own page it starts off.
        val choices = mapOf(HomeSections.RECENTS to true) + overrides
        HomeSections.arrange(if (hideVideos) shelves.withoutVideos() else shelves, choices)
            .firstOrNull { it.items.isNotEmpty() }
    }
}

/** What one of the wide cards stands for: a mix, or everything marked with one feeling. */
private class HomeStack(val title: String, val songs: List<Song>, val canSave: Boolean = false)

private class HomeActionInputs(
    val data: LibraryHomeData,
    val discoveries: List<Song>,
    val releases: List<ArtistRelease>,
    val titles: Map<LibraryHomeSection, String>,
    /** What the mixes' row is showing, mixes or feelings, card for card. */
    val stacks: List<HomeStack>,
    val yearBadge: ReplayYearBadge?,
    val devicePlaylists: List<LocalGroup>,
    val importedPlaylists: List<ShelfItem>,
    val shelf: HomeShelf?,
)

/** What the shelves' taps, holds and buttons do. */
private class HomeActions(
    private val shell: AppShellState,
    private val viewModel: MainViewModel,
    private val actions: AppPlaybackActions,
    private val inputs: () -> HomeActionInputs,
) : LibraryHomeActions {

    private fun songs(section: LibraryHomeSection): List<Song> = when (section) {
        LibraryHomeSection.RECENT_SONGS -> inputs().data.recentSongs.map { it.item }
        LibraryHomeSection.DISCOVERIES -> inputs().discoveries
        else -> inputs().data.addedSongs.map { it.item }
    }

    private fun group(section: LibraryHomeSection, index: Int): LocalGroup? = when (section) {
        LibraryHomeSection.RECENT_ALBUMS -> inputs().data.recentAlbums.getOrNull(index)
        LibraryHomeSection.RECENT_ARTISTS -> inputs().data.recentArtists.getOrNull(index)
        LibraryHomeSection.PLAYLISTS -> inputs().devicePlaylists.getOrNull(index)
        else -> inputs().data.addedAlbums.getOrNull(index)?.item
    }

    /** What a card stands for when it came as a shelf's item: YouTube Music's, and playlists brought in from elsewhere. */
    private fun shelfItem(section: LibraryHomeSection, index: Int): ShelfItem? = when (section) {
        LibraryHomeSection.YOUTUBE -> inputs().shelf?.items?.getOrNull(index)
        LibraryHomeSection.PLAYLISTS -> inputs().importedPlaylists.getOrNull(index - inputs().devicePlaylists.size)
        else -> null
    }

    private fun source(title: String) = QueueSource(title, PlaybackSourceType.HOME)

    override fun onOpen(section: LibraryHomeSection, index: Int) {
        val now = inputs()
        if (section == LibraryHomeSection.RELEASES) {
            now.releases.getOrNull(index)?.let { openRelease(it, shell, viewModel) }
            return
        }
        shelfItem(section, index)?.let { openShelfItem(it); return }
        when (section) {
            LibraryHomeSection.RECENT_SONGS, LibraryHomeSection.ADDED_SONGS, LibraryHomeSection.DISCOVERIES -> {
                val songs = songs(section)
                if (index in songs.indices) actions.playFrom(songs, index, source(now.titles.getValue(section)))
            }
            LibraryHomeSection.MIXES -> now.stacks.getOrNull(index)?.let {
                viewModel.navigator.push(AppRoute.HomeSongs(it.title, it.songs, canSave = it.canSave))
            }
            LibraryHomeSection.QUEUES -> now.data.queues.getOrNull(index)?.let { queue ->
                viewModel.navigator.push(AppRoute.HomeSongs(queue.title, queue.songs, queue.index))
            }
            else -> group(section, index)?.let(viewModel::openLocalGroup)
        }
    }

    override fun onHold(section: LibraryHomeSection, index: Int) {
        val now = inputs()
        if (section == LibraryHomeSection.RELEASES) {
            now.releases.getOrNull(index)?.let { release ->
                withReleasePage(release, shell, viewModel) { actions.onShelfLongPress(it.shelfItem()) }
            }
            return
        }
        shelfItem(section, index)?.let { actions.onShelfLongPress(it); return }
        when (section) {
            LibraryHomeSection.RECENT_SONGS, LibraryHomeSection.ADDED_SONGS, LibraryHomeSection.DISCOVERIES ->
                songs(section).getOrNull(index)?.let(shell::openSongMenu)
            LibraryHomeSection.MIXES -> now.stacks.getOrNull(index)?.let { openMenu(it.title, it.songs) }
            LibraryHomeSection.QUEUES -> now.data.queues.getOrNull(index)?.let { openMenu(it.title, it.songs) }
            else -> group(section, index)?.let { shell.openBrowseMenu(it.target()) }
        }
    }

    override fun onQuick(section: LibraryHomeSection, index: Int) {
        val now = inputs()
        if (section == LibraryHomeSection.RELEASES) {
            now.releases.getOrNull(index)?.let { release ->
                withReleasePage(release, shell, viewModel) { queueShelfItem(it.shelfItem()) }
            }
            return
        }
        shelfItem(section, index)?.let { queueShelfItem(it); return }
        when (section) {
            LibraryHomeSection.RECENT_SONGS, LibraryHomeSection.ADDED_SONGS, LibraryHomeSection.DISCOVERIES ->
                songs(section).getOrNull(index)?.let(actions::playNext)
            LibraryHomeSection.MIXES -> now.stacks.getOrNull(index)?.let {
                actions.playFrom(it.songs, 0, source(it.title))
            }
            LibraryHomeSection.QUEUES -> now.data.queues.getOrNull(index)?.let {
                actions.playFrom(it.songs, it.index, source(it.title))
            }
            else -> group(section, index)?.let { actions.withBrowseSongs(it.target(), actions::playSongsNext) }
        }
    }

    override fun onShowAll(section: LibraryHomeSection) {
        val title = inputs().titles.getValue(section)
        when (section) {
            LibraryHomeSection.RECENT_SONGS -> viewModel.openLocalCategory(LocalFolderTab.RECENTLY_PLAYED, title)
            LibraryHomeSection.ADDED_SONGS -> viewModel.openLocalCategory(LocalFolderTab.RECENTLY_ADDED, title)
            LibraryHomeSection.DISCOVERIES ->
                viewModel.navigator.push(AppRoute.HomeSongs(title, songs(section), canSave = true))
            LibraryHomeSection.RELEASES -> viewModel.navigator.push(AppRoute.Releases)
            LibraryHomeSection.YOUTUBE -> shell.homeShowsLibrary = false
            else -> Unit
        }
    }

    override fun onTab(section: LibraryHomeSection, index: Int) {
        if (section == LibraryHomeSection.MIXES) shell.homeShowsFeelings = index == 1
    }

    private fun openShelfItem(item: ShelfItem) {
        val song = actions.shelfSong(item)
        val browseId = item.browseId
        when {
            song != null -> actions.playRadio(song, source(inputs().shelf?.title.orEmpty()))
            browseId != null -> viewModel.openDetail(
                browseId = browseId,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }

    private fun queueShelfItem(item: ShelfItem) {
        actions.shelfSong(item)?.let { actions.playNext(it); return }
        val browseId = item.browseId ?: return
        val target = BrowseTarget(
            browseId = browseId,
            title = item.title,
            subtitle = item.subtitle,
            thumbnailUrl = item.thumbnailUrl,
            type = MainViewModel.browseTypeOf(browseId),
        )
        actions.withBrowseSongs(target, actions::playSongsNext)
    }

    /** The year's story while it is out, the running Replay for the rest of the year. */
    override fun onYear() {
        inputs().yearBadge?.let { it.onOpen(); return }
        shell.replayLandingPage = com.music.bitchord.ui.replay.ReplayStoryPage.INTRO
        viewModel.navigator.push(AppRoute.Replay)
    }

    private fun openMenu(title: String, songs: List<Song>) = shell.openBrowseMenu(
        BrowseTarget(
            browseId = null,
            title = title,
            subtitle = "",
            thumbnailUrl = songs.firstNotNullOfOrNull { it.thumbnailUrl },
            type = BrowseType.PLAYLIST,
            songs = songs,
        ),
    )

    private fun LocalGroup.target() = BrowseTarget(
        browseId = browseId,
        title = title,
        subtitle = subtitle,
        thumbnailUrl = thumbnailUrl,
        type = type,
        songs = songs,
        downloadId = downloadId,
    )
}

@Composable
internal fun homeSectionTitles(yearTitle: String): Map<LibraryHomeSection, String> = mapOf(
    LibraryHomeSection.YEAR to yearTitle,
    LibraryHomeSection.MIXES to stringResource(R.string.home_mixes),
    LibraryHomeSection.DISCOVERIES to stringResource(R.string.home_discoveries),
    LibraryHomeSection.RELEASES to stringResource(R.string.releases_title),
    LibraryHomeSection.RECENT_SONGS to stringResource(R.string.home_recently_listened),
    LibraryHomeSection.QUEUES to stringResource(R.string.home_recent_queues),
    LibraryHomeSection.ADDED_SONGS to stringResource(R.string.home_recently_added),
    LibraryHomeSection.RECENT_ALBUMS to stringResource(R.string.home_recent_albums),
    LibraryHomeSection.RECENT_ARTISTS to stringResource(R.string.home_recent_artists),
    LibraryHomeSection.ADDED_ALBUMS to stringResource(R.string.home_added_albums),
    LibraryHomeSection.PLAYLISTS to stringResource(R.string.playlists),
    LibraryHomeSection.YOUTUBE to stringResource(R.string.artwork_source_ytm),
)

@Composable
private fun HomeMix.title(): String = when (kind) {
    HomeMixKind.RECOMMENDED -> stringResource(R.string.home_mix_recommended)
    HomeMixKind.MOST_PLAYED -> stringResource(R.string.local_most_played)
    HomeMixKind.SIMILAR -> stringResource(R.string.home_mix_similar, seed?.title.orEmpty())
    HomeMixKind.FAVORITES -> stringResource(R.string.home_mix_favorites)
    HomeMixKind.REDISCOVER -> stringResource(R.string.home_mix_rediscover)
    HomeMixKind.UNPLAYED -> stringResource(R.string.home_mix_unplayed)
    HomeMixKind.RANDOM -> stringResource(R.string.home_mix_random)
}

@Composable
private fun HomeFeeling.title(): String =
    mood?.let { stringResource(it.labelRes()) } ?: pluralStringResource(R.plurals.song_mark_stars, stars, stars)

/** The mixes and, a tap away in the same place, the listener's own moods and ratings. */
@Composable
private fun mixesRow(
    mixes: List<HomeMix>,
    mixTitles: List<String>,
    feelings: List<HomeFeeling>?,
    feelingTitles: List<String>,
    showsFeelings: Boolean,
): LibraryHomeRow {
    val mixesTitle = stringResource(R.string.home_mixes)
    val feelingsTitle = stringResource(R.string.home_feelings)
    val hint = stringResource(R.string.add_tracks_marking_hint)
    return remember(mixes, mixTitles, feelings, feelingTitles, showsFeelings, mixesTitle, feelingsTitle, hint) {
        LibraryHomeRow(
            section = LibraryHomeSection.MIXES,
            title = if (showsFeelings) feelingsTitle else mixesTitle,
            cards = if (showsFeelings) feelingCards(feelings.orEmpty(), feelingTitles) else mixCards(mixes, mixTitles),
            tabs = if (mixes.isEmpty()) null else LibraryHomeTabs(
                labels = listOf(mixesTitle, feelingsTitle),
                selected = if (showsFeelings) 1 else 0,
                emptyText = hint.takeIf { feelings?.isEmpty() == true },
            ),
        )
    }
}

/** [data] as cards: the words and pictures, worked out once per change rather than per scroll. */
@Composable
private fun libraryHomeRows(
    data: LibraryHomeData?,
    titles: Map<LibraryHomeSection, String>,
): List<LibraryHomeRow>? {
    data ?: return null
    val resources = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    val photos by ArtistFacts.revision.collectAsStateWithLifecycle()
    val untitled = stringResource(R.string.home_queue_untitled)
    // "42 minutes ago" goes stale on a page that is left open.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(data) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }
    return remember(data, titles, locale, photos, now) {
        val ago = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        val length = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.NARROW)
        fun age(at: Long?): String? = at?.let { elapsed(now - it) }?.let { (amount, unit) -> ago.format(Measure(amount, unit)) }
        fun songCard(song: Song, at: Long?) =
            LibraryHomeCard(song.videoId, song.title, song.artist, listOf(song.thumbnailUrl), age(at), songId = song.videoId, motion = song.motionSubject())
        fun albumCard(album: LocalGroup, at: Long?) = LibraryHomeCard(
            id = album.browseId,
            title = album.title,
            subtitle = resources.getQuantityString(R.plurals.song_count_plural, album.songs.size, album.songs.size) +
                " • " + runtime(LibraryHome.lengthSeconds(album.songs), length),
            artwork = listOf(album.thumbnailUrl),
            badge = age(at),
            motion = album.motionSubject(),
        )
        fun row(section: LibraryHomeSection, cards: List<LibraryHomeCard>, showAll: Boolean = false) =
            LibraryHomeRow(section, titles.getValue(section), cards, showAll)
        listOf(
            row(LibraryHomeSection.YEAR, emptyList()),
            row(LibraryHomeSection.RECENT_SONGS, data.recentSongs.map { songCard(it.item, it.at) }, showAll = true),
            row(
                LibraryHomeSection.QUEUES,
                data.queues.map { queue ->
                    LibraryHomeCard(
                        id = queue.id.toString(),
                        title = queue.title.ifBlank { untitled },
                        subtitle = age(queue.startedAt).orEmpty(),
                        artwork = queueCovers(queue.songs, queue.index),
                        badge = resources.getQuantityString(R.plurals.song_count_plural, queue.songs.size, queue.songs.size),
                    )
                },
            ),
            row(LibraryHomeSection.ADDED_SONGS, data.addedSongs.map { songCard(it.item, it.at) }, showAll = true),
            row(LibraryHomeSection.RECENT_ALBUMS, data.recentAlbums.map { albumCard(it, null) }),
            row(
                LibraryHomeSection.RECENT_ARTISTS,
                data.recentArtists.map { artist ->
                    val photo = ArtistFacts.imageFor(artist.title) ?: artist.thumbnailUrl
                        ?: artist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                    LibraryHomeCard(artist.browseId, artist.title, "", listOf(photo))
                },
            ),
            row(LibraryHomeSection.ADDED_ALBUMS, data.addedAlbums.map { albumCard(it.item, it.at) }),
        )
    }
}

/** The device's own playlists, each under its cover or a collage of its songs'. */
@Composable
private fun playlistCards(playlists: List<LocalGroup>): List<LibraryHomeCard> {
    val resources = LocalContext.current.resources
    return remember(playlists, resources) {
        playlists.map { playlist ->
            LibraryHomeCard(
                id = playlist.browseId,
                title = playlist.title,
                subtitle = resources.getQuantityString(R.plurals.song_count_plural, playlist.songs.size, playlist.songs.size),
                artwork = playlist.thumbnailUrl?.let(::listOf) ?: queueCovers(playlist.songs, 0),
            )
        }
    }
}

private fun songCards(songs: List<Song>): List<LibraryHomeCard> = songs.map { song ->
    LibraryHomeCard(song.videoId, song.title, song.artist, listOf(song.thumbnailUrl), songId = song.videoId, motion = song.motionSubject())
}

private fun shelfCards(items: List<ShelfItem>): List<LibraryHomeCard> = items.map { item ->
    LibraryHomeCard(
        id = item.videoId ?: item.browseId ?: item.title,
        title = item.title,
        subtitle = item.subtitle,
        artwork = listOf(item.thumbnailUrl),
        songId = item.videoId,
        motion = item.motionSubject(),
    )
}

internal fun mixCards(mixes: List<HomeMix>, titles: List<String>): List<LibraryHomeCard> =
    stackCards(mixes.map { it.kind.name to it.songs }, titles)

internal fun feelingCards(feelings: List<HomeFeeling>, titles: List<String>): List<LibraryHomeCard> =
    stackCards(feelings.map { it.id to it.songs }, titles)

/** Each stack of songs, by its id, under a cover of its own as far as they go round. */
private fun stackCards(stacks: List<Pair<String, List<Song>>>, titles: List<String>): List<LibraryHomeCard> {
    val used = HashSet<String>()
    return stacks.mapIndexed { index, (id, songs) ->
        val covered = songs.filter { it.thumbnailUrl != null }
        val cover = covered.firstOrNull { it.thumbnailUrl !in used } ?: covered.firstOrNull()
        cover?.thumbnailUrl?.let(used::add)
        LibraryHomeCard(
            id = id,
            title = titles[index],
            subtitle = songs.take(4).joinToString { it.title },
            artwork = listOf(cover?.thumbnailUrl),
            badge = songs.size.toString(),
            coverSong = cover,
        )
    }
}

/** Four different covers from where the queue had got to, or a single one when it has fewer. */
internal fun queueCovers(songs: List<Song>, index: Int): List<String?> {
    val covers = (songs.drop(index) + songs.take(index)).asSequence()
        .distinctBy { it.albumName ?: it.thumbnailUrl }
        .mapNotNull { it.thumbnailUrl }.distinct().take(4).toList()
    return if (covers.size == 4) covers else covers.take(1)
}

/** The largest unit that says it: 42 minutes, 1 hour, 5 days. */
internal fun elapsed(ms: Long): Pair<Long, MeasureUnit> {
    val minutes = (ms / 60_000).coerceAtLeast(1)
    val days = minutes / (24 * 60)
    return when {
        minutes < 60 -> minutes to MeasureUnit.MINUTE
        days < 1 -> minutes / 60 to MeasureUnit.HOUR
        days < 30 -> days to MeasureUnit.DAY
        days < 365 -> days / 30 to MeasureUnit.MONTH
        else -> days / 365 to MeasureUnit.YEAR
    }
}

private fun runtime(seconds: Int, format: MeasureFormat): String {
    val minutes = ((seconds + 30) / 60).coerceAtLeast(1)
    val rest = Measure(minutes % 60, MeasureUnit.MINUTE)
    return if (minutes < 60) format.format(rest) else format.formatMeasures(Measure(minutes / 60, MeasureUnit.HOUR), rest)
}

/** Nothing to show yet: scanning, or never told where the music is. */
@Composable
private fun LibraryHomeEmpty(onOpenLibrary: () -> Unit) {
    val progress by LocalLibraryIndex.progress.collectAsStateWithLifecycle()
    MessageState(
        message = if (progress.isActive) stringResource(R.string.local_scan_discovering, progress.discovered)
        else stringResource(R.string.local_not_scanned_yet),
        actionLabel = stringResource(R.string.library),
        onAction = onOpenLibrary,
    )
}

/** A mix, a feeling or a past queue opened up, to be played or picked from. */
@Composable
internal fun HomeSongsPage(
    route: AppRoute.HomeSongs,
    shell: AppShellState,
    actions: AppPlaybackActions,
    player: PlayerReads,
    listPadding: PaddingValues,
    floatingBarsHeightPx: () -> Int,
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val source = remember(route) { QueueSource(route.title, PlaybackSourceType.HOME) }
    HistoryScreen(
        state = remember(route) { UiState.Success(route.songs) },
        listState = listState,
        currentSong = player.song,
        isPlaying = player.isPlaying,
        onSongClick = { songs, index -> actions.playFrom(songs, index, source) },
        onSongLongPress = shell::openSongMenu,
        onSongSwipe = actions::onSongSwipe,
        onRetry = {},
        contentPadding = listPadding,
        floatingBarsHeightPx = floatingBarsHeightPx,
        header = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
            ) {
                Button(
                    onClick = { actions.playFrom(route.songs, route.index, source) },
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel(stringResource(if (route.index > 0) R.string.home_resume_queue else R.string.play)) }
                OutlinedButton(
                    onClick = { actions.playFrom(route.songs.shuffled(), 0, source) },
                    modifier = Modifier.weight(1f),
                ) { ButtonLabel(stringResource(R.string.shuffle), MaterialTheme.colorScheme.onBackground) }
            }
            if (route.canSave) {
                OutlinedButton(
                    onClick = { actions.saveAsPlaylist(route.songs) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER).padding(bottom = 10.dp),
                ) { ButtonLabel(stringResource(R.string.add_to_playlist), MaterialTheme.colorScheme.onBackground) }
            }
        },
    )
}

@Composable
private fun ButtonLabel(text: String, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) =
    Text(text, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)

/** Keeps the newest recent queue in step with the player: what Play next added, and the song it is on. */
@Composable
internal fun RecentQueueSync(player: PlayerReads) {
    LaunchedEffect(player) {
        snapshotFlow { player.queue to player.queueIndex }.collectLatest { (queue, index) ->
            delay(QUEUE_SETTLE_MS)
            // A party's queue is everyone's, not this listener's to come back to.
            if (queue.isNotEmpty() && !ListenTogether.state.value.inParty) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { RecentQueues.follow(queue, index) }
            }
        }
    }
}

private const val QUEUE_SETTLE_MS = 1_200L
