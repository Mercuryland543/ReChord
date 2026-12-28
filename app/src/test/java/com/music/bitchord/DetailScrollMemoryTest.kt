package com.music.bitchord

import com.music.bitchord.data.settings.DetailScrollMemory
import com.music.bitchord.data.settings.ScrollSpot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailScrollMemoryTest {

    @Test
    fun spots_surviveBeingStored() {
        val spots = mapOf(
            "local:group:album:local:all:Live: At The Hall" to ScrollSpot(12, 40),
            "VLPL\"quoted\"" to ScrollSpot(0, 7),
        )
        assertEquals(spots, DetailScrollMemory.decode(DetailScrollMemory.encode(spots)))
    }

    @Test
    fun decode_ignoresWhatItCannotRead() {
        assertTrue(DetailScrollMemory.decode(null).isEmpty())
        assertTrue(DetailScrollMemory.decode("not json").isEmpty())
        assertTrue(DetailScrollMemory.decode("""{"a":{"index":-1,"offset":0}}""").isEmpty())
    }

    @Test
    fun theTop_forgetsThePage() {
        val spots = DetailScrollMemory.withSpot(emptyMap(), "a", ScrollSpot(5, 0))
        assertEquals(ScrollSpot(5, 0), spots["a"])
        assertTrue(DetailScrollMemory.withSpot(spots, "a", DetailScrollMemory.TOP).isEmpty())
    }

    @Test
    fun onlyThePagesUsedLast_areKept() {
        var spots = emptyMap<String, ScrollSpot>()
        repeat(DetailScrollMemory.MAX_PAGES) { spots = DetailScrollMemory.withSpot(spots, "p$it", ScrollSpot(1, 0)) }
        spots = DetailScrollMemory.withSpot(spots, "p0", ScrollSpot(2, 0))
        spots = DetailScrollMemory.withSpot(spots, "new", ScrollSpot(3, 0))
        assertEquals(DetailScrollMemory.MAX_PAGES, spots.size)
        assertEquals(ScrollSpot(2, 0), spots["p0"])
        assertFalse("p1" in spots)
    }
}
