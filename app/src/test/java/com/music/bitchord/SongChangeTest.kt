package com.music.bitchord

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.SongChange
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The single choice of how songs follow each other, over the two settings it is stored as. */
class SongChangeTest {

    private val prefsField = AppSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }
    private val previousPrefs = runCatching { prefsField.get(AppSettings) }.getOrNull()
    private val authField = AppSettings::class.java.getDeclaredField("authStore").apply { isAccessible = true }
    private val previousAuth = authField.get(AppSettings)
    private val prefs = MemoryPrefs()

    @Before
    fun setUp() {
        prefsField.set(AppSettings, prefs)
        authField.set(AppSettings, emptyAuthStore())
        AppSettings.reload()
    }

    @After
    fun tearDown() {
        prefs.edit().clear().apply()
        AppSettings.reload()
        prefsField.set(AppSettings, previousPrefs)
        authField.set(AppSettings, previousAuth)
    }

    private fun saved(smartFade: Boolean, seconds: Int) {
        AppSettings.setSmartFadeEnabled(smartFade)
        AppSettings.setCrossfadeSeconds(seconds)
    }

    private fun current() = SongChange.of(AppSettings.smartFadeEnabled.value, AppSettings.crossfadeSeconds.value)

    @Test
    fun `what was saved before reads as the choice it amounted to`() {
        assertEquals(SongChange.NORMAL, SongChange.of(smartFade = false, crossfadeSeconds = 0))
        assertEquals(SongChange.CROSSFADE, SongChange.of(smartFade = false, crossfadeSeconds = 7))
        assertEquals(SongChange.DJ_MIX, SongChange.of(smartFade = true, crossfadeSeconds = 0))
        assertEquals(SongChange.DJ_MIX, SongChange.of(smartFade = true, crossfadeSeconds = 7))
    }

    @Test
    fun `every choice reads back as itself from every other`() {
        for (from in SongChange.entries) for (to in SongChange.entries) {
            AppSettings.setSongChange(from)
            AppSettings.setSongChange(to)
            assertEquals("$from to $to", to, current())
        }
    }

    @Test
    fun `the crossfade length comes back after normal`() {
        saved(smartFade = false, seconds = 9)

        AppSettings.setSongChange(SongChange.NORMAL)
        assertEquals(0, AppSettings.crossfadeSeconds.value)
        AppSettings.setSongChange(SongChange.CROSSFADE)

        assertEquals(9, AppSettings.crossfadeSeconds.value)
    }

    @Test
    fun `mixing keeps the crossfade length it falls back to`() {
        saved(smartFade = false, seconds = 9)

        AppSettings.setSongChange(SongChange.DJ_MIX)
        assertEquals(9, AppSettings.crossfadeSeconds.value)
        AppSettings.setSongChange(SongChange.CROSSFADE)

        assertEquals(9, AppSettings.crossfadeSeconds.value)
    }

    @Test
    fun `a crossfade never chosen before gets a length`() {
        saved(smartFade = true, seconds = 0)

        AppSettings.setSongChange(SongChange.CROSSFADE)

        assertEquals(SongChange.DEFAULT_SECONDS, AppSettings.crossfadeSeconds.value)
    }

    @Test
    fun `the cover switch moves both players at once`() {
        AppSettings.setAutoMixArtTransition(true)
        AppSettings.setAutoMixMiniPlayerTransition(false)

        AppSettings.setAutoMixCoverTransitions(true)
        assertTrue(AppSettings.autoMixArtwork.value.let { it.artTransition && it.miniPlayerTransition })

        AppSettings.setAutoMixCoverTransitions(false)
        assertFalse(AppSettings.autoMixArtwork.value.let { it.artTransition || it.miniPlayerTransition })
    }
}
