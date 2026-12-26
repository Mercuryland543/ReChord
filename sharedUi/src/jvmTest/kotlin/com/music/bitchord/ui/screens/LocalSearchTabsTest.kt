package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSearchTabsTest {
    private fun hit(id: String) = BrowseItem(id, id, "", null, BrowseType.OTHER)

    @Test
    fun `only kinds that matched get a tab, with their count`() {
        val groups = LocalSearchGroups(artists = listOf(hit("x"), hit("y")))
        assertEquals(
            listOf(LocalSearchTab.ALL to 0, LocalSearchTab.SONGS to 5, LocalSearchTab.ARTISTS to 2),
            localSearchTabs(groups, 5),
        )
    }

    @Test
    fun `one kind of match needs no tabs`() {
        assertEquals(emptyList<Any>(), localSearchTabs(LocalSearchGroups(), 5))
        assertEquals(emptyList<Any>(), localSearchTabs(LocalSearchGroups(), 0))
    }

    @Test
    fun `a tab that ran out of matches falls back to the overview`() {
        val tabs = localSearchTabs(LocalSearchGroups(artists = listOf(hit("x"))), 5)
        assertEquals(LocalSearchTab.ARTISTS, shownLocalSearchTab(LocalSearchTab.ARTISTS, tabs))
        assertEquals(LocalSearchTab.ALL, shownLocalSearchTab(LocalSearchTab.GENRES, tabs))
    }
}
