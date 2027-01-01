package com.music.bitchord.playback

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.EqualizerMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.Serializable

/** Everything the equaliser screen can change, as one value: for every song, or for a single one. */
@Serializable
data class SoundProfile(
    val equalizerOn: Boolean = false,
    val mode: EqualizerMode = EqualizerMode.DYNAMIC,
    val toneX: Int = 0,
    val toneY: Int = 0,
    val focused: Boolean = false,
    val balance: Float = 0f,
    val bands: List<Float> = EqualizerPreset.FLAT.bands,
    val preampDb: Float = 0f,
    val autoPreamp: Boolean = true,
    val limiter: Boolean = true,
    /** The imported parametric profile in use, from the one list every song shares. */
    val peqId: String? = null,
    val effects: SoundEffects = SoundEffects(),
) {
    val preset: EqualizerPreset get() = EqualizerPreset.matching(bands)

    val peqProfile: PeqProfile?
        get() = AppSettings.equalizerPeqProfiles.value.let { all -> all.firstOrNull { it.id == peqId } ?: all.firstOrNull() }

    fun withPreset(preset: EqualizerPreset): SoundProfile =
        if (preset == EqualizerPreset.CUSTOM) this else copy(bands = preset.bands, preampDb = 0f)

    fun withPreset(preset: CustomEqualizerPreset): SoundProfile =
        copy(bands = preset.bandsDb, preampDb = preset.preampDb)

    /** The filters this asks for, whether or not the equaliser is switched on. */
    fun curve(): EqCurve = when (mode) {
        EqualizerMode.DYNAMIC -> toneCurve(x = toneX, y = toneY, focused = focused)
        EqualizerMode.MANUAL -> manualCurve(bandsDb = bands, manualPreampDb = preampDb, autoPreamp = autoPreamp)
        EqualizerMode.PARAMETRIC -> parametricCurve(profile = peqProfile, autoPreamp = autoPreamp)
    }
}

/** Whose sound is being looked at or changed. */
sealed interface SoundTarget {
    /** Every song on every output, unless one has its own. */
    data object General : SoundTarget
    data class Device(val device: SoundDevice) : SoundTarget
    data class Song(val id: String) : SoundTarget
}

/**
 * Which [SoundProfile] a song is heard with.
 *
 * The one for every song lives in the equaliser's own settings, where it always has. A song or an
 * output given its own keeps a complete copy, so a later change to the general one leaves it alone.
 *
 * A song's own comes before its output's, except on an output set to [DeviceSound.original]: that one
 * plays everything untouched.
 */
object SoundProfiles {

    private val UNTOUCHED = SoundProfile()

    private val _device = MutableStateFlow<SoundDevice?>(null)

    /** The output being played through, published by the output router; null when it has no identity to remember. */
    val device: StateFlow<SoundDevice?> = _device.asStateFlow()

    fun onOutput(device: SoundDevice?) {
        _device.value = device
    }

    /** Whether the current output plays everything untouched. */
    fun isOriginal(): Boolean = deviceSoundNow()?.original == true

    /** The correction that plays on the current output, or null when there is none. */
    fun headphonesNow(): HeadphoneCorrection? = activeHeadphones(deviceSoundNow())

    fun activeHeadphones(device: DeviceSound?): HeadphoneCorrection? =
        device?.takeIf { !it.original }?.headphones?.takeIf { it.enabled }

    private val _comparing = MutableStateFlow(false)

    /** Whether the listener is holding the button that plays the music without the equaliser. Never saved. */
    val comparing: StateFlow<Boolean> = _comparing.asStateFlow()

    fun setComparing(on: Boolean) {
        _comparing.value = on
    }

    private fun deviceSoundNow(): DeviceSound? = _device.value?.let { AppSettings.deviceSounds.value[it.key] }

    /** The rule above, on values, for whoever has them at hand. */
    fun resolve(own: SoundProfile?, device: DeviceSound?, general: SoundProfile): SoundProfile = when {
        device?.original == true -> UNTOUCHED
        else -> own ?: device?.profile ?: general
    }

    private val _playingId = MutableStateFlow<String?>(null)

    /** The song the listener is hearing, published by the playback service. */
    val playingId: StateFlow<String?> = _playingId.asStateFlow()

    /** The profile for every song that has none of its own. */
    val general: Flow<SoundProfile> = combine<Any?, SoundProfile>(
        AppSettings.equalizerEnabled,
        AppSettings.equalizerMode,
        AppSettings.equalizerToneX,
        AppSettings.equalizerToneY,
        AppSettings.equalizerFocused,
        AppSettings.equalizerBalance,
        AppSettings.equalizerBands,
        AppSettings.equalizerPreampDb,
        AppSettings.equalizerAutoPreamp,
        AppSettings.equalizerLimiter,
        AppSettings.equalizerActivePeqId,
        AppSettings.spatialAudio,
        AppSettings.soundEffects,
    ) { generalNow() }.distinctUntilChanged()

