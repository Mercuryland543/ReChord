package com.music.bitchord.data.genres

import com.music.bitchord.data.LocalGenreSplitter
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The genres the library is listed under, and the only ones. Every name a file
 * or a service uses lands in one of them, in whatever language it is written,
 * so "Hip Hop" and "Rap/Hip Hop" are one row and the list stays short.
 *
 * To change the list, change this and [RULES]; nothing else names a genre.
 * What the listener corrected is stored as text and sorted again from here.
 */
internal enum class MainGenre(val label: String) {
    HIP_HOP("Hip-Hop/Rap"),
    RNB("R&B/Soul"),
    POP("Pop"),
    K_POP("K-Pop"),
    ROCK("Rock"),
    HARD_ROCK("Hard Rock"),
    METAL("Metal"),
    PUNK("Punk/Hardcore"),
    ALTERNATIVE("Alternativo"),
    INDIE("Indie"),
    ELECTRONIC("Electrónica/Dance"),
    LATIN("Latino"),
    URBANO("Reggaetón/Urbano"),
    REGGAE("Reggae"),
    FOLK("Folk/Country"),
    JAZZ("Jazz/Blues"),
    CLASSICAL("Clásica"),
    SOUNDTRACK("Bandas sonoras"),
    LO_FI("Lo-Fi"),
    OTHER("Otros"),
    ;

    /** Whether this only says less than [other] does: a Metal song is not wrong for being called Rock elsewhere. */
    fun isBroaderThan(other: MainGenre): Boolean = when (this) {
        ROCK -> other == HARD_ROCK || other == METAL || other == PUNK || other == ALTERNATIVE || other == INDIE
        ALTERNATIVE -> other == INDIE
        POP -> other == K_POP
        LATIN -> other == URBANO
        ELECTRONIC -> other == LO_FI
        else -> false
    }

