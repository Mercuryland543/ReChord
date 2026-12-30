package com.music.bitchord.data.autoplaylists

import androidx.compose.runtime.Immutable
import com.music.bitchord.data.LocalArtistSplitter
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.MAX_SONG_RATING
import com.music.bitchord.data.SongMark
import com.music.bitchord.data.listedGenres
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.HeardSong
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

/** The order an automatic playlist is in, and which songs stay when it has a limit. */
@Serializable
enum class AutoOrder { RANDOM, NEWEST, MOST_PLAYED, LONGEST_UNHEARD, BEST_RATED, TITLE }

/** What a song has to be to get in. Every rule that is set has to fit; the defaults let everything in. */
@Immutable
@Serializable
data class AutoRules(
    /** At least this many stars, 0 for any, or [UNRATED]. */
    val stars: Int = 0,
    val likedOnly: Boolean = false,
    /** Any of these [com.music.bitchord.data.SongMood] names. */
    val moods: Set<String> = emptySet(),
    val genres: Set<String> = emptySet(),
    /** By their first year: 1990 for the nineties. */
    val decades: Set<Int> = emptySet(),
    /** Not listened to for this many days, 0 for any, or [NEVER]. A song never heard fits any number. */
    val unheardDays: Int = 0,
    /** The same, for everything by the song's artist. */
    val artistUnheardDays: Int = 0,
    val minPlays: Int = 0,
    val addedWithinDays: Int = 0,
    val addedBeforeDays: Int = 0,
    val order: AutoOrder = AutoOrder.RANDOM,
    /** 0 for no limit, as [limit]. */
    val perArtist: Int = 0,
    val limit: Int = 0,
) {
    companion object {
        const val UNRATED = -1
        const val NEVER = -1
    }
}

/** The automatic playlists every library starts with. Stored by [name]. */
enum class AutoPreset(val rules: AutoRules) {
    FORGOTTEN_ARTISTS(AutoRules(artistUnheardDays = 90, addedBeforeDays = 30, perArtist = 5, limit = 100)),
    UNHEARD(AutoRules(unheardDays = AutoRules.NEVER, order = AutoOrder.NEWEST)),
    FORGOTTEN_FAVORITES(
        AutoRules(stars = MAX_SONG_RATING - 1, unheardDays = 90, order = AutoOrder.LONGEST_UNHEARD),
    ),
    UNRATED(AutoRules(stars = AutoRules.UNRATED, minPlays = 3, order = AutoOrder.MOST_PLAYED)),
}

/** A playlist kept as the rules that fill it. Without a [title] it goes by its preset's name. */
@Immutable
@Serializable
data class AutoPlaylist(
    val id: String,
    val title: String = "",
    val preset: String? = null,
    val rules: AutoRules = AutoRules(),
) {
    val browseId: String get() = AutoPlaylists.PREFIX + id
}

internal val DEFAULT_AUTO_PLAYLISTS: List<AutoPlaylist> =
    AutoPreset.entries.map { AutoPlaylist(id = it.name.lowercase(Locale.ROOT), preset = it.name, rules = it.rules) }

private val autoJson = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

internal fun serializeAutoPlaylists(playlists: List<AutoPlaylist>): String =
    autoJson.encodeToString(ListSerializer(AutoPlaylist.serializer()), playlists)