    fun generalNow() = SoundProfile(
        equalizerOn = AppSettings.equalizerEnabled.value,
        mode = AppSettings.equalizerMode.value,
        toneX = AppSettings.equalizerToneX.value,
        toneY = AppSettings.equalizerToneY.value,
        focused = AppSettings.equalizerFocused.value,
        balance = AppSettings.equalizerBalance.value,
        bands = AppSettings.equalizerBands.value,
        preampDb = AppSettings.equalizerPreampDb.value,
        autoPreamp = AppSettings.equalizerAutoPreamp.value,
        limiter = AppSettings.equalizerLimiter.value,
        peqId = AppSettings.equalizerActivePeqId.value,
        effects = AppSettings.soundEffects.value.with(SoundEffect.SURROUND, AppSettings.spatialAudio.value),
    )

    fun profileFor(mediaId: String?): SoundProfile =
        resolve(mediaId?.let { AppSettings.songSounds.value[it] }, deviceSoundNow(), generalNow())

    /** Where the sound [mediaId] is heard with comes from. */
    fun sourceOf(mediaId: String?): SoundTarget {
        val output = _device.value
        val saved = deviceSoundNow()
        return when {
            output != null && saved?.original == true -> SoundTarget.Device(output)
            mediaId != null && mediaId in AppSettings.songSounds.value -> SoundTarget.Song(mediaId)
            output != null && saved?.profile != null -> SoundTarget.Device(output)
            else -> SoundTarget.General
        }
    }

    fun onPlaying(mediaId: String?) {
        _playingId.value = mediaId
    }

    /**
     * Changes the sound of [target], giving it one of its own if it had none. It starts from what was
     * being heard: the general sound, or for a song the output's.
     */
    fun edit(target: SoundTarget, change: (SoundProfile) -> SoundProfile) = when (target) {
        SoundTarget.General -> saveGeneral(change(generalNow()))
        is SoundTarget.Song -> AppSettings.updateSongSounds {
            it + (target.id to change(it[target.id] ?: deviceSoundNow()?.profile ?: generalNow()))
        }
        is SoundTarget.Device -> editDevice(target.device) { it.copy(profile = change(it.profile ?: generalNow())) }
    }

    /** Has [device] play everything untouched, or go back to the sound it had before. */
    fun setOriginal(device: SoundDevice, on: Boolean) = editDevice(device) { it.copy(original = on) }

    /** Corrects the headphones on [device], or leaves them as they are with null. */
    fun setHeadphones(device: SoundDevice, correction: HeadphoneCorrection?) =
        editDevice(device) { it.copy(headphones = correction) }

    private fun editDevice(device: SoundDevice, change: (DeviceSound) -> DeviceSound) =
        AppSettings.updateDeviceSounds { all ->
            val next = change(all[device.key] ?: DeviceSound())
            if (next == DeviceSound()) all - device.key else all + (device.key to next)
        }

    /** Sends [target] back to the general sound. */
    fun clear(target: SoundTarget) = when (target) {
        SoundTarget.General -> Unit
        is SoundTarget.Song -> AppSettings.updateSongSounds { it - target.id }
        is SoundTarget.Device -> editDevice(target.device) { DeviceSound(headphones = it.headphones) }
    }

    /** Whether any song at all may be played through the equaliser or an effect on the current output. */
    fun mayProcess(): Boolean {
        val saved = deviceSoundNow()
        if (saved?.original == true) return false
        val base = saved?.profile ?: generalNow()
        return headphonesNow() != null || base.equalizerOn || base.effects.isActive || AppSettings.songSounds.value.isNotEmpty()
    }

    private fun saveGeneral(next: SoundProfile) {
        val now = generalNow()
        if (next.equalizerOn != now.equalizerOn) AppSettings.setEqualizerEnabled(next.equalizerOn)
        if (next.mode != now.mode) AppSettings.setEqualizerMode(next.mode)
        if (next.toneX != now.toneX || next.toneY != now.toneY) AppSettings.setEqualizerTone(next.toneX, next.toneY)
        if (next.focused != now.focused) AppSettings.setEqualizerFocused(next.focused)
        if (next.balance != now.balance) AppSettings.setEqualizerBalance(next.balance)
        if (next.preampDb != now.preampDb) AppSettings.setEqualizerPreampDb(next.preampDb)
        if (next.bands != now.bands) AppSettings.setEqualizerBands(next.bands)
        if (next.autoPreamp != now.autoPreamp) AppSettings.setEqualizerAutoPreamp(next.autoPreamp)
        if (next.limiter != now.limiter) AppSettings.setEqualizerLimiter(next.limiter)
        if (next.peqId != now.peqId) AppSettings.setActivePeqProfile(next.peqId)
        if (next.effects != now.effects) {
            // The widening has had a switch of its own in Settings all along; that one stays the only record of it.
            val surround = next.effects.isOn(SoundEffect.SURROUND)
            if (surround != AppSettings.spatialAudio.value) AppSettings.setSpatialAudio(surround)
            AppSettings.setSoundEffects(next.effects.with(SoundEffect.SURROUND, false))
        }
    }
}
