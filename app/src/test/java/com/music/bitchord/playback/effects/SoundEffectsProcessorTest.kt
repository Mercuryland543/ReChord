package com.music.bitchord.playback.effects

import com.music.bitchord.playback.FilterKind
import com.music.bitchord.playback.ParametricBand
import com.music.bitchord.playback.PeqProfile
import com.music.bitchord.playback.parametricCurve
import com.music.bitchord.playback.SoundEffect
import com.music.bitchord.playback.SoundEffects
import com.music.bitchord.playback.audio.AudioBlock
import com.music.bitchord.playback.audio.DspChain
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundEffectsProcessorTest {

    private val rate = 44_100

    private fun only(effect: SoundEffect, percent: Int = effect.defaultPercent) =
        SoundEffects().withPercent(effect, percent)

    private fun sine(hz: Double, gain: Float, frame: Int) = (gain * sin(2 * PI * hz * frame / rate)).toFloat()

    /** Runs [seconds] of stereo made by [left] and [right] through both halves of the processor. */
    private fun run(
        effects: SoundEffects,
        seconds: Double = 1.0,
        sampleRate: Int = rate,
        left: (Int) -> Float,
        right: (Int) -> Float,
    ): Pair<FloatArray, FloatArray> {
        val processor = SoundEffectsProcessor()
        processor.setEffects(effects)
        processor.configure(sampleRate, 2)
        val total = (seconds * sampleRate).toInt()
        val outLeft = FloatArray(total)
        val outRight = FloatArray(total)
        val block = AudioBlock(2, 1000)
        var start = 0
        while (start < total) {
            val frames = minOf(1000, total - start)
            block.reset(frames)
            for (i in 0 until frames) {
                block.samples[i * 2] = left(start + i)
                block.samples[i * 2 + 1] = right(start + i)
            }
            processor.processSource(block)
            processor.processEffects(block)
            for (i in 0 until frames) {
                outLeft[start + i] = block.samples[i * 2]
                outRight[start + i] = block.samples[i * 2 + 1]
            }
            start += frames
        }
        return outLeft to outRight
    }

    private fun level(samples: FloatArray, from: Int = samples.size / 2, to: Int = samples.size): Double {
        var sum = 0.0
        for (i in from until to) sum += samples[i].toDouble() * samples[i]
        return sqrt(sum / (to - from))
    }

    @Test
    fun `nothing on leaves every bit alone`() {
        val processor = SoundEffectsProcessor()
        processor.configure(rate, 2)
        val block = AudioBlock(2, 512)
        block.reset(512)
        for (i in 0 until 1024) block.samples[i] = sine(700.0, 0.8f, i)
        val before = block.samples.copyOf()
        processor.processSource(block)
        processor.processEffects(block)
        assertArrayEquals(before, block.samples, 0f)
        assertFalse(processor.isShaping)
    }

    @Test
    fun `switching off returns to bit exact and switching never clicks`() {
        for (effect in SoundEffect.entries - SoundEffect.SURROUND) {
            val processor = SoundEffectsProcessor()
            processor.configure(rate, 2)
            val block = AudioBlock(2, 441)
            var frame = 0
            var last = 0f
            var jump = 0f
            repeat(60) { round ->
                if (round == 10) processor.setEffects(only(effect, 100))
                if (round == 30) processor.setEffects(SoundEffects())
                block.reset(441)
                val dry = FloatArray(882) { sine(200.0, 0.3f, frame + it / 2) }
                dry.copyInto(block.samples)
                processor.processSource(block)
                processor.processEffects(block)
                for (i in 0 until 441) {
                    jump = maxOf(jump, abs(block.samples[i * 2] - last))
                    last = block.samples[i * 2]
                }
                frame += 441
                if (round == 59) {
                    assertFalse("$effect still running", processor.isShaping)
                    assertArrayEquals("$effect", dry, block.samples.copyOf(882), 0f)
                }
            }
            // The sine itself moves 0.0085 per sample.
            assertTrue("$effect jumped by $jump", jump < 0.06f)
        }
    }

    @Test
    fun `every effect stays finite and at a sensible volume at every sample rate`() {
        for (effect in SoundEffect.entries - SoundEffect.SURROUND) for (sampleRate in listOf(44_100, 192_000)) {
            for (percent in listOf(5, 50, 100)) {
                val tone = { i: Int -> (0.25 * sin(2 * PI * 300 * i / sampleRate) + 0.15 * sin(2 * PI * 2_500 * i / sampleRate)).toFloat() }
                val other = { i: Int -> (0.25 * sin(2 * PI * 440 * i / sampleRate)).toFloat() }
                val (left, right) = run(only(effect, percent), 1.0, sampleRate, tone, other)
                assertTrue("$effect", left.all { it.isFinite() } && right.all { it.isFinite() })
                val before = level(FloatArray(sampleRate) { tone(it) }) + level(FloatArray(sampleRate) { other(it) })
                val ratio = (level(left) + level(right)) / before
                println("$effect $percent @$sampleRate: $ratio")
                assertTrue("$effect at $percent% changes the volume by $ratio", ratio in 0.4..2.0)
            }
        }
    }

    @Test
    fun `mono gives both ears the same mix`() {
        val (left, right) = run(SoundEffects(mono = true), left = { sine(300.0, 0.4f, it) }, right = { sine(500.0, 0.2f, it) })
        assertArrayEquals(left, right, 1e-6f)
        assertEquals((sine(300.0, 0.4f, 5000) + sine(500.0, 0.2f, 5000)) / 2, left[5000], 1e-6f)
    }

    @Test
    fun `mono leaves no circling`() {
        val effects = only(SoundEffect.ORBIT).copy(mono = true)
        val (left, right) = run(effects, left = { sine(300.0, 0.4f, it) }, right = { 0f })
        assertArrayEquals(left, right, 1e-6f)
    }

    @Test
    fun `instrumental removes a centred voice and keeps the bass and the sides`() {
        val effect = only(SoundEffect.INSTRUMENTAL)
        val voice = run(effect, left = { sine(1_000.0, 0.4f, it) }, right = { sine(1_000.0, 0.4f, it) })
        assertTrue(level(voice.first) < 0.02 * 0.4)
        val bass = run(effect, left = { sine(50.0, 0.4f, it) }, right = { sine(50.0, 0.4f, it) })
        assertTrue(level(bass.first) > 0.9 * 0.4 / sqrt(2.0))
        val guitar = run(effect, left = { sine(1_000.0, 0.4f, it) }, right = { 0f })
        assertTrue(level(guitar.first) > 0.45 * 0.4 / sqrt(2.0))
    }

    @Test
    fun `bass is lifted against the rest`() {
        fun gain(hz: Double) = run(only(SoundEffect.BASS, 100), left = { sine(hz, 0.1f, it) }, right = { sine(hz, 0.1f, it) })
            .let { level(it.first) / (0.1 / sqrt(2.0)) }
        assertEquals(3.98, gain(30.0) / gain(3_000.0), 0.3)
    }

    @Test
    fun `echo repeats after its delay`() {
        val (left, _) = run(only(SoundEffect.ECHO, 100), left = { if (it == 0) 1f else 0f }, right = { 0f })
        val first = (0.33f * rate).toInt()
        assertEquals(1f, left[0], 1e-6f)
        assertTrue((1 until first - 5).all { abs(left[it]) < 1e-4f })
        assertTrue(abs(left[first]) + abs(left[first - 1]) + abs(left[first + 1]) > 0.1f)
    }

    @Test
    fun `reverb has a tail that dies away`() {
        val (left, _) = run(only(SoundEffect.REVERB, 100), 6.0, left = { if (it < rate) sine(500.0, 0.5f, it) else 0f }, right = { 0f })
        val early = level(left, rate, rate + rate / 4)
        val late = level(left, rate * 5, rate * 6)
        assertTrue("tail $early", early > 0.01)
        assertTrue("left over $late of $early", late < early / 20)
    }

    @Test
    fun `8D moves the song from one ear to the other and back`() {
        // Half strength is one turn every ten seconds: hard right at a quarter, hard left at three.
        val (left, right) = run(only(SoundEffect.ORBIT, 50), 10.0, left = { sine(1_000.0, 0.3f, it) }, right = { sine(1_000.0, 0.3f, it) })
        fun balance(second: Double): Double {
            val from = (second * rate).toInt() - rate / 10
            return level(right, from, from + rate / 5) / level(left, from, from + rate / 5)
        }
        assertEquals(1.0, balance(5.0), 0.25)
        assertTrue("right ${balance(2.5)}", balance(2.5) > 2.5)
        assertTrue("left ${balance(7.5)}", balance(7.5) < 0.4)
    }

    @Test
    fun `compressor narrows the gap between quiet and loud`() {
        fun out(gain: Float) = level(run(only(SoundEffect.COMPRESSOR), left = { sine(500.0, gain, it) }, right = { sine(500.0, gain, it) }).first)
        assertTrue(out(0.8f) / out(0.02f) < 0.5 * (0.8 / 0.02))
    }

    @Test
    fun `mono files are processed and surround ones pass through`() {
        for (channels in listOf(1, 6)) {
            val processor = SoundEffectsProcessor()
            processor.setEffects(only(SoundEffect.BASS, 100))
            processor.configure(rate, channels)
            val block = AudioBlock(channels, 256)
            block.reset(256)
            for (i in 0 until 256 * channels) block.samples[i] = 0.5f
            processor.processSource(block)
            processor.processEffects(block)
            assertEquals(channels == 1, block.samples[200] != 0.5f)
        }
    }

    @Test
    fun `the same format again keeps the tail, a new one drops it`() {
        val processor = SoundEffectsProcessor()
        processor.setEffects(only(SoundEffect.ECHO, 100))
        processor.configure(rate, 2)
        val block = AudioBlock(2, 4096)
        fun feed(value: Float): Float {
            block.reset(4096)
            block.samples.fill(value)
            processor.processEffects(block)
            return block.samples.maxOf { abs(it) }
        }
        repeat(4) { feed(0.5f) }
        processor.configure(rate, 2)
        assertTrue(feed(0f) > 0.01f)
        processor.configure(48_000, 2)
        assertEquals(0f, feed(0f), 0f)
    }

    @Test
    fun `everything at once stays under the limiter`() {
        val chain = DspChain()
        chain.effects.setEffects(SoundEffect.entries.fold(SoundEffects()) { all, effect -> all.withPercent(effect, 100) })
        chain.configure(rate, 2)
        val block = AudioBlock(2, 1024)
        var peak = 0f
        for (round in 0 until 200) {
            block.reset(1024)
            for (i in 0 until 1024) {
                val sample = sine(80.0, 0.5f, round * 1024 + i) + sine(1_300.0, 0.45f, round * 1024 + i)
                block.samples[i * 2] = sample
                block.samples[i * 2 + 1] = -sample * 0.7f
            }
            chain.process(block)
            for (i in 0 until 2048) peak = maxOf(peak, abs(block.samples[i]))
        }
        assertTrue("peak $peak", peak in 0.1f..0.99f)
    }

    @Test
    fun `the headphones' correction is heard with the equaliser off`() {
        val chain = DspChain()
        val bass = ParametricBand(FilterKind.LOW_SHELF, 200f, 6f, 0.707f)
        chain.headphones.setTuning(true, parametricCurve(PeqProfile("p", "p", 0f, listOf(bass)), autoPreamp = false), 0f)
        chain.configure(rate, 2)
        val block = AudioBlock(2, 1024)
        var peak = 0f
        for (round in 0 until 200) {
            block.reset(1024)
            for (i in 0 until 1024) {
                val sample = sine(40.0, 0.25f, round * 1024 + i)
                block.samples[i * 2] = sample
                block.samples[i * 2 + 1] = sample
            }
            chain.process(block)
            if (round > 150) for (i in 0 until 2048) peak = maxOf(peak, abs(block.samples[i]))
        }
        assertEquals(0.5f, peak, 0.03f)
    }

    @Test
    fun `a gapless change is announced to the chain`() {
        var entered = 0
        DspChain(onNextTrack = { entered++ }).onStreamBoundary()
        assertEquals(1, entered)
    }
}
