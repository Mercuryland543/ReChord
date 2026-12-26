package com.music.bitchord

import com.music.bitchord.ui.screens.countFigure
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistCountFigureTest {
    @Test
    fun `the scale stays with the number in any language`() {
        mapOf(
            "1.2M subscribers" to "1.2M",
            "1.2M" to "1.2M",
            "4.99 M de suscriptores" to "4.99 M",
            "4,99 Mio. Abonnenten" to "4,99 Mio.",
            "392 mil suscriptores" to "392 mil",
            "823 subscribers" to "823",
            "1.234" to "1.234",
            "12 miembros" to "12",
            "123万人" to "123万",
        ).forEach { (text, figure) -> assertEquals(text, figure, countFigure(text)) }
    }

    @Test
    fun `a number with an unknown scale is not shown without it`() {
        assertEquals(null, countFigure("4,99 xyz Abonnenten"))
        assertEquals(null, countFigure("Público mensual: 37.9 M"))
        assertEquals(null, countFigure(null))
    }
}
