package com.music.bitchord

import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.SongMark
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.home.HomeMix
import com.music.bitchord.data.home.HomeMixKind
import com.music.bitchord.data.home.LibraryHome
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.app.feelingCards
import com.music.bitchord.ui.app.mixCards
import com.music.bitchord.ui.app.queueCovers
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryHomeTest {
    private val now = 1_800_000_000_000L
    private val dayMs = 86_400_000L
    private val day = LocalDate.of(2026, 12, 26)

    private fun song(n: Int, artist: String = "Artist ${n % 4}", album: String = "Album ${n % 6}", added: Long = 0) = Song(
        videoId = "content://media/$n",
        title = "Song number $n",
        artist = artist,
        thumbnailUrl = "cover$n",
        localUri = "content://media/$n",
        albumName = album,
        durationText = "3:00",
        localDateAddedSeconds = added,
    )

    private val library = (1..60).map { song(it, added = it.toLong()) }

    private fun mixes(
        recent: List<Song> = emptyList(),
        last: Map<String, Long> = emptyMap(),
        marks: List<SongMark> = emptyList(),
        on: LocalDate = day,
        songs: List<Song> = library,
    ) = LibraryHome.mixes(songs, recent, recent.map { it.localUri!! }, emptyMap(), last, marks, { false }, on, now)

    @Test
    fun `recent songs keep the played order, then what only the statistics remember`() {
        val last = mapOf(library[4].videoId to 50L, library[7].videoId to 90L, library[0].videoId to 200L)
        val recent = LibraryHome.recentSongs(library, listOf(library[2].localUri!!, library[0].localUri!!), last, 10)
        assertEquals(listOf(3, 1, 8, 5).map { "content://media/$it" }, recent.map { it.item.videoId })
        assertNull(recent[0].at)
        assertEquals(200L, recent[1].at)
    }

    @Test
    fun `a library nobody has played yet still gets one mix`() {
        assertEquals(listOf(HomeMixKind.RANDOM), mixes().map { it.kind })
        assertTrue(mixes(songs = emptyList()).isEmpty())
    }

    @Test
    fun `mixes hold all day and change the next`() {
        val recent = library.take(3)
        assertEquals(mixes(recent), mixes(recent))
        assertNotEquals(mixes(recent).last().songs, mixes(recent, on = day.plusDays(1)).last().songs)
    }

    @Test
    fun `recommended leaves out what was just heard and no mix repeats a song`() {
        val recent = library.take(8)
        val all = mixes(recent, recent.associate { it.videoId to now })
        val recommended = all.first { it.kind == HomeMixKind.RECOMMENDED }
        assertTrue(recommended.songs.none { it in recent })
        assertTrue(all.first { it.kind == HomeMixKind.UNPLAYED }.songs.none { it in recent })
        all.forEach { assertEquals(it.songs.size, it.songs.distinctBy { s -> s.videoId }.size) }
    }

    @Test
    fun `rediscover takes only songs left alone for a month`() {
        val last = library.take(6).associate { it.videoId to now - 40 * dayMs } +
            library.drop(6).take(6).associate { it.videoId to now - 5 * dayMs }
        val mix = mixes(library.take(1), last).first { it.kind == HomeMixKind.REDISCOVER }
        assertEquals(library.take(6).toSet(), mix.songs.toSet())
    }

    @Test
    fun `favorites need four stars`() {
        val marks = library.take(10).mapIndexed { i, s -> SongMark(s.videoId, s.title, s.artist, rating = if (i < 5) 4 else 3) }
        assertEquals(library.take(5).toSet(), mixes(marks = marks).first { it.kind == HomeMixKind.FAVORITES }.songs.toSet())
    }

    @Test
    fun `recent albums and artists follow the songs, each once`() {
        val duet = song(99, artist = "Lead feat. Guest", album = "Duets")
        val songs = library + duet + song(100, artist = "Guest", album = "Solo")
        val albums = LibraryHome.albumIndex(LocalGroups.albumsOf("local:all", songs, emptyList()))
        val artists = LibraryHome.artistIndex(songs, LocalGroups.artistsOf("local:all", songs))
        val heard = listOf(duet, library[0], library[6], library[1])
        assertEquals(listOf("Duets", "Album 1", "Album 2"), LibraryHome.recentGroups(heard, albums).map { it.title }.distinct())
        assertEquals("Lead", LibraryHome.recentGroups(heard, artists).first().title)
    }

    @Test
    fun `added albums are dated by their newest song`() {
        val albums = LocalGroups.albumsOf("local:all", library, emptyList())
        val added = LibraryHome.addedAlbums(albums)
        assertEquals("Album 0", added.first().item.title)
        assertEquals(60_000L, added.first().at)
        assertEquals(60, LibraryHome.addedSongs(library, 1).single().item.localDateAddedSeconds!!.toInt())
    }

    @Test
    fun `a queue shows four covers or one`() {
        assertEquals(4, queueCovers(library, 5).size)
        assertEquals("cover6", queueCovers(library, 5).first())
        assertEquals(1, queueCovers(library.take(3), 0).size)
        assertFalse(queueCovers(library, 0).contains(null))
    }

    @Test
    fun `each mix card carries the song its cover is from`() {
        val bare = song(1).copy(thumbnailUrl = null)
        val cards = mixCards(
            listOf(
                HomeMix(HomeMixKind.RECOMMENDED, listOf(bare, library[1], library[2])),
                HomeMix(HomeMixKind.RANDOM, listOf(library[1], library[2])),
                HomeMix(HomeMixKind.UNPLAYED, listOf(library[1])),
                HomeMix(HomeMixKind.FAVORITES, listOf(bare)),
            ),
            listOf("a", "b", "c", "d"),
        )
        // The second passes over the cover the first took; the third has no other to use.
        assertEquals(listOf(library[1], library[2], library[1], null), cards.map { it.coverSong })
        cards.forEach { assertEquals(listOf(it.coverSong?.thumbnailUrl), it.artwork) }
    }

    private fun mark(song: Song, rating: Int = 0, vararg moods: SongMood) =
        SongMark(song.videoId, song.title, song.artist, rating = rating, moods = moods.mapTo(HashSet()) { it.name })

    @Test
    fun `feelings are the moods in use, then exact star ratings, newest mark first`() {
        val marks = listOf(
            mark(library[0], 5, SongMood.SAD),
            mark(library[1], 4, SongMood.SAD, SongMood.HAPPY),
            mark(library[2], 5),
        )
        val feelings = LibraryHome.feelings(marks, library, localOnly = true)
        assertEquals(listOf("HAPPY", "SAD", "STARS_5", "STARS_4"), feelings.map { it.id })
        assertEquals(listOf(library[1], library[0]), feelings[1].songs)
        assertEquals(listOf(library[2], library[0]), feelings[2].songs)
        assertEquals(listOf(library[1]), feelings[3].songs)
        assertTrue(LibraryHome.feelings(emptyList(), library, localOnly = true).isEmpty())
    }

    @Test
    fun `feelings leave out deleted files, and streamed songs on a device-only app`() {
        val streamed = song(200).copy(videoId = "streamed", localUri = null)
        val marks = listOf(mark(song(99), 5), mark(streamed, 5))
        assertTrue(LibraryHome.feelings(marks, library, localOnly = true).isEmpty())
        assertEquals(listOf("streamed"), LibraryHome.feelings(marks, library, localOnly = false).single().songs.map { it.videoId })
    }

    @Test
    fun `each feeling card has a cover of its own and the song it is from`() {
        val marks = listOf(mark(library[0], 5, SongMood.SAD), mark(library[1], 5, SongMood.SAD))
        val feelings = LibraryHome.feelings(marks, library, localOnly = true)
        val cards = feelingCards(feelings, feelings.map { it.id })
        assertEquals(listOf(library[1], library[0]), cards.map { it.coverSong })
        assertEquals(listOf("2", "2"), cards.map { it.badge })
    }
}
