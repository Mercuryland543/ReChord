package com.music.bitchord.data.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HlsClipTest {
    private val base = "https://mvod.example.com/a/b/master.m3u8"
    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=900000,BANDWIDTH=1200000,CODECS="avc1.64001f",RESOLUTION=486x486,VIDEO-RANGE=SDR
        low.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=4900000,BANDWIDTH=7000000,CODECS="avc1.640028,mp4a.40.2",RESOLUTION=1080x1080
        avc.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=3000000,CODECS="hvc1.2.4.L123",RESOLUTION=1080x1080,VIDEO-RANGE=SDR

        sub/hevc.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=2000000,CODECS="hvc1.2.4.L123",RESOLUTION=1080x1080,VIDEO-RANGE=PQ
        hdr.m3u8
        #EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=20000000,CODECS="hvc1.2.4.L150",RESOLUTION=2160x2160
        huge.m3u8
    """.trimIndent()

    @Test
    fun keepsPhoneSizedHevcWhereItDecodes() {
        val variants = HlsClip.variants(master, base)
        assertEquals(5, variants.size)
        assertEquals("https://mvod.example.com/a/b/sub/hevc.m3u8", HlsClip.choose(variants, true)?.url)
        assertEquals("https://mvod.example.com/a/b/avc.m3u8", HlsClip.choose(variants, false)?.url)
        assertNull(HlsClip.choose(emptyList(), true))
    }

    @Test
    fun aHeavierRenditionTwoPixelsWiderDoesNotWin() {
        fun hevc(width: Int, rate: Long) = HlsClip.Variant("u$rate", width, width * 4 / 3, rate, "hvc1", true)
        val clips = listOf(hevc(830, 3_000_000), hevc(1078, 3_200_000), hevc(1078, 4_600_000), hevc(1080, 8_300_000))
        assertEquals(4_600_000L, HlsClip.choose(clips, true)?.bandwidth)
    }

    @Test
    fun neighbouringRangesBecomeOneRequest() {
        val playlist = """
            #EXTM3U
            #EXT-X-MAP:URI="clip-.mp4",BYTERANGE="800@0"
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:1000@800
            clip-.mp4
            #EXTINF:4.0,
            #EXT-X-BYTERANGE:500
            clip-.mp4
            #EXT-X-ENDLIST
        """.trimIndent()
        assertEquals(
            listOf(HlsClip.Piece("https://mvod.example.com/a/b/clip-.mp4", 0, 2300)),
            HlsClip.pieces(playlist, base),
        )
    }

    @Test
    fun wholeSegmentsAreFetchedInOrder() {
        val playlist = "#EXTM3U\n#EXT-X-MAP:URI=\"init.mp4\"\n#EXTINF:4,\n1.m4s\n#EXTINF:4,\n2.m4s\n#EXT-X-ENDLIST"
        assertEquals(
            listOf("init.mp4", "1.m4s", "2.m4s"),
            HlsClip.pieces(playlist, base)?.map { it.url.substringAfterLast('/') },
        )
    }

    @Test
    fun refusesWhatWouldNotPlayJoined() {
        val end = "\n#EXTINF:4,\n1.m4s\n#EXT-X-ENDLIST"
        assertNull(HlsClip.pieces("#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://x\"$end", base))
        assertNull(HlsClip.pieces("#EXTM3U\n#EXTINF:4,\n1.m4s", base))
        assertNull(HlsClip.pieces("#EXTM3U\n#EXT-X-MAP:URI=\"a\"\n#EXTINF:4,\n1.m4s\n#EXT-X-MAP:URI=\"b\"$end", base))
        assertNull(HlsClip.pieces("#EXTM3U\n#EXT-X-MAP:URI=\"a\"\n#EXT-X-ENDLIST", base))
    }
}
