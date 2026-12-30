package com.music.bitchord.ui.components

import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MotionCoverTest {

    private fun choose(
        visible: List<String>,
        playing: Set<String> = emptySet(),
        room: Int = 3,
        random: Random? = null,
        clipOf: (String) -> Any = { it },
    ) = chooseCovers(visible, playing::contains, clipOf, room, random)

    @Test
    fun fillsTheRoomFromTheTop() = assertEquals(listOf("a", "b", "c"), choose(listOf("a", "b", "c", "d")))

    @Test
    fun coversAlreadyPlayingKeepTheirPlace() =
        assertEquals(listOf("d", "a", "b"), choose(listOf("a", "b", "c", "d"), playing = setOf("d", "gone")))

    @Test
    fun aLowerLimitStopsTheExtraOnes() =
        assertEquals(listOf("a"), choose(listOf("a", "b"), playing = setOf("a", "b"), room = 1))

    @Test
    fun differentClipsGoBeforeCopiesOfOne() =
        assertEquals(listOf("a1", "b1", "a2"), choose(listOf("a1", "a2", "a3", "b1"), clipOf = { it.first() }))

    @Test
    fun byLotReachesEveryCoverButNeverMoreThanTheRoom() {
        val visible = List(8) { "$it" }
        val picks = List(100) { choose(visible, random = Random(it)) }
        assertTrue(picks.all { it.size == 3 && it.distinct().size == 3 })
        assertEquals(visible.toSet(), picks.flatten().toSet())
    }

    @Test
    fun aReleaseIsLookedUpUnderEveryCreditInItsSubtitle() {
        val album = BrowseItem("id", "Discovery", "Album • Daft Punk • 2001", null, BrowseType.ALBUM)
        assertEquals(MotionSubject("", listOf("Album", "Daft Punk", "2001"), "Discovery"), album.motionSubject())
        assertNull(album.copy(type = BrowseType.PLAYLIST).motionSubject())
    }
}
