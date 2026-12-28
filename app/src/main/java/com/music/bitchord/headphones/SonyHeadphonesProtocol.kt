package com.music.bitchord.headphones

/**
 * The bytes Sony's WF-1000XM5 speak over Bluetooth, with nothing Android in
 * them so they can be tested against replies recorded from real earbuds.
 *
 * The layout was worked out from mos9527/SonyHeadphonesClient and
 * AmitRajput-Dev/SonyBridge, both MIT; see NOTICE.
 */
internal object SonyHeadphonesProtocol {
    /** The service second-generation Sony earbuds listen on. */
    const val SERVICE_UUID = "956c7b26-d49a-4ba8-b03f-b17d393cb6e2"

    const val TYPE_ACK = 0x01
    const val TYPE_DATA = 0x0c
    const val TYPE_DATA_2 = 0x0e

    /** The scale ambient sound is set on. */
    const val AMBIENT_MAX = 20

    private const val START = 0x3e
    private const val END = 0x3c
    private const val ESCAPE = 0x3d
    private const val ESCAPE_OFFSET = 0x10

    /** Type, sequence number, four bytes of length and the checksum. */
    private const val OVERHEAD = 7

    /** Longer than any reply; past it the stream is noise rather than a frame. */
    private const val MAX_FRAME = 8_192

    private const val NOISE_GET = 0x66
    private const val NOISE_REPLY = 0x67
    private const val NOISE_SET = 0x68
    private const val NOISE_NOTIFY = 0x69
    private const val NOISE_KIND = 0x17

    private const val BATTERY_GET = 0x22
    private const val BATTERY_REPLY = 0x23
    private const val BATTERY_NOTIFY = 0x25
    private const val BATTERY_EARBUDS = 0x09
    private const val BATTERY_CASE = 0x0a

    val HELLO = bytes(0x00, 0x00)
    val GET_NOISE = bytes(NOISE_GET, NOISE_KIND)
    val GET_EARBUDS_BATTERY = bytes(BATTERY_GET, BATTERY_EARBUDS)
    val GET_CASE_BATTERY = bytes(BATTERY_GET, BATTERY_CASE)

    enum class NoiseMode { CANCELLING, AMBIENT, OFF }

    data class Noise(val mode: NoiseMode, val focusOnVoice: Boolean, val ambientLevel: Int)

    data class Battery(val percent: Int, val charging: Boolean)

    /** What a reply says, or null from [read] for one this app has no use for. */
    sealed interface Reply {
        data object Hello : Reply
        data class NoiseIs(val noise: Noise) : Reply

        /** An earbud that is in the case, or off, has no level to give. */
        data class EarbudsAre(val left: Battery?, val right: Battery?) : Reply
        data class CaseIs(val case: Battery?) : Reply
    }

    class Frame(val type: Int, val sequence: Int, val payload: ByteArray)

    fun setNoise(noise: Noise): ByteArray = bytes(
        NOISE_SET,
        NOISE_KIND,
        0x01,
        if (noise.mode == NoiseMode.OFF) 0 else 1,
        if (noise.mode == NoiseMode.AMBIENT) 1 else 0,
        if (noise.focusOnVoice) 1 else 0,
        noise.ambientLevel.coerceIn(1, AMBIENT_MAX),
    )

    fun read(payload: ByteArray): Reply? {
        fun at(index: Int) = payload[index].toInt() and 0xff
        if (payload.isEmpty()) return null
        val kind = if (payload.size > 1) at(1) else -1
        return when (at(0)) {
            0x01 -> Reply.Hello
            NOISE_REPLY, NOISE_NOTIFY -> if (kind != NOISE_KIND || payload.size < 7) {
                null
            } else {
                Reply.NoiseIs(
                    Noise(
                        mode = when {
                            at(3) == 0 -> NoiseMode.OFF
                            at(4) == 1 -> NoiseMode.AMBIENT
                            else -> NoiseMode.CANCELLING
                        },
                        focusOnVoice = at(5) == 1,
                        ambientLevel = at(6).coerceIn(0, AMBIENT_MAX),
                    ),
                )
            }
            // Newer firmware adds bytes on the end, so these ask for at least enough.
            BATTERY_REPLY, BATTERY_NOTIFY -> when {
                kind == BATTERY_EARBUDS && payload.size >= 6 ->
                    Reply.EarbudsAre(battery(at(2), at(3)), battery(at(4), at(5)))
                kind == BATTERY_CASE && payload.size >= 4 -> Reply.CaseIs(battery(at(2), at(3)))
                else -> null
            }
            else -> null
        }
    }

    private fun battery(percent: Int, charging: Int): Battery? =
        if (percent in 1..100) Battery(percent, charging == 1) else null

    fun encode(type: Int, sequence: Int, payload: ByteArray): ByteArray {
        val size = payload.size
        val body = bytes(type, sequence, size ushr 24, size ushr 16, size ushr 8, size) + payload
        val framed = ArrayList<Byte>(body.size + 4)
        framed += START.toByte()
        for (byte in body + checksum(body, body.size)) {
            val value = byte.toInt() and 0xff
            if (value == START || value == END || value == ESCAPE) {
                framed += ESCAPE.toByte()
                framed += (value - ESCAPE_OFFSET).toByte()
            } else {
                framed += byte
            }
        }
        framed += END.toByte()
        return framed.toByteArray()
    }

    private fun checksum(bytes: ByteArray, count: Int): Byte {
        var sum = 0
        for (i in 0 until count) sum += bytes[i]
        return sum.toByte()
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    /** Cuts frames out of a stream that delivers them split, joined or damaged. */
    class Decoder {
        private val held = ArrayList<Byte>()
        private var inside = false
        private var escaped = false

        fun feed(chunk: ByteArray, count: Int = chunk.size): List<Frame> {
            val frames = mutableListOf<Frame>()
            for (i in 0 until count) {
                val value = chunk[i].toInt() and 0xff
                when {
                    value == START -> {
                        held.clear()
                        inside = true
                        escaped = false
                    }
                    !inside -> Unit
                    value == END -> {
                        inside = false
                        parse(held.toByteArray())?.let(frames::add)
                    }
                    held.size >= MAX_FRAME -> inside = false
                    escaped -> {
                        held += (value + ESCAPE_OFFSET).toByte()
                        escaped = false
                    }
                    value == ESCAPE -> escaped = true
                    else -> held += chunk[i]
                }
            }
            return frames
        }

        private fun parse(body: ByteArray): Frame? {
            if (body.size < OVERHEAD) return null
            if (checksum(body, body.size - 1) != body.last()) return null
            var size = 0
            for (i in 2..5) size = (size shl 8) or (body[i].toInt() and 0xff)
            if (size != body.size - OVERHEAD) return null
            return Frame(body[0].toInt() and 0xff, body[1].toInt() and 0xff, body.copyOfRange(6, 6 + size))
        }
    }
}
