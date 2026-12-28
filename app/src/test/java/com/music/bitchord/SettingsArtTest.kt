package com.music.bitchord

import com.music.bitchord.ui.screens.lap
import com.music.bitchord.ui.screens.swing
import org.junit.Assert.assertEquals
import org.junit.Test

/** The two movements every drawing of the Settings cards is made of. */
class SettingsArtTest {

    @Test
    fun `a swing goes there and comes back`() {
        assertEquals(0f, swing(0f, 3f), 1e-4f)
        assertEquals(.5f, swing(1.5f, 3f), 1e-4f)
        assertEquals(1f, swing(3f, 3f), 1e-4f)
        assertEquals(0f, swing(6f, 3f), 1e-4f)
    }

    @Test
    fun `a lap starts over, also before the first one`() {
        assertEquals(.25f, lap(2f, 8f), 1e-4f)
        assertEquals(0f, lap(8f, 8f), 1e-4f)
        assertEquals(.75f, lap(-2f, 8f), 1e-4f)
    }
}
