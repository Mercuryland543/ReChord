package com.music.bitchord

import com.music.bitchord.data.deezer.DeezerRelease
import com.music.bitchord.data.home.ArtistCheck
import com.music.bitchord.data.home.ArtistRelease
import com.music.bitchord.data.home.ArtistReleases
import com.music.bitchord.data.home.ServiceCheck
import com.music.bitchord.data.home.StoredReleases
import com.music.bitchord.data.home.YouTubeRelease
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistReleasesTest {
    private val today = LocalDate.of(2026, 12, 30)
    private val known = ArtistCheck(youtube = ServiceCheck("UC1", 1), deezer = ServiceCheck("9", 1))

    private fun song(title: String, artist: String) = Song("$title|$artist", title, artist, null)
    private fun deezer(title: String, date: String, kind: String = "album") = DeezerRelease("d-$title-$date", title, kind, date, null)
    private fun youtube(title: String, year: Int? = 2026, single: Boolean = false) =
        YouTubeRelease("MPRE-$title-$single", title, year, single, null)

    private fun update(previous: ArtistCheck, yt: List<YouTubeRelease>? = null, dz: List<DeezerRelease>? = null, day: LocalDate = today) =
        ArtistReleases.update("Artist", previous, yt, dz, day)

    @Test
    fun `the artists are those who lead the library's songs`() {
        val artists = ArtistReleases.artists(
            listOf(
                song("A", "Skepta"), song("B", "ROSALÍA; Rauw Alejandro"), song("C", "Rosalia"),
                song("D", "<unknown>"), song("E", "Various Artists"), song("F", "Tyler, The Creator"),
            ),
        )
        assertEquals(listOf("ROSALÍA", "Skepta", "Tyler, The Creator"), artists.map { it.name })
        assertEquals(2, artists.first().songs.size)
    }

    @Test
    fun `the first look lists what is recent and makes no news`() {
        val first = update(
            ArtistCheck(),
            listOf(youtube("New"), youtube("Undated")),
            listOf(deezer("New", "2026-12-20"), deezer("Old", "2020-01-01"), deezer("Soon", "2027-01-05"), deezer("Hits", "2026-12-01", "compile")),
        )
        assertEquals(listOf("New"), first.check.releases.map { it.title })
        assertEquals("MPRE-New-false", first.check.releases.single().browseId)
        assertTrue(first.news.isEmpty())
    }

    @Test
    fun `what one service misses the other finds, and what both have is told once`() {
        val both = update(known, listOf(youtube("Both"), youtube("Only YouTube")), listOf(deezer("Both (feat. X)", "2026-12-28"), deezer("Only Deezer", "2026-12-29")))
        assertEquals(setOf("Both (feat. X)", "Only YouTube", "Only Deezer"), both.news.map { it.title }.toSet())
        assertEquals(3, both.check.releases.size)
        assertTrue(update(both.check, listOf(youtube("Both"), youtube("Only YouTube")), listOf(deezer("Only Deezer", "2026-12-29"))).news.isEmpty())
    }

    @Test
    fun `Deezer dates later what YouTube Music had first, without telling again`() {
        val first = update(known, listOf(youtube("Song")), emptyList())
        assertEquals("2026-12-30", first.news.single().date)
        val second = update(first.check, listOf(youtube("Song")), listOf(deezer("Song", "2026-12-27")), today.plusDays(1))
        assertTrue(second.news.isEmpty())
        assertEquals("2026-12-27", second.check.releases.single().date)
    }

    @Test
    fun `an answer that comes back empty does not make everything news again`() {
        val first = update(known, null, listOf(deezer("Song", "2026-12-27")))
        val gone = update(first.check, null, emptyList())
        assertEquals(1, gone.check.releases.size)
        assertTrue(update(gone.check, null, listOf(deezer("Song", "2026-12-27"))).news.isEmpty())
    }

    @Test
    fun `an older release that only shows now is no news`() {
        assertTrue(update(known, listOf(youtube("Spring")), listOf(deezer("Spring", "2026-04-01"))).news.isEmpty())
        assertTrue(update(known, listOf(youtube("Ancient", 2019), youtube("No year", null))).check.releases.isEmpty())
        val late = update(known, null, listOf(deezer("Late", "2026-11-20")))
        assertTrue(late.news.isEmpty())
        assertEquals(1, late.check.releases.size)
    }

    @Test
    fun `an album named after its single is a release of its own`() {
        val single = update(known, listOf(youtube("Name", single = true)), listOf(deezer("Name", "2026-10-20", "single")))
        val album = update(
            single.check, listOf(youtube("Name"), youtube("Name", single = true)),
            listOf(deezer("Name", "2026-10-20", "single"), deezer("Name", "2026-12-29")),
        )
        assertEquals(listOf("2026-12-29"), album.news.map { it.date })
        assertEquals(setOf("MPRE-Name-false", "MPRE-Name-true"), album.check.releases.map { it.browseId }.toSet())
    }

    @Test
    fun `titles made of signs are told apart`() {
        assertEquals(2, update(known, null, listOf(deezer("÷", "2026-12-29"), deezer("=", "2026-12-29"))).news.size)
    }

    @Test
    fun `the list is newest first, without artists who left the library`() {
        val stored = StoredReleases(
            mapOf(
                "a" to ArtistCheck(releases = listOf(ArtistRelease("1", "One", "A", "2026-12-01"), ArtistRelease("2", "Duo", "A", "2026-12-20"))),
                "b" to ArtistCheck(releases = listOf(ArtistRelease("2", "Duo", "B", "2026-12-20"))),
                "gone" to ArtistCheck(releases = listOf(ArtistRelease("3", "Gone", "C", "2026-12-25"))),
            ),
        )
        val list = ArtistReleases.list(stored, ArtistReleases.artists(listOf(song("x", "A"), song("y", "B"))), today)
        assertEquals(listOf("2", "1"), list.map { it.id })
    }

    @Test
    fun `a search result is taken only when it is the release`() {
        val release = ArtistRelease("1", "Silk", "Wolf Alice", "2026-12-20", single = true)
        fun row(id: String, title: String, subtitle: String) = BrowseItem(id, title, subtitle, null, BrowseType.ALBUM)
        val right = row("right", "Silk", "Single • Wolf Alice • 2026")
        assertEquals(right, ArtistReleases.match(release, listOf(row("a", "Silk", "Album • Someone • 2026"), row("b", "Silk", "Single • Wolf Alice • 2015"), right)))
        assertNull(ArtistReleases.match(release, listOf(row("c", "Silk Road", "Single • Wolf Alice • 2026"))))
    }

    @Test
    fun `an artist is asked about once a day, an unknown one once a month`() {
        val hour = 3_600_000L
        val now = 1_000_000 * hour
        assertTrue(ArtistReleases.isDue(null, now))
        assertFalse(ArtistReleases.isDue(ServiceCheck("1", now - 5 * hour), now))
        assertTrue(ArtistReleases.isDue(ServiceCheck("1", now - 24 * hour), now))
        assertFalse(ArtistReleases.isDue(ServiceCheck(null, now - 24 * hour), now))
    }

    @Test
    fun `releases are found as YouTube Music lists them in Spanish`() {
        fun found(title: String, artist: String, row: String, subtitle: String) = ArtistReleases.match(
            ArtistRelease("1", title, artist, "2026-12-28"),
            listOf(BrowseItem("page", row, subtitle, null, BrowseType.ALBUM)),
        )?.browseId
        assertEquals("page", found("Felony", "Edgars Bukovskis", "Felony", "Single • Edgars Bukovskis y Aaron Kos • 2026"))
        assertEquals("page", found("Surfin' Boy", "Mr Demon", "Surfin' Boy", "EP • K-demon y Mr Demon • 2026"))
        assertEquals("page", found("Nereden ? (feat. Someone)", "Yogi", "Nereden ? (con Someone)", "Single • Yogi • 2026"))
    }

    @Test
    fun `a page is searched for once a day until it is found`() {
        val hour = 3_600_000L
        val now = 1_000_000 * hour
        val release = ArtistRelease("1", "Song", "A", "2026-12-28")
        assertTrue(ArtistReleases.needsPage(release, now))
        assertFalse(ArtistReleases.needsPage(release.copy(soughtAt = now - hour), now))
        assertTrue(ArtistReleases.needsPage(release.copy(soughtAt = now - 24 * hour), now))
        assertFalse(ArtistReleases.needsPage(release.copy(browseId = "page"), now))
    }
}