    companion object {
        /**
         * Tried from the top, and the first with a phrase in the name wins, so
         * the particular comes before the general: "Pop Latino" is latino and
         * "Rock latino" is rock. A phrase is whole words; `*` ends a prefix.
         */
        private val RULES: List<Pair<MainGenre, List<String>>> = listOf(
            LO_FI to listOf("lo fi", "lofi", "chillhop"),
            K_POP to listOf("k pop", "kpop", "korean", "coreano", "coreana", "k rap"),
            METAL to listOf("metal", "metalcore", "deathcore", "djent", "grindcore", "thrash", "numetal"),
            SOUNDTRACK to listOf(
                "soundtrack*", "banda sonora", "bandas sonoras", "bande originale", "ost", "score", "musical", "musicales",
                "musicals", "pelicula*", "film*", "movie*", "cine", "cinema", "tv", "television", "juegos", "videojuegos",
                "game*", "video game*", "jeux", "anime", "disney", "broadway",
            ),
            URBANO to listOf(
                "reggaet*", "regueton*", "raggaeton", "urbano", "urbana", "latin urban", "urban latin*", "latin trap",
                "trap latino", "latin rap", "latin hip hop", "rap latino", "hip hop latino", "dembow", "perreo", "neoperreo",
            ),
            HIP_HOP to listOf("hip hop", "hiphop", "rap", "trap", "drill", "grime", "gangsta", "boom bap", "g funk", "turntablism"),
            POP to listOf("dance pop", "pop dance", "synth pop", "synthpop"),
            ALTERNATIVE to listOf("post punk", "emo", "new wave"),
            ROCK to listOf("garage rock", "blues rock", "electronic rock"),
            ELECTRONIC to listOf("hardcore techno", "happy hardcore", "uk hardcore"),
            PUNK to listOf("punk", "hardcore", "post hardcore", "screamo", "oi"),
            RNB to listOf(
                "r b", "rnb", "r n b", "rhythm and blues", "soul", "neo soul", "funk", "motown", "urban", "quiet storm",
            ),
            FOLK to listOf("alternative country", "alt country", "alternative folk"),
            ALTERNATIVE to listOf(
                "alternative", "alternativo", "alternativa", "alternatif", "alternativ", "alternativas", "alt rock",
                "alternrock", "grunge", "shoegaze", "britpop", "brit pop", "dream pop", "gothic", "goth", "darkwave",
            ),
            INDIE to listOf("indie", "indi", "inde", "indies", "independiente", "independent", "bedroom pop"),
            HARD_ROCK to listOf("hard rock", "hardrock", "heavy rock", "stoner rock", "glam rock"),
            REGGAE to listOf("reggae", "ska", "dancehall", "dub", "ragga", "roots reggae", "rocksteady"),
            FOLK to listOf("folk rock", "country rock", "folk pop", "country pop"),
            ELECTRONIC to listOf(
                "electr*", "elektr*", "dance", "edm", "house", "techno", "trance", "dubstep", "drum bass", "drum and bass",
                "drum n bass", "dnb", "breakbeat", "ambient", "downtempo", "trip hop", "synthwave", "hardstyle", "idm",
                "chillout", "chill out", "chill", "club", "dj", "disco", "garage", "jungle", "phonk", "hyperpop", "vaporwave",
                "eurodance", "big beat", "bass", "rave", "industrial",
            ),
            JAZZ to listOf("latin jazz", "jazz latino"),
            ROCK to listOf("rock", "rock n roll", "rockabilly", "psychedelic", "psicodelico", "psicodelica", "aor"),
            LATIN to listOf(
                "latin", "latino", "latina", "latinos", "latine", "salsa", "bachata", "merengue", "cumbia*", "ranchera*",
                "mariachi*", "nortena*", "norteno*", "banda", "corrido*", "tropical", "bolero*", "balada*", "mexican*",
                "vallenato*", "tango*", "bossa nova", "samba", "mpb", "sertanejo", "brasil*", "brazil*", "trova",
                "flamenco", "grupera*", "grupero", "tejano", "huapango*", "duranguense", "sierreno*",
            ),
            JAZZ to listOf("jazz", "blues", "swing", "bebop", "bop", "big band", "ragtime", "dixieland"),
            CLASSICAL to listOf(
                "classical*", "clasica*", "clasico", "classique", "klassik", "classica", "opera*", "orchestral", "orquesta*",
                "symphon*", "sinfon*", "baroque", "barroco", "chamber", "choral", "piano", "sonata",
            ),
            FOLK to listOf(
                "folk*", "country", "americana", "bluegrass", "singer songwriter", "cantautor*", "acoustic", "acustic*",
            ),
            POP to listOf(
                "pop", "j pop", "jpop", "mandopop", "cantopop", "adult contemporary", "easy listening", "oldies",
                "vocal", "chanson", "schlager", "variete*", "boy band",
            ),
        )

        /** Names that say nothing, as if the file had none. */
        private val EMPTY_NAMES = setOf(
            "", "unknown", "unknown genre", "desconocido", "genero desconocido", "inconnu", "other", "others", "otro",
            "otros", "autre", "autres", "misc", "miscellaneous", "varios", "various", "general", "genre", "genero",
            "music", "musica", "musique", "none", "n a", "null", "undefined", "sin genero", "default", "blank",
        )

        private val byLabel = entries.associateBy(MainGenre::label)
        private val known = ConcurrentHashMap<String, List<MainGenre>>()
        private const val KNOWN_LIMIT = 2_000

        /** Where one genre [name] goes, or null when it names none. */
        fun of(name: String): MainGenre? {
            byLabel[name]?.let { return it }
            val words = foldedForMatch(name)
            if (words in EMPTY_NAMES) return null
            val text = " $words "
            return RULES.firstOrNull { (_, phrases) -> phrases.any { text.hasPhrase(it) } }?.first ?: OTHER
        }

        /**
         * Everything a whole genre tag says, without the parts that only repeat
         * it: "Rock; Metal" is Metal, and "Other; Pop" is Pop.
         */
        fun allOf(tag: String?): List<MainGenre> {
            if (tag.isNullOrBlank()) return emptyList()
            known[tag]?.let { return it }
            val found = LocalGenreSplitter.split(tag).mapNotNull(::of).distinct()
            val listed = found.filterNot { genre ->
                (genre == OTHER && found.size > 1) || found.any(genre::isBroaderThan)
            }
            if (known.size >= KNOWN_LIMIT) known.clear()
            known[tag] = listed
            return listed
        }

        private fun String.hasPhrase(phrase: String): Boolean =
            if (phrase.endsWith('*')) contains(" ${phrase.dropLast(1)}") else contains(" $phrase ")
    }
}

private val MARKS = Regex("\\p{M}+")

/** Lower case, no accents, and one space for anything that is not a letter or a digit. */
internal fun foldedForMatch(text: String): String {
    val plain = if (text.all { it.code < 128 }) text else MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFKD), "")
    val out = StringBuilder(plain.length)
    for (char in plain.lowercase(Locale.ROOT)) {
        if (char.isLetterOrDigit()) out.append(char)
        // An apostrophe joins: "don't" and "dont" are the same word.
        else if (char != '\'' && char != '’' && out.isNotEmpty() && out.last() != ' ') out.append(' ')
    }
    return out.toString().trimEnd()
}
