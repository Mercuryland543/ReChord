package com.music.bitchord

import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.LocalSearchIndex
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSearchIndexTest {
    private fun song(id: String, artist: String, album: String?, genre: String? = null) = Song(
        videoId = id, title = "Title $id", artist = artist, thumbnailUrl = null, albumName = album, localGenre = genre,
    )

    private val index = LocalSearchIndex(
        listOf(
            song("1", "Beyoncé", "Lemonade", "Pop"),
            song("2", "Beyoncé", "Renaissance", "House"),
            song("3", "Mitski", "Puberty 2", "Indie Pop"),
        ),
    )

    @Test
    fun `an artist is found without accents, with their albums`() {
        val found = index.matching("beyonce") { null }
        assertEquals(listOf("Beyoncé"), found.artists.map { it.title })
        assertEquals(BrowseType.ARTIST, found.artists.single().type)
        assertTrue(LocalGroups.isArtist(found.artists.single().browseId))
        assertEquals(setOf("Lemonade", "Renaissance"), found.albums.map { it.title }.toSet())
        assertTrue(found.genres.isEmpty())
    }

    @Test
    fun `a known photo stands in for the album cover`() {
        assertEquals("photo:Mitski", index.matching("mitski") { "photo:$it" }.artists.single().thumbnailUrl)
    }

    @Test
    fun `genres match by name and an empty search finds nothing`() {
        assertEquals(setOf("Pop", "Indie Pop"), index.matching("pop") { null }.genres.map { it.title }.toSet())
        assertTrue(index.matching(" ") { null }.isEmpty)
    }
}
