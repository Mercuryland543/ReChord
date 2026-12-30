package com.music.bitchord

import androidx.compose.ui.unit.dp
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.ui.components.libraryGrid
import com.music.bitchord.ui.screens.SONG_LISTS_VIEW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageViewTypeTest {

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
    fun theLargeListIsOneColumnOfItsOwnKind() {
        assertTrue(libraryGrid(380.dp, LibraryViewType.LIST_LARGE).large)
        assertFalse(libraryGrid(380.dp, LibraryViewType.LIST_LARGE).isGrid)
        assertFalse(libraryGrid(380.dp, LibraryViewType.LIST).large)
    }
}
