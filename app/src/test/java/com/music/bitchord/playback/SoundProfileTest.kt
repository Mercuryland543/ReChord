package com.music.bitchord.playback

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.EqualizerMode
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundProfileTest {

    @After
    fun tearDown() {
        AppSettings.updateSongSounds { emptyMap() }
        AppSettings.updateDeviceSounds { emptyMap() }
        SoundProfiles.onOutput(null)
        AppSettings.equalizerToneX.value = 0
    }

    @Test
    fun `a song keeps its own sound while the general one changes`() {
        SoundProfiles.edit(SoundTarget.Song("a")) { it.copy(equalizerOn = true, toneX = 3) }
        AppSettings.equalizerToneX.value = -2

        assertEquals(3, SoundProfiles.profileFor("a").toneX)
        assertEquals(-2, SoundProfiles.profileFor("b").toneX)
        assertEquals(-2, SoundProfiles.profileFor(null).toneX)

        SoundProfiles.clear(SoundTarget.Song("a"))
        assertEquals(-2, SoundProfiles.profileFor("a").toneX)
    }

    @Test
    fun `a song's first change starts from the general sound`() {
        AppSettings.equalizerToneX.value = 4
        SoundProfiles.edit(SoundTarget.Song("a")) { it.copy(toneY = 1) }
        assertEquals(4, SoundProfiles.profileFor("a").toneX)
        assertEquals(1, SoundProfiles.profileFor("a").toneY)
    }

    private val earbuds = SoundDevice.of(AudioRouting.Kind.BLUETOOTH, "WF-1000XM5")!!
    private val dac = SoundDevice.of(AudioRouting.Kind.USB, "DAC", usbIds = 1 to 2)!!

    @Test
    fun `each output is heard with its own sound as they are swapped`() {
        SoundProfiles.edit(SoundTarget.Device(earbuds)) { it.copy(equalizerOn = true, toneX = 3) }

        SoundProfiles.onOutput(earbuds)
        assertEquals(3, SoundProfiles.profileFor("a").toneX)
        assertEquals(SoundTarget.Device(earbuds), SoundProfiles.sourceOf("a"))
        SoundProfiles.onOutput(dac)
        assertEquals(0, SoundProfiles.profileFor("a").toneX)
        assertEquals(SoundTarget.General, SoundProfiles.sourceOf("a"))
        SoundProfiles.onOutput(null)
        assertEquals(0, SoundProfiles.profileFor("a").toneX)
    }

    @Test
    fun `a song's own sound comes before its output's, but not on an untouched one`() {
        SoundProfiles.edit(SoundTarget.Device(earbuds)) { it.copy(toneX = 3) }
        SoundProfiles.edit(SoundTarget.Song("a")) { it.copy(equalizerOn = true, toneX = 5) }
        SoundProfiles.setOriginal(dac, true)

        SoundProfiles.onOutput(earbuds)
        assertEquals(5, SoundProfiles.profileFor("a").toneX)
        assertEquals(3, SoundProfiles.profileFor("b").toneX)
        assertTrue(SoundProfiles.mayProcess())

        SoundProfiles.onOutput(dac)
        assertEquals(SoundProfile(), SoundProfiles.profileFor("a"))
        assertEquals(SoundTarget.Device(dac), SoundProfiles.sourceOf("a"))
        assertTrue(SoundProfiles.isOriginal())
        assertFalse(SoundProfiles.mayProcess())
    }

    @Test
    fun `a song's first change starts from its output's sound`() {
        SoundProfiles.onOutput(earbuds)
        SoundProfiles.edit(SoundTarget.Device(earbuds)) { it.copy(toneX = 3) }
        SoundProfiles.edit(SoundTarget.Song("a")) { it.copy(toneY = 1) }
        assertEquals(3, SoundProfiles.profileFor("a").toneX)
        assertEquals(1, SoundProfiles.profileFor("a").toneY)
    }

    @Test
    fun `an output gets its sound back after playing untouched`() {
        SoundProfiles.onOutput(earbuds)
        SoundProfiles.edit(SoundTarget.Device(earbuds)) { it.copy(toneX = 3) }
        SoundProfiles.setOriginal(earbuds, true)
        assertEquals(0, SoundProfiles.profileFor(null).toneX)
        SoundProfiles.setOriginal(earbuds, false)
        assertEquals(3, SoundProfiles.profileFor(null).toneX)
        SoundProfiles.clear(SoundTarget.Device(earbuds))

        // Switching it on and off again leaves nothing behind.
        SoundProfiles.setOriginal(dac, true)
        SoundProfiles.setOriginal(dac, false)
        assertTrue(AppSettings.deviceSounds.value.isEmpty())
    }

    @Test
    fun `an output is recognised again whatever Android calls it`() {
        assertEquals(dac.key, SoundDevice.of(AudioRouting.Kind.USB, "USB-Audio - DAC", usbIds = 1 to 2)?.key)
        assertNotEquals(dac.key, SoundDevice.of(AudioRouting.Kind.USB, "DAC", usbIds = 1 to 3)?.key)
        assertNotEquals(earbuds.key, SoundDevice.of(AudioRouting.Kind.BLUETOOTH, "Speaker")?.key)
        assertNull(SoundDevice.of(AudioRouting.Kind.OTHER, "Car"))
    }

    @Test
    fun `an output's sound survives being saved`() {
        val saved = mapOf(earbuds.key to DeviceSound(SoundProfile(equalizerOn = true, toneX = 2), original = true))
        assertEquals(saved, Json.decodeFromString<Map<String, DeviceSound>>(Json.encodeToString(saved)))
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
