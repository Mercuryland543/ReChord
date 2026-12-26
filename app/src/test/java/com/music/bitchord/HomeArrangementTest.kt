package com.music.bitchord

import com.music.bitchord.data.home.Arrangement
import com.music.bitchord.ui.app.TAB_HOME
import com.music.bitchord.ui.app.TAB_LIBRARY
import com.music.bitchord.ui.app.TAB_LOCAL
import com.music.bitchord.ui.app.TAB_SEARCH
import com.music.bitchord.ui.app.bottomTabIds
import com.music.bitchord.ui.app.homeArrangementOf
import com.music.bitchord.ui.app.homeSections
import com.music.bitchord.ui.screens.LibraryHomeSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeArrangementTest {
    private val all = listOf("a", "b", "c")
    private fun read(stored: String) = Arrangement.read(stored, all) { it }

    @Test
    fun `nothing stored is the shipped order, all showing`() {
        assertEquals(all.map { Arrangement.Entry(it) }, read(""))
    }

    @Test
    fun `an arrangement survives being saved`() {
        val chosen = listOf(Arrangement.Entry("c"), Arrangement.Entry("a", visible = false), Arrangement.Entry("b"))
        assertEquals("c,-a,b", Arrangement.write(chosen) { it })
        assertEquals(chosen, read("c,-a,b"))
    }

    @Test
    fun `what is new goes last and what is gone or repeated is dropped`() {
        assertEquals(
            listOf(Arrangement.Entry("c"), Arrangement.Entry("a"), Arrangement.Entry("b")),
            read("c,gone,-old,c"),
        )
    }

    @Test
    fun `the YouTube Music section is only offered where there is YouTube Music`() {
        assertTrue(homeSections("", localOnly = false).any { it.item == LibraryHomeSection.YOUTUBE })
        assertFalse(homeSections("", localOnly = true).any { it.item == LibraryHomeSection.YOUTUBE })
    }

    @Test
    fun `arranging in local-only mode keeps what was chosen for YouTube Music`() {
        val stored = "year,-youtube,mixes"
        val shown = homeSections(stored, localOnly = true).map { it.copy(visible = it.item != LibraryHomeSection.MIXES) }
        assertTrue(homeArrangementOf(shown, stored).startsWith("year,-youtube,-mixes,"))
    }

    @Test
    fun `the bar keeps each mode's order until it is arranged`() {
        assertEquals(listOf(TAB_HOME, TAB_LIBRARY, TAB_LOCAL, TAB_SEARCH), bottomTabIds("", false, TAB_HOME))
        assertEquals(listOf(TAB_HOME, TAB_LOCAL, TAB_LIBRARY, TAB_SEARCH), bottomTabIds("", true, TAB_HOME))
        assertEquals(listOf(TAB_LOCAL, TAB_HOME, TAB_SEARCH), bottomTabIds("local,-library,home", false, TAB_HOME))
    }

    @Test
    fun `Home cannot be hidden, and a hidden tab shows while it is open`() {
        assertEquals(listOf(TAB_HOME, TAB_SEARCH), bottomTabIds("-home,-library,-local", false, TAB_HOME))
        assertEquals(listOf(TAB_HOME, TAB_LOCAL, TAB_SEARCH), bottomTabIds("home,-library,-local", false, TAB_LOCAL))
    }
}
