package com.music.bitchord.ui.app

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.auth.WebSessionMode
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.download.SavedCollection
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.navigation.AppRoute
import com.music.bitchord.ui.screens.LibraryExtras
import com.music.bitchord.ui.screens.LibraryHomeSection
import com.music.bitchord.ui.screens.LibraryLink
import com.music.bitchord.ui.screens.LibraryLinkCard
import com.music.bitchord.ui.screens.LibraryScreen
import com.music.bitchord.ui.screens.YOUTUBE_LIBRARY_BROWSE_ID
import com.music.bitchord.ui.screens.hubCard
import com.music.bitchord.ui.screens.libraryDeviceItems
import com.music.bitchord.ui.screens.libraryFavoriteLocalArtistItems
import com.music.bitchord.ui.screens.libraryLinks

/** What Library shows under the music on the device — see [LibraryExtras]. */
@Composable
internal fun rememberLibraryExtras(
    shell: AppShellState,
    actions: AppPlaybackActions,
    viewModel: MainViewModel,
    localOnly: Boolean,
    isTab: Boolean,
    downloadedReleases: List<SavedCollection>,
    localPlaylistItems: List<ShelfItem>,
): LibraryExtras {
    val favorites by AppSettings.favoriteLocalArtists.collectAsStateWithLifecycle()
    val localSongs by LocalLibraryIndex.songs.collectAsStateWithLifecycle()
    val arrangement by AppSettings.homeArrangement.collectAsStateWithLifecycle()
    // With YouTube Music switched off on Home, the page that opens the account's collection is gone too.
    val youTubeOffHome = remember(arrangement) {
        homeSections(arrangement, localOnly = false).none { it.item == LibraryHomeSection.YOUTUBE && it.visible }
    }
    return LibraryExtras(
        isTab = isTab,
        links = libraryLinks(localOnly = localOnly, youTubeOffHome = youTubeOffHome),
        deviceItems = libraryDeviceItems(downloadedReleases) + localPlaylistItems,
        favoriteArtists = libraryFavoriteLocalArtistItems(favorites, localSongs),
        onOpen = actions::onLibraryItemClick,
        onHold = actions::onBrowseLongPress,
        onShowAll = {
            viewModel.navigator.push(AppRoute.LibraryShowAll(it))
            shell.libraryShowAllGridState.requestScrollToItem(0)
        },
    )
}

/** The ways on from Home's YouTube Music page: to the account's own collection, and to Explore. */
@Composable
internal fun YouTubeLibraryLink(
    onClick: () -> Unit,
    exploreLabel: String,
    /** Null where Explore has its own row further down the page. */
    onExplore: (() -> Unit)?,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .padding(top = 6.dp, bottom = 16.dp)
            .height(IntrinsicSize.Min),
    ) {
        LibraryLinkCard(
            link = LibraryLink(
                item = ShelfItem(
                    title = stringResource(R.string.youtube_collection),
                    subtitle = "",
                    thumbnailUrl = null,
                    videoId = null,
                    browseId = YOUTUBE_LIBRARY_BROWSE_ID,
                ),
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
            ),
            onClick = onClick,
            modifier = Modifier.weight(1f),
            titleMaxLines = 2,
        )
        if (onExplore != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(56.dp)
                    .hubCard(MaterialTheme.colorScheme.onBackground)
                    .clickable(role = Role.Button, onClick = onExplore),
            ) {
                Icon(
                    imageVector = SfIcons.Apps,
                    contentDescription = exploreLabel,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** The YouTube account's playlists, albums, artists, subscriptions and podcasts, once Library's own page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YouTubeLibraryPage(
    shell: AppShellState,
    viewModel: MainViewModel,
    actions: AppPlaybackActions,
    signedIn: Boolean,
    refreshing: Boolean,
    pullState: PullToRefreshState,
    listPadding: PaddingValues,
) {
    val context = LocalContext.current
    val state by viewModel.library.collectAsStateWithLifecycle()
    LibraryScreen(
        signedIn = signedIn,
        state = state,
        listState = shell.libraryListState,
        onShelfItemClick = actions::onLibraryItemClick,
        onShelfItemLongPress = actions::onBrowseLongPress,
        onNewPlaylist = {
            if (signedIn) {
                shell.creatingPlaylist = true
            } else {
                Toast.makeText(context, R.string.sign_in_youtube_music, Toast.LENGTH_SHORT).show()
                shell.webSession = WebSessionMode.SIGN_IN
            }
        },
        onImportSpotifyPlaylist = { shell.showSpotifyImportDialog = true },
        onShowAll = {
            viewModel.navigator.push(AppRoute.LibraryShowAll(it))
            shell.libraryShowAllGridState.requestScrollToItem(0)
        },
        replay = {},
        onSignIn = { shell.webSession = WebSessionMode.SIGN_IN },
        onRetry = viewModel::loadLibrary,
        refreshing = refreshing,
        onRefresh = { viewModel.refresh(MainViewModel.Feed.LIBRARY) },
        pullState = pullState,
        contentPadding = listPadding,
        title = stringResource(R.string.youtube_collection),
        links = emptyList(),
        deviceItems = emptyList(),
    )
}
