package com.music.bitchord.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowPlayerTest {

    private val top = 100f
    private val bottom = 700f

    private fun holds(y: Float, holds: Boolean, x: Float = 6f) = rowHoldsPlayer(
        card = Rect(x, y, x + 348f, y + 74f),
        rootWidth = 360f,
        topLine = top,
        bottomLine = bottom,
        pixelsPerDp = 1f,
        holds = holds,
    )

    @Test
    fun aRowTakesThePlayerOnlyClearOfBothBars() {
        assertTrue(holds(300f, holds = false))
        assertTrue(holds(bottom - 74f, holds = false))
        assertFalse(holds(bottom - 73f, holds = false))
        assertTrue(holds(top - 12f, holds = false))
        assertFalse(holds(top - 13f, holds = false))
    }

    @Test
    fun aRowAtTheEdgeKeepsWhatItHolds() {
        assertTrue(holds(bottom - 74f + 16f, holds = true))
        assertFalse(holds(bottom - 74f + 17f, holds = true))
        assertTrue(holds(top - 44f, holds = true))
        assertFalse(holds(top - 45f, holds = true))
    }

    @Test
    fun aPageSlidingInOrOutHoldsNothing() {
        assertFalse(holds(300f, holds = false, x = 40f))
        assertFalse(holds(300f, holds = true, x = -30f))
    }
}
