package com.music.bitchord

import com.music.bitchord.data.FastAudioTagReader
import com.music.bitchord.data.LocalTagWriter
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.LocalTagOverride
import com.music.bitchord.data.tags.AudioTagCodecRegistry
import com.music.bitchord.data.tags.CoverArtSpec
import com.music.bitchord.data.tags.EditableTags
import com.music.bitchord.data.tags.ExtraTagPayload
import com.music.bitchord.data.tags.FlacTagCodec
import com.music.bitchord.data.tags.Id3TagCodec
import com.music.bitchord.data.tags.LocalTagStorage
import com.music.bitchord.data.tags.OggTagCodec
import com.music.bitchord.data.tags.TagField
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Edits short tones encoded by FFmpeg in each container, tagged the way a real library is: a full
 * date, "3/12" track numbers, lyrics, a composer and a custom MOOD. The results are left in
 * `build/tag-edit-samples` so another decoder can compare the audio with the originals.
 */
class TagEditOnRealFilesTest {

    private val samples = listOf(
        "t.flac", "v23.mp3", "v24.mp3", "aac.m4a", "fast.m4a", "alac.m4a",
        "t.ogg", "t.opus", "t.wav", "t.aiff", "t.wv", "t.mka",
    )
    private val outDir = File("build/tag-edit-samples").apply { mkdirs() }

    private fun sample(name: String): File = File(outDir, "original-$name").apply {
        writeBytes(checkNotNull(TagEditOnRealFilesTest::class.java.getResourceAsStream("/tag-samples/$name")).readBytes())
    }

    /** What the editor dialog sends back for [file] when nothing was typed. */
    private fun shownTags(file: File): EditableTags {
        val tags = checkNotNull(FastAudioTagReader.readFile(file)) { "can't read ${file.name}" }
        return EditableTags(
            title = tags.title.orEmpty(),
            artist = tags.artist.orEmpty(),
            album = tags.album.orEmpty(),
            albumArtist = tags.albumArtist.orEmpty(),
            trackNumber = tags.trackNumber,
            discNumber = tags.discNumber,
            genre = tags.genre.orEmpty(),
            year = tags.year?.toString().orEmpty(),
        )
    }

    private fun edit(input: File, outName: String, tags: EditableTags): File {
        val output = File(outDir, outName)
        val file = FastAudioTagReader.readFile(input)
        val changes = tags.copy(untouched = LocalTagStorage.fieldsMatchingFile(tags, file))
        val codec = checkNotNull(AudioTagCodecRegistry.resolve(input))
        assertTrue("${codec.name} refused ${input.name}", codec.rewrite(input, output, changes))
        assertTrue(input.name, LocalTagStorage.stillPlaysTheSame(input, output, input.extension, coverMayChange = false))
        return output
    }

