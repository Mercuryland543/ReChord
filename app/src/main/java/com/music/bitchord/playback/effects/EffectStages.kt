package com.music.bitchord.playback.effects

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One effect, working in place on a left and a right buffer.
 *
 * A stage always produces its full sound. Fading it in and out as it is switched is
 * [SoundEffectsProcessor]'s job, so no stage has to think about clicks. Everything here runs on
 * the audio thread: buffers are made in [configure] and nothing is allocated in [process].
 */
internal interface EffectStage {
    fun configure(sampleRate: Int)

    /** Forgets everything heard so far: echoes, tails, filter memory. */
    fun clear()

    /** [level] is the effect's strength, 0 to 1. */
    fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float)
}

private const val DENORMAL_FLOOR = 1e-15f

private fun undenormal(value: Float): Float = if (abs(value) < DENORMAL_FLOOR) 0f else value

/** How far a one-pole low-pass at [hz] moves towards its input on each sample. */
private fun onePole(hz: Float, sampleRate: Int): Float =
    (1.0 - exp(-2.0 * PI * hz / sampleRate)).toFloat().coerceIn(0f, 1f)

/** A second-order filter with memory for two channels. */
private class Biquad {
    private var b0 = 1f
    private var b1 = 0f
    private var b2 = 0f
    private var a1 = 0f
    private var a2 = 0f
    private val z1 = FloatArray(2)
    private val z2 = FloatArray(2)

    fun lowPass(hz: Float, sampleRate: Int) {
        val w = 2.0 * PI * hz / sampleRate
        val alpha = sin(w) / sqrt(2.0)
        val c = cos(w)
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun lowShelf(hz: Float, gainDb: Float, sampleRate: Int) {
        val a = 10.0.pow(gainDb / 40.0)
        val w = 2.0 * PI * hz / sampleRate
        val c = cos(w)
        val k = 2 * sqrt(a) * sin(w) / sqrt(2.0)
        set(
            a * ((a + 1) - (a - 1) * c + k),
            2 * a * ((a - 1) - (a + 1) * c),
            a * ((a + 1) - (a - 1) * c - k),
            (a + 1) + (a - 1) * c + k,
            -2 * ((a - 1) + (a + 1) * c),
            (a + 1) + (a - 1) * c - k,
        )
    }

    private fun set(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
        b0 = (nb0 / na0).toFloat()
        b1 = (nb1 / na0).toFloat()
        b2 = (nb2 / na0).toFloat()
        a1 = (na1 / na0).toFloat()
        a2 = (na2 / na0).toFloat()
    }

    fun next(channel: Int, x: Float): Float {
        val y = b0 * x + z1[channel]
        z1[channel] = undenormal(b1 * x - a1 * y + z2[channel])
        z2[channel] = undenormal(b2 * x - a2 * y)
        return y
    }

    fun clear() {
        z1.fill(0f)
        z2.fill(0f)
    }
}

/** A ring of past samples, readable between two of them. */
private class DelayLine {
    private var buffer = FloatArray(1)
    private var write = 0

    fun size(samples: Int) {
        buffer = FloatArray(samples.coerceAtLeast(2))
        write = 0
    }

    fun push(x: Float) {
        buffer[write] = undenormal(x)
        if (++write == buffer.size) write = 0
    }

    /** The sample pushed [delay] samples before the latest one. */
    fun read(delay: Float): Float {
        val clamped = delay.coerceIn(0f, (buffer.size - 2).toFloat())
        val whole = clamped.toInt()
        val fraction = clamped - whole
        var first = write - 1 - whole
        if (first < 0) first += buffer.size
        var second = first - 1
        if (second < 0) second += buffer.size
        return buffer[first] + (buffer[second] - buffer[first]) * fraction
    }

    fun clear() = buffer.fill(0f)
}

/** A sine and cosine that turn a little on every sample, without a trigonometric call per sample. */
private class Phasor {
    var sine = 0f
        private set
    var cosine = 1f
        private set
    private var stepSine = 0f
    private var stepCosine = 1f

    fun speed(hz: Float, sampleRate: Int) {
        val step = 2.0 * PI * hz / sampleRate
        stepSine = sin(step).toFloat()
        stepCosine = cos(step).toFloat()
        // Rounding slowly grows or shrinks the circle; pull it back to size once per block.
        val size = sqrt(sine * sine + cosine * cosine)
        sine /= size
        cosine /= size
    }

    fun advance() {
        val next = sine * stepCosine + cosine * stepSine
        cosine = cosine * stepCosine - sine * stepSine
        sine = next
    }

