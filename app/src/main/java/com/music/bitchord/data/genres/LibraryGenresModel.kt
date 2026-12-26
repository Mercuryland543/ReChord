package com.music.bitchord.data.genres

import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.screens.primaryArtistForArtworkLookup
import kotlinx.serialization.Serializable

/** As much of a library song as looking its genre up takes; kept on disk, so kept small. */
@Serializable
internal data class GenreSong(
    val title: String,
    /** Blank when the file names nobody. */
    val artist: String,
    val album: String? = null,
    val genre: String? = null,
)

/**
 * A genre the listener accepted or picked, for the app's lists alone. [from] is
 * what the files said then: one retagged since is believed over the correction.
 */
@Serializable
internal data class GenreFix(
    /** As Apple Music or the listener worded it; [MainGenre] decides where that goes. */
    val genre: String,
    val from: Set<String> = emptySet(),
    val at: Long = 0L,
)

/** What became of asking about one [GenreItem]. Times are epoch millis, 0 for never. */
@Serializable
internal data class GenreCheck(
    /** Apple Music's name for the genre; null after an answer that had no match. */
    val found: String? = null,
    val answeredAt: Long = 0L,
    val retryAt: Long = 0L,
    val attempts: Int = 0,
    /** The listener looked at [found] and preferred what they had. */
    val declined: Boolean = false,
)

@Serializable
internal data class GenreProgress(
    val enabled: Boolean = false,
    val checks: Map<String, GenreCheck> = emptyMap(),
    val day: Long = 0L,
    val doneToday: Int = 0,
    val pausedUntil: Long = 0L,
    val failuresInARow: Int = 0,
)

/** An album, or a song that names none: one question for all of its songs. */
internal data class GenreItem(val key: String, val songs: List<GenreSong>) {
    val first: GenreSong get() = songs.first()
    val title: String get() = first.album ?: first.title
    val artist: String get() = first.artist
    val listed: List<MainGenre> = songs.flatMap { MainGenre.allOf(it.genre) }.groupingBy { it }.eachCount()
        .toList().sortedByDescending { it.second }.map { it.first }
    val lacksGenre: Boolean = songs.any { MainGenre.allOf(it.genre).isEmpty() }
}

/** The decisions behind [LibraryGenres], apart from anything that needs a phone. */
internal object LibraryGenresModel {

    /** Lookups a day: a couple of thousand songs are done within the week. */
    const val DAILY_LIMIT = 300

    private const val HOUR = 60L * 60 * 1000
    private const val DAY = 24 * HOUR
    private const val RECHECK_AFTER = 90 * DAY

    fun songOf(song: Song): GenreSong = GenreSong(
        title = song.title,
        artist = primaryArtistForArtworkLookup(song.localAlbumArtist.orEmpty())
            .ifBlank { primaryArtistForArtworkLookup(song.artist) },
        album = song.albumName?.takeIf(String::isNotBlank),
        genre = song.localGenre?.takeIf(String::isNotBlank),
    )

    /** Null for a song with nothing to go by. Made of words, not paths, so a moved file keeps its correction. */
    fun keyOf(song: GenreSong): String? {
        val artist = foldedForMatch(song.artist)
        val album = song.album?.let(::foldedForMatch).orEmpty()
        if (album.isNotEmpty() && artist.isNotEmpty()) return "album|$album|$artist"
        return foldedForMatch(song.title).takeIf(String::isNotEmpty)?.let { "song|$it|$artist" }
    }

    fun items(songs: Collection<GenreSong>): List<GenreItem> {
        val groups = LinkedHashMap<String, MutableList<GenreSong>>()
        for (song in songs) keyOf(song)?.let { groups.getOrPut(it) { ArrayList() } += song }
        return groups.map { (key, members) -> GenreItem(key, members) }
    }

    /** The correction of [fixes] that holds for [song], if any. */
    fun fixFor(song: GenreSong, fixes: Map<String, GenreFix>): GenreFix? {
        if (fixes.isEmpty()) return null
        return fixes[keyOf(song) ?: return null]?.takeIf { song.genre.orEmpty() in it.from }
    }

