package com.music.bitchord.ui.components.pinch

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.ui.components.largeRowCredit
import com.music.bitchord.ui.components.largeRowSpecs
import com.music.bitchord.ui.components.libraryGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinchGeometryTest {

    @Test
    fun aPinchGoesThroughEveryViewInOrderAndStopsAtTheEnds() {
        val seen = generateSequence(LibraryViewType.LIST_LARGE) { libraryGrid(360.dp, it).pinchedTo(larger = false) }.toList()
        assertEquals(PINCH_LADDER, seen)
        val back = generateSequence(LibraryViewType.GRID_6) { libraryGrid(360.dp, it).pinchedTo(larger = true) }.toList()
        assertEquals(PINCH_LADDER.reversed(), back)
    }

    @Test
    fun autoCountsAsTheColumnsItCameOutAt() {
        val auto = libraryGrid(360.dp, LibraryViewType.GRID)
        assertEquals(LibraryViewType.GRID_3, auto.pinchedTo(larger = false))
        assertEquals(LibraryViewType.LIST, auto.pinchedTo(larger = true))
    }

    @Test
    fun fingersThatOnlyRestDoNotPinch() {
        assertNull(pinchDirection(1.03f))
        assertNull(pinchDirection(0.97f))
        assertEquals(true, pinchDirection(1.2f))
        assertEquals(false, pinchDirection(0.8f))
        assertEquals(0f, pinchFraction(0.8f, larger = true))
        assertEquals(1f, pinchFraction(2f, larger = true))
        assertEquals(1f, pinchFraction(0.5f, larger = false))
    }

    @Test
    fun itemsOffScreenAreWhereTheGridWouldPutThem() {
        val size = 100f
        fun cell(index: Int) = Rect(Offset(index % 3 * 110f, index / 3 * 150f), androidx.compose.ui.geometry.Size(size, size))
        val lattice = CoverLattice.of((3..8).associateWith(::cell), columns = 3, near = 4, rowHeight = 0f)!!
        listOf(0, 2, 5, 13).forEach { assertEquals(cell(it), lattice.coverAt(it)) }
        assertNull(CoverLattice.of(emptyMap(), columns = 3, near = 0, rowHeight = 0f))
    }

    @Test
    fun textKeepsToTheEdgeOfItsCover() {
        val row = Rect(0f, 0f, 300f, 60f)
        val cover = Rect(10f, 5f, 60f, 55f)
        // Beside it in a list: pushed right by what the cover grew, and kept level with it.
        assertEquals(Offset(50f, 25f), restAt(row, cover, Rect(10f, 5f, 110f, 105f)))
        // Below it in a grid.
        assertEquals(Offset(0f, 50f), restAt(Rect(0f, 0f, 60f, 100f), Rect(5f, 5f, 55f, 55f), Rect(5f, 5f, 105f, 105f)))
    }

    @Test
    fun aLargeRowSaysOnlyWhatIsKnown() {
        val song = Song("v", "NDA", "Billie Eilish", null, durationText = "3:16", albumName = "Happier Than Ever", localFormat = "flac")
        assertEquals("Billie Eilish - Happier Than Ever", largeRowCredit(song))
        assertEquals(listOf("3:16", "FLAC", "24-bit"), largeRowSpecs(song, "24-bit"))
        val online = Song("v", "NDA", "Billie Eilish", null)
        assertEquals("Billie Eilish", largeRowCredit(online))
        assertEquals(emptyList<String>(), largeRowSpecs(online, null))
    }
}