    fun reset() {
        sine = 0f
        cosine = 1f
    }
}

/**
 * Lifts the low end by up to 12 dB. Half of the lift is taken back from the whole signal, as the
 * equaliser does, so the end-of-chain limiter only has to catch the odd peak.
 */
internal class BassStage : EffectStage {
    private val shelf = Biquad()
    private var sampleRate = 0
    private var tunedLevel = -1f
    private var makeUp = 1f

    override fun configure(sampleRate: Int) {
        this.sampleRate = sampleRate
        tunedLevel = -1f
        clear()
    }

    override fun clear() = shelf.clear()

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        if (abs(level - tunedLevel) > 0.001f) {
            tunedLevel = level
            val gainDb = 12f * level
            shelf.lowShelf(95f, gainDb, sampleRate)
            makeUp = 10f.pow(-gainDb / 40f)
        }
        for (i in 0 until frames) {
            left[i] = shelf.next(0, left[i]) * makeUp
            right[i] = shelf.next(1, right[i]) * makeUp
        }
    }
}

/**
 * Takes out what both channels share, which is where the lead voice almost always sits.
 *
 * The bass is put back, because it sits in the centre too. Nothing is separated by listening to
 * it: instruments mixed to the centre go with the voice, and a recording in mono keeps only its bass.
 */
internal class InstrumentalStage : EffectStage {
    private val bass = Biquad()

    override fun configure(sampleRate: Int) {
        bass.lowPass(150f, sampleRate)
        clear()
    }

    override fun clear() = bass.clear()

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        for (i in 0 until frames) {
            val centre = (left[i] + right[i]) * 0.5f
            val removed = (centre - bass.next(0, centre)) * level
            left[i] -= removed
            right[i] -= removed
        }
    }
}

/** The rounded peaks and slightly softer top of a valve amplifier. */
internal class TubeStage : EffectStage {
    private var topCoef = 0f
    private var dcCoef = 0f
    private val top = FloatArray(2)
    private val dc = FloatArray(2)

    override fun configure(sampleRate: Int) {
        topCoef = onePole(7_000f, sampleRate)
        dcCoef = onePole(8f, sampleRate)
        clear()
    }

    override fun clear() {
        top.fill(0f)
        dc.fill(0f)
    }

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        val drive = 1f + 1.2f * level
        // Off centre, so the two halves of the wave are bent differently: that is what adds the
        // even harmonics heard as warmth.
        val bias = 0.3f * level
        val rest = saturate(bias)
        val gain = 1f / drive.pow(0.6f)
        val softening = 0.35f * level
        for (i in 0 until frames) {
            left[i] = shape(0, left[i], drive, bias, rest, gain, softening)
            right[i] = shape(1, right[i], drive, bias, rest, gain, softening)
        }
    }

    private fun shape(
        channel: Int,
        x: Float,
        drive: Float,
        bias: Float,
        rest: Float,
        gain: Float,
        softening: Float,
    ): Float {
        var y = (saturate(x * drive + bias) - rest) * gain
        dc[channel] = undenormal(dc[channel] + (y - dc[channel]) * dcCoef)
        y -= dc[channel]
        top[channel] = undenormal(top[channel] + (y - top[channel]) * topCoef)
        return y + (top[channel] - y) * softening
    }

    /** A close match to tanh, at a fraction of its cost. */
    private fun saturate(x: Float): Float {
        val c = x.coerceIn(-3f, 3f)
        return c * (27f + c * c) / (27f + 9f * c * c)
    }
}

/** Brings quiet and loud passages closer together, both channels by the same amount. */
internal class CompressorStage : EffectStage {
    private var attack = 0f
    private var release = 0f
    private var envelope = 0f
    private var gain = 1f

    override fun configure(sampleRate: Int) {
        attack = coefficient(0.005, sampleRate)
        release = coefficient(0.15, sampleRate)
        clear()
    }

    override fun clear() {
        envelope = 0f
        gain = 1f
    }

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        if (frames == 0) return
        val thresholdDb = -12f - 18f * level
        val slope = 1f - 1f / (2f + 4f * level)
        val makeUpDb = -thresholdDb * slope * 0.5f

        for (i in 0 until frames) {
            val peak = max(abs(left[i]), abs(right[i]))
            envelope += (peak - envelope) * (if (peak > envelope) attack else release)
        }
        envelope = undenormal(envelope)
        val loudDb = 20f * log10(max(envelope, 1e-6f))
        val target = 10f.pow((makeUpDb - max(0f, loudDb - thresholdDb) * slope) / 20f)
        // One gain per block, walked to in a straight line so it never steps.
        val step = (target - gain) / frames
        for (i in 0 until frames) {
            gain += step
            left[i] *= gain
            right[i] *= gain
        }
        gain = target
    }

    private fun coefficient(seconds: Double, sampleRate: Int): Float =
        (1.0 - exp(-1.0 / (seconds * sampleRate))).toFloat()
}

