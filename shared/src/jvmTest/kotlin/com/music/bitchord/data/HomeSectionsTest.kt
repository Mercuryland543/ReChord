package com.music.bitchord.data

import com.music.bitchord.data.model.HomeSections
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class HomeSectionsTest {
    @Test
    fun homePromotesRecentsAndQuickPicksAndHidesOnlyTheDefaultShelves() {
        val titles = listOf("Albums", "Top songs", "Quick picks", "Trending", "Recents", "Trending community playlists")
        val items = listOf(ShelfItem("One", "", null, "1", null), ShelfItem("Two", "", null, "2", null))
        val feed = titles.map { HomeShelf(it, items) }
        assertEquals(
            listOf("Recents", "Quick picks", "Albums", "Trending community playlists"),
            HomeSections.arrange(feed, mapOf(HomeSections.RECENTS to true)).map { it.title },
        )
        val overrides = mapOf(HomeSections.RECENTS to false, HomeSections.TRENDING to true)
        assertEquals(
            listOf("Quick picks", "Albums", "Trending", "Trending community playlists"),
            HomeSections.arrange(feed, overrides).map { it.title },
        )
    }

    @Test
    fun homeFiltersRetiredShelvesAndOrdersDiscoveryBeforeLibrary() {
        val titles = listOf(
            "From the community", "Listen again", "TOMORROW X TOGETHER - PERFECT STORM",
            "Albums & singles", "Music videos", "New music videos", "Fresh finds, old favorites",
            "Your daily discover", "Mixed for you", "From your library",
        )
        val feed = titles.map { HomeShelf(it, emptyList()) }
        assertEquals(
            listOf("Mixed for you", "Your daily discover", "Fresh finds, old favorites", "Listen again", "From your library", "From the community"),
            HomeSections.arrange(feed, emptyMap()).map { it.title },
        )
    }

    @Test
    fun localizedKnownShelvesAndBrowseEndpointsKeepTheirVisibilityId() {
        assertEquals(HomeSections.QUICK_PICKS, HomeSections.key(HomeShelf("Lựa chọn nhanh", emptyList())))
        val shelf = HomeShelf("Albums", emptyList(), moreBrowseId = "browse")
        val hidden = mapOf(HomeSections.key(shelf) to false)
        assertFalse(HomeSections.visible(HomeSections.key(shelf.copy(title = "Álbumes")), hidden))
    }

    @Test
    fun homeFiltersSpecificArtistsAndAlbumsAndKeepsDynamicCategories() {
        val tracks = listOf(
            ShelfItem("First track", "Avril Lavigne", null, "1", null, albumTitle = "Let Go"),
            ShelfItem("Second track", "Avril Lavigne", null, "2", null, albumTitle = "Let Go"),
        )
        val artist = HomeShelf("Avril Lavigne", tracks)
        val channel = HomeShelf("Skate Avenue PH", tracks, subjectBrowseId = "UCchannel")
        val album = HomeShelf("Let Go", tracks)
        val linkedAlbum = HomeShelf("Under My Skin", tracks, subjectBrowseId = "MPREb_album")
        val categories = listOf("Forgotten Favorites", "Featured Playlist", "Mixed for You", "A new general shelf")
        val general = categories.map { HomeShelf(it, tracks) }
        val feed = listOf(artist, channel, album, linkedAlbum) + general

        assertEquals(
            listOf("Mixed for You", "Forgotten Favorites", "Featured Playlist", "A new general shelf"),
            HomeSections.arrange(feed, emptyMap()).map { it.title },
        )
        assertFalse(HomeSections.retainLegacyLabel("feed:avril lavigne", "Avril Lavigne"))
        assertEquals(true, HomeSections.retainLegacyLabel("feed:featured playlist", "Featured Playlist"))
    }

    @Test
    fun theFeedAsServedKeepsItsOrderAndItsArtistAndSingleCardShelves() {
        val card = ShelfItem("Don't Forget", "", null, null, "MPREb_x")
        val songs = listOf(ShelfItem("One", "", null, "1", null), ShelfItem("Two", "", null, "2", null))
        val feed = listOf(
            HomeShelf("Mixes de canciones", songs),
            HomeShelf("Novedad de Imagine Dragons", listOf(card)),
            HomeShelf("mgk", songs, subjectBrowseId = "UCmgk"),
            HomeShelf("Quick picks", songs),
            HomeShelf("Empty", emptyList()),
            HomeShelf("Recents", songs),
        )
        val served = listOf("Mixes de canciones", "Novedad de Imagine Dragons", "mgk", "Quick picks")
        assertEquals(served, HomeSections.asServed(feed, emptyMap()).map { it.title })
        assertEquals(
            listOf("Recents") + served.drop(1),
            HomeSections.asServed(
                feed,
                mapOf(HomeSections.RECENTS to true, "feed:mixes de canciones" to false),
            ).map { it.title },
        )
    }

    @Test
    fun theAppsOwnBlocksStartOff() {
        HomeSections.offByDefault.forEach { assertFalse(HomeSections.visible(it, emptyMap()), it) }
        assertEquals(true, HomeSections.visible(HomeSections.QUICK_PICKS, emptyMap()))
    }

    @Test
    fun radioShortcutSitsBelowExploreAndHonorsVisibilityOverrides() {
        val exploreIdx = HomeSections.shelves.indexOf(HomeSections.EXPLORE)
        val radioIdx = HomeSections.shelves.indexOf(HomeSections.RADIO)
        assertEquals(exploreIdx + 1, radioIdx)
        assertEquals(true, HomeSections.visible(HomeSections.RADIO, mapOf(HomeSections.RADIO to true)))
        assertFalse(HomeSections.visible(HomeSections.RADIO, mapOf(HomeSections.RADIO to false)))
    }
}
