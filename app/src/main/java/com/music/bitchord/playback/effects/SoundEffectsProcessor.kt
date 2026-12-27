package com.music.bitchord.playback.effects

import com.music.bitchord.playback.SoundEffect
import com.music.bitchord.playback.SoundEffects
import com.music.bitchord.playback.audio.AudioBlock
import kotlin.math.abs
import kotlin.math.min

/**
 * The sound effects of one player's DSP chain, on either side of the equaliser.
 *
 * [processSource] runs before it: mono and the voice removal work on the recording as it was mixed,
 * and the equaliser's left/right balance has to come after mono or mono would undo it.
 * [processEffects] runs after it, so an echo repeats what the listener tuned.
 *
 * Switching an effect fades between the sound with it and without it, and its strength glides. With
 * nothing on, both calls return before reading a sample, which keeps the chain bit-exact.
 *
 * Mono and stereo only. A surround track passes through untouched.
 */
class SoundEffectsProcessor {

    /** What the processor is aiming at. Swapped whole, never changed in place. */
    private class Target(effects: SoundEffects) {
        val mono = effects.mono
        val on = BooleanArray(SLOTS) { slot ->
            val effect = SoundEffect.entries[slot]
            // Circling the head is all left against right, which is what mono asks not to have.
            effects.isOn(effect) && !(effects.mono && effect == SoundEffect.ORBIT)
        }
        val level = FloatArray(SLOTS) { effects.percentOf(SoundEffect.entries[it]) / 100f }
    }

    /** A stage with how far it is faded in, and how strong it currently is. */
    private class Slot(val effect: SoundEffect, val stage: EffectStage) {
        var mix = 0f
        var level = 0f
    }

    @Volatile
    private var target = Target(SoundEffects())

    private val source = arrayOf(Slot(SoundEffect.INSTRUMENTAL, InstrumentalStage()))
    private val effects = arrayOf(
        Slot(SoundEffect.BASS, BassStage()),
        Slot(SoundEffect.TUBE, TubeStage()),
        Slot(SoundEffect.COMPRESSOR, CompressorStage()),
        Slot(SoundEffect.CHORUS, ChorusStage()),
        Slot(SoundEffect.ECHO, EchoStage()),
        Slot(SoundEffect.REVERB, ReverbStage()),
        Slot(SoundEffect.CROSSFEED, CrossfeedStage()),
        Slot(SoundEffect.ORBIT, OrbitStage()),
    )
    private var monoMix = 0f

    private var channelCount = 0
    private var sampleRate = 0
    private val left = FloatArray(BLOCK_FRAMES)
    private val right = FloatArray(BLOCK_FRAMES)
    private val dryLeft = FloatArray(BLOCK_FRAMES)
    private val dryRight = FloatArray(BLOCK_FRAMES)

    /**
     * Whether the last block came out altered. Read by [com.music.bitchord.playback.audio.DspChain]
     * on the audio thread to keep the limiter at the end of the chain running.
     */
    var isShaping = false
        private set

    /** Aims the effects. Called from whoever owns the settings, and at a gapless track change. */
    fun setEffects(effects: SoundEffects) {
        target = Target(effects)
    }

    fun configure(sampleRate: Int, channelCount: Int) {
        // The next song in the same format arrives here too, and must not cut the last one's tail.
        if (this.sampleRate == sampleRate && this.channelCount == channelCount) return
        if (this.sampleRate != sampleRate && sampleRate > 0) {
            source.forEach { it.stage.configure(sampleRate) }
            effects.forEach { it.stage.configure(sampleRate) }
        }
        this.sampleRate = sampleRate
        this.channelCount = channelCount
        flush()
    }

    /** Drops every tail and starts at the current settings, with no fade. */
    fun flush() {
        val aim = target
        isShaping = false
        monoMix = if (aim.mono) 1f else 0f
        source.forEach { snap(it, aim) }
        effects.forEach { snap(it, aim) }
    }

    fun reset() {
        flush()
        channelCount = 0
    }

