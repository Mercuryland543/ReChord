package com.music.bitchord.ui.app

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.LocalGroup
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.home.HomeMix
import com.music.bitchord.data.home.HomeMixKind
import com.music.bitchord.data.home.LibraryHome
import com.music.bitchord.data.home.LibraryHomeData
import com.music.bitchord.data.home.LibraryHomeStore
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.queue.RecentQueues
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.playback.PlayerReads
import com.music.bitchord.playback.QueueSource
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.BrowseTarget
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.navigation.AppRoute
import com.music.bitchord.ui.screens.HistoryScreen
import com.music.bitchord.ui.screens.LibraryHomeActions
import com.music.bitchord.ui.screens.LibraryHomeCard
import com.music.bitchord.ui.screens.LibraryHomeLabels
import com.music.bitchord.ui.screens.LibraryHomeRow
import com.music.bitchord.ui.screens.LibraryHomeScreen
import com.music.bitchord.ui.screens.LibraryHomeSection
import com.music.bitchord.ui.screens.LocalFolderTab
import com.music.bitchord.ui.screens.ReplayYearBadge
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Home's own switch, at the head of both of its pages: the device's music, or YouTube Music's feed. */
@Composable
internal fun HomeSourceSwitch(shell: AppShellState, modifier: Modifier = Modifier) {
    PillSegmentedControl(
        options = listOf(stringResource(R.string.home_my_music), stringResource(R.string.artwork_source_ytm)),
        selectedIndex = if (shell.homeShowsLibrary) 0 else 1,
        onSelect = { shell.homeShowsLibrary = it == 0 },
        modifier = modifier
            .padding(horizontal = PAGE_GUTTER)
            .padding(top = 4.dp, bottom = 10.dp)
            .widthIn(max = 480.dp),
    )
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
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { LibraryHomeStore.observe(context.applicationContext) }
    val data by LibraryHomeStore.data.collectAsStateWithLifecycle()
    val titles = homeSectionTitles()
    val rows = libraryHomeRows(data, titles)
    val year = replayYearBadge?.year ?: remember(data) { LocalDate.now().year }
    val labels = LibraryHomeLabels(
        yearTitle = stringResource(R.string.replay_year_summary_title, year.toString()),
        yearSubtitle = stringResource(R.string.home_year_subtitle),
        playNext = stringResource(R.string.play_next),
        play = stringResource(R.string.play),
        showAll = stringResource(R.string.show_all),
    )
    val mixTitles = data?.mixes.orEmpty().map { it.title() }
    val current by rememberUpdatedState(HomeActionInputs(data ?: LibraryHomeData(), titles, mixTitles, replayYearBadge))
    val homeActions = remember(shell, viewModel, actions) { HomeActions(shell, viewModel, actions) { current } }

    LibraryHomeScreen(
        rows = rows,
        labels = labels,
        actions = homeActions,
        listState = shell.libraryHomeListState,
        contentPadding = listPadding,
        currentSong = player.song,
        isPlaying = player.isPlaying,
        header = if (localOnly) null else ({ HomeSourceSwitch(shell) }),
        empty = { LibraryHomeEmpty { shell.selectedTab = TAB_LOCAL } },
    )
}

