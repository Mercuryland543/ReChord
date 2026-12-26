package com.music.bitchord.data.canvas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CanvasStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val clip = CanvasArtwork(
        url = "https://a/square.m3u8", title = "Song", artist = "Artist", album = "Album",
        source = CanvasSource.APPLE, portraitUrl = "https://a/tall.m3u8",
    )
    private val write = { url: String, into: File -> into.writeText(url); true }

    private fun store() = CanvasStore(folder.root).also { it.load() }

    @Test
    fun outlivesTheProcess() {
        assertTrue(store().save("song|1", clip, write))
        val reopened = store()
        assertEquals(2, reopened.clipCount)
        val saved = reopened.saved("song|1", null)
        assertEquals(clip, saved)
        val local = reopened.local(saved!!)
        assertEquals(clip.url, File(local.url.removePrefix("file://")).readText())
        assertEquals(clip.portraitUrl, File(local.portraitUrl!!.removePrefix("file://")).readText())
        assertEquals(clip.url, local.fallbackUrl)
    }

    @Test
    fun aFailedDownloadLeavesNothingAndReplacesNothing() {
        val store = store()
        assertFalse(store.save("song|1", clip) { _, into -> into.writeText("half"); false })
        assertNull(store.saved("song|1", null))
        assertEquals(0, folder.root.listFiles()!!.size)

        store.save("song|1", clip, write)
        assertFalse(store.save("song|1", clip.copy(url = "https://a/new.m3u8", portraitUrl = null)) { _, _ -> false })
        assertEquals(clip, store.saved("song|1", null))
    }

    @Test
    fun oneRenditionIsEnoughAndIsAllThatPlaysOffline() {
        val store = store()
        store.save("song|1", clip) { url, into -> if ("tall" in url) write(url, into) else false }
        assertFalse(store.isComplete("song|1", clip))
        assertEquals(clip.url, store.local(clip).url)
        assertTrue(store.local(clip).fallbackUrl!!.startsWith("file://"))
        val offline = store.localOnly(clip)!!
        assertTrue(offline.url.startsWith("file://"))
        assertNull(offline.fallbackUrl)
    }

    @Test
    fun anAlbumClipServesItsOtherSongsButNotOtherAlbums() {
        val store = store()
        store.save("song|1", clip, write)
        fun like(title: String, artist: String, album: String?) =
            store.savedLike(title, artist, album, needsPortrait = true, spotifyAllowed = true)
        assertNotNull(like("Another", "Artist", "album"))
        assertNotNull(like("Song", "Artist", null))
        assertNull(like("Another", "Artist", null))
        assertNull(like("Another", "Artist", "Other"))
        assertNull(like("Another", "Someone", "Album"))
    }

    @Test
    fun aSpotifyClipIsItsSongsOnly() {
        val store = store()
        store.save("song|1", clip.copy(source = CanvasSource.SPOTIFY), write)
        assertNull(store.savedLike("Another", "Artist", "Album", needsPortrait = false, spotifyAllowed = true))
        assertNotNull(store.savedLike("Song", "Artist", "Album", needsPortrait = false, spotifyAllowed = true))
        assertNull(store.savedLike("Song", "Artist", "Album", needsPortrait = false, spotifyAllowed = false))
        assertNull(store.saved("song|1", spotify = false))
        assertNotNull(store.saved("song|1", spotify = true))
    }

    @Test
    fun aReplacedClipGoesOnlyWhenNothingElseUsesIt() {
        val store = store()
        store.save("song|1", clip, write)
        store.save("song|2", clip, write)
        val newer = clip.copy(url = "https://a/newer.m3u8", portraitUrl = null)
        store.save("song|1", newer, write)
        assertEquals(3, store.clipCount)
        store.save("song|2", newer, write)
        assertEquals(1, store.clipCount)
        store.deleteAll()
        assertEquals(0, store().clipCount)
    }
}
