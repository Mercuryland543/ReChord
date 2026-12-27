package com.music.bitchord.data.genres

import com.music.bitchord.data.genres.LibraryGenresModel.Answer
import com.music.bitchord.data.genres.LibraryGenresModel.State
import com.music.bitchord.data.listedGenres
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryGenresTest {

    private fun one(name: String): MainGenre? = MainGenre.allOf(name).also { assertTrue("$name: $it", it.size <= 1) }.firstOrNull()

    @Test
    fun namesOfOneLibraryShareAShortList() {
        val expected = mapOf(
            MainGenre.HIP_HOP to listOf("Hip Hop", "Hip-Hop/Rap", "Rap", "Rap & Hip-Hop", "Rap/Hip Hop", "Alternative Rap", "HIP-HOP", "Trap"),
            MainGenre.RNB to listOf("R&B", "R&B/Soul", "R&B contemporáneo", "Contemporary R&B", "Alternative R&B", "Funk"),
            MainGenre.POP to listOf("Pop", "Pop Internacional", "Pop/General", "Adult Contemporary", "J-Pop"),
            MainGenre.K_POP to listOf("K-Pop"),
            MainGenre.ROCK to listOf("Rock", "Pop Rock", "Pop/Rock", "Rock latino", "Classic Rock", "Rock en español"),
            MainGenre.HARD_ROCK to listOf("Hard Rock"),
            MainGenre.METAL to listOf("Metal", "Nu Metal", "Alternative Metal", "Death Metal/Black Metal", "Folk Metal"),
            MainGenre.PUNK to listOf("Hardcore", "Pop Punk", "Punk"),
            MainGenre.ALTERNATIVE to listOf(
                "Alternative", "Alternativo", "Alternatif et Indé", "Alternative & Indie", "Alternative Rock",
                "Adult Alternative", "Rock y Alternativo", "Alternativo y Rock en español",
            ),
            MainGenre.INDIE to listOf("Indie Pop", "Indie Rock", "Indie Pop/Folk", "Rock Indie/Pop Rock"),
            MainGenre.ELECTRONIC to listOf(
                "Dance", "Dance & DJ", "Dance & DJ/Electronica", "Dance & DJ/General", "Dubstep", "Electro", "Electronic",
                "Electrónica", "Electro Pop/Electro Rock", "Électronique", "House",
            ),
            MainGenre.LATIN to listOf("Latino", "Latin", "Música Mexicana", "Pop Latino", "Baladas y Boleros", "Cumbia", "Banda"),
            MainGenre.URBANO to listOf("Reggaetón", "Urbano latino", "Latin Urban", "Latin Rap"),
            MainGenre.REGGAE to listOf("Reggae", "Ska"),
            MainGenre.FOLK to listOf("Folk", "Country", "Singer/Songwriter", "Cantautores"),
            MainGenre.JAZZ to listOf("Jazz", "Blues", "Latin Jazz"),
            MainGenre.CLASSICAL to listOf("Clásica", "Classical", "Klassik"),
            MainGenre.SOUNDTRACK to listOf("Musicales", "Películas/Juegos", "Soundtrack", "Bandas sonoras", "Original Score", "Anime"),
            MainGenre.LO_FI to listOf("LO-FI/Unknown", "Lofi"),
            MainGenre.OTHER to listOf("Música Africana", "Children's Music", "Spoken Word"),
        )
        for ((genre, names) in expected) for (name in names) assertEquals(name, genre, one(name))
    }

    @Test
    fun everyLabelIsItsOwnGenre() {
        for (genre in MainGenre.entries) {
            assertEquals(genre, MainGenre.of(genre.label))
            // A label goes through the splitter when it is listed, and has to survive it.
            assertEquals(listOf(genre.label), song(genre.label).copy(localListedGenre = genre.label).listedGenres())
        }
    }

    @Test
    fun namesThatSayNothingAreNoGenre() {
        for (name in listOf("", "Unknown", "Género desconocido", "Other", "Otros géneros".take(5), "Música", " / ")) {
            assertEquals(name, emptyList<MainGenre>(), MainGenre.allOf(name).filter { it != MainGenre.OTHER || name != "Otros" })
        }
        assertEquals(emptyList<String>(), listed(song("Unknown"), grouped = true))
    }

    @Test
    fun aTagWithSeveralGenresKeepsOnlyWhatAddsSomething() {
        assertEquals(listOf(MainGenre.METAL), MainGenre.allOf("Rock; Metal"))
        assertEquals(listOf(MainGenre.POP), MainGenre.allOf("Other; Pop"))
        assertEquals(listOf(MainGenre.POP, MainGenre.ROCK), MainGenre.allOf("Pop, Rock, Pop Rock"))
    }

    private fun song(genre: String?, title: String = "Uno", artist: String = "Grupo", album: String? = "Disco") = Song(
        videoId = title, title = title, artist = artist, thumbnailUrl = null, albumName = album, localGenre = genre,
    )

    private fun listed(song: Song, fixes: Map<String, GenreFix> = emptyMap(), grouped: Boolean): List<String> =
        song.copy(localListedGenre = LibraryGenresModel.listedGenre(song, fixes, grouped)).listedGenres()

    @Test
    fun groupingCanBeTurnedOff() {
        assertEquals(listOf("Hip-Hop/Rap"), listed(song("Hip Hop"), grouped = true))
        assertEquals(listOf("Hip Hop"), listed(song("Hip Hop"), grouped = false))
        assertEquals(emptyList<String>(), listed(song(null), grouped = true))
    }

    @Test
    fun aCorrectionHoldsUntilTheFileIsRetagged() {
        val item = LibraryGenresModel.items(listOf(song("Rock"), song(null, "Dos")).map(LibraryGenresModel::songOf)).single()
        val fixes = mapOf(item.key to LibraryGenresModel.fixOf(item, "Death Metal/Black Metal", now = 5))
        for (grouped in listOf(true, false)) {
            assertEquals(listOf("Metal"), listed(song("Rock"), fixes, grouped))
            assertEquals(listOf("Metal"), listed(song(null, "Dos"), fixes, grouped))
        }
        assertEquals(listOf("Jazz/Blues"), listed(song("Jazz"), fixes, grouped = true))
        assertEquals(listOf("Rock"), listed(song("Rock", artist = "Otro grupo"), fixes, grouped = true))
    }

    private fun item(vararg genres: String?): GenreItem =
        LibraryGenresModel.items(genres.mapIndexed { i, genre -> GenreSong("Canción $i", "Grupo", "Disco", genre) }).single()

    private fun proposal(found: String, vararg genres: String?): MainGenre? =
        LibraryGenresModel.proposal(item(*genres), GenreCheck(found = found, answeredAt = 1))

    @Test
    fun onlyARealDifferenceIsProposed() {
        assertEquals(MainGenre.METAL, proposal("Death Metal/Black Metal", null))
        assertEquals(MainGenre.LATIN, proposal("Música Mexicana", "Pop"))
        assertEquals(MainGenre.ROCK, proposal("Rock", "Rock", null))
        assertNull(proposal("Hip-Hop/Rap", "Rap/Hip Hop"))
        assertNull("broader than what is there", proposal("Rock", "Hard Rock"))
        assertNull("no better than what is there", proposal("Children's Music", "Pop"))
        assertEquals(MainGenre.POP, proposal("Pop", "Música Africana"))
    }

    @Test
    fun decisionsMoveAnItemAndUndoBringsItBack() {
        val item = item("Pop")
        assertEquals(State.WAITING, LibraryGenresModel.state(item, null, emptyMap()))
        val found = GenreCheck(found = "Metal", answeredAt = 1)
        assertEquals(State.REVIEW, LibraryGenresModel.state(item, found, emptyMap()))
        assertEquals(State.DECLINED, LibraryGenresModel.state(item, found.copy(declined = true), emptyMap()))
        val fixes = mapOf(item.key to LibraryGenresModel.fixOf(item, "Metal", 10), "x" to GenreFix("Pop", at = 20))
        assertEquals(State.APPLIED, LibraryGenresModel.state(item, found, fixes))
        assertEquals(setOf(item.key), LibraryGenresModel.withoutLast(fixes).keys)
        assertEquals(State.NOT_FOUND, LibraryGenresModel.state(item, GenreCheck(answeredAt = 1), emptyMap()))
    }

    @Test
    fun songsWithoutGenreAreAskedAboutFirstAndRefusalsSlowItDown() {
        fun of(name: String, genre: String?) = LibraryGenresModel.items(listOf(GenreSong("t", "Grupo", name, genre))).single()
        val items = listOf(of("a", "Rock"), of("b", "Música Africana"), of("c", null))
        var progress = GenreProgress()
        fun queue(now: Long) = LibraryGenresModel.queue(items, progress, emptyMap(), now).map { it.first.album }
        assertEquals(listOf("c", "b", "a"), queue(0))
        progress = LibraryGenresModel.record(progress, items[2].key, Answer.None, 1_000)
        assertTrue(progress.pausedUntil > 1_000)
        assertEquals("b", LibraryGenresModel.next(LibraryGenresModel.queue(items, progress, emptyMap(), 2_000), progress, 2_000)?.first?.album)
        progress = LibraryGenresModel.record(progress, items[1].key, Answer.Missing, 3_000)
        assertEquals(0L, progress.pausedUntil)
        assertEquals(listOf("c", "a"), queue(4_000))
        assertEquals(LibraryGenresModel.DAILY_LIMIT - 2, LibraryGenresModel.leftToday(progress, 4_000))
    }

    @Test
    fun onlyTheSameArtistsReleaseAnswers() {
        val results = AppleGenres.parse(
            """{"resultCount":3,"results":[
            {"artistName":"Rockabye Baby!","trackName":"Tití Me Preguntó","primaryGenreName":"Children's Music"},
            {"artistName":"Bad Bunny","trackName":"Tití Me Preguntó (Live)","collectionName":"Un Verano Sin Ti","primaryGenreName":"Urbano latino"},
            {"artistName":"Metro Boomin, A${'$'}AP Rocky & Roisee","trackName":"Am I Dreaming","primaryGenreName":"Hip-Hop/Rap"}]}""",
        )
        assertEquals("Urbano latino", AppleGenres.genreIn(results, "trackName", "Titi me pregunto", "Bad Bunny"))
        assertEquals("Urbano latino", AppleGenres.genreIn(results, "collectionName", "Un Verano Sin Ti (Deluxe)", "BAD BUNNY"))
        assertEquals("Hip-Hop/Rap", AppleGenres.genreIn(results, "trackName", "Am I Dreaming", "Metro Boomin"))
        assertNull(AppleGenres.genreIn(results, "trackName", "Am I Dreaming", "Otro"))
    }

    @Test
    fun aTitleCanNameTheArtist() {
        assertEquals("Arctic Monkeys" to "Do I Wanna Know?", AppleGenres.songToAsk(GenreSong("Arctic Monkeys - Do I Wanna Know?", "Slowliness*")))
        assertEquals("Queen" to "Bohemian Rhapsody - Remastered 2011", AppleGenres.songToAsk(GenreSong("Bohemian Rhapsody - Remastered 2011", "Queen")))
        assertNull(AppleGenres.songToAsk(GenreSong("Pista 1", "")))
        assertNotNull(LibraryGenresModel.keyOf(GenreSong("Pista 1", "")))
    }
}
