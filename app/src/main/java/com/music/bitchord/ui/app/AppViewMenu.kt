package com.music.bitchord.ui.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.data.settings.LocalMusicViewPrefs
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.navigation.AppRoute
import com.music.bitchord.ui.screens.ARTIST_ALL_SONGS_SHELF_ID
import com.music.bitchord.ui.screens.ARTIST_SHELF_VIEW
import com.music.bitchord.ui.screens.LocalFolderTab
import com.music.bitchord.ui.screens.SONG_LISTS_VIEW

/** The [AppSettings.pageViewTypes] key of a Library shelf's "Show all" page, one per shelf. */
internal fun libraryShelfViewKey(title: String): String = "library:${title.trim()}"

/**
 * What the page on screen saves its list-or-grid choice under, or null where
 * there is none to make. A device folder answers null too: it keeps one per tab,
 * in [LocalMusicViewPrefs].
 */
internal fun viewKeyFor(route: AppRoute?, activeShelf: HomeShelf?, detail: DetailPage?): String? = when {
    route is AppRoute.LibraryShowAll -> libraryShelfViewKey(route.shelf.title)
    route == AppRoute.History || route is AppRoute.HomeSongs -> SONG_LISTS_VIEW
    activeShelf != null ->
        if (activeShelf.moreBrowseId == ARTIST_ALL_SONGS_SHELF_ID) SONG_LISTS_VIEW else ARTIST_SHELF_VIEW
    route != null || detail == null || detail.browseId.isDeviceFolder() -> null
    // An album's cover is the same on every track, and an artist's page is shelves.
    detail.type == BrowseType.ALBUM || detail.type == BrowseType.ARTIST ||
        LocalGroups.isAlbum(detail.browseId) || LocalGroups.isArtist(detail.browseId) -> null
    else -> SONG_LISTS_VIEW
}

/** The page's layout as it stands, and how to change it. */
internal class ViewChoice(val selected: LibraryViewType, val select: (LibraryViewType) -> Unit)

/** The choice the page on screen offers, or null where it has none. */
@Composable
internal fun viewChoiceFor(
    shell: AppShellState,
    route: AppRoute?,
    activeShelf: HomeShelf?,
    detail: DetailPage?,
    folder: DetailPage?,
): ViewChoice? {
    val key = viewKeyFor(route, activeShelf, detail)
    if (key != null) {
        val views by AppSettings.pageViewTypes.collectAsStateWithLifecycle()
        val cards = key != SONG_LISTS_VIEW
        return ViewChoice(views[key] ?: if (cards) LibraryViewType.GRID else LibraryViewType.LIST) {
            AppSettings.setPageViewType(key, it)
        }
    }
    val id = folder?.browseId?.takeIf { route == null && it.isDeviceFolder() && it != "local:all" } ?: return null
    val context = LocalContext.current
    val downloads = id == "local:downloads"
    val fallback by (if (downloads) AppSettings.downloadedMusicViewType else AppSettings.localMusicViewType)
        .collectAsStateWithLifecycle()
    val state = shell.localFolderStates[id]
    val tab = LocalFolderTab.fromCategoryBrowseId(id) ?: state?.tab ?: LocalFolderTab.SONGS
    return ViewChoice(state?.viewTypes?.get(tab) ?: fallback) { next ->
        if (state != null) {
            state.viewTypes = state.viewTypes + (tab to next)
            LocalMusicViewPrefs.setTabViewType(context, id, tab.name, next)
        } else if (downloads) {
            AppSettings.setDownloadedMusicViewType(next)
        } else {
            AppSettings.setLocalMusicViewType(next)
        }
    }
}

internal fun LibraryViewType.icon(): ImageVector =
    if (this == LibraryViewType.LIST) BitChordIcons.ListView else BitChordIcons.GridView

/** Auto, a list, or two to six across, off the bar's view button. */
@Composable
internal fun ViewMenuOverlay(
    shell: AppShellState,
    route: AppRoute?,
    activeShelf: HomeShelf?,
    detail: DetailPage?,
    folder: DetailPage?,
) {
    if (!shell.viewMenuOpen) return
    val choice = viewChoiceFor(shell, route, activeShelf, detail, folder) ?: return
    val close = { shell.viewMenuOpen = false }
    BackHandler(onBack = close)
    FrostedMenuPanel(hazeState = shell.hazeState, onDismiss = close) {
        VIEW_MENU_ORDER.forEach { option ->
            FrostedMenuRow(
                label = when (option) {
                    LibraryViewType.GRID -> stringResource(R.string.view_auto)
                    LibraryViewType.LIST -> stringResource(R.string.view_list)
                    else -> stringResource(R.string.view_columns, option.columns ?: 0)
                },
                checked = option == choice.selected,
                onClick = {
                    choice.select(option)
                    close()
                },
                icon = option.icon(),
            )
        }
    }
}

private val VIEW_MENU_ORDER =
    listOf(LibraryViewType.GRID, LibraryViewType.LIST) + LibraryViewType.entries.filter { (it.columns ?: 0) > 1 }
