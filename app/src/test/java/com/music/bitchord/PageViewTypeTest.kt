package com.music.bitchord

import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.ui.app.resolveDetailTopBarFlags
import com.music.bitchord.ui.app.viewKeyFor
import com.music.bitchord.ui.components.libraryGrid
import com.music.bitchord.ui.navigation.AppRoute
import com.music.bitchord.ui.screens.ARTIST_ALL_SONGS_SHELF_ID
import com.music.bitchord.ui.screens.ARTIST_SHELF_VIEW
import com.music.bitchord.ui.screens.SONG_LISTS_VIEW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageViewTypeTest {

    private fun page(browseId: String, type: BrowseType) =
        DetailPage(browseId = browseId, title = "Page", subtitle = "", thumbnailUrl = null, songs = UiState.Loading, type = type)

    @Test
    fun aChosenColumnCountHoldsAtAnyWidth() {
        LibraryViewType.entries.filter { it.columns != null }.forEach { view ->
            listOf(328.dp, 380.dp, 900.dp).forEach { width ->
                assertEquals(view.columns, libraryGrid(width, view).columns)
            }
        }
        assertFalse(libraryGrid(380.dp, LibraryViewType.LIST).isGrid)
        assertEquals(380f, libraryGrid(380.dp, LibraryViewType.LIST).cardWidth.value, 0.01f)
    }

    @Test
    fun autoStillFitsTheWidth() {
        assertEquals(2, libraryGrid(380.dp).columns)
        assertEquals(5, libraryGrid(1200.dp).columns)
    }

    @Test
    fun onlyNarrowCardsAreDense() {
        assertFalse(libraryGrid(380.dp, LibraryViewType.LIST).dense)
        assertFalse(libraryGrid(380.dp, LibraryViewType.GRID_3).dense)
        assertTrue(libraryGrid(380.dp, LibraryViewType.GRID_4).dense)
        assertFalse(libraryGrid(900.dp, LibraryViewType.GRID_6).dense)
        assertFalse(libraryGrid(340.dp, LibraryViewType.LIST).coverOnly)
        assertFalse(libraryGrid(340.dp, LibraryViewType.GRID_4).coverOnly)
        assertTrue(libraryGrid(340.dp, LibraryViewType.GRID_6).coverOnly)
    }

    @Test
    fun choicesSurviveARoundTripAndUnknownOnesAreDropped() {
        val saved = mapOf(SONG_LISTS_VIEW to LibraryViewType.GRID_4, "library:Albums" to LibraryViewType.LIST)
        assertEquals(saved, AppSettings.parsePageViewTypes(AppSettings.serializePageViewTypes(saved)))
        assertEquals(emptyMap<String, LibraryViewType>(), AppSettings.parsePageViewTypes("""{"songs":"GRID_9"}"""))
        assertEquals(emptyMap<String, LibraryViewType>(), AppSettings.parsePageViewTypes("not json"))
        assertEquals(emptyMap<String, LibraryViewType>(), AppSettings.parsePageViewTypes(null))
    }

    @Test
    fun eachKindOfPageKeepsItsOwnChoice() {
        val albums = HomeShelf("Albums", emptyList())
        assertEquals("library:Albums", viewKeyFor(AppRoute.LibraryShowAll(albums), null, null))
        assertEquals(SONG_LISTS_VIEW, viewKeyFor(AppRoute.History, null, null))
        assertEquals(SONG_LISTS_VIEW, viewKeyFor(null, null, page("VLPL1", BrowseType.PLAYLIST)))
        val artist = page("UC1", BrowseType.ARTIST)
        assertEquals(ARTIST_SHELF_VIEW, viewKeyFor(null, albums, artist))
        assertEquals(
            SONG_LISTS_VIEW,
            viewKeyFor(null, HomeShelf("Songs", emptyList(), moreBrowseId = ARTIST_ALL_SONGS_SHELF_ID), artist),
        )
    }

    @Test
    fun albumsArtistsAndOtherPagesOfferNone() {
        assertNull(viewKeyFor(null, null, page("MPREb1", BrowseType.ALBUM)))
        assertNull(viewKeyFor(null, null, page("UC1", BrowseType.ARTIST)))
        assertNull(viewKeyFor(null, null, page("local:downloads", BrowseType.PLAYLIST)))
        assertNull(viewKeyFor(AppRoute.Settings, null, null))
        assertNull(viewKeyFor(null, null, null))
    }

    @Test
    fun theViewButtonWaitsForSomethingToShow() {
        fun flags(songs: Boolean, choice: Boolean) = resolveDetailTopBarFlags(
            isLibraryShowAll = false,
            libraryShowAllHasItems = false,
            hasActiveArtistShelf = false,
            activeArtistShelfHasItems = false,
            isReleaseDetail = true,
            isLocalDetail = false,
            isLocalArtistDetail = false,
            hasActiveLocalPage = true,
            releaseHasSongs = songs,
            isOnlineArtistChannel = false,
            showLibraryHistory = false,
            showHomeUpdate = false,
            hasViewChoice = choice,
        )
        assertTrue(flags(songs = true, choice = true).showView)
        assertFalse(flags(songs = false, choice = true).showView)
        assertFalse(flags(songs = true, choice = false).showView)
    }
}
