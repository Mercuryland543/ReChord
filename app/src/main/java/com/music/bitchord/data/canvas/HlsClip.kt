package com.music.bitchord.data.canvas

import java.net.URI

/**
 * Just enough HLS to turn one of Apple's looping sleeves into a single file.
 *
 * Playing HLS is the player's job; keeping it is not. A stream is a playlist
 * pointing at other playlists pointing at pieces, and all of them have to be
 * there for any of it to play, so [CanvasLibrary] picks one rendition here and
 * joins its pieces instead. Only what these clips use is read, and anything
 * else (an encrypted stream above all) is answered with null: the clip then
 * keeps streaming as it always has.
 */
internal object HlsClip {

    data class Variant(
        val url: String,
        val width: Int,
        val height: Int,
        val bandwidth: Long,
        val codecs: String,
        val sdr: Boolean,
    ) {
        val isHevc: Boolean get() = codecs.contains("hvc1") || codecs.contains("hev1")
        val isAvc: Boolean get() = codecs.contains("avc1") || codecs.contains("avc3")
    }

    /** One request: [length] bytes of [url] from [offset], or all of it when [length] is null. */
    data class Piece(val url: String, val offset: Long = 0L, val length: Long? = null)

    fun isMaster(playlist: String): Boolean = playlist.contains("#EXT-X-STREAM-INF")

    fun variants(playlist: String, baseUrl: String): List<Variant> {
        val lines = playlist.lines().map(String::trim)
        return lines.mapIndexedNotNull { i, line ->
            if (!line.startsWith("#EXT-X-STREAM-INF:")) return@mapIndexedNotNull null
            val uri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                ?: return@mapIndexedNotNull null
            val attributes = attributes(line.substringAfter(':'))
            val size = attributes["RESOLUTION"]?.lowercase()?.split('x')?.mapNotNull(String::toIntOrNull)
            Variant(
                url = resolve(baseUrl, uri) ?: return@mapIndexedNotNull null,
                width = size?.getOrNull(0) ?: 0,
                height = size?.getOrNull(1) ?: 0,
                bandwidth = (attributes["AVERAGE-BANDWIDTH"] ?: attributes["BANDWIDTH"])?.toLongOrNull() ?: 0L,
                codecs = attributes["CODECS"].orEmpty().lowercase(),
                sdr = attributes["VIDEO-RANGE"].let { it == null || it == "SDR" },
            )
        }
    }

    /**
     * The rendition worth keeping: as sharp as a phone screen can show and no
     * sharper, since the ones above it cost several times the space. Among
     * those of that size, HEVC where the phone decodes it (half the bytes for
     * the same picture), then the best one that stays under [MAX_BANDWIDTH].
     */
    fun choose(variants: List<Variant>, hevcSupported: Boolean): Variant? {
        val playable = variants.filter { it.sdr && (it.isAvc || (it.isHevc && hevcSupported)) }
        val width = playable.map { it.width }.filter { it <= MAX_WIDTH }.maxOrNull()
            ?: playable.minOfOrNull { it.width } ?: return null
        // Within a hair of it: Apple's 3:4 clips come 1078 wide at every rate but the heaviest.
        val sized = playable.filter { it.width in (width * 95 / 100)..width }
        val codec = sized.filter { it.isHevc }.ifEmpty { sized }
        return codec.filter { it.bandwidth <= MAX_BANDWIDTH }.maxByOrNull { it.bandwidth }
            ?: codec.minByOrNull { it.bandwidth }
    }

    /**
     * What to fetch, in order, for the media playlist at [baseUrl]. Null for a
     * stream that is encrypted, still growing, or switches format partway:
     * joined end to end, none of those is a file that plays.
     */
    fun pieces(playlist: String, baseUrl: String): List<Piece>? {
        if (!playlist.contains("#EXT-X-ENDLIST")) return null
        val out = mutableListOf<Piece>()
        var range: String? = null
        var map: Piece? = null
        for (line in playlist.lines().map(String::trim)) {
            when {
                line.startsWith("#EXT-X-KEY:") ->
                    if (attributes(line.substringAfter(':'))["METHOD"] != "NONE") return null
                line.startsWith("#EXT-X-MAP:") -> {
                    val attributes = attributes(line.substringAfter(':'))
                    val url = resolve(baseUrl, attributes["URI"] ?: return null) ?: return null
                    val piece = piece(url, attributes["BYTERANGE"], previous = null) ?: return null
                    if (map != null && map != piece) return null
                    if (map == null) out += piece
                    map = piece
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> range = line.substringAfter(':')
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val url = resolve(baseUrl, line) ?: return null
                    out += piece(url, range, out.lastOrNull()) ?: return null
                    range = null
                }
            }
        }
        // A map on its own is a header with no video behind it.
        if (out.size <= (if (map != null) 1 else 0)) return null
        return joined(out)
    }

    /** `length[@offset]`; with no offset the range carries on from the piece before it. */
    private fun piece(url: String, range: String?, previous: Piece?): Piece? {
        if (range == null) return Piece(url)
        val length = range.substringBefore('@').trim().toLongOrNull()?.takeIf { it > 0 } ?: return null
        val offset = if ('@' in range) {
            range.substringAfter('@').trim().toLongOrNull()?.takeIf { it >= 0 } ?: return null
        } else {
            val before = previous?.takeIf { it.url == url } ?: return null
            before.offset + (before.length ?: return null)
        }
        return Piece(url, offset, length)
    }

    /** Neighbouring ranges of one file become one request; Apple's clips are usually exactly that. */
    private fun joined(pieces: List<Piece>): List<Piece> = pieces.fold(mutableListOf()) { out, next ->
        val last = out.lastOrNull()
        if (last?.length != null && next.length != null && last.url == next.url &&
            last.offset + last.length == next.offset
        ) {
            out[out.lastIndex] = last.copy(length = last.length + next.length)
        } else {
            out += next
        }
        out
    }

    private fun resolve(base: String, reference: String): String? =
        runCatching { URI(base).resolve(reference).toString() }.getOrNull()

    /** `KEY=value,KEY="value, with commas"` */
    private fun attributes(raw: String): Map<String, String> =
        ATTRIBUTE.findAll(raw).associate { it.groupValues[1] to it.groupValues[2].removeSurrounding("\"") }

    private val ATTRIBUTE = Regex("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)")

    private const val MAX_WIDTH = 1080
    private const val MAX_BANDWIDTH = 5_000_000L
}
