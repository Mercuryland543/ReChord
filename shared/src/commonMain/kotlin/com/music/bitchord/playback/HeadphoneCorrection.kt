package com.music.bitchord.playback

import kotlinx.serialization.Serializable

/**
 * A measured correction for one model of headphones, kept with the output it was chosen for.
 *
 * It is a layer of its own, under whatever the equaliser is set to, so changing a preset or giving
 * a song its own sound leaves it in place.
 */
@Serializable
data class HeadphoneCorrection(
    val model: String,
    /** Who measured the headphones. */
    val source: String,
    /** Where the profile lies in the collection, which tells two measurements of a model apart. */
    val path: String,
    val preampDb: Float,
    val bands: List<ParametricBand>,
    /** Off keeps the choice while the headphones play as they are. */
    val enabled: Boolean = true,
) {
    fun curve(): EqCurve = parametricCurve(PeqProfile(id = path, name = model, preampDb = preampDb, bands = bands), autoPreamp = false)
}

data class HeadphoneMeasurement(val source: String, val path: String)

/** Headphones with at least one measured correction, the preferred measurement first. */
class HeadphoneModel(val name: String, val measurements: List<HeadphoneMeasurement>) {
    internal val plain = plainName(name)

    /** [plain] without the maker, which most Bluetooth names leave out too. */
    internal val plainModel = plainName(name.substringAfter(' ', ""))
}

/** Reads, searches and matches AutoEq's index: a Markdown list with a line for every measurement. */
object HeadphoneCatalog {

    private val line = Regex("""^- \[(.+)]\(\./(.+)\) by (.+)$""")

    /** Whose measurement is taken when a model has several; the rest keep the order of the list. */
    private val preferred = listOf("oratory1990", "crinacle", "Rtings", "Super Review")

    /** Shorter than this, a name is too common a word to recognise a model by. */
    private const val MIN_MATCH_LENGTH = 5

    fun parse(lines: Sequence<String>): List<HeadphoneModel> {
        val names = mutableMapOf<String, String>()
        val found = mutableMapOf<String, MutableList<HeadphoneMeasurement>>()
        for (text in lines) {
            val (rawName, path, by) = line.matchEntire(text.trimEnd())?.destructured ?: continue
            // A few names carry an invisible zero-width space.
            val name = rawName.replace("\u200B", "").trim()
            if (name.isEmpty() || ".." in path) continue
            val key = name.lowercase()
            names.getOrPut(key) { name }
            found.getOrPut(key) { mutableListOf() } += HeadphoneMeasurement(by.substringBefore(" on ").trim(), path)
        }
        return found.map { (key, all) ->
            HeadphoneModel(
                names.getValue(key),
                all.sortedBy { item -> preferred.indexOf(item.source).let { if (it < 0) preferred.size else it } },
            )
        }.sortedBy { it.name.lowercase() }
    }

    /** The models whose name holds every word of [query], the closest first. */
    fun search(models: List<HeadphoneModel>, query: String, limit: Int): List<HeadphoneModel> {
        val words = query.split(' ').map(::plainName).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val whole = words.joinToString("")
        return models
            .filter { model -> words.all { it in model.plain } }
            .sortedWith(compareBy({ !it.plain.startsWith(whole) && !it.plainModel.startsWith(whole) }, { it.name.length }))
            .take(limit)
    }

    /** The model an output called [deviceName] is, or null when its name does not say. */
    fun match(models: List<HeadphoneModel>, deviceName: String): HeadphoneModel? {
        val device = plainName(deviceName)
        if (device.length < MIN_MATCH_LENGTH) return null
        models.firstOrNull { it.plain == device || it.plainModel == device }?.let { return it }
        // "LE_WF-1000XM5" and "Ana's WF-1000XM5" are still those; the longest name is the most exact one.
        return models
            .filter { it.plainModel.length >= MIN_MATCH_LENGTH && it.plainModel.any(Char::isDigit) && it.plainModel in device }
            .maxByOrNull { it.plainModel.length }
    }
}

/** [name] in small letters and digits alone, so "WH-1000XM4" and "wh 1000xm4" are the same. */
private fun plainName(name: String): String = name.lowercase().filter { it.isLetterOrDigit() }