    /**
     * What to list [song] under in place of its own tag, or null to leave that
     * tag alone. With [grouped] off, only what the listener corrected changes.
     */
    fun listedGenre(song: Song, fixes: Map<String, GenreFix>, grouped: Boolean): String? {
        val fix = if (fixes.isEmpty()) null else fixFor(songOf(song), fixes)
        if (fix != null) return MainGenre.of(fix.genre)?.label
        if (!grouped) return null
        // Blank and not null when the tag says nothing: "Unknown" is not a genre to list.
        return if (song.localGenre.isNullOrBlank()) null
        else MainGenre.allOf(song.localGenre).joinToString("; ") { it.label }
    }

    /** The genre to put to the listener for [item], or null when there is nothing to ask. */
    fun proposal(item: GenreItem, check: GenreCheck?): MainGenre? {
        val found = check?.found?.takeIf { !check.declined }?.let(MainGenre::of) ?: return null
        val agrees = item.songs.all { song ->
            val has = MainGenre.allOf(song.genre)
            // "Other" for a service is no reason to give up a real genre.
            has.isNotEmpty() && (found == MainGenre.OTHER || found in has || has.any(found::isBroaderThan))
        }
        return if (agrees) null else found
    }

    enum class State { WAITING, REVIEW, APPLIED, DECLINED, NOT_FOUND, FINE }

    fun state(item: GenreItem, check: GenreCheck?, fixes: Map<String, GenreFix>): State = when {
        item.songs.any { fixFor(it, fixes) != null } -> State.APPLIED
        proposal(item, check) != null -> State.REVIEW
        check == null || check.answeredAt == 0L -> State.WAITING
        check.declined -> State.DECLINED
        check.found == null -> State.NOT_FOUND
        else -> State.FINE
    }

    /** What is left to look up: songs with no genre first, then ones whose files disagree, then the rest. */
    fun queue(items: List<GenreItem>, progress: GenreProgress, fixes: Map<String, GenreFix>, now: Long): List<GenreItem> =
        items.filter { item ->
            val check = progress.checks[item.key]
            when (state(item, check, fixes)) {
                State.WAITING -> true
                State.NOT_FOUND -> check != null && now - check.answeredAt >= RECHECK_AFTER
                else -> false
            }
        }.sortedWith(
            compareByDescending<GenreItem> { it.lacksGenre }
                .thenByDescending { MainGenre.OTHER in it.listed || it.listed.size > 1 }
                .thenByDescending { it.songs.size },
        )

    fun next(queue: List<GenreItem>, progress: GenreProgress, now: Long): GenreItem? =
        queue.firstOrNull { (progress.checks[it.key]?.retryAt ?: 0L) <= now }

    fun leftToday(progress: GenreProgress, now: Long): Int =
        if (progress.day == now / DAY) (DAILY_LIMIT - progress.doneToday).coerceAtLeast(0) else DAILY_LIMIT

    sealed interface Answer {
        data class Found(val genre: String) : Answer

        /** Apple Music answered, and has no such release. */
        data object Missing : Answer

        /** It failed or turned us away, so nothing was learned. */
        data object None : Answer
    }

    fun record(progress: GenreProgress, key: String, answer: Answer, now: Long): GenreProgress {
        val before = progress.checks[key] ?: GenreCheck()
        val after = when (answer) {
            is Answer.Found -> GenreCheck(found = answer.genre, answeredAt = now)
            Answer.Missing -> GenreCheck(answeredAt = now)
            Answer.None -> before.copy(
                retryAt = now + (6 * HOUR * (before.attempts + 1)).coerceAtMost(7 * DAY),
                attempts = before.attempts + 1,
            )
        }
        val failures = if (answer == Answer.None) progress.failuresInARow + 1 else 0
        val today = now / DAY
        return progress.copy(
            checks = progress.checks + (key to after),
            day = today,
            doneToday = (if (progress.day == today) progress.doneToday else 0) + 1,
            failuresInARow = failures,
            // Half an hour, then double each time: being refused is a reason
            // to go away for longer, never to try harder.
            pausedUntil = if (failures == 0) 0L else {
                now + (HOUR / 2 shl (failures - 1).coerceAtMost(5)).coerceAtMost(12 * HOUR)
            },
        )
    }

    fun fixOf(item: GenreItem, genre: String, now: Long): GenreFix =
        GenreFix(genre, item.songs.mapTo(LinkedHashSet()) { it.genre.orEmpty() }, now)

    /** [fixes] without the ones made by the last action, which all carry its time. */
    fun withoutLast(fixes: Map<String, GenreFix>): Map<String, GenreFix> {
        val last = fixes.values.maxOfOrNull(GenreFix::at) ?: return fixes
        return fixes.filterValues { it.at != last }
    }
}
