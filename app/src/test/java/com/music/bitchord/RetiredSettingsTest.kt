package com.music.bitchord

import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.NowPlayingLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Settings whose control left the app must not stay stuck on what an older build saved. */
class RetiredSettingsTest {

    private val prefsField = AppSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }
    private val previousPrefs = runCatching { prefsField.get(AppSettings) }.getOrNull()
    private val authField = AppSettings::class.java.getDeclaredField("authStore").apply { isAccessible = true }
    private val previousAuth = authField.get(AppSettings)
    private val prefs = MemoryPrefs()

    @Before
    fun setUp() {
        prefsField.set(AppSettings, prefs)
        authField.set(AppSettings, emptyAuthStore())
    }

    @After
    fun tearDown() {
        prefs.edit().clear().apply()
        AppSettings.reload()
        prefsField.set(AppSettings, previousPrefs)
        authField.set(AppSettings, previousAuth)
    }

    @Test
    fun `loading moves a saved local-only mode and player layout to the ones left`() {
        prefs.edit().putString("app_mode", "LOCAL_ONLY").putString("now_playing_layout", "VINYL").apply()

        AppSettings.reload()

        assertRetired()
    }

    @Test
    fun `an old backup cannot bring them back`() {
        AppSettings.importPrefs(
            mapOf("app_mode" to "LOCAL_ONLY", "now_playing_layout" to "SPEAKER", "show_total_duration" to true),
        )

        assertRetired()
        assertEquals(true, AppSettings.showTotalDuration.value)
    }

    @Test
    fun `the options of each layout stay saved`() {
        prefs.edit().putString("now_playing_layout", "POSTER").putBoolean("poster_visualizer", true).apply()

        AppSettings.reload()

        assertEquals(true, prefs.getBoolean("poster_visualizer", false))
    }

    @Test
    fun `nothing is written where nothing was saved`() {
        AppSettings.reload()

        assertEquals(false, prefs.contains("app_mode"))
        assertEquals(false, prefs.contains("now_playing_layout"))
    }

    /** An [AuthStore] over memory: its constructor needs the device's keystore. */
    private fun emptyAuthStore(): AuthStore {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val store = unsafeClass.getMethod("allocateInstance", Class::class.java)
            .invoke(unsafe, AuthStore::class.java) as AuthStore
        AuthStore::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(store, MemoryPrefs())
        return store
    }

    private fun assertRetired() {
        assertEquals(AppMode.ONLINE_AND_LOCAL, AppSettings.appMode.value)
        assertEquals("ONLINE_AND_LOCAL", prefs.getString("app_mode", null))
        assertEquals(NowPlayingLayout.DEFAULT, AppSettings.nowPlayingLayout.value)
        assertEquals("DEFAULT", prefs.getString("now_playing_layout", null))
    }
}
