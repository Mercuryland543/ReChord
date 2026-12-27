package com.music.bitchord.data.tags

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Pure-Kotlin streaming APEv2 (`APETAGEX` v2000) trailer rewriter for WavPack (`.wv`)
 * and Monkey's Audio (`.ape`).
 *
 * Preserves binary `Cover Art (Front)`, `Lyrics`, `ReplayGain_*`, and unknown APE items verbatim
 * while stripping conflicting trailing legacy ID3v1 blocks.
 */
internal object ApeV2TagCodec : AudioTagCodec {
    override val name: String = "APEv2"

    private val PREAMBLE = "APETAGEX".toByteArray(Charsets.US_ASCII)
    private const val APE_VERSION_2000 = 2000
    private const val FLAG_HAS_HEADER = 1 shl 31
    private const val FLAG_IS_HEADER = 1 shl 29

    /** Every key a field may be stored under; the first is the one written. */
    private val KEYS_BY_FIELD = mapOf(
        TagField.TITLE to listOf("Title"),
        TagField.ARTIST to listOf("Artist"),
        TagField.ALBUM to listOf("Album"),
        TagField.ALBUM_ARTIST to listOf("Album Artist", "AlbumArtist"),
        TagField.TRACK_NUMBER to listOf("Track"),
        TagField.DISC_NUMBER to listOf("Disc"),
        TagField.GENRE to listOf("Genre"),
        TagField.YEAR to listOf("Year", "Date"),
    )

    private data class ApeItem(
        val key: String,
        val flags: Int,
        val value: ByteArray,
    )

    override fun rewrite(inputFile: File, outputFile: File, tags: EditableTags): Boolean {
        val fileLen = inputFile.length()
        if (fileLen < 16L) return false

        val existingItems = ArrayList<ApeItem>()
        val audioEnd: Long

        RandomAccessFile(inputFile, "r").use { raf ->
            val magic = ByteArray(4)
            raf.readFully(magic)
            val magicStr = String(magic, Charsets.ISO_8859_1)
            if (magicStr != "wvpk" && magicStr != "MAC ") return false

            var tailEnd = fileLen
            if (tailEnd >= 128L) {
                val id3v1 = ByteArray(3)
                raf.seek(tailEnd - 128L)
                raf.readFully(id3v1)
                if (id3v1[0] == 'T'.code.toByte() && id3v1[1] == 'A'.code.toByte() && id3v1[2] == 'G'.code.toByte()) {
                    tailEnd -= 128L
                }
            }

            audioEnd = if (tailEnd >= 32L) {
                val footer = ByteArray(32)
                raf.seek(tailEnd - 32L)
                raf.readFully(footer)
                if (matchesPreamble(footer)) {
                    val version = TagIo.le32(footer, 8)
                    val tagSize = TagIo.le32(footer, 12).toLong() and 0xFFFFFFFFL
                    val itemCount = TagIo.le32(footer, 16)
                    val flags = TagIo.le32(footer, 20)
                    val hasHeader = (flags and FLAG_HAS_HEADER) != 0
                    val totalBytes = tagSize + if (hasHeader) 32L else 0L
                    if ((version != 1000 && version != 2000) ||
                        tagSize < 32L ||
                        totalBytes > tailEnd ||
                        tagSize > TagCodecLimits.MAX_METADATA_BYTES
                    ) {
                        // Corrupt or oversized APEv2 trailer: fail closed instead of appending a duplicate tag.
                        return false
                    }
                    val itemsLen = (tagSize - 32L).toInt()
                    if (itemsLen > 0) {
                        val itemsBuf = ByteArray(itemsLen)
                        raf.seek(tailEnd - tagSize)
                        raf.readFully(itemsBuf)
                        if (!parseApeItems(itemsBuf, itemCount, existingItems)) return false
                    }
                    tailEnd - totalBytes
                } else {
                    tailEnd
                }
            } else {
                tailEnd
            }
        }

        val merged = mergeItems(existingItems, tags)
        val encodedApe = encodeApeV2(merged)

        BufferedInputStream(FileInputStream(inputFile), TagCodecLimits.COPY_BUFFER_BYTES).use { input ->
            BufferedOutputStream(FileOutputStream(outputFile), TagCodecLimits.COPY_BUFFER_BYTES).use { output ->
                if (!TagIo.copyExact(input, output, audioEnd)) return false
                output.write(encodedApe)
                output.flush()
            }
        }
        return true
    }

