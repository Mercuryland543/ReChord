package com.music.bitchord.data.canvas

import kotlinx.serialization.Serializable

/** As much of a library song as finding its cover takes; kept on disk, so kept small. */
@Serializable
internal data class CoverSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
)

/**
 * One thing to look up: an album, or a song that names none. Albums are the
 * unit because that is what the services hang motion artwork on, and because
 * asking once for twelve songs is a twelfth of the requests.
 */
internal data class CoverItem(
    /** The key [CanvasLibrary] files its clip under. */
    val key: String,
    val title: String,
    val artist: String,
    val songs: List<CoverSong>,
    val isAlbum: Boolean,
)

/** What became of looking [CoverItem.key] up. Times are epoch millis, 0 for never. */
@Serializable
internal data class CoverCheck(
    /** When it turned up in a library already being followed; 0 for what was there at the start. */
    val addedAt: Long = 0L,
    /** When every source last answered that it has nothing. */
    val missingAt: Long = 0L,
    /** Not before this, after an attempt that settled nothing. */
    val retryAt: Long = 0L,
    val attempts: Int = 0,
    /** Asked for by hand, so it goes first. */
    val requestedAt: Long = 0L,
)

@Serializable
internal data class CoverProgress(
    val enabled: Boolean = false,
    val limitGb: Int = LibraryCoversModel.DEFAULT_LIMIT_GB,
    val checks: Map<String, CoverCheck> = emptyMap(),
    /** The libraries whose first full listing has been taken in. */
    val followed: Set<String> = emptySet(),
    val day: Long = 0L,
    val doneToday: Int = 0,
    val pausedUntil: Long = 0L,
    val failuresInARow: Int = 0,
)

/** The decisions behind [LibraryCovers], apart from anything that needs a phone. */
internal object LibraryCoversModel {

    /** Lookups a day: a library of a few hundred albums is done within the week. */
    const val DAILY_LIMIT = 200
    const val DEFAULT_LIMIT_GB = 5
    val LIMITS_GB = 1..30

    private const val HOUR = 60L * 60 * 1000
    private const val DAY = 24 * HOUR

    /** Clips are still being made for old records, so "nothing" is worth asking again eventually. */
    private const val RECHECK_AFTER = 60 * DAY
    private const val NEW_FOR = 30 * DAY

    /**
     * [songs] as things to look up. [albumKey] and [songKey] are null for
     * tags too empty to search on, and those songs are left out.
     */
    fun items(
        songs: Collection<CoverSong>,
        albumKey: (album: String, artist: String) -> String?,
        songKey: (CoverSong) -> String?,
    ): List<CoverItem> {
        val groups = LinkedHashMap<String, MutableList<CoverSong>>()
        for (song in songs.distinctBy { it.id }) {
            val key = song.album?.takeIf(String::isNotBlank)?.let { albumKey(it, song.artist) } ?: songKey(song)
            if (key != null) groups.getOrPut(key) { mutableListOf() } += song
        }
        return groups.map { (key, members) ->
            val first = members.first()
            val isAlbum = key.startsWith("album|")
            CoverItem(key, if (isAlbum) first.album.orEmpty() else first.title, first.artist, members, isAlbum)
        }
    }

    /** Notes the items [progress] has not met: old stock on the first listing of [source], new after it. */
    fun follow(progress: CoverProgress, source: String, keys: Collection<String>, now: Long): CoverProgress {
        val first = source !in progress.followed
        val unseen = keys.filter { it !in progress.checks }
        if (!first && unseen.isEmpty()) return progress
        return progress.copy(
            checks = progress.checks + unseen.associateWith { CoverCheck(addedAt = if (first) 0L else now) },
            followed = progress.followed + source,
        )
    }

    fun isNew(check: CoverCheck?, now: Long): Boolean =
        check != null && check.addedAt > 0L && now - check.addedAt < NEW_FOR

    /** Settled as having no clip, for now. */
    fun isMissing(check: CoverCheck?, now: Long): Boolean =
        check != null && check.missingAt > 0L && check.requestedAt <= check.missingAt &&
            now - check.missingAt < RECHECK_AFTER

    /**
     * What is left, in the order it will be asked: anything requested by hand,
     * then new songs, then the albums that cover the most songs.
     */
    fun queue(items: List<CoverItem>, progress: CoverProgress, now: Long, saved: (CoverItem) -> Boolean): List<CoverItem> =
        items.filter { !isMissing(progress.checks[it.key], now) && !saved(it) }
            .sortedWith(
                compareByDescending<CoverItem> { progress.checks[it.key]?.requestedAt ?: 0L }
                    .thenByDescending { progress.checks[it.key]?.addedAt ?: 0L }
                    .thenByDescending { it.songs.size },
            )

    fun next(queue: List<CoverItem>, progress: CoverProgress, now: Long): CoverItem? =
        queue.firstOrNull { (progress.checks[it.key]?.retryAt ?: 0L) <= now }

    fun leftToday(progress: CoverProgress, now: Long): Int =
        if (progress.day == now / DAY) (DAILY_LIMIT - progress.doneToday).coerceAtLeast(0) else DAILY_LIMIT

    enum class Outcome {
        SAVED,

        /** Every source answered, and none has one. */
        MISSING,

        /** There is one, but it could not be kept. */
        NOT_KEPT,

        /** A source failed or turned us away, so nothing was learned. */
        NO_ANSWER,
    }

    fun record(progress: CoverProgress, key: String, outcome: Outcome, now: Long): CoverProgress {
        val before = progress.checks[key] ?: CoverCheck()
        val after = when (outcome) {
            Outcome.SAVED -> before.copy(missingAt = 0L, retryAt = 0L, attempts = 0, requestedAt = 0L)
            Outcome.MISSING -> before.copy(missingAt = now, retryAt = 0L, attempts = 0, requestedAt = 0L)
            Outcome.NOT_KEPT, Outcome.NO_ANSWER -> before.copy(
                // Later each time, so one that always fails never holds up the rest.
                retryAt = now + (6 * HOUR * (before.attempts + 1)).coerceAtMost(7 * DAY),
                attempts = before.attempts + 1,
                requestedAt = 0L,
            )
        }
        val failures = if (outcome == Outcome.NO_ANSWER) progress.failuresInARow + 1 else 0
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

    /** Which service a clip came from, for the listener to read; null for the community index. */
    fun sourceName(artwork: CanvasArtwork): String? = when {
        artwork.source == CanvasSource.APPLE -> "Apple Music"
        artwork.source == CanvasSource.SPOTIFY -> "Spotify"
        artwork.url.contains("tidal.com") -> "Tidal"
        else -> null
    }
}