/** The presets until something was changed; after that, what was kept, even when that is nothing. */
internal fun parseAutoPlaylists(raw: String?): List<AutoPlaylist> {
    if (raw.isNullOrBlank()) return DEFAULT_AUTO_PLAYLISTS
    val stored = runCatching { autoJson.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return DEFAULT_AUTO_PLAYLISTS
    return stored
        .mapNotNull { runCatching { autoJson.decodeFromJsonElement(AutoPlaylist.serializer(), it) }.getOrNull() }
        .filter { it.id.isNotBlank() }
        .distinctBy { it.id }
}

/** Everything the rules look at, read once for all the playlists. */
internal class AutoLibrary(
    val songs: List<Song>,
    private val heard: Map<String, HeardSong>,
    private val playCounts: Map<String, Int>,
    private val marks: Map<String, SongMark>,
    private val isLiked: (Song) -> Boolean,
    private val now: Long,
    private val day: LocalDate,
) {
    private val protectedNames by lazy { LocalArtistSplitter.protectedNamesFromLibrary(songs) }

    /** When anything by each artist was last heard, streamed songs included. */
    private val artistLastHeard: Map<String, Long> by lazy {
        HashMap<String, Long>().apply {
            fun note(artist: String, at: Long) = credited(artist).forEach { put(it, maxOf(get(it) ?: 0L, at)) }
            heard.values.forEach { if (it.wasHeard) note(it.artist, it.last) }
            // The statistics keep the name a song had when it played; its tags may have been put right since.
            songs.forEach { song -> if (plays(song) > 0 || lastHeard(song) > 0L) note(song.artist, lastHeard(song)) }
        }
    }

    fun songsFor(playlist: AutoPlaylist): List<Song> {
        val rules = playlist.rules
        val fitting = songs.filter { fits(it, rules) }
        val ordered = when (rules.order) {
            AutoOrder.RANDOM -> fitting.sortedBy { shuffleKey(playlist.id, it) }
            AutoOrder.NEWEST -> fitting.sortedByDescending { it.localDateAddedSeconds ?: 0L }
            AutoOrder.MOST_PLAYED -> fitting.sortedByDescending(::plays)
            AutoOrder.LONGEST_UNHEARD -> fitting.sortedBy(::lastHeard)
            AutoOrder.BEST_RATED -> fitting.sortedByDescending(::rating)
            AutoOrder.TITLE -> fitting.sortedBy { it.title.lowercase(Locale.ROOT) }
        }
        val spread = if (rules.perArtist <= 0) ordered else {
            val taken = HashMap<String, Int>()
            ordered.filter { song ->
                // Songs nobody is credited for are not all by one artist.
                val lead = credited(song.artist).firstOrNull() ?: return@filter true
                val count = (taken[lead] ?: 0) + 1
                taken[lead] = count
                count <= rules.perArtist
            }
        }
        return if (rules.limit > 0) spread.take(rules.limit) else spread
    }

    private fun fits(song: Song, rules: AutoRules): Boolean {
        val rating = rating(song)
        if (rules.stars == AutoRules.UNRATED && rating > 0) return false
        if (rules.stars > 0 && rating < rules.stars) return false
        if (rules.likedOnly && !isLiked(song)) return false
        if (rules.moods.isNotEmpty() && marks[song.videoId]?.moods.orEmpty().none { it in rules.moods }) return false
        if (rules.decades.isNotEmpty() && song.localYear?.let(::decadeOf) !in rules.decades) return false
        if (rules.genres.isNotEmpty() &&
            song.listedGenres().none { genre -> rules.genres.any { it.equals(genre, ignoreCase = true) } }
        ) return false
        if (plays(song) < rules.minPlays) return false
        if (rules.unheardDays == AutoRules.NEVER && (plays(song) > 0 || lastHeard(song) > 0L)) return false
        if (rules.unheardDays > 0 && lastHeard(song) > daysAgo(rules.unheardDays)) return false
        val added = song.localDateAddedSeconds?.takeIf { it > 0L }?.times(1000)
        if (rules.addedWithinDays > 0 && (added == null || added < daysAgo(rules.addedWithinDays))) return false
        if (rules.addedBeforeDays > 0 && added != null && added > daysAgo(rules.addedBeforeDays)) return false
        if (rules.artistUnheardDays != 0) {
            val last = artistLastHeard[credited(song.artist).firstOrNull() ?: return false]
            if (rules.artistUnheardDays == AutoRules.NEVER && last != null) return false
            if (rules.artistUnheardDays > 0 && (last ?: 0L) > daysAgo(rules.artistUnheardDays)) return false
        }
        return true
    }

    private fun rating(song: Song): Int = marks[song.videoId]?.rating ?: 0

    private fun plays(song: Song): Int = maxOf(
        LocalPlayHistory.keyOf(song)?.let(playCounts::get) ?: 0,
        heard[song.videoId]?.plays ?: 0,
    )

    /** 0 when it never was, or only skipped past. */
    private fun lastHeard(song: Song): Long = heard[song.videoId]?.takeIf { it.wasHeard }?.last ?: 0L

    private fun daysAgo(days: Int): Long = now - days * DAY_MS

    private fun credited(artist: String): List<String> =
        LocalArtistSplitter.split(artist, protectedNames)
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && it !in UNTAGGED }

    /** Each song's own place in the day's shuffle, so that one leaving does not move the rest. */
    private fun shuffleKey(id: String, song: Song): Int =
        Random((day.toEpochDay() * 31 + id.hashCode()) * 31 + song.videoId.hashCode()).nextInt()

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private val UNTAGGED = setOf("unknown artist", "<unknown>")

        fun decadeOf(year: Int): Int = year / 10 * 10
    }
}
