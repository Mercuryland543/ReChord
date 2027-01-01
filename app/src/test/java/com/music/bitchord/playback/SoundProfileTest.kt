package com.music.bitchord.playback

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.EqualizerMode
import com.music.bitchord.playback.audio.SessionDsp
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

    private val correction = HeadphoneCorrection(
        model = "Sony WF-1000XM5",
        source = "oratory1990",
        path = "oratory1990/in-ear/Sony%20WF-1000XM5",
        preampDb = -2.6f,
        bands = listOf(ParametricBand(FilterKind.LOW_SHELF, 105f, 5.4f, 0.7f)),
    )

    @Test
    fun `a headphone correction belongs to its output and no sound replaces it`() {
        SoundProfiles.setHeadphones(earbuds, correction)
        assertNull(SoundProfiles.headphonesNow())

        SoundProfiles.onOutput(earbuds)
        assertEquals(correction, SoundProfiles.headphonesNow())
        assertTrue(SoundProfiles.mayProcess())
        // It is no sound of its own: the output still follows the general one.
        assertEquals(SoundTarget.General, SoundProfiles.sourceOf("a"))
        SoundProfiles.edit(SoundTarget.Song("a")) { it.copy(equalizerOn = true, toneX = 5) }
        SoundProfiles.edit(SoundTarget.Device(earbuds)) { it.copy(toneX = 3) }
        SoundProfiles.clear(SoundTarget.Device(earbuds))
        assertEquals(correction, SoundProfiles.headphonesNow())
        assertEquals(0, SoundProfiles.profileFor("b").toneX)

        SoundProfiles.onOutput(dac)
        assertNull(SoundProfiles.headphonesNow())
    }

    @Test
    fun `a correction stays silent when switched off or on an untouched output`() {
        SoundProfiles.onOutput(earbuds)
        SoundProfiles.setHeadphones(earbuds, correction.copy(enabled = false))
        assertNull(SoundProfiles.headphonesNow())
        SoundProfiles.setHeadphones(earbuds, correction)
        SoundProfiles.setOriginal(earbuds, true)
        assertNull(SoundProfiles.headphonesNow())
        assertFalse(SoundProfiles.mayProcess())
        SoundProfiles.setOriginal(earbuds, false)
        assertEquals(correction, SoundProfiles.headphonesNow())
        SoundProfiles.setHeadphones(earbuds, null)
        assertTrue(AppSettings.deviceSounds.value.isEmpty())
    }

    @Test
    fun `an output saved before corrections existed still loads, and one with a correction survives`() {
        assertEquals(DeviceSound(original = true), Json.decodeFromString<DeviceSound>("""{"original":true}"""))
        val saved = DeviceSound(headphones = correction)
        assertEquals(saved, Json.decodeFromString<DeviceSound>(Json.encodeToString(saved)))
    }

    @Test
    fun `comparing takes the filters away and keeps the level`() {
        val profile = SoundProfile(equalizerOn = true, mode = EqualizerMode.MANUAL, balance = 0.5f)
            .copy(bands = List(EqLayout.MANUAL_COUNT) { -6f })
        val heard = SessionDsp.Sound(profile, correction, comparing = false)
        assertEquals(-2.6f, requireNotNull(heard.headphones).preampDb, 0.01f)

        val plain = SessionDsp.Sound(profile, correction, comparing = true)
        assertNull(plain.headphones)
        assertTrue(plain.equalizerOn)
        assertTrue(plain.curve.gainsDb.all { it == 0f })
        // Six down from the bands, and about two and a half more from the correction.
        assertEquals(-8.5f, plain.curve.preampDb, 1.5f)

        val off = SessionDsp.Sound(SoundProfile(), null, comparing = true)
        assertFalse(off.equalizerOn)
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