/** Copies of the sound that drift slightly in pitch, so one voice sounds like several. */
internal class ChorusStage : EffectStage {
    private val lines = Array(2) { DelayLine() }
    private val slow = Phasor()
    private val fast = Phasor()
    private var sampleRate = 0

    override fun configure(sampleRate: Int) {
        this.sampleRate = sampleRate
        lines.forEach { it.size((sampleRate * 0.04f).roundToInt()) }
        slow.reset()
        fast.reset()
    }

    override fun clear() = lines.forEach { it.clear() }

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        slow.speed(0.45f, sampleRate)
        fast.speed(0.8f, sampleRate)
        val near = 0.013f * sampleRate
        val far = 0.021f * sampleRate
        val depth = (0.001f + 0.002f * level) * sampleRate
        val wet = 0.2f + 0.35f * level
        val dry = 1f - 0.4f * wet
        for (i in 0 until frames) {
            slow.advance()
            fast.advance()
            lines[0].push(left[i])
            lines[1].push(right[i])
            val wetLeft = lines[0].read(near + depth * slow.sine) + lines[0].read(far + depth * fast.cosine)
            val wetRight = lines[1].read(near + depth * slow.cosine) + lines[1].read(far - depth * fast.sine)
            left[i] = left[i] * dry + wetLeft * wet
            right[i] = right[i] * dry + wetRight * wet
        }
    }
}

/** Repeats that come back quieter and duller each time. */
internal class EchoStage : EffectStage {
    private val lines = Array(2) { DelayLine() }
    private val dull = FloatArray(2)
    private var delay = 0f
    private var dullCoef = 0f

    override fun configure(sampleRate: Int) {
        // A sample is read before the current one is pushed, hence the one taken off.
        delay = sampleRate * ECHO_SECONDS - 1f
        lines.forEach { it.size((sampleRate * ECHO_SECONDS).roundToInt() + 4) }
        dullCoef = onePole(4_500f, sampleRate)
        dull.fill(0f)
    }

    override fun clear() {
        lines.forEach { it.clear() }
        dull.fill(0f)
    }

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        val feedback = 0.15f + 0.45f * level
        val wet = 0.15f + 0.4f * level
        for (i in 0 until frames) {
            left[i] = repeat(0, left[i], feedback, wet)
            right[i] = repeat(1, right[i], feedback, wet)
        }
    }

    private fun repeat(channel: Int, x: Float, feedback: Float, wet: Float): Float {
        val back = lines[channel].read(delay)
        dull[channel] = undenormal(dull[channel] + (back - dull[channel]) * dullCoef)
        lines[channel].push(x + dull[channel] * feedback)
        return x + dull[channel] * wet
    }

    companion object {
        const val ECHO_SECONDS = 0.33f
    }
}

/** A room around the music: Schroeder and Moorer's network with Jezar's public-domain Freeverb tuning. */
internal class ReverbStage : EffectStage {
    private class Comb(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0
        private var store = 0f

        fun next(x: Float, feedback: Float, damp: Float): Float {
            val out = buffer[index]
            store = undenormal(out + (store - out) * damp)
            buffer[index] = undenormal(x + store * feedback)
            if (++index == buffer.size) index = 0
            return out
        }

        fun clear() {
            buffer.fill(0f)
            store = 0f
        }
    }

    private class AllPass(size: Int) {
        private val buffer = FloatArray(size)
        private var index = 0

        fun next(x: Float): Float {
            val held = buffer[index]
            buffer[index] = undenormal(x + held * 0.5f)
            if (++index == buffer.size) index = 0
            return held - x
        }

        fun clear() = buffer.fill(0f)
    }

    private var combs = emptyArray<Array<Comb>>()
    private var allPasses = emptyArray<Array<AllPass>>()
    private var damp = 0f

    override fun configure(sampleRate: Int) {
        val scale = sampleRate / 44_100.0
        fun scaled(samples: Int) = (samples * scale).roundToInt().coerceAtLeast(1)
        // The right channel's room is a touch larger, which is what makes the tail wide.
        combs = Array(2) { ch -> Array(COMBS.size) { Comb(scaled(COMBS[it] + ch * SPREAD)) } }
        allPasses = Array(2) { ch -> Array(ALL_PASSES.size) { AllPass(scaled(ALL_PASSES[it] + ch * SPREAD)) } }
        damp = 0.3.pow(1.0 / scale).toFloat()
    }

