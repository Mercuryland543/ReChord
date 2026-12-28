package com.music.bitchord.data.settings

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where a list stood: its first visible row, and how far that row was scrolled past. */
@Serializable
internal data class ScrollSpot(val index: Int, val offset: Int)

/**
 * Where each album and playlist page was left, so opening it again carries on
 * from there, also after the app was closed.
 *
 * Kept apart from [LocalMusicViewPrefs], which travels in backups and has one
 * entry per Library category: pages are endless, so only the [MAX_PAGES] used
 * last are remembered. Read and written from the main thread only.
 */
internal object DetailScrollMemory {
    private const val PREFS_NAME = "detail_scroll"
    private const val KEY_SPOTS = "spots"
    const val MAX_PAGES = 200

    private var spots: Map<String, ScrollSpot>? = null

    fun get(context: Context, browseId: String): ScrollSpot? = load(context)[browseId]

    /** Remembers [spot] for [browseId]; the very top is what an unknown page opens at, so it is forgotten. */
    fun set(context: Context, browseId: String, spot: ScrollSpot) {
        val before = load(context)
        if ((before[browseId] ?: TOP) == spot) return
        val updated = withSpot(before, browseId, spot)
        spots = updated
        prefs(context).edit().putString(KEY_SPOTS, encode(updated)).apply()
    }

    private fun load(context: Context): Map<String, ScrollSpot> =
        spots ?: decode(prefs(context).getString(KEY_SPOTS, null)).also { spots = it }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val TOP = ScrollSpot(0, 0)

    /** [spots] with [browseId] moved to the newest end, dropping the oldest pages past [MAX_PAGES]. */
    internal fun withSpot(
        spots: Map<String, ScrollSpot>,
        browseId: String,
        spot: ScrollSpot,
    ): Map<String, ScrollSpot> {
        val updated = LinkedHashMap(spots)
        updated.remove(browseId)
        if (spot != TOP) updated[browseId] = spot
        while (updated.size > MAX_PAGES) updated.remove(updated.keys.first())
        return updated
    }

    internal fun encode(spots: Map<String, ScrollSpot>): String = Json.encodeToString(spots)

    internal fun decode(raw: String?): Map<String, ScrollSpot> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { Json.decodeFromString<Map<String, ScrollSpot>>(raw) }.getOrNull().orEmpty()
            .filterValues { it.index >= 0 && it.offset >= 0 }
    }
}
