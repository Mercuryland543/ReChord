package com.music.bitchord.data.spotify

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpotifyCoverSearchTest {
    private fun root(text: String) = Json.parseToJsonElement(text).jsonObject

    private fun track(id: String, sources: String) = """
        {"item":{"data":{"name":"All Caps","uri":"spotify:track:$id",
          "artists":{"items":[{"profile":{"name":"Madvillain"}},{"profile":{"name":"MF DOOM"}}]},
          "albumOfTrack":{"name":"Madvillainy","coverArt":{"sources":[$sources]}}}}}"""

    @Test
    fun readsTheWidestCoverOncePerAlbum() {
        val sources = """{"url":"https://i.scdn.co/mid","width":300},{"url":"https://i.scdn.co/big","width":640},
            {"url":"https://i.scdn.co/small","width":64}"""
        val covers = SpotifyCoverSearch.parse(
            root("""{"data":{"searchV2":{"tracksV2":{"items":[${track("a", sources)},${track("b", sources)},${track("c", "")}]}}}}"""),
        )
        assertEquals(
            listOf(SpotifyCover("a", "All Caps", "Madvillain, MF DOOM", "Madvillainy", "https://i.scdn.co/big")),
            covers,
        )
    }

    @Test
    fun noResultsIsEmptyButARefusalIsAnError() {
        assertTrue(SpotifyCoverSearch.parse(root("""{"data":{"searchV2":{"tracksV2":{"items":[]}}}}""")).isEmpty())
        assertFailsWith<IllegalStateException> {
            SpotifyCoverSearch.parse(root("""{"errors":[{"message":"nope"}]}"""))
        }
    }

    @Test
    fun recognisesARetiredHash() {
        assertTrue(SpotifyCoverSearch.isStaleHash(root("""{"errors":[{"message":"PersistedQueryNotFound"}]}""")))
        assertFalse(SpotifyCoverSearch.isStaleHash(root("""{"data":{}}""")))
    }

    @Test
    fun readsTheGuestTokenAndTheSearchScript() {
        assertEquals("BQx-1", SpotifyCoverSearch.guestTokenIn("""{"session":{"accessToken":"BQx-1","isAnonymous":true}}"""))
        assertNull(SpotifyCoverSearch.guestTokenIn("<html></html>"))
        assertEquals(
            listOf("xpui-routes-search.0123abcd.js"),
            SpotifyCoverSearch.searchChunksIn("""{42:"xpui-routes-search",7:"x"}...{42:"0123abcd",7:"89abcdef"}"""),
        )
    }

    @Test
    fun onlyKnownCoverSizesHaveAnOriginal() {
        assertEquals(
            "https://i.scdn.co/image/ab67616d000082c1ff",
            SpotifyCoverSearch.originalSizeOf("https://i.scdn.co/image/ab67616d0000b273ff"),
        )
        assertNull(SpotifyCoverSearch.originalSizeOf("https://i.scdn.co/image/other"))
    }
}
