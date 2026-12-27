package com.music.bitchord

import com.music.bitchord.data.SongCover
import com.music.bitchord.data.SongCovers
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongCoversTest {
    private val song = Song(videoId = "v1", title = "All Caps", artist = "Madvillain", thumbnailUrl = "own")

    @After
    fun reset() {
        AppSettings.songCovers.value = emptyMap()
    }

    @Test
    fun `a cover belongs to its song alone`() {
        SongCovers.choose(song, "spotify")
        assertEquals("spotify", SongCovers.urlFor(song))
        assertNull(SongCovers.urlFor(song.copy(videoId = "v2")))
    }

    @Test
    fun `picking twice still remembers the first cover`() {
        SongCovers.choose(song, "one")
        SongCovers.choose(song.copy(thumbnailUrl = "one"), "two")
        assertEquals(SongCover("two", original = "own"), AppSettings.songCovers.value["v1"])
    }

    @Test
    fun `clearing gives the song its own cover back`() {
        SongCovers.choose(song, "spotify")
        val before = AppSettings.songCovers.value
        SongCovers.clear(song)
        assertFalse(SongCovers.isChosen(song))
        assertEquals(mapOf("v1" to "own"), SongCovers.changes(before, AppSettings.songCovers.value))
    }

    @Test
    fun `a device song is drawn from its saved file but counts as chosen`() {
        val local = song.copy(localUri = "content://1")
        SongCovers.choose(local, "spotify")
        assertNull(SongCovers.urlFor(local))
        assertTrue(SongCovers.isChosen(local))
    }
}
