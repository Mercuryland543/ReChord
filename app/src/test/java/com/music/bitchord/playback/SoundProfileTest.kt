package com.music.bitchord.playback

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.EqualizerMode
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundProfileTest {

    @After
    fun tearDown() {
        AppSettings.updateSongSounds { emptyMap() }
        AppSettings.equalizerToneX.value = 0
    }

    @Test
    fun `a song keeps its own sound while the general one changes`() {
        SoundProfiles.edit("a") { it.copy(equalizerOn = true, toneX = 3) }
        AppSettings.equalizerToneX.value = -2

        assertEquals(3, SoundProfiles.profileFor("a").toneX)
        assertEquals(-2, SoundProfiles.profileFor("b").toneX)
        assertEquals(-2, SoundProfiles.profileFor(null).toneX)

        SoundProfiles.clear("a")
        assertEquals(-2, SoundProfiles.profileFor("a").toneX)
    }

    @Test
    fun `a song's first change starts from the general sound`() {
        AppSettings.equalizerToneX.value = 4
        SoundProfiles.edit("a") { it.copy(toneY = 1) }
        assertEquals(4, SoundProfiles.profileFor("a").toneX)
        assertEquals(1, SoundProfiles.profileFor("a").toneY)
    }

    @Test
    fun `a profile survives being saved`() {
        val profile = SoundProfile(
            equalizerOn = true,
            mode = EqualizerMode.MANUAL,
            effects = SoundEffects(mono = true).withPercent(SoundEffect.ORBIT, 70).withPercent(SoundEffect.ECHO, 30).with(SoundEffect.ECHO, false),
        ).withPreset(EqualizerPreset.ROCK)
        val back = Json.decodeFromString<SoundProfile>(Json.encodeToString(profile))
        assertEquals(profile, back)
        assertEquals(30, back.effects.percentOf(SoundEffect.ECHO))
        assertEquals(EqualizerPreset.ROCK, back.preset)
    }

    @Test
    fun `an exported curve reads back as the same curve`() {
        val curve = SoundProfile(mode = EqualizerMode.MANUAL).withPreset(EqualizerPreset.BASS_BOOST).copy(autoPreamp = true).curve()
        val text = requireNotNull(curve.toEqualizerApoText("Graves"))
        val profile = (PeqProfileParser.parse(text) as PeqParseResult.Success).profiles.single()
        val back = parametricCurve(profile)

        assertEquals("Graves", profile.name)
        assertEquals(curve.preampDb, back.preampDb, 0.051f)
        val used = curve.gainsDb.indices.filter { curve.gainsDb[it] != 0f }
        assertArrayEquals(used.map { curve.gainsDb[it] }.toFloatArray(), back.gainsDb.copyOf(used.size), 0.051f)
        assertEquals(FilterKind.LOW_SHELF, profile.bands.first().kind)
        assertEquals(31f, profile.bands.first().frequencyHz, 0f)
    }

    @Test
    fun `a flat curve has nothing to export`() {
        assertNull(SoundProfile(mode = EqualizerMode.MANUAL).curve().toEqualizerApoText("x"))
    }
}
