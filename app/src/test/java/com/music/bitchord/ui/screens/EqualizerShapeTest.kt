package com.music.bitchord.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerShapeTest {

    @Test
    fun `a finger and the point it moves agree`() {
        for (db in listOf(-12f, -3.5f, 0f, 7f, 12f)) {
            assertEquals(db, yToGain(gainToY(db, 440f, 32f, 12f), 440f, 32f, 12f), 0.001f)
        }
        assertEquals(12f, yToGain(-500f, 440f, 32f, 12f), 0f)
        assertEquals(-12f, yToGain(5_000f, 440f, 32f, 12f), 0f)
    }

    @Test
    fun `every place across belongs to a band`() {
        assertEquals(0, bandAt(-5f, 1_200f, 12))
        assertEquals(0, bandAt(99f, 1_200f, 12))
        assertEquals(1, bandAt(101f, 1_200f, 12))
        assertEquals(11, bandAt(1_200f, 1_200f, 12))
        assertEquals(0, bandAt(10f, 0f, 12))
    }

    @Test
    fun `the line passes through every band and never overshoots between them`() {
        val bands = listOf(0f, 12f, 12f, -12f, 3f, 4f, 9f, 0f)
        bands.forEachIndexed { i, db -> assertEquals(db, smoothBands(bands, i.toFloat()), 0.001f) }
        for (i in 0 until bands.lastIndex) {
            val low = minOf(bands[i], bands[i + 1]) - 0.001f
            val high = maxOf(bands[i], bands[i + 1]) + 0.001f
            for (t in 0..20) assertTrue(smoothBands(bands, i + t / 20f) in low..high)
        }
        assertEquals(0f, smoothBands(bands, -1f), 0f)
        assertEquals(0f, smoothBands(bands, 99f), 0f)
    }
}
