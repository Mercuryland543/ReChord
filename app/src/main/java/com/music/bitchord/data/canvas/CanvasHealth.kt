package com.music.bitchord.data.canvas

import java.util.concurrent.atomic.AtomicInteger

/**
 * Tells "this record has no clip" apart from "nobody could say". Both reach a
 * caller of [CanvasRepository] as null, which is all the player needs to know;
 * but remembering the second as the first would write a record off for good
 * because its source was down, or had started refusing us, on the day it was
 * asked. Compare [failures] from before and after a lookup.
 *
 * Counted for Apple, which most clips come from, and for any source saying it
 * has had too many requests. The smaller ones being away says little.
 */
internal object CanvasHealth {
    private val count = AtomicInteger()

    val failures: Int get() = count.get()

    fun failed() {
        count.incrementAndGet()
    }
}