    override fun clear() {
        combs.forEach { side -> side.forEach { it.clear() } }
        allPasses.forEach { side -> side.forEach { it.clear() } }
    }

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        val feedback = 0.76f + 0.18f * level
        val wet = 0.35f + 0.6f * level
        val dry = 1f - 0.3f * level
        for (i in 0 until frames) {
            val x = (left[i] + right[i]) * INPUT_GAIN
            left[i] = left[i] * dry + tail(0, x, feedback) * wet
            right[i] = right[i] * dry + tail(1, x, feedback) * wet
        }
    }

    private fun tail(channel: Int, x: Float, feedback: Float): Float {
        var sum = 0f
        val side = combs[channel]
        for (index in side.indices) sum += side[index].next(x, feedback, damp)
        val diffusers = allPasses[channel]
        for (index in diffusers.indices) sum = diffusers[index].next(sum)
        return sum
    }

    private companion object {
        val COMBS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val ALL_PASSES = intArrayOf(556, 441, 341, 225)
        const val SPREAD = 23
        const val INPUT_GAIN = 0.03f
    }
}

/**
 * Lets each ear hear a little of the other channel's low end, a moment later, as it would from
 * loudspeakers. Takes the strain out of old recordings with an instrument in one ear only.
 */
internal class CrossfeedStage : EffectStage {
    private val lines = Array(2) { DelayLine() }
    private var coef = 0f
    private var delay = 0f
    private var lowLeft = 0f
    private var lowRight = 0f

    override fun configure(sampleRate: Int) {
        coef = onePole(700f, sampleRate)
        delay = 0.0003f * sampleRate
        lines.forEach { it.size(delay.roundToInt() + 4) }
        lowLeft = 0f
        lowRight = 0f
    }

    override fun clear() {
        lines.forEach { it.clear() }
        lowLeft = 0f
        lowRight = 0f
    }

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        val amount = 0.15f + 0.33f * level
        for (i in 0 until frames) {
            lowLeft = undenormal(lowLeft + (left[i] - lowLeft) * coef)
            lowRight = undenormal(lowRight + (right[i] - lowRight) * coef)
            lines[0].push(lowLeft)
            lines[1].push(lowRight)
            left[i] += (lines[1].read(delay) - lowLeft) * amount
            right[i] += (lines[0].read(delay) - lowRight) * amount
        }
    }
}

/**
 * "8D audio": the song circles the listener's head.
 *
 * The two channels are treated as two loudspeakers 60 degrees apart that turn together. Each ear
 * hears each one louder or quieter, sooner or later, and brighter or duller depending on where it
 * is, which is how the ears place a sound. Needs headphones.
 */
internal class OrbitStage : EffectStage {
    private val lines = Array(2) { DelayLine() }
    private val dull = FloatArray(4)
    private val turn = Phasor()
    private var sampleRate = 0
    private var dullCoef = 0f
    private var headDelay = 0f

    override fun configure(sampleRate: Int) {
        this.sampleRate = sampleRate
        dullCoef = onePole(1_500f, sampleRate)
        headDelay = 0.00065f * sampleRate
        lines.forEach { it.size(headDelay.roundToInt() + 4) }
        dull.fill(0f)
        turn.reset()
    }

    override fun clear() {
        lines.forEach { it.clear() }
        dull.fill(0f)
        turn.reset()
    }

    override fun process(left: FloatArray, right: FloatArray, frames: Int, level: Float) {
        turn.speed(1f / com.music.bitchord.playback.orbitSeconds((level * 100f).roundToInt()), sampleRate)
        for (i in 0 until frames) {
            turn.advance()
            lines[0].push(left[i])
            lines[1].push(right[i])
            // Where each loudspeaker is: `side` runs from -1, hard left, to +1, hard right.
            val leftSide = turn.sine * COS_30 - turn.cosine * SIN_30
            val leftFront = turn.cosine * COS_30 + turn.sine * SIN_30
            val rightSide = turn.sine * COS_30 + turn.cosine * SIN_30
            val rightFront = turn.cosine * COS_30 - turn.sine * SIN_30
            left[i] = ear(0, lines[0], -leftSide, leftFront) + ear(1, lines[1], -rightSide, rightFront)
            right[i] = ear(2, lines[0], leftSide, leftFront) + ear(3, lines[1], rightSide, rightFront)
        }
    }

    /** One loudspeaker as one ear hears it. [towards] is +1 when it is right beside that ear. */
    private fun ear(memory: Int, line: DelayLine, towards: Float, front: Float): Float {
        val away = max(0f, -towards)
        val heard = line.read(away * headDelay)
        dull[memory] = undenormal(dull[memory] + (heard - dull[memory]) * dullCoef)
        val shadow = away * 0.65f + max(0f, -front) * 0.3f
        return (heard + (dull[memory] - heard) * shadow) * sqrt(0.5f * (1f + 0.85f * towards))
    }

    private companion object {
        const val COS_30 = 0.8660254f
        const val SIN_30 = 0.5f
    }
}
