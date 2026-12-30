package com.music.bitchord.data.stats

import java.time.YearMonth
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the listening statistics know about one song, over every month kept. */
internal data class HeardSong(val artist: String, val last: Long, val plays: Int, val ms: Long) {
    /** Played for long enough to say it was listened to, rather than skipped past. */
    val wasHeard: Boolean get() = plays > 0 || ms >= HEARD_MS

    operator fun plus(other: HeardSong) = HeardSong(
        artist = artist.ifBlank { other.artist },
        last = maxOf(last, other.last),
        plays = plays + other.plays,
        ms = ms + other.ms,
    )

    private companion object {
        const val HEARD_MS = 30_000L
    }
}

/** [ListeningStats] by song instead of by month. Past months are read once; only this one can still change. */
internal object HeardSongs {
    private class Older(val version: Long, val month: String, val songs: Map<String, HeardSong>)

    private val lock = Mutex()
    private var older: Older? = null

    suspend fun all(): Map<String, HeardSong> = lock.withLock {
        val month = YearMonth.now().toString()
        val version = ListeningStats.changes.value
        val past = older?.takeIf { it.version == version && it.month == month }
            ?: Older(version, month, sum(ListeningStats.exportAll().filter { it.month != month })).also { older = it }
        ListeningStats.flushForSync()
        val current = ListeningStats.readOwnMonth(month) ?: return@withLock past.songs
        merge(past.songs, sum(listOf(current)))
    }

    fun sum(months: List<StoredBucket>): Map<String, HeardSong> = HashMap<String, HeardSong>().apply {
        months.forEach { month ->
            month.tracks.forEach { track ->
                val heard = HeardSong(track.artist, track.last, track.plays, track.ms)
                put(track.id, get(track.id)?.plus(heard) ?: heard)
            }
        }
    }

    private fun merge(past: Map<String, HeardSong>, current: Map<String, HeardSong>): Map<String, HeardSong> =
        HashMap(past).apply { current.forEach { (id, heard) -> put(id, get(id)?.plus(heard) ?: heard) } }
}