    /** Mono and voice removal, for before the equaliser. */
    fun processSource(block: AudioBlock) {
        val aim = target
        isShaping = false
        if (!canProcess(block)) return
        if (!aim.mono && monoMix == 0f && !anyRunning(source, aim)) return
        isShaping = true
        inBlocks(block) { frames ->
            runStages(source, aim, frames)
            foldToMono(aim, frames)
        }
    }

    /** Everything else, for after the equaliser. */
    fun processEffects(block: AudioBlock) {
        val aim = target
        if (!canProcess(block) || !anyRunning(effects, aim)) return
        isShaping = true
        inBlocks(block) { frames -> runStages(effects, aim, frames) }
    }

    private fun canProcess(block: AudioBlock) =
        block.frameCount > 0 && sampleRate > 0 && channelCount in 1..2 && block.channelCount == channelCount

    private fun anyRunning(slots: Array<Slot>, aim: Target): Boolean {
        for (slot in slots) if (slot.mix > 0f || aim.on[slot.effect.ordinal]) return true
        return false
    }

    private inline fun inBlocks(block: AudioBlock, work: (frames: Int) -> Unit) {
        val samples = block.samples
        val stereo = channelCount == 2
        var start = 0
        while (start < block.frameCount) {
            val frames = min(BLOCK_FRAMES, block.frameCount - start)
            for (i in 0 until frames) {
                val at = (start + i) * channelCount
                left[i] = samples[at]
                right[i] = if (stereo) samples[at + 1] else samples[at]
            }
            work(frames)
            for (i in 0 until frames) {
                val at = (start + i) * channelCount
                if (stereo) {
                    samples[at] = left[i]
                    samples[at + 1] = right[i]
                } else {
                    samples[at] = (left[i] + right[i]) * 0.5f
                }
            }
            start += frames
        }
    }

    private fun runStages(slots: Array<Slot>, aim: Target, frames: Int) {
        for (slot in slots) {
            val on = aim.on[slot.effect.ordinal]
            if (!on && slot.mix == 0f) continue
            val from = slot.mix
            // Coming on from nothing starts at the asked-for strength rather than at the last one.
            val wanted = aim.level[slot.effect.ordinal]
            slot.level = if (from == 0f) wanted else glide(slot.level, wanted)
            slot.mix = glide(from, if (on) 1f else 0f)
            if (from == 1f && slot.mix == 1f) {
                slot.stage.process(left, right, frames, slot.level)
                continue
            }
            left.copyInto(dryLeft, endIndex = frames)
            right.copyInto(dryRight, endIndex = frames)
            slot.stage.process(left, right, frames, slot.level)
            val step = (slot.mix - from) / frames
            var mix = from
            for (i in 0 until frames) {
                mix += step
                left[i] = dryLeft[i] + (left[i] - dryLeft[i]) * mix
                right[i] = dryRight[i] + (right[i] - dryRight[i]) * mix
            }
            if (slot.mix == 0f) slot.stage.clear()
        }
    }

    private fun foldToMono(aim: Target, frames: Int) {
        val from = monoMix
        monoMix = glide(from, if (aim.mono) 1f else 0f)
        if (from == 0f && monoMix == 0f) return
        val step = (monoMix - from) / frames
        var mix = from
        for (i in 0 until frames) {
            mix += step
            val side = (left[i] - right[i]) * 0.5f * mix
            left[i] -= side
            right[i] += side
        }
    }

    private fun snap(slot: Slot, aim: Target) {
        // An idle stage was already cleared as it faded out; its buffers are not worth wiping again.
        if (slot.mix > 0f) slot.stage.clear()
        slot.mix = if (aim.on[slot.effect.ordinal]) 1f else 0f
        slot.level = aim.level[slot.effect.ordinal]
    }

    private fun glide(current: Float, goal: Float): Float {
        val next = current + (goal - current) * GLIDE_RATE
        return if (abs(goal - next) < SETTLED) goal else next
    }

    private companion object {
        val SLOTS = SoundEffect.entries.size

        /** Frames between parameter updates, as in [com.music.bitchord.playback.EqualizerProcessor]. */
        const val BLOCK_FRAMES = 64

        /** Part of the way to the goal covered in each block: about 18 ms to settle most of it. */
        const val GLIDE_RATE = 0.08f

        const val SETTLED = 0.001f
    }
}
