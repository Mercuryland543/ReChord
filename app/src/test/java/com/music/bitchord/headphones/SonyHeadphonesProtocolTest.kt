package com.music.bitchord.headphones

import com.music.bitchord.headphones.SonyHeadphonesProtocol.Battery
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Noise
import com.music.bitchord.headphones.SonyHeadphonesProtocol.NoiseMode
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Reply
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The frames marked "recorded" came from real WF-1000XM5 on firmware 6.1.0: see NOTICE. */
class SonyHeadphonesProtocolTest {
    private fun hex(text: String) = text.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    private fun reply(frame: String): Reply? {
        val frames = SonyHeadphonesProtocol.Decoder().feed(hex(frame))
        assertEquals(1, frames.size)
        return SonyHeadphonesProtocol.read(frames.single().payload)
    }

    @Test
    fun `recorded greeting is recognised`() {
        assertEquals(Reply.Hello, reply("3e 0c 01 00 00 00 08 01 00 03 00 30 18 00 00 61 3c"))
    }

    @Test
    fun `recorded noise reply reads as off with ambient at its top`() {
        val noise = Noise(NoiseMode.OFF, focusOnVoice = false, ambientLevel = 20)
        assertEquals(Reply.NoiseIs(noise), reply("3e 0c 01 00 00 00 07 67 17 01 00 01 00 14 a8 3c"))
    }

    @Test
    fun `recorded battery with the left earbud away`() {
        assertEquals(
            Reply.EarbudsAre(left = null, right = Battery(100, charging = false)),
            reply("3e 0c 00 00 00 00 08 23 09 00 00 64 00 64 64 6c 3c"),
        )
    }

    @Test
    fun `recorded case battery`() {
        assertEquals(Reply.CaseIs(Battery(53, charging = false)), reply("3e 0c 01 00 00 00 05 23 0a 35 00 1e 92 3c"))
    }

    @Test
    fun `recorded frame with an escaped byte decodes and encodes back`() {
        val raw = hex(
            "3e 0e 01 00 00 00 19 07 00 0b 42 3d 2d 53 ff 54 ff f1 ff 60 ff 61 ff f2 ff 63 ff f8 30 32 04 31 ff ee 3c",
        )
        val frame = SonyHeadphonesProtocol.Decoder().feed(raw).single()
        assertEquals(0x3d.toByte(), frame.payload[4])
        assertArrayEquals(raw, SonyHeadphonesProtocol.encode(frame.type, frame.sequence, frame.payload))
    }

    @Test
    fun `frames split and joined by the stream all arrive`() {
        val first = SonyHeadphonesProtocol.encode(SonyHeadphonesProtocol.TYPE_DATA, 0, hex("22 09"))
        val second = SonyHeadphonesProtocol.encode(SonyHeadphonesProtocol.TYPE_ACK, 1, ByteArray(0))
        val decoder = SonyHeadphonesProtocol.Decoder()
        val frames = (first + second).flatMap { decoder.feed(byteArrayOf(it)) }
        assertEquals(listOf(SonyHeadphonesProtocol.TYPE_DATA, SonyHeadphonesProtocol.TYPE_ACK), frames.map { it.type })
    }

    @Test
    fun `a damaged frame is dropped and the next one read`() {
        val damaged = hex("3e 0c 01 00 00 00 05 23 0a 36 00 1e 92 3c")
        val good = hex("3e 0c 01 00 00 00 05 23 0a 35 00 1e 92 3c")
        assertEquals(1, SonyHeadphonesProtocol.Decoder().feed(damaged + good).size)
    }

    @Test
    fun `each mode is written as the earbuds report it`() {
        NoiseMode.entries.forEach { mode ->
            val noise = Noise(mode, focusOnVoice = true, ambientLevel = 12)
            val sent = SonyHeadphonesProtocol.setNoise(noise)
            assertEquals(0x68.toByte(), sent[0])
            sent[0] = 0x69
            assertEquals(Reply.NoiseIs(noise), SonyHeadphonesProtocol.read(sent))
        }
    }

    @Test
    fun `short and unknown replies are ignored`() {
        listOf("23", "23 09 64", "67 17 01", "67 15 01 01 00 00 14", "f7 01 00").forEach {
            assertNull(it, SonyHeadphonesProtocol.read(hex(it)))
        }
        assertNull(SonyHeadphonesProtocol.read(ByteArray(0)))
        assertTrue(SonyHeadphonesProtocol.Decoder().feed(hex("00 3c 3c 3e 3c")).isEmpty())
    }
}
