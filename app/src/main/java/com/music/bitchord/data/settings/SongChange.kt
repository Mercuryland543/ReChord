package com.music.bitchord.data.settings

/**
 * How one song gives way to the next, as the single choice Settings offers.
 *
 * Stored as the two settings it has always been — whether songs are mixed, and
 * how many seconds they fade for — so what was saved before still means the same.
 */
enum class SongChange {
    /** One ends, the other starts. */
    NORMAL,

    /** The two overlap for a set number of seconds. */
    CROSSFADE,

    /** The two are mixed by tempo, energy and key. */
    DJ_MIX;

    companion object {
        const val MIN_SECONDS = 1
        const val MAX_SECONDS = 12

        /** What a crossfade lasts until a length has been chosen for it. */
        const val DEFAULT_SECONDS = 5

        /** Mixing wins: while it is on, the seconds are only its fallback. */
        fun of(smartFade: Boolean, crossfadeSeconds: Int): SongChange = when {
            smartFade -> DJ_MIX
            crossfadeSeconds > 0 -> CROSSFADE
            else -> NORMAL
        }
    }
}