    private fun File.holds(text: String): Boolean {
        val bytes = readBytes()
        return listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE).any { bytes.indexOf(text.toByteArray(it)) >= 0 }
    }

    private fun ByteArray.indexOf(needle: ByteArray): Int =
        (0..size - needle.size).firstOrNull { at -> needle.indices.all { this[at + it] == needle[it] } } ?: -1

    @Test
    fun changingOnlyTheGenreKeepsEverythingElse() {
        val lossy = listOf("3/12", "1/2", "2020-05-01", "Compositora", "mi comentario", "primera línea de letra", "alegre", "-3.21 dB")
        for (name in samples) {
            val input = sample(name)
            val before = shownTags(input)
            val output = edit(input, "genre-$name", before.copy(genre = "Rock alternativo"))
            assertEquals(name, before.copy(genre = "Rock alternativo"), shownTags(output))
            for (text in lossy.filter { input.holds(it) }) assertTrue("$name lost \"$text\"", output.holds(text))
        }
    }

    @Test
    fun changingEveryFieldIsReadBackTheSame() {
        val wanted = EditableTags("Otro título", "Otra artista", "Otro álbum", "Otro grupo", 7, 2, "Cumbia", "1999")
        for (name in samples) {
            val output = edit(sample(name), "all-$name", wanted)
            assertEquals(name, wanted, shownTags(output))
        }
    }

    @Test
    fun oggAndOpusTakeACoverWithoutLosingTheirTags() {
        for (name in listOf("t.ogg", "t.opus")) {
            val input = sample(name)
            val output = File(outDir, "cover-$name")
            val cover = CoverArtSpec(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 0xFF.toByte(), 0xD9.toByte()))
            assertTrue(OggTagCodec.rewriteWithExtras(input, output, null, ExtraTagPayload(coverArt = cover, replaceCover = true)))
            assertEquals(shownTags(input), shownTags(output))
            assertTrue(output.holds("METADATA_BLOCK_PICTURE="))
            assertTrue(output.holds("primera línea de letra"))
        }
    }

    @Test
    fun oldITunesFrameSizesDoNotLoseTheFramesAfterThem() {
        fun frame(id: String, payload: ByteArray): ByteArray = ByteArrayOutputStream().apply {
            write(id.toByteArray())
            write(byteArrayOf(0, 0, (payload.size shr 8).toByte(), payload.size.toByte(), 0, 0))
            write(payload)
        }.toByteArray()
        val body = frame("APIC", ByteArray(300) { 7 }) + frame("TCOM", byteArrayOf(3) + "Compositora".toByteArray())
        val header = "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, (body.size shr 7).toByte(), (body.size and 0x7F).toByte())
        val tags = EditableTags("T", "A", "", "", null, null, "Rock", "")

        val rewritten = checkNotNull(Id3TagCodec.rewriteTagBlock(header + body, tags))
        assertTrue(rewritten.indexOf(ByteArray(300) { 7 }) > 0)
        assertTrue(rewritten.indexOf("Compositora".toByteArray()) > 0)
        // A frame running past the tag means damage: refuse rather than drop what follows.
        val damaged = (header + body).also { it[10 + 6] = 0x7F }
        assertNull(Id3TagCodec.rewriteTagBlock(damaged, tags))
    }

    @Test
    fun aDamagedCommentBlockIsRefused() {
        val good = FlacTagCodec.encodeVorbisComments("v", listOf("TITLE" to "a", "COMPOSER" to "b"))
        assertEquals("v", FlacTagCodec.parseVorbisCommentsPreserving(good, ArrayList()))
        assertNull(FlacTagCodec.parseVorbisCommentsPreserving(good.copyOf(good.size - 1), ArrayList()))
    }

    private val song = Song(
        videoId = "local:1", title = "T", artist = "A", thumbnailUrl = null, albumName = "Al",
        localGenre = "Pop", localYear = 2020, localUri = "content://media/external/audio/media/1",
    )

    @Test
    fun appOnlyValuesAreStillWrittenToTheFile() {
        val shown = EditableTags("T", "A", "Al", "", null, null, "Pop", "2020")
        assertEquals(
            setOf(TagField.TITLE, TagField.ARTIST, TagField.ALBUM, TagField.GENRE, TagField.YEAR),
            LocalTagWriter.fieldsLeftAlone(song, shown, override = null),
        )
        assertFalse(TagField.GENRE in LocalTagWriter.fieldsLeftAlone(song, shown, LocalTagOverride(genre = "Pop")))
        // A blank field may be one the row doesn't know, so it is never assumed to match the file.
        assertFalse(TagField.ALBUM_ARTIST in LocalTagWriter.fieldsLeftAlone(song, shown, override = null))
    }

    @Test
    fun anAlbumEditTouchesOnlyItsFields() {
        val patch = LocalTagWriter.BatchTagPatch(genre = "Rock", year = "")
        val tags = LocalTagWriter.applyBatchPatch(song, patch)
        assertEquals("Rock", tags.genre)
        assertEquals(TagField.entries.toSet() - TagField.GENRE - TagField.YEAR, tags.untouched)
        assertTrue(TagField.ALBUM !in LocalTagWriter.applyBatchPatch(song, patch, LocalTagOverride(albumName = "Al")).untouched)

        val override = LocalTagWriter.patchOverride(
            LocalTagOverride(title = "Mío"), song.copy(localGenre = "Rock", localYear = null), patch,
        )
        assertEquals(
            LocalTagOverride(title = "Mío", genre = "Rock", clearedFields = setOf(LocalTagOverride.FIELD_YEAR)),
            override,
        )
    }
}
