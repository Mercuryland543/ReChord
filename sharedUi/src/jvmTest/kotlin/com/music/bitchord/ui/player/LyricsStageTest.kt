package com.music.bitchord.ui.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsStageTest {

    @Test
    fun blurRunsFromNoneToItsFullWidth() {
        assertEquals(0.dp, lyricsBackdropRadius(0))
        assertEquals(60.dp, lyricsBackdropRadius(100))
        assertEquals(lyricsBackdropRadius(100), lyricsBackdropRadius(140))
        assertEquals(lyricsBackdropRadius(0), lyricsBackdropRadius(-5))
        val steps = (0..100).map { lyricsBackdropRadius(it) }
        assertTrue(steps.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun whiteCoversAreDimmedMoreThanDarkOnes() {
        val white = averageLuminance(IntArray(16) { 0xFFFFFFFF.toInt() })
        val black = averageLuminance(IntArray(16) { 0xFF000000.toInt() })
        assertEquals(1f, white, 0.001f)
        assertEquals(0f, black, 0.001f)
        assertTrue(lyricsBackdropDim(white) > lyricsBackdropDim(black))
        // White words on a white cover keep at least 4.5:1, once it is dimmed.
        val seen = 1.0 - lyricsBackdropDim(white)
        val linear = Math.pow((seen + 0.055) / 1.055, 2.4)
        assertTrue(1.05 / (linear + 0.05) >= 4.5)
    }
}
