package com.music.bitchord.playback

import kotlinx.serialization.Serializable

/**
 * The sound effects offered beside the equaliser, in the order they are listed.
 *
 * [defaultPercent] is the strength an effect starts at the first time it is switched on.
 */
enum class SoundEffect(val defaultPercent: Int) {
    BASS(50),
    REVERB(40),

    /** The app's stereo widening. Its switch for every song is the older "Spatial audio" setting. */
    SURROUND(100),
    ORBIT(50),
    INSTRUMENTAL(100),
    COMPRESSOR(50),
    CROSSFEED(50),
    ECHO(40),
    TUBE(50),
    CHORUS(50),
}

/**
 * Which effects are on and how strong each one is. An effect that is switched off keeps its
 * strength, so switching it back on returns to where the listener left it.
 */
@Serializable
data class SoundEffects(
    val mono: Boolean = false,
    val on: Set<SoundEffect> = emptySet(),
    val percents: Map<SoundEffect, Int> = emptyMap(),
) {
    /** Whether any of this changes the sound. */
    val isActive: Boolean get() = mono || on.isNotEmpty()

    fun isOn(effect: SoundEffect): Boolean = effect in on

    fun percentOf(effect: SoundEffect): Int =
        (percents[effect] ?: effect.defaultPercent).coerceIn(MIN_PERCENT, MAX_PERCENT)

    fun with(effect: SoundEffect, enabled: Boolean): SoundEffects =
        copy(on = if (enabled) on + effect else on - effect)

    /** Setting a strength switches the effect on: it is what the listener is reaching for. */
    fun withPercent(effect: SoundEffect, percent: Int): SoundEffects =
        copy(on = on + effect, percents = percents + (effect to percent.coerceIn(MIN_PERCENT, MAX_PERCENT)))

    companion object {
        const val MIN_PERCENT = 5
        const val MAX_PERCENT = 100
    }
}

/** How long one turn around the head takes in the 8D effect, in seconds: 16 at its slowest, 4 at its fastest. */
fun orbitSeconds(percent: Int): Float = 16f - 12f * (percent.coerceIn(0, 100) / 100f)
