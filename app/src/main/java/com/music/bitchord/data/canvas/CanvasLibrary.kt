package com.music.bitchord.data.canvas

import android.content.Context
import com.music.bitchord.data.DebugLog as Log
import com.music.bitchord.data.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The animated covers this phone keeps.
 *
 * [CanvasCache] exists so a loop isn't downloaded fifty times in a row; it is
 * small, it evicts, and Android may empty it. And [CanvasRepository] only
 * remembers which clip belongs to which record until the app closes, so every
 * launch depends on Apple, Tidal, Spotify or the community index still
 * answering the way they did yesterday. This is the copy that depends on
 * nobody: once a clip has been found for something the listener played or
 * opened, the video and what it belongs to are both written to the app's own
 * files, never evicted, and served from there first.
 *
 * Saving is a side effect of finding ([save]), one clip at a time in the
 * background, and only on a connection the listener allows clips on. A clip
 * that can't be saved keeps streaming as before and is tried again next time.
 */
object CanvasLibrary {

    private const val TAG = "CanvasLibrary"

    /** What is left for everything else on the phone before saving stops. */
    private const val MIN_FREE_BYTES = 1024L * 1024 * 1024
    private const val MAX_QUEUED = 32

    /** How long a clip that would not download is left alone, rather than fetched again on every play. */
    private const val RETRY_AFTER_MS = 6L * 60 * 60 * 1000

    data class Usage(val clips: Int = 0, val bytes: Long = 0L)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writing = Mutex()
    private val queued = ConcurrentHashMap<String, Job>()

    /** Keys whose clip could not be (wholly) kept, and when that was. */
    private val failed = ConcurrentHashMap<String, Long>()

    @Volatile private var store: CanvasStore? = null

    private val _usage = MutableStateFlow(Usage())
    val usage: StateFlow<Usage> = _usage.asStateFlow()

    /** Reads what is on disk. Off the main thread, before anything asks. */
    fun init(context: Context) {
        store = CanvasStore(File(context.filesDir, "canvas-library")).also { it.load() }
        publish()
    }

    /**
     * What is saved under [key]. [spotify] says which kind of clip to take when
     * both were saved, or null for either.
     */
    internal fun saved(key: String, spotify: Boolean? = null): CanvasArtwork? =
        store?.saved(key, spotify)?.takeUnless(::turnedOff)

    /** A clip saved for the same recording or its album under some other key. */
    internal fun savedLike(
        title: String,
        artist: String,
        album: String?,
        needsPortrait: Boolean,
        spotifyAllowed: Boolean = !AppSettings.disableSpotifyCanvas.value,
    ): CanvasArtwork? = store?.savedLike(title, artist, album, needsPortrait, spotifyAllowed)

    /** [artwork] with every rendition that is on this phone pointing at its file. */
    internal fun local(artwork: CanvasArtwork): CanvasArtwork = store?.local(artwork) ?: artwork

    /** As [local], but never leaving an address that would need the network; null when nothing is saved. */
    internal fun localOnly(artwork: CanvasArtwork): CanvasArtwork? = store?.localOnly(artwork)

    /** Keeps [artwork], found for [key], unless it already is. Returns at once. */
    internal fun save(key: String, artwork: CanvasArtwork) {
        val store = store ?: return
        if (!savingAllowed() || store.isComplete(key, artwork)) return
        if (System.currentTimeMillis() - (failed[key] ?: 0L) < RETRY_AFTER_MS || queued.size >= MAX_QUEUED) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                writing.withLock {
                    // The connection can have changed while this waited its turn.
                    if (!savingAllowed() || !hasRoom()) return@withLock
                    if (store.save(key, artwork, CanvasDownload::fetch)) publish()
                    if (store.isComplete(key, artwork)) failed.remove(key) else failed[key] = System.currentTimeMillis()
                }
            } catch (e: Exception) {
                Log.d(TAG, "clip not saved: ${e.javaClass.simpleName}")
            } finally {
                queued.remove(key)
            }
        }
        if (queued.putIfAbsent(key, job) == null) job.start()
    }

    /** Waits for every clip being saved now, whether it works out or not. */
    internal suspend fun awaitSaves() = queued.values.toList().joinAll()

    /** Whether the phone has the space to spare for another clip. */
    internal fun hasRoom(): Boolean = store?.let { it.dir.usableSpace >= MIN_FREE_BYTES } ?: false

    internal fun savedRecords(): List<CanvasStore.Record> = store?.savedRecords().orEmpty()

    internal fun clipFiles(): List<File> = store?.clipFiles().orEmpty()

    /**
     * Files [record], from a backup, with its clips copied by [copy] (clip name,
     * where to). True when the phone has something of it to play.
     */
    internal suspend fun restore(record: CanvasStore.Record, copy: (String, File) -> Boolean): Boolean = writing.withLock {
        val store = store ?: return false
        store.save(record.key, record.artwork()) { url, into -> copy(CanvasStore.clipName(url), into) }.also { if (it) publish() }
    }

    suspend fun deleteAll() = writing.withLock {
        store?.deleteAll()
        publish()
    }

    /** Null is no network at all, true is one that is paid for by the byte. */
    internal fun savingAllowed(): Boolean = when (AppSettings.meteredConnection.value) {
        null -> false
        true -> AppSettings.canvasOverCellular.value
        false -> true
    }

    private fun turnedOff(artwork: CanvasArtwork): Boolean =
        artwork.source == CanvasSource.SPOTIFY && AppSettings.disableSpotifyCanvas.value

    private fun publish() {
        store?.let { _usage.value = Usage(it.clipCount, it.totalBytes) }
    }
}
