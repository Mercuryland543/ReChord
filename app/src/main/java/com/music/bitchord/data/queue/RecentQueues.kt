package com.music.bitchord.data.queue

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.Immutable
import com.music.bitchord.data.model.PlaybackSourceType
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.isManualQueue
import com.music.bitchord.playback.QueueSource
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** One queue that was played: what was in it, and the song it had reached. */
@Immutable
@Serializable
data class RecentQueue(
    val id: Long,
    val title: String,
    val type: PlaybackSourceType,
    val sourceId: String? = null,
    val startedAt: Long,
    val songs: List<Song>,
    val currentId: String? = null,
    /** The player holds only a stretch of this queue at a time, so its timeline is never the whole of it. */
    val windowed: Boolean = false,
)

/**
 * The last queues played on this device, for Home's Recent queues.
 *
 * A queue is recorded when it starts and then follows the player, so songs
 * added with Play next are still in it when it is opened again. Songs picked by
 * autoplay are left out unless they were reached: they were nobody's choice.
 */
object RecentQueues {
    private const val TAG = "RecentQueues"
    private const val FILE = "recent_queues_v1.json"
    private const val WRITE_DELAY_MS = 2_000L
    internal const val MAX_QUEUES = 15
    internal const val MAX_SONGS = 2_000

    /** A queue of one is just a song, and Recently listened already lists those. */
    internal const val MIN_SHOWN = 2

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(RecentQueue.serializer())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val writes = Channel<Unit>(Channel.CONFLATED)
    private val lock = Any()
    private var started = false
    private var cleared = false

    /** The song a queue just begun opens on; until the player shows it, its timeline is still the old one. */
    private var awaiting: String? = null

    private val _queues = MutableStateFlow<List<RecentQueue>>(emptyList())
    val queues: StateFlow<List<RecentQueue>> = _queues.asStateFlow()

    private val _loaded = MutableStateFlow(false)

    /** Whether what is on disk has been read. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (started) return
            started = true
        }
        val file = AtomicFile(File(context.applicationContext.filesDir, FILE))
        scope.launch {
            val stored = read(file)
            synchronized(lock) {
                // Anything recorded while the file was being read is newer than all of it.
                if (!cleared && stored.isNotEmpty()) {
                    _queues.value = (_queues.value + stored).distinctBy { it.id }.take(MAX_QUEUES)
                }
            }
            _loaded.value = true
            for (ignored in writes) {
                delay(WRITE_DELAY_MS)
                write(file, _queues.value)
            }
        }
    }

    fun begin(songs: List<Song>, index: Int, source: QueueSource, windowed: Boolean = false) {
        if (songs.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            awaiting = songs.getOrNull(index)?.videoId
            _queues.value = begun(_queues.value, newQueue(songs, index, source, windowed, now))
        }
        writes.trySend(Unit)
    }

    /** Brings the newest record up to date with the player's own timeline. */
    fun follow(timeline: List<Song>, index: Int) {
        val current = timeline.getOrNull(index) ?: return
        synchronized(lock) {
            awaiting?.let { expected ->
                if (timeline.none { it.videoId == expected }) return
                awaiting = null
            }
            val before = _queues.value
            val after = followed(before, timeline, index, System.currentTimeMillis()) {
                QueueSource(
                    title = current.playbackSource ?: current.albumName.orEmpty(),
                    type = current.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    id = current.playbackSourceId,
                )
            }
            if (after == before) return
            _queues.value = after
        }
        writes.trySend(Unit)
    }

    /** Replaces the record with what [change] makes of it. */
    fun rewrite(change: (List<RecentQueue>) -> List<RecentQueue>) {
        synchronized(lock) {
            val after = change(_queues.value).take(MAX_QUEUES)
            if (after == _queues.value) return
            _queues.value = after
        }
        writes.trySend(Unit)
    }

    fun clear() {
        synchronized(lock) {
            cleared = true
            awaiting = null
            _queues.value = emptyList()
        }
        writes.trySend(Unit)
    }

    internal fun newQueue(songs: List<Song>, index: Int, source: QueueSource, windowed: Boolean, now: Long): RecentQueue {
        // Cut around the song it starts on, so a very long queue never loses that one.
        val from = (index - MAX_SONGS / 2).coerceIn(0, (songs.size - MAX_SONGS).coerceAtLeast(0))
        return RecentQueue(
            id = now,
            title = source.title,
            type = source.type,
            sourceId = source.id,
            startedAt = now,
            songs = songs.drop(from).take(MAX_SONGS).map { it.plain() },
            currentId = songs.getOrNull(index)?.videoId,
            windowed = windowed,
        )
    }

