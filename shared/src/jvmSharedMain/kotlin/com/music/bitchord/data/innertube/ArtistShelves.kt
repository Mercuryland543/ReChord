package com.music.bitchord.data.innertube

import java.text.Normalizer
import java.util.Locale

/**
 * Whether an artist page's shelf is its live performances, concert dates or
 * merchandise rather than its catalogue. Those are left off the page.
 *
 * YouTube names a shelf only by its title, in the app's language, so the title
 * is all there is to go on. An unknown wording keeps the shelf: showing one too
 * many is a smaller mistake than hiding an artist's albums.
 */
internal fun isLiveOrShopShelf(title: String): Boolean {
    val plain = Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace(ACCENTS, "")
        .lowercase(Locale.ROOT)
    if (PHRASES.any { it in plain }) return true
    return plain.split(NOT_LETTERS).any { word ->
        word in WORDS || WORD_STARTS.any { word.startsWith(it) }
    }
}

private val ACCENTS = Regex("\\p{Mn}+")
private val NOT_LETTERS = Regex("[^\\p{L}]+")

private val WORDS = setOf(
    "shop", "store", "tienda", "loja", "boutique", "negozio", "sklep", "tour", "tours", "gira", "turne",
)

/** Beginnings, so "Liveauftritte", "concerts" and "концерты" need no entry each. */
private val WORD_STARTS = listOf(
    "live", "concert", "concierto", "konzert", "koncert", "konser", "merch", "концерт", "event", "evento",
)

/** Already without accents, the way a title is compared. */
private val PHRASES = listOf(
    "en vivo", "en directo", "ao vivo", "dal vivo", "en direct", "na zywo", "вживую", "живые", "живое",
    "canlı", "truc tiep", "langsung", "ライブ", "コンサート", "라이브", "콘서트", "现场", "現場", "演唱会", "演唱會",
    "הופעות", "בהופעה", "การแสดงสด", "คอนเสิร์ต", "लाइव",
).map { Normalizer.normalize(it, Normalizer.Form.NFD).replace(ACCENTS, "") }
