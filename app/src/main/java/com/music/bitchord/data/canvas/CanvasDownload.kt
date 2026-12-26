package com.music.bitchord.data.canvas

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.Http
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * One clip off the network and into one file that plays on its own.
 *
 * Tidal, Spotify and the community index serve exactly that already. Apple
 * serves HLS, whose pieces are joined ([HlsClip]) and then rewritten as an
 * ordinary MP4: joined pieces play, but can't be seeked, and the player seeks
 * whenever it is handed a new surface to draw the clip on.
 */
internal object CanvasDownload {

    private const val TAG = "CanvasDownload"

    /** Several times the largest clip expected; past it this is not a looping sleeve. */
    private const val MAX_BYTES = 80L * 1024 * 1024
    private const val SAMPLE_BUFFER_BYTES = 2 * 1024 * 1024

    /** Fills [into] with the clip at [url]; false, never a throw, when it can't. */
    fun fetch(url: String, into: File): Boolean = try {
        if (url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
            fetchHls(url, into)
        } else {
            download(listOf(HlsClip.Piece(url)), into)
        }
        hasVideo(into).also { if (!it) Log.d(TAG, "downloaded clip has no video in it") }
    } catch (e: Exception) {
        Log.d(TAG, "clip download failed: ${e.javaClass.simpleName}")
        false
    }

    private fun fetchHls(url: String, into: File) {
        var mediaUrl = url
        var playlist = text(url)
        if (HlsClip.isMaster(playlist)) {
            mediaUrl = HlsClip.choose(HlsClip.variants(playlist, url), hevcSupported)?.url
                ?: throw IOException("no rendition to keep")
            playlist = text(mediaUrl)
        }
        val pieces = HlsClip.pieces(playlist, mediaUrl) ?: throw IOException("not a stream that can be joined")
        val joined = File(into.path + ".joined.part")
        try {
            download(pieces, joined)
            if (!rewrite(joined, into)) {
                into.delete()
                if (!joined.renameTo(into)) throw IOException("could not keep the joined clip")
            }
        } finally {
            joined.delete()
        }
    }

    private fun text(url: String): String = open(HlsClip.Piece(url)) { body ->
        body.string()
    }

    private fun download(pieces: List<HlsClip.Piece>, into: File) {
        into.outputStream().buffered().use { out ->
            var left = MAX_BYTES
            for (piece in pieces) left -= open(piece) { copy(it.byteStream(), out, left) }
        }
    }

    private fun copy(input: java.io.InputStream, out: OutputStream, limit: Long): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return total
            total += read
            if (total > limit) throw IOException("clip is too large")
            out.write(buffer, 0, read)
        }
    }

    private fun <T> open(piece: HlsClip.Piece, read: (okhttp3.ResponseBody) -> T): T {
        val request = Request.Builder().url(piece.url).header("User-Agent", CANVAS_UA)
        piece.length?.let { request.header("Range", "bytes=${piece.offset}-${piece.offset + it - 1}") }
        Http.client.newCall(request.build()).execute().use { response ->
            // 200 to a request for part of a file is the whole file, which
            // joined to the next part is not the clip.
            val expected = if (piece.length != null) 206 else 200
            if (response.code != expected) throw IOException("HTTP ${response.code}")
            return read(response.body ?: throw IOException("empty answer"))
        }
    }

    /**
     * Copies [from]'s video, untouched, into a plain MP4 at [to]. False when
     * this phone's muxer won't have it, and the joined file is kept instead.
     */
    private fun rewrite(from: File, to: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(from.path)
            val track = videoTrack(extractor) ?: return false
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val output = MediaMuxer(to.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val target = output.addTrack(format)
            output.start()
            val declared = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } else {
                0
            }
            val buffer = ByteBuffer.allocate(maxOf(declared, SAMPLE_BUFFER_BYTES))
            val info = MediaCodec.BufferInfo()
            var samples = 0
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val sync = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, size, extractor.sampleTime, if (sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                output.writeSampleData(target, buffer, info)
                samples++
                extractor.advance()
            }
            // Throws when the file could not be finished, which is a failure here.
            output.stop()
            samples > 0
        } catch (e: Exception) {
            Log.d(TAG, "keeping the joined clip as it is: ${e.javaClass.simpleName}")
            false
        } finally {
            runCatching { muxer?.release() }
            extractor.release()
        }
    }

    private fun hasVideo(file: File): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.path)
            val track = videoTrack(extractor) ?: return false
            extractor.selectTrack(track)
            extractor.sampleTime >= 0
        } finally {
            extractor.release()
        }
    }

    private fun videoTrack(extractor: MediaExtractor): Int? = (0 until extractor.trackCount).firstOrNull {
        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
    }

    private val hevcSupported: Boolean by lazy {
        runCatching {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, 1080, 1440)
            MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format) != null
        }.getOrDefault(false)
    }
}
