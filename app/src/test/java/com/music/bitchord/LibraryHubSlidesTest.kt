package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.screens.HUB_SLIDES_PER_TILE
import com.music.bitchord.ui.screens.LocalFolderTab
import com.music.bitchord.ui.screens.boxBlur
import com.music.bitchord.ui.screens.hubSlideCovers
import com.music.bitchord.ui.screens.hubSlideIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryHubSlidesTest {
    private fun song(id: Int, album: Int = id, hiRes: Boolean = false, cover: String? = "cover:$id") = Song(
        videoId = "song$id",
        title = "Song $id",
        artist = "Artist ${id % 5}",
        thumbnailUrl = cover,
        albumName = "Album $album",
        sourceHiRes = hiRes,
        localDateAddedSeconds = id.toLong(),
    )

    private fun covers(songs: List<Song>, missing: Set<String> = emptySet()) =
        hubSlideCovers(songs, emptyList(), emptyList(), emptyMap()) { it in missing }

    @Test
    fun `an album lends a tile one cover, however many of its songs have their own`() {
        val picked = covers(List(40) { song(it, album = it % 3) }).getValue(LocalFolderTab.SONGS)
        assertEquals(3, picked.size)
    }

    @Test
    fun `a tile takes a few covers, one from each artist on the artists' tile`() {
        val all = covers(List(200) { song(it) })
        assertEquals(HUB_SLIDES_PER_TILE, all.getValue(LocalFolderTab.ALBUMS).size)
        assertEquals(5, all.getValue(LocalFolderTab.ARTISTS).size)
    }

    @Test
    fun `a tile only shows what is in it`() {
        val all = covers(List(60) { song(it, hiRes = it == 7) })
        assertEquals(listOf("cover:7"), all.getValue(LocalFolderTab.HI_RES))
        assertEquals("cover:59", all.getValue(LocalFolderTab.RECENTLY_ADDED).first())
        assertTrue(all.getValue(LocalFolderTab.MOST_PLAYED).isEmpty())
        assertTrue(all.getValue(LocalFolderTab.PLAYLISTS).isEmpty())
    }

    @Test
    fun `songs without a cover, or with one known not to load, are passed over`() {
        val songs = listOf(song(1, cover = null), song(2), song(3))
        assertEquals(listOf("cover:3"), covers(songs, missing = setOf("cover:2")).getValue(LocalFolderTab.SONGS))
        assertTrue(covers(emptyList()).values.all { it.isEmpty() })
    }

    @Test
    fun `the pick stays the same while the library does`() {
        val songs = List(100) { song(it) }
        assertEquals(covers(songs), covers(songs))
    }

    @Test
    fun `a quarter of the tiles change at each turn and all of them within four`() {
        val before = List(12) { hubSlideIndex(turn = 0, position = it, count = 5) }
        assertEquals(List(12) { 0 }, before)
        for (turn in 0 until 4) {
            assertEquals(3, (0 until 12).count { hubSlideIndex(turn, it, 5) != hubSlideIndex(turn + 1, it, 5) })
        }
        assertEquals(List(12) { 1 }, List(12) { hubSlideIndex(turn = 4, position = it, count = 5) })
        assertEquals(0, hubSlideIndex(turn = 99, position = 3, count = 1))
    }

    @Test
    fun `the blur leaves one colour alone and spreads an edge`() {
        val flat = IntArray(64) { 0xFF336699.toInt() }
        boxBlur(flat, 8, 8, radius = 2, passes = 3)
        assertTrue(flat.all { it == 0xFF336699.toInt() })
        val edge = IntArray(64) { if (it % 8 < 4) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        boxBlur(edge, 8, 8, radius = 2, passes = 1)
        val row = edge.take(8).map { it and 0xFF }
        assertEquals(row.sorted(), row)
        assertTrue(row[3] in 1..254)
    }
}