    /** [existing] with [queue] in front, in place of an earlier run of the very same songs. */
    internal fun begun(existing: List<RecentQueue>, queue: RecentQueue): List<RecentQueue> {
        val ids = queue.songs.mapTo(HashSet()) { it.videoId }
        val kept = existing.filter { other ->
            other.songs.size >= MIN_SHOWN && other.id != queue.id &&
                !(other.title == queue.title && other.type == queue.type &&
                    other.songs.size == queue.songs.size && other.songs.all { it.videoId in ids })
        }
        return (listOf(queue) + kept).take(MAX_QUEUES)
    }

    internal fun followed(
        existing: List<RecentQueue>,
        timeline: List<Song>,
        index: Int,
        now: Long,
        source: () -> QueueSource,
    ): List<RecentQueue> {
        val current = timeline.getOrNull(index) ?: return existing
        val live = timeline.filterIndexed { i, song -> i <= index || song.queueTier != QueueTier.AUTOPLAY }
        val head = existing.firstOrNull()
        val known = head?.songs?.mapTo(HashSet()) { it.videoId }.orEmpty()
        // Nothing in common with the last record: this queue began somewhere that does not announce it.
        if (head == null || live.none { it.videoId in known }) {
            return begun(existing, newQueue(live, live.indexOf(current).coerceAtLeast(0), source(), false, now))
        }
        val songs = if (head.windowed) {
            val added = live.filter { it.queueTier.isManualQueue() && it.videoId !in known }
            if (added.isEmpty()) {
                head.songs
            } else {
                val at = head.songs.indexOfFirst { it.videoId == current.videoId }
                    .takeIf { it >= 0 } ?: head.songs.indexOfFirst { it.videoId == head.currentId }
                if (at < 0) head.songs + added.map { it.plain() }
                else head.songs.take(at + 1) + added.map { it.plain() } + head.songs.drop(at + 1)
            }
        } else {
            // The player forgets songs long since played; the record keeps them.
            val ids = live.mapTo(HashSet()) { it.videoId }
            val first = head.songs.indexOfFirst { it.videoId == live.first().videoId }
            head.songs.take(first.coerceAtLeast(0)).filter { it.videoId !in ids } + live.map { it.plain() }
        }
        // Emptied by hand: what it was stays on record, and what is built from here is another queue.
        if (head.songs.size >= MIN_SHOWN && songs.size * 2 <= head.songs.size) {
            return begun(existing, newQueue(live, live.indexOf(current).coerceAtLeast(0), source(), false, now))
        }
        val next = head.copy(songs = songs.take(MAX_SONGS), currentId = current.videoId)
        return if (next == head) existing else listOf(next) + existing.drop(1)
    }

    /**
     * [queue]'s songs as they are now: a device song takes its present tags and
     * cover from [library], and one whose file is gone is left out.
     */
    fun resolve(queue: RecentQueue, library: Map<String, Song>, localOnly: Boolean): List<Song> =
        queue.songs.mapNotNull { song ->
            library[song.videoId] ?: song.takeUnless { it.videoId.isDeviceFile() || (localOnly && !it.isDirectFilePlayback) }
        }

    private fun String.isDeviceFile() = startsWith("content://") || startsWith("file://")

    /** Without what only meant something inside the player. */
    private fun Song.plain(): Song {
        // A device song is looked up again by id, so its tags need not be written fifteen times over.
        if (videoId.isDeviceFile()) return Song(videoId = videoId, title = title, artist = artist, thumbnailUrl = null)
        return copy(queueTier = QueueTier.CONTEXT, queueEntryId = null, radioName = null, setVideoId = null)
    }

    private fun read(file: AtomicFile): List<RecentQueue> {
        if (!file.baseFile.exists()) return emptyList()
        return runCatching { json.decodeFromString(serializer, file.readFully().decodeToString()) }
            .onFailure { Log.w(TAG, "Discarding unreadable recent queues", it) }
            .getOrDefault(emptyList())
    }

    private fun write(file: AtomicFile, queues: List<RecentQueue>) {
        val out = runCatching { file.startWrite() }.getOrElse { Log.w(TAG, "Could not save recent queues", it); return }
        try {
            out.write(json.encodeToString(serializer, queues).encodeToByteArray())
            file.finishWrite(out)
        } catch (error: Exception) {
            file.failWrite(out)
            Log.w(TAG, "Could not save recent queues", error)
        }
    }
}