private class HomeActionInputs(
    val data: LibraryHomeData,
    val titles: Map<LibraryHomeSection, String>,
    val mixTitles: List<String>,
    val yearBadge: ReplayYearBadge?,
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
        else -> inputs().data.addedSongs.map { it.item }
    }

    private fun group(section: LibraryHomeSection, index: Int): LocalGroup? = when (section) {
        LibraryHomeSection.RECENT_ALBUMS -> inputs().data.recentAlbums.getOrNull(index)
        LibraryHomeSection.RECENT_ARTISTS -> inputs().data.recentArtists.getOrNull(index)
        else -> inputs().data.addedAlbums.getOrNull(index)?.item
    }

    private fun source(title: String) = QueueSource(title, PlaybackSourceType.HOME)

    override fun onOpen(section: LibraryHomeSection, index: Int) {
        val now = inputs()
        when (section) {
            LibraryHomeSection.RECENT_SONGS, LibraryHomeSection.ADDED_SONGS -> {
                val songs = songs(section)
                if (index in songs.indices) actions.playFrom(songs, index, source(now.titles.getValue(section)))
            }
            LibraryHomeSection.MIXES -> now.data.mixes.getOrNull(index)?.let { mix ->
                viewModel.navigator.push(AppRoute.HomeSongs(now.mixTitles[index], mix.songs))
            }
            LibraryHomeSection.QUEUES -> now.data.queues.getOrNull(index)?.let { queue ->
                viewModel.navigator.push(AppRoute.HomeSongs(queue.title, queue.songs, queue.index))
            }
            else -> group(section, index)?.let(viewModel::openLocalGroup)
        }
    }

    override fun onHold(section: LibraryHomeSection, index: Int) {
        val now = inputs()
        when (section) {
            LibraryHomeSection.RECENT_SONGS, LibraryHomeSection.ADDED_SONGS ->
                songs(section).getOrNull(index)?.let(shell::openSongMenu)
            LibraryHomeSection.MIXES -> now.data.mixes.getOrNull(index)?.let { openMenu(now.mixTitles[index], it.songs) }
            LibraryHomeSection.QUEUES -> now.data.queues.getOrNull(index)?.let { openMenu(it.title, it.songs) }
            else -> group(section, index)?.let { shell.openBrowseMenu(it.target()) }
        }
    }

    override fun onQuick(section: LibraryHomeSection, index: Int) {
        val now = inputs()
        when (section) {
            LibraryHomeSection.RECENT_SONGS, LibraryHomeSection.ADDED_SONGS ->
                songs(section).getOrNull(index)?.let(actions::playNext)
            LibraryHomeSection.MIXES -> now.data.mixes.getOrNull(index)?.let {
                actions.playFrom(it.songs, 0, source(now.mixTitles[index]))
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
            else -> Unit
        }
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
private fun homeSectionTitles(): Map<LibraryHomeSection, String> = mapOf(
    LibraryHomeSection.MIXES to stringResource(R.string.home_mixes),
    LibraryHomeSection.RECENT_SONGS to stringResource(R.string.home_recently_listened),
    LibraryHomeSection.QUEUES to stringResource(R.string.home_recent_queues),
    LibraryHomeSection.ADDED_SONGS to stringResource(R.string.home_recently_added),
    LibraryHomeSection.RECENT_ALBUMS to stringResource(R.string.home_recent_albums),
    LibraryHomeSection.RECENT_ARTISTS to stringResource(R.string.home_recent_artists),
    LibraryHomeSection.ADDED_ALBUMS to stringResource(R.string.home_added_albums),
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
    val mixTitles = data.mixes.map { it.title() }
    // "42 minutes ago" goes stale on a page that is left open.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(data) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }
    return remember(data, titles, mixTitles, locale, photos, now) {
        val ago = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        val length = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.NARROW)
        fun age(at: Long?): String? = at?.let { elapsed(now - it) }?.let { (amount, unit) -> ago.format(Measure(amount, unit)) }
        fun songCard(song: Song, at: Long?) =
            LibraryHomeCard(song.videoId, song.title, song.artist, listOf(song.thumbnailUrl), age(at), songId = song.videoId)
        fun albumCard(album: LocalGroup, at: Long?) = LibraryHomeCard(
            id = album.browseId,
            title = album.title,
            subtitle = resources.getQuantityString(R.plurals.song_count_plural, album.songs.size, album.songs.size) +
                " • " + runtime(LibraryHome.lengthSeconds(album.songs), length),
            artwork = listOf(album.thumbnailUrl),
            badge = age(at),
        )
        fun row(section: LibraryHomeSection, cards: List<LibraryHomeCard>, showAll: Boolean = false) =
            LibraryHomeRow(section, titles.getValue(section), cards, showAll)
        listOf(
            row(LibraryHomeSection.MIXES, mixCards(data.mixes, mixTitles)),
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

/** Each mix under a cover of its own, as far as they go round. */
private fun mixCards(mixes: List<HomeMix>, titles: List<String>): List<LibraryHomeCard> {
    val used = HashSet<String>()
    return mixes.mapIndexed { index, mix ->
        val covers = mix.songs.mapNotNull { it.thumbnailUrl }
        val cover = covers.firstOrNull { it !in used } ?: covers.firstOrNull()
        cover?.let(used::add)
        LibraryHomeCard(
            id = mix.kind.name,
            title = titles[index],
            subtitle = mix.songs.take(4).joinToString { it.title },
            artwork = listOf(cover),
            badge = mix.songs.size.toString(),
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
private fun LibraryHomeEmpty(onOpenLocalMusic: () -> Unit) {
    val progress by LocalLibraryIndex.progress.collectAsStateWithLifecycle()
    MessageState(
        message = if (progress.isActive) stringResource(R.string.local_scan_discovering, progress.discovered)
        else stringResource(R.string.local_not_scanned_yet),
        actionLabel = stringResource(R.string.local_music),
        onAction = onOpenLocalMusic,
    )
}

/** A mix or a past queue opened up, to be played or picked from. */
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
