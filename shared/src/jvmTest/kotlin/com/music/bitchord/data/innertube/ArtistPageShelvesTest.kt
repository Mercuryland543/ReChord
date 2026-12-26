package com.music.bitchord.data.innertube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class ArtistPageShelvesTest {

    @Test
    fun liveConcertAndShopShelvesAreRecognised() {
        listOf(
            "Live performances", "Presentaciones en vivo", "Actuaciones en directo", "Conciertos", "Tienda",
            "Performances en direct", "Liveauftritte", "Ao vivo", "Merch", "Upcoming events", "ライブ パフォーマンス", "라이브 공연",
        ).forEach { assertTrue(isLiveOrShopShelf(it), it) }
    }

    @Test
    fun catalogueShelvesStay() {
        listOf(
            "Albums", "Álbumes", "Singles & EPs", "Sencillos y EP", "Videos", "Featured on", "Playlists", "Listas",
            "Fans might also like", "A los fans también les puede gustar", "Podcasts", "アルバム", "Discography", "Detours",
        ).forEach { assertFalse(isLiveOrShopShelf(it), it) }
    }

    @Test
    fun parsedPageHasPlayCountsAndNoLiveShelf() {
        fun run(text: String, link: String? = null) = """{"text":"$text"${
            link?.let { ""","navigationEndpoint":{"browseEndpoint":{"browseId":"$it"}}""" }.orEmpty()
        }}"""
        fun column(run: String) = """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[$run]}}}"""
        fun shelf(title: String, id: String) = """{"musicCarouselShelfRenderer":{
            "header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"$title"}]}}},
            "contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Item"}]},
              "subtitle":{"runs":[{"text":"2020"}]},
              "navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}]}}"""
        val row = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"v1"},"flexColumns":[
            ${column(run("1999"))},${column(run("Artist 2", "UCx"))},
            ${column(run("65 M de reproducciones"))},${column(run("Album 7", "MPREb_x"))}]}}"""
        val page = InnertubeParser.parseArtistPage(
            Json.parseToJsonElement(
                """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":
                {"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[$row]}},
                ${shelf("Álbumes", "MPREb_a")},${shelf("Presentaciones en vivo", "MPREb_b")}]}}}}]}}}""",
            ).jsonObject,
        )
        assertEquals(mapOf("v1" to "65 M de reproducciones"), page.songPlays)
        assertEquals(listOf("Álbumes"), page.sections.map { it.title })
    }
}
