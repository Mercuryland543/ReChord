package com.music.bitchord.ui.components.motion

import androidx.compose.ui.geometry.Size
import com.music.bitchord.data.settings.EffectStrength
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverMovementTest {

    @Test
    fun aCardInTheMiddleIsLeftAlone() {
        val across = acrossRow(centre = 200f, size = 100f, row = 400f)
        EffectStrength.entries.forEach {
            assertEquals(1f, depthScale(across, it))
            assertEquals(0f, abs(depthSlide(across, it)))
        }
    }

    @Test
    fun theTwoEndsOfARowMirrorEachOther() {
        val left = acrossRow(centre = 50f, size = 100f, row = 400f)
        val right = acrossRow(centre = 350f, size = 100f, row = 400f)
        assertEquals(left, -right)
        assertEquals(-1f, acrossRow(centre = -400f, size = 100f, row = 400f))
    }

    @Test
    fun strongerGoesFurther() {
        val scales = EffectStrength.entries.map { depthScale(1f, it) }
        assertEquals(scales.sortedDescending(), scales)
        assertTrue(scales.last() > 0.5f)
    }

    @Test
    fun aPictureInsideThePageIsNotTouched() {
        // At rest against the very edge, and in the middle.
        assertEquals(0f, pastEdge(centre = 50f, size = 100f, start = 0f, end = 400f))
        assertEquals(0f, pastEdge(centre = 200f, size = 100f, start = 0f, end = 400f))
        assertTrue(pastEdge(centre = 30f, size = 100f, start = 0f, end = 400f) > 0f)
        assertEquals(1f, pastEdge(centre = 440f, size = 100f, start = 0f, end = 400f))
    }

    @Test
    fun coversWaitTheirTurnButNeverLong() {
        var now = 1_000L
        val page = RevealPage { now }
        assertEquals(listOf(0L, 45L, 90L), List(3) { page.turn() })
        repeat(20) { assertTrue(page.turn() <= 240L) }
        now += 2_000L
        assertEquals(0L, page.turn())
    }

    @Test
    fun onlyTheCardsARowOpensWithComeUp() {
        var now = 1_000L
        val page = RevealPage { now }
        val seen = ShelfSeen(false)
        val opening = ShelfOpening(page, seen)
        // Prepared well before it is shown, which must not use it up.
        now += 5_000L
        assertTrue(opening.claims())
        opening.turn()
        assertTrue(opening.claims())
        now += 400L
        assertFalse(opening.claims())
        // Scrolled away and back.
        assertFalse(ShelfOpening(page, seen).claims())
    }

    @Test
    fun aGridComesUpOnceOnTheWayDown() {
        var now = 1_000L
        val grid = GridReveal(RevealPage { now })
        assertTrue(grid.claims(0, view = 2))
        grid.seen(5)
        assertFalse(grid.claims(5, view = 2))
        assertTrue(grid.claims(6, view = 2))
        // A pinch to another view moves the covers itself.
        assertFalse(grid.claims(6, view = 4))
        now += 1_000L
        assertTrue(grid.claims(6, view = 4))
    }

    @Test
    fun aCoverIsCroppedRatherThanStretched() {
        val wide = cropTo(100, 100, Size(200f, 100f))
        assertEquals(Size(100f, 50f), wide.size)
        assertEquals(25f, wide.top)
        assertEquals(Size(100f, 100f), cropTo(100, 100, Size(400f, 400f)).size)
    }
}
