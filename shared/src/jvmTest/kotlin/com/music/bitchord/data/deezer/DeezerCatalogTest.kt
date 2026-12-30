package com.music.bitchord.data.deezer

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

class DeezerCatalogTest {
    private val server = MockWebServer().apply { start() }
    private val deezer = DeezerCatalog(server.url("/"))

    @AfterTest
    fun stop() = server.shutdown()

    private fun answer(body: String) = server.enqueue(MockResponse().setBody(body))

    @Test
    fun `an artist's radio is read in order, without rows that say too little`() = runBlocking {
        answer(
            """{"data":[
                {"id":2,"title":"Miracle Aligner","duration":248,"artist":{"id":9,"name":"The Last Shadow Puppets"}},
                {"id":3,"title":"No artist"},
                {"id":4,"title":"Silk","artist":{"id":8,"name":"Wolf Alice"}}]}""",
        )
        assertEquals(
            listOf(
                DeezerTrack("2", "Miracle Aligner", "The Last Shadow Puppets", "9", 248_000),
                DeezerTrack("4", "Silk", "Wolf Alice", "8", 0),
            ),
            deezer.artistRadio("569"),
        )
        assertEquals("/artist/569/radio", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun `a search sends the words as they are`() = runBlocking {
        answer("""{"data":[]}""")
        assertEquals(emptyList(), deezer.search("Praise & A\$AP"))
        assertEquals("Praise & A\$AP", server.takeRequest().requestUrl!!.queryParameter("q"))
    }

    @Test
    fun `nothing to show is no failure, but a spent quota inside an HTTP 200 is`() = runBlocking<Unit> {
        answer("""{"error":{"type":"DataException","message":"no data","code":800}}""")
        assertEquals(emptyList(), deezer.artistRadio("1"))
        answer("""{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}""")
        assertEquals(4, assertFailsWith<DeezerException> { deezer.artistRadio("1") }.code)
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(503, assertFailsWith<DeezerException> { deezer.artistRadio("1") }.code)
    }

    @Test
    fun `an artist's releases keep their day and kind`() = runBlocking {
        answer(
            """{"data":[
                {"id":7,"title":"Opening Night","cover_big":"https://c/7.jpg","release_date":"2026-01-22","record_type":"single"},
                {"id":8,"title":"No day"}]}""",
        )
        assertEquals(
            listOf(DeezerRelease("7", "Opening Night", "single", "2026-01-22", "https://c/7.jpg")),
            deezer.releases("1182"),
        )
        assertEquals("/artist/1182/albums", server.takeRequest().requestUrl!!.encodedPath)
    }
}
