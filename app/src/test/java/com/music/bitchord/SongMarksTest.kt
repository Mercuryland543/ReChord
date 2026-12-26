package com.music.bitchord

import com.music.bitchord.data.SongMood
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.parseSongMarks
import com.music.bitchord.data.serializeSongMarks
import com.music.bitchord.data.withSongMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongMarksTest {
    private val song = Song(videoId = "a", title = "Title", artist = "Artist", thumbnailUrl = "art", albumName = "Album")

    @Test
    fun `marks survive being stored`() {
        val marks = withSongMark(emptyMap(), song, 4, setOf(SongMood.HAPPY, SongMood.PARTY))
        val restored = parseSongMarks(serializeSongMarks(marks))
        assertEquals(marks, restored)
        assertEquals("Album", restored.getValue("a").toSong().albumName)
    }

    @Test
    fun `taking off the last star and mood removes the mark`() {
        val marks = withSongMark(emptyMap(), song, 3, emptySet())
        assertTrue(withSongMark(marks, song, 0, emptySet()).isEmpty())
    }

    @Test
    fun `an unreadable or out of range store is survived`() {
        assertTrue(parseSongMarks(null).isEmpty())
        assertTrue(parseSongMarks("not json").isEmpty())
        assertEquals(5, parseSongMarks("""[{"id":"a","title":"t","artist":"x","rating":99}]""").getValue("a").rating)
    }
}
