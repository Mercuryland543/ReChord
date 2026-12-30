package com.music.bitchord.data.backup

import com.music.bitchord.data.backup.SongIdentity.rewritten
import com.music.bitchord.data.model.Song
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongIdentityTest {

    private fun media(id: Int) = "content://media/external/audio/media/$id"

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String? = "Album",
        length: String? = "3:20",
        path: String? = null,
        size: Long? = null,
    ) = Song(
        videoId = id, title = title, artist = artist, thumbnailUrl = null, durationText = length,
        albumName = album, localUri = id, localPath = path, localFileSizeBytes = size,
    )

    private fun saved(song: Song) = SavedSong.of(song)!!

    @Test
    fun `the same number on another phone is not the same song`() {
        val old = saved(song(media(7), "Mine"))
        val library = listOf(song(media(7), "Someone else's"), song(media(90), "Mine"))
        assertEquals(media(90), SongIdentity.match(listOf(old), library)[old]?.videoId)
    }

    @Test
    fun `the file itself is recognised under other tags and in another folder`() {
        val old = saved(song(media(1), "Edited title", path = "/storage/emulated/0/Music/a/01.flac", size = 900))
        val library = listOf(
            song(media(5), "Raw title", path = "/storage/1A2B-3C4D/New/01.flac", size = 900),
            song(media(6), "Raw title", path = "/storage/1A2B-3C4D/Other/01.flac", size = 901),
        )
        assertEquals(media(5), SongIdentity.match(listOf(old), library)[old]?.videoId)
    }

    @Test
    fun `tags find the recording of the same length and album`() {
        val old = saved(song(media(1), "Canción", album = "En vivo", length = "5:01"))
        val library = listOf(
            song(media(2), "Cancion", album = "Estudio", length = "3:40"),
            song(media(3), "CANCIÓN", album = "En Vivo", length = "5:02"),
        )
        assertEquals(media(3), SongIdentity.match(listOf(old), library)[old]?.videoId)
    }

    @Test
    fun `a song nothing vouches for is left waiting`() {
        val old = saved(song(media(1), "Intro", album = "One", length = "0:30"))
        val library = listOf(song(media(1), "Outro"), song(media(2), "Intro", album = "Two", length = "4:00"))
        assertTrue(SongIdentity.match(listOf(old), library).isEmpty())
    }

    @Test
    fun `numbers are taken out wherever they are and come back as the new ones`() {
        val file = "file:///storage/emulated/0/Music/it%27s.flac"
        val songs = listOf(saved(song(media(12), "A")), saved(song(file, "B")))
        val neutral = SongIdentity.Neutralizer(songs, "/data/new/files/custom_art")
        val setting = """[{"id":"${media(12)}","art":"https://x/y.jpg"},{"song|$file":"$file#0:90","n":1.50}]"""
        val before = Json.parseToJsonElement("""{"a":"${media(12)}","deep":${Json.encodeToString(setting)}}""")

        val clean = before.rewritten { SongIdentity.rewrittenText(it, neutral::rewrite) }
        assertFalse("content://media" in clean.toString() || "file://" in clean.toString())
        assertTrue("https://x/y.jpg" in clean.toString() && "1.50" in clean.toString())

        val back = mapOf(SongIdentity.placeholder(media(12)) to media(12), SongIdentity.placeholder(file) to file)
        assertEquals(before, clean.rewritten { text -> SongIdentity.rewrittenText(text) { SongIdentity.relinked(it, back) } })
    }

    @Test
    fun `a number in no list is taken out too and one is never mistaken for a longer one`() {
        val neutral = SongIdentity.Neutralizer(listOf(saved(song(media(1), "A"))), "/covers")
        val offsets = neutral.rewrite("${media(1)}=120\n${media(12)}=-40\nabcdefghijk=5")
        assertEquals(
            "${SongIdentity.placeholder(media(1))}=120\n${SongIdentity.placeholder(media(12))}=-40\nabcdefghijk=5",
            offsets,
        )
    }

    @Test
    fun `covers picked by hand point at this install`() {
        val neutral = SongIdentity.Neutralizer(emptyList(), "/data/user/0/new/files/custom_art")
        assertEquals(
            "file:///data/user/0/new/files/custom_art/art_1.jpg",
            neutral.rewrite("file:///data/user/0/old/files/custom_art/art_1.jpg"),
        )
    }

    @Test
    fun `what is already waiting stays waiting through a second backup`() {
        val waiting = saved(song(media(3), "Late"))
        val neutral = SongIdentity.Neutralizer(listOf(waiting), "/covers")
        val placeholder = SongIdentity.placeholder(media(3))
        assertEquals(placeholder, neutral.rewrite(placeholder))
        assertTrue(placeholder in neutral.used)
    }

    @Test
    fun `ordinary titles that look like json are left alone`() {
        for (title in listOf("[Intro]", "{ }", "[1]", "[\"a\"]", "#1", "a|b=c")) {
            assertEquals(title, SongIdentity.rewrittenText(title) { it })
        }
    }
}
