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

/**
 * Which [SoundProfile] a song is heard with.
 *
 * The one for every song lives in the equaliser's own settings, where it always has. A song given its
 * own keeps a complete copy, by media id, so a later change to the general one leaves it alone.
 */
object SoundProfiles {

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
        mediaId?.let { AppSettings.songSounds.value[it] } ?: generalNow()

    fun onPlaying(mediaId: String?) {
        _playingId.value = mediaId
    }

    /** Changes [songId]'s own sound, giving it one if it had none, or the general one when null. */
    fun edit(songId: String?, change: (SoundProfile) -> SoundProfile) {
        if (songId == null) {
            saveGeneral(change(generalNow()))
        } else {
            AppSettings.updateSongSounds { it + (songId to change(it[songId] ?: generalNow())) }
        }
    }

    /** Sends [songId] back to the general sound. */
    fun clear(songId: String) = AppSettings.updateSongSounds { it - songId }

    /** Whether any song at all may be played through the equaliser or an effect. */
    fun mayProcess(): Boolean =
        AppSettings.equalizerEnabled.value || AppSettings.spatialAudio.value ||
            AppSettings.soundEffects.value.isActive || AppSettings.songSounds.value.isNotEmpty()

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
