package com.music.bitchord.data.innertube

import com.music.bitchord.data.model.HomeFilter
import com.music.bitchord.data.model.ShelfLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class HomeFeedParsingTest {
    private val album = """{"musicTwoRowItemRenderer":{
        "title":{"runs":[{"text":"Album"}]},"subtitle":{"runs":[{"text":"Artist"}]},
        "navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_a"}}}}"""
    private val episode = """{"musicMultiRowListItemRenderer":{
        "title":{"runs":[{"text":"Episode"}]},"secondTitle":{"runs":[{"text":"Show"}]},
        "onTap":{"watchEndpoint":{"videoId":"ep1"}}}}"""

    private fun shelf(renderer: String, title: String, item: String) = """{"$renderer":{
        "header":{"musicCarouselShelfBasicHeaderRenderer":{"title":{"runs":[{"text":"$title"}]}}},
        "contents":[$item]}}"""

    private fun chip(title: String, browseId: String, params: String?) = """{"chipCloudChipRenderer":{
        "text":{"runs":[{"text":"$title"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"$browseId"
        ${params?.let { ""","params":"$it"""" }.orEmpty()}}}}}"""

    private val page = Json.parseToJsonElement(
        """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{
        "header":{"chipCloudRenderer":{"chips":[${chip("Relax", "FEmusic_home", "abc")},
            ${chip("Relax", "FEmusic_home", "abc")},${chip("Sin", "FEmusic_home", null)},${chip("Otra", "FEmusic_x", "z")}]}},
        "contents":[${shelf("musicCarouselShelfRenderer", "Albums", album)},
            ${shelf("musicImmersiveCarouselShelfRenderer", "Big", album)},
            ${shelf("musicCarouselShelfRenderer", "Keep listening", episode)}]
        }}}}]}}}""",
    ).jsonObject

    @Test
    fun filtersCarryTheRequestThatAppliesThem() {
        assertEquals(listOf(HomeFilter("Relax", "abc")), InnertubeParser.parseHomeFilters(page))
    }

    @Test
    fun homeReadsLargeCarouselsAndEpisodesWhereAsked() {
        val shelves = InnertubeParser.parseHome(page, episodes = true)
        assertEquals(listOf("Albums", "Big", "Keep listening"), shelves.map { it.title })
        val listening = shelves.last()
        assertEquals("ep1" to "Show", listening.items.single().let { it.videoId to it.subtitle })
        assertEquals(ShelfLayout.LIST, listening.layout)
        assertEquals(listOf("Albums", "Big"), InnertubeParser.parseHome(page).map { it.title })
        assertEquals(shelves.map { it.title }, InnertubeParser.parseHomeContinuation(page).map { it.title })
    }
}