    /** False when the item list is damaged, so a rewrite never drops the items after the damage. */
    private fun parseApeItems(buf: ByteArray, itemCount: Int, out: MutableList<ApeItem>): Boolean {
        var pos = 0
        if (itemCount !in 0..4096) return false
        for (i in 0 until itemCount) {
            if (pos + 8 > buf.size) return false
            val valLen = TagIo.le32(buf, pos)
            val flags = TagIo.le32(buf, pos + 4)
            pos += 8
            if (valLen < 0) return false
            var keyEnd = pos
            while (keyEnd < buf.size && buf[keyEnd] != 0.toByte()) keyEnd++
            if (keyEnd >= buf.size) return false
            val key = String(buf, pos, keyEnd - pos, Charsets.US_ASCII)
            pos = keyEnd + 1
            if (pos + valLen > buf.size) return false
            val value = buf.copyOfRange(pos, pos + valLen)
            pos += valLen
            out.add(ApeItem(key, flags, value))
        }
        return true
    }

    private fun mergeItems(existing: List<ApeItem>, tags: EditableTags): List<ApeItem> {
        val replaced = KEYS_BY_FIELD.filterKeys(tags::writes).values.flatten()
            .mapTo(HashSet()) { it.uppercase(Locale.ROOT) }
        val out = existing.filterTo(ArrayList(existing.size + 8)) { item ->
            item.key.uppercase(Locale.ROOT) !in replaced
        }
        for ((field, keys) in KEYS_BY_FIELD) {
            tags.textToWrite(field)?.let { out.add(ApeItem(keys.first(), 0, it.toByteArray(Charsets.UTF_8))) }
        }
        return out
    }

    private fun encodeApeV2(items: List<ApeItem>): ByteArray {
        val body = ByteArrayOutputStream()
        for (item in items) {
            TagIo.writeLe32(body, item.value.size)
            TagIo.writeLe32(body, item.flags)
            body.write(item.key.toByteArray(Charsets.US_ASCII))
            body.write(0)
            body.write(item.value)
        }
        val bodyBytes = body.toByteArray()
        val tagSize = bodyBytes.size + 32 // items + footer (excludes header per APEv2 spec)

        val out = ByteArrayOutputStream(64 + bodyBytes.size)
        // Header
        out.write(buildHeaderOrFooter(tagSize, items.size, FLAG_HAS_HEADER or FLAG_IS_HEADER))
        // Items
        out.write(bodyBytes)
        // Footer
        out.write(buildHeaderOrFooter(tagSize, items.size, FLAG_HAS_HEADER))
        return out.toByteArray()
    }

    private fun buildHeaderOrFooter(tagSize: Int, itemCount: Int, flags: Int): ByteArray {
        val b = ByteArray(32)
        PREAMBLE.copyInto(b, 0)
        TagIo.writeLe32Bytes(b, 8, APE_VERSION_2000)
        TagIo.writeLe32Bytes(b, 12, tagSize)
        TagIo.writeLe32Bytes(b, 16, itemCount)
        TagIo.writeLe32Bytes(b, 20, flags)
        return b
    }

    private fun matchesPreamble(buf: ByteArray): Boolean {
        if (buf.size < 8) return false
        for (i in PREAMBLE.indices) if (buf[i] != PREAMBLE[i]) return false
        return true
    }
}
