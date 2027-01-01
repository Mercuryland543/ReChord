package com.music.bitchord.headphones

import com.music.bitchord.playback.HeadphoneCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoEqLibraryTest {

    private val models = HeadphoneCatalog.parse(
        """
        # Index
        This is a list of all equalization profiles.

        - [Apple AirPods Pro](./crinacle/711%20in-ear/Apple%20AirPods%20Pro) by crinacle on 711
        - [Samsung Galaxy Buds2](./crinacle/711%20in-ear/Samsung%20Galaxy%20Buds2) by crinacle on 711
        - [Samsung Galaxy Buds2 Pro](./Rtings/HMS%20II.3%20in-ear/Samsung%20Galaxy%20Buds2%20Pro) by Rtings on HMS II.3
        - [Sony WF-1000XM4 (ANC on)](./Super%20Review/in-ear/Sony%20WF-1000XM4%20(ANC%20on)) by Super Review
        - [Sony WF-1000XM5](./Rtings/Bruel%20&%20Kjaer%205128%20in-ear/Sony%20WF-1000XM5) by Rtings on Bruel & Kjaer 5128
        - [Sony WF-1000XM5](./oratory1990/in-ear/Sony%20WF-1000XM5) by oratory1990
        - [Bad](./../../elsewhere) by nobody
        """.trimIndent().lineSequence(),
    )

    @Test
    fun `a model measured twice is listed once, by the preferred hand`() {
        assertEquals(5, models.size)
        val sony = models.single { it.name == "Sony WF-1000XM5" }
        assertEquals(listOf("oratory1990", "Rtings"), sony.measurements.map { it.source })
        assertEquals(
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/oratory1990/in-ear/" +
                "Sony%20WF-1000XM5/Sony%20WF-1000XM5%20ParametricEQ.txt",
            AutoEqLibrary.profileUrl(sony.measurements.first().path),
        )
        val brackets = models.single { it.name == "Sony WF-1000XM4 (ANC on)" }
        assertEquals("Super%20Review/in-ear/Sony%20WF-1000XM4%20(ANC%20on)", brackets.measurements.single().path)
    }

    @Test
    fun `headphones are recognised by their Bluetooth name`() {
        fun match(name: String) = HeadphoneCatalog.match(models, name)?.name
        assertEquals("Sony WF-1000XM5", match("WF-1000XM5"))
        assertEquals("Sony WF-1000XM5", match("LE_WF-1000XM5"))
        assertEquals("Samsung Galaxy Buds2 Pro", match("Galaxy Buds2 Pro (A1B2)"))
        assertEquals("Apple AirPods Pro", match("AirPods Pro"))
        assertNull(match("JBL Flip 6"))
        assertNull(match("Car"))
        assertNull(match(""))
    }

    @Test
    fun `a search takes words in any order and ignores dashes`() {
        fun search(text: String) = HeadphoneCatalog.search(models, text, 10).map { it.name }
        assertEquals("Sony WF-1000XM5", search("wf1000 xm5 sony").single())
        assertEquals(listOf("Samsung Galaxy Buds2", "Samsung Galaxy Buds2 Pro"), search("galaxy buds"))
        assertEquals(1, HeadphoneCatalog.search(models, "galaxy buds", 1).size)
        assertTrue(search("  - ").isEmpty())
    }
}
