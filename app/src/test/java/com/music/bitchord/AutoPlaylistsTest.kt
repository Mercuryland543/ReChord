package com.music.bitchord

import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.SongMark
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.autoplaylists.AutoLibrary
import com.music.bitchord.data.autoplaylists.AutoOrder
import com.music.bitchord.data.autoplaylists.AutoPlaylist
import com.music.bitchord.data.autoplaylists.AutoPlaylists
import com.music.bitchord.data.autoplaylists.AutoPreset
import com.music.bitchord.data.autoplaylists.AutoRules
import com.music.bitchord.data.autoplaylists.DEFAULT_AUTO_PLAYLISTS
import com.music.bitchord.data.autoplaylists.parseAutoPlaylists
import com.music.bitchord.data.autoplaylists.serializeAutoPlaylists
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.HeardSong
import com.music.bitchord.data.stats.HeardSongs
import com.music.bitchord.data.stats.StoredBucket
import com.music.bitchord.data.stats.TrackEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlaylistsTest {
    private val day = LocalDate.of(2026, 12, 30)
    private val now = 1_798_600_000_000L
    private val dayMs = 24L * 60 * 60 * 1000

    private fun song(
        id: String,
        artist: String = "Artist $id",
        addedDaysAgo: Int? = 400,
        genre: String? = null,
        year: Int? = null,
    ) = Song(
        videoId = id,
        title = "Title $id",
        artist = artist,
        thumbnailUrl = null,
        localUri = "content://$id",
        localGenre = genre,
        localYear = year,
        localDateAddedSeconds = addedDaysAgo?.let { (now - it * dayMs) / 1000 },
    )

    private fun heard(daysAgo: Int, plays: Int = 1, artist: String = "", ms: Long = 200_000L) =
        HeardSong(artist, now - daysAgo * dayMs, plays, ms)

    private fun mark(id: String, stars: Int = 0, vararg moods: SongMood) =
        id to SongMark(id, "", "", rating = stars, moods = moods.mapTo(HashSet()) { it.name })

    private fun fill(
        rules: AutoRules,
        songs: List<Song>,
        heard: Map<String, HeardSong> = emptyMap(),
        counts: Map<String, Int> = emptyMap(),
        marks: Map<String, SongMark> = emptyMap(),
        liked: Set<String> = emptySet(),
        day: LocalDate = this.day,
    ): List<String> = AutoLibrary(songs, heard, counts, marks, { it.videoId in liked }, now, day)
        .songsFor(AutoPlaylist("test", rules = rules)).map { it.videoId }

    @Test
    fun noRulesHoldTheWholeLibrary() {
        assertEquals(setOf("a", "b"), fill(AutoRules(), listOf(song("a"), song("b"))).toSet())
    }

    @Test
    fun neverHeardLeavesOutWhatWasPlayedButNotWhatWasSkipped() {
        val songs = listOf(song("played"), song("counted"), song("skipped"), song("new"))
        val result = fill(
            AutoPreset.UNHEARD.rules,
            songs,
            heard = mapOf("played" to heard(300), "skipped" to heard(1, plays = 0, ms = 4_000L)),
            counts = mapOf("content://counted" to 1),
        )
        assertEquals(setOf("skipped", "new"), result.toSet())
    }

    @Test
    fun forgottenFavoritesNeedTheStarsAndTheTimeAndStartWithTheOldest() {
        val songs = listOf("recent", "months", "never", "year", "three").map { song(it) }
        val result = fill(
            AutoPreset.FORGOTTEN_FAVORITES.rules,
            songs,
            heard = mapOf("recent" to heard(10), "months" to heard(100), "year" to heard(380), "three" to heard(200)),
            marks = mapOf(mark("recent", 5), mark("months", 4), mark("never", 5), mark("year", 4), mark("three", 3)),
        )
        assertEquals(listOf("never", "year", "months"), result)
    }

    @Test
    fun anArtistHeardLatelyAnywhereIsNotForgotten() {
        val songs = listOf(
            song("1", artist = "Known"), song("2", artist = "Known"),
            song("3", artist = "Streamed"),
            song("4", artist = "Forgotten"), song("5", artist = "Never"),
            song("6", artist = "Just added", addedDaysAgo = 2),
            song("7", artist = "Unknown Artist"),
        )
        val result = fill(
            AutoPreset.FORGOTTEN_ARTISTS.rules,
            songs,
            heard = mapOf(
                "1" to heard(5, artist = "Known"),
                "youtube" to heard(5, artist = "streamed"),
                "4" to heard(120, artist = "Forgotten"),
            ),
        )
        assertEquals(setOf("4", "5"), result.toSet())
    }

    @Test
    fun forgottenArtistsShareTheListOut() {
        val songs = (1..40).map { song("a$it", artist = "Prolific") } + song("b", artist = "Other")
        val result = fill(AutoPreset.FORGOTTEN_ARTISTS.rules, songs)
        assertEquals(6, result.size)
        assertTrue("b" in result)
    }

    @Test
    fun waitingForStarsAreTheUnratedOnesPlayedMost() {
        val result = fill(
            AutoPreset.UNRATED.rules,
            listOf(song("some"), song("most"), song("few"), song("rated")),
            heard = mapOf("some" to heard(1, plays = 4), "few" to heard(1, plays = 2), "rated" to heard(1, plays = 50)),
            counts = mapOf("content://most" to 9),
            marks = mapOf(mark("rated", 2), mark("some", 0, SongMood.CALM)),
        )
        assertEquals(listOf("most", "some"), result)
    }

    @Test
    fun genresMoodsDecadesAndLikesAllHaveToFit() {
        val songs = listOf(
            song("fits", genre = "Indie Rock", year = 1994),
            song("genre", genre = "Pop", year = 1994),
            song("decade", genre = "indie rock", year = 2004),
            song("mood", genre = "Indie Rock", year = 1999),
            song("unliked", genre = "Indie Rock", year = 1990),
        )
        val rules = AutoRules(
            genres = setOf("indie rock"), decades = setOf(1990), moods = setOf("CALM", "SAD"), likedOnly = true,
        )
        val calm = songs.filter { it.videoId != "mood" }.associate { mark(it.videoId, 0, SongMood.CALM) }
        assertEquals(listOf("fits"), fill(rules, songs, marks = calm, liked = songs.map { it.videoId }.toSet() - "unliked"))
    }

    @Test
    fun datesAddedCutBothWays() {
        val songs = listOf(song("new", addedDaysAgo = 3), song("old", addedDaysAgo = 200), song("unknown", addedDaysAgo = null))
        assertEquals(listOf("new"), fill(AutoRules(addedWithinDays = 7), songs))
        assertEquals(setOf("old", "unknown"), fill(AutoRules(addedBeforeDays = 30), songs).toSet())
    }

    @Test
    fun theShuffleHoldsForTheDayEvenWhenASongLeaves() {
        val songs = (1..30).map { song("$it") }
        val today = fill(AutoRules(), songs)
        assertEquals(today, fill(AutoRules(), songs.reversed()))
        assertEquals(today - "7", fill(AutoRules(), songs.filterNot { it.videoId == "7" }))
        assertNotEquals(today, fill(AutoRules(), songs, day = day.plusDays(1)))
    }

    @Test
    fun theLimitKeepsTheFrontOfTheOrder() {
        val songs = listOf(song("b", addedDaysAgo = 2), song("c", addedDaysAgo = 3), song("a", addedDaysAgo = 1))
        assertEquals(listOf("a", "b"), fill(AutoRules(order = AutoOrder.NEWEST, limit = 2), songs))
    }

    @Test
    fun theyAreStoredWholeAndStartAsThePresets() {
        val own = AutoPlaylist("x", "Mine", rules = AutoRules(stars = 3, genres = setOf("Pop"), order = AutoOrder.TITLE))
        assertEquals(listOf(own), parseAutoPlaylists(serializeAutoPlaylists(listOf(own))))
        assertEquals(DEFAULT_AUTO_PLAYLISTS, parseAutoPlaylists(null))
        assertEquals(DEFAULT_AUTO_PLAYLISTS, parseAutoPlaylists("not json"))
        // Every one of them deleted stays deleted.
        assertEquals(emptyList<AutoPlaylist>(), parseAutoPlaylists(serializeAutoPlaylists(emptyList())))
    }

    @Test
    fun oneThatCannotBeReadDoesNotTakeTheRest() {
        val raw = """[{"title":"no id"},{"id":"a","rules":{"order":"FROM_THE_FUTURE","stars":4,"other":1}}]"""
        assertEquals(listOf(AutoPlaylist("a", rules = AutoRules(stars = 4))), parseAutoPlaylists(raw))
    }

    @Test
    fun theirPagesAreDevicePlaylistsWithoutBeingStoredAsOne() {
        val id = DEFAULT_AUTO_PLAYLISTS.first().browseId
        assertTrue(AutoPlaylists.isAuto(id))
        assertTrue(OfflinePlaylists.isOfflinePlaylist(id))
        assertFalse(OfflinePlaylists.isLikedPage(id))
        assertEquals(null, OfflinePlaylists.get(id))
        assertFalse(AutoPlaylists.isAuto(OfflinePlaylists.PREFIX + "p123"))
    }

    @Test
    fun monthsAddUpPerSong() {
        val total = HeardSongs.sum(
            listOf(
                StoredBucket(month = "2026-11", tracks = listOf(TrackEntry("a", artist = "A", ms = 20_000, plays = 0, last = 5))),
                StoredBucket(month = "2026-12", tracks = listOf(TrackEntry("a", artist = "A", ms = 20_000, plays = 2, last = 9))),
            ),
        )
        assertEquals(mapOf("a" to HeardSong("A", 9, 2, 40_000)), total)
    }
}
