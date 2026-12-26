package com.music.bitchord.data.home

/**
 * A list the listener has arranged: every item in their order, with the ones
 * they switched off still in it, so that switching one back on returns it to
 * its place. Kept as one string — `mixes,-queues,added_songs` — with a `-` on
 * what is hidden.
 */
object Arrangement {
    data class Entry<T>(val item: T, val visible: Boolean = true)

    /**
     * [stored] read back over [all], which is also the order nobody has changed.
     * What a newer version added goes to the end, showing; what this one no
     * longer has is dropped.
     */
    fun <T : Any> read(stored: String, all: List<T>, key: (T) -> String): List<Entry<T>> {
        val byKey = all.associateBy(key)
        val kept = stored.split(',').mapNotNull { token ->
            byKey[token.removePrefix("-")]?.let { Entry<T>(it, visible = !token.startsWith("-")) }
        }.distinctBy { it.item }
        val known = kept.mapTo(HashSet()) { it.item }
        return kept + all.filterNot { it in known }.map { Entry<T>(it) }
    }

    fun <T : Any> write(entries: List<Entry<T>>, key: (T) -> String): String =
        entries.joinToString(",") { (if (it.visible) "" else "-") + key(it.item) }
}
