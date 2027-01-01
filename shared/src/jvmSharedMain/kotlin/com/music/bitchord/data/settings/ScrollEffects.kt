package com.music.bitchord.data.settings

/** How far the movements of [ScrollEffects] go. */
enum class EffectStrength {
    SUBTLE, MEDIUM, STRONG;

    companion object {
        val DEFAULT = SUBTLE
    }
}

/** Which of the movements covers make outside the player are on. */
data class ScrollEffects(
    /** Square covers slide inside their frames as their row is swiped. */
    val depth: Boolean = true,
    /** Round pictures shrink and blur on their way off the edge. */
    val edges: Boolean = true,
    /** Covers come up one after another the first time they are scrolled to. */
    val reveal: Boolean = true,
    /** A tapped cover grows into the one on the page it opens. */
    val open: Boolean = true,
    val strength: EffectStrength = EffectStrength.DEFAULT,
) {
    companion object {
        val OFF = ScrollEffects(depth = false, edges = false, reveal = false, open = false)
    }
}
