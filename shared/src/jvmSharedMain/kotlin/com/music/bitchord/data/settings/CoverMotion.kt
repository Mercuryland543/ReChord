package com.music.bitchord.data.settings

/**
 * How many of the covers in view outside the player may play their animated
 * version at once: Home's cards, every song and album list, and the queue.
 *
 * Each one playing is a video decoder, so even [ALL] has a ceiling: past it the
 * phone would be decoding covers too small to tell apart.
 */
enum class CoverMotion(val limit: Int) {
    ALL(6),

    /** A few of those in view, picked at random. */
    SOME(3),
    OFF(0),
    ;

    companion object {
        val DEFAULT = SOME
    }
}
