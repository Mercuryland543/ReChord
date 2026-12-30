package com.music.bitchord.data.stats

import android.content.Context
import android.net.Uri
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.OfflinePlaylist
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.backup.AutoBackup
import com.music.bitchord.data.backup.RestoredSongs
import com.music.bitchord.data.backup.SavedSong
import com.music.bitchord.data.backup.SongIdentity
import com.music.bitchord.data.canvas.CanvasLibrary
import com.music.bitchord.data.canvas.CanvasStore
import com.music.bitchord.data.canvas.CoverProgress
import com.music.bitchord.data.canvas.LibraryCovers
import com.music.bitchord.data.genres.GenreProgress
import com.music.bitchord.data.genres.LibraryGenres
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.queue.RecentQueue
import com.music.bitchord.data.queue.RecentQueues
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LocalMusicViewPrefs
import com.music.bitchord.data.settings.SearchHistory
import com.music.bitchord.data.spotify.LocalPlaylist
import com.music.bitchord.data.spotify.LocalPlaylistStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The whole of what this app knows about you, as one JSON file you own.
 *
 * Two errands, and they are the same errand: moving to a new phone, and being
 * able to see what is being kept. Everything Replay counts lives only on this
 * device, which is the point of it — and the flip side of that is that a factory
 * reset takes it with no way back, so there has to be a way out.
 *
 * ## What is in it
 *
 * Every preference except credentials (see [AppSettings.exportPrefs]), every
 * month of listening, the playlists made on this phone and the liked songs in
 * it, what was played from it, and the covers picked by hand. Not the audio
 * cache or the downloads: those are megabytes that re-fetch themselves, and a
 * backup that is mostly cache is one nobody keeps. The animated covers are
 * listed but not included; [AutoBackup] keeps those beside the backup.
 *
 * It is a zip with [ENTRY] in it and the pictures beside that. A backup from
 * before the playlists were in it is that JSON on its own, and is still read.
 *
 * ## Songs on another phone
 *
 * See [SongIdentity]: nothing is put back under the old phone's file numbers.
 *
 * ## Typed values rather than a JSON object
 *
 * Preferences come off Android as `Map<String, Any?>` and go back the same way,
 * where the *type* decides which `put` is called. Written as plain JSON, `0.5`
 * comes back a Double and lands in a Float preference as a class-cast crash the
 * first time it is read — weeks later, in a settings screen, with nothing
 * pointing at the import. So each value carries its type and is parsed back into
 * exactly the type it left as, and anything unrecognised is skipped rather than
 * guessed at.
 */
object Backup {

    private val json = Json { ignoreUnknownKeys = true }

    /** A suggested filename, dated so successive exports don't collide. */
    fun suggestedName(): String = "$NAME_PREFIX${stamp("yyyy-MM-dd")}.zip"

    /** As [suggestedName], to the minute, for the copies the app makes by itself. */
    internal fun datedName(): String = "$NAME_PREFIX${stamp("yyyy-MM-dd-HHmmss")}.zip"

    private fun stamp(pattern: String): String =
        DateTimeFormatter.ofPattern(pattern, Locale.ROOT).format(Instant.now().atZone(ZoneId.systemDefault()))

    /**
     * Writes a backup to [target], a document the user picked.
     *
     * Through the content resolver rather than a [java.io.File] because the
     * destination is wherever they chose — Drive, a USB stick, a folder this app
     * has no path to and no permission for. The picker grants access to that one
     * document and nothing else, which is the correct amount.
     */
    suspend fun exportTo(context: Context, target: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val made = prepare(context)
            try {
                copyTo(context, made.file, target)
                made.months
            } finally {
                made.file.delete()
            }
        }
    }

    internal class Prepared(val file: File, val months: Int)

    /** Puts [file] in [target], replacing what it held. */
    internal fun copyTo(context: Context, file: File, target: Uri) {
        context.contentResolver.openOutputStream(target, "wt")
            ?.use { out -> file.inputStream().use { it.copyTo(out) } }
            ?: error("Couldn't open that file for writing")
    }

    /**
     * Makes a backup in the app's own cache, whole, before any of it goes near
     * the place it is for: a copy that can't be finished must not have
     * overwritten the last good one. The caller deletes it.
     */
    internal suspend fun prepare(context: Context): Prepared = withContext(Dispatchers.IO) {
        awaitStores()
        val backup = collect(context)
        val file = File.createTempFile("backup", ".zip", context.cacheDir)
        try {
            ZipOutputStream(file.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(ENTRY))
                @OptIn(ExperimentalSerializationApi::class)
                json.encodeToStream(BackupFile.serializer(), backup, zip)
                zip.closeEntry()
                for (cover in coversDir(context).listFiles().orEmpty().filter { it.isFile && COVER_NAME.matches(it.name) }) {
                    zip.putNextEntry(ZipEntry(COVERS + cover.name))
                    cover.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            Prepared(file, backup.listening.size)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** A store still being read off disk looks empty, and an empty playlist list must never pass for a backup. */
    private suspend fun awaitStores() {
        val ready = withTimeoutOrNull(STORES_TIMEOUT_MS) {
            OfflinePlaylists.loaded.first { it }
            LocalPlaylistStore.loaded.first { it }
            LocalPlayHistory.loaded.first { it }
            RecentQueues.loaded.first { it }
        }
        checkNotNull(ready) { "The library is still loading. Try again in a moment" }
    }

    private suspend fun collect(context: Context): BackupFile {
        val playlists = OfflinePlaylists.playlists.value
        val imported = LocalPlaylistStore.playlists.value
        val songs = (LocalLibraryIndex.get(context) + playlists.flatMap { it.songs } + imported.flatMap { it.songs })
            .mapNotNull(SavedSong::of)
        return BackupFile(
            versionName = BuildConfig.VERSION_NAME,
            exportedAt = Instant.now().toString(),
            settings = AppSettings.exportPrefs().mapNotNull { (key, value) ->
                PrefValue.of(value)?.let { key to it }
            }.toMap(),
            listening = ListeningStats.exportAll(),
            localViewPrefs = LocalMusicViewPrefs.prefs(context).all
                .mapNotNull { (key, value) -> PrefValue.of(value)?.let { key to it } }
                .toMap(),
            playlists = playlists.map {
                SavedPlaylist(it.id, it.title, it.songs, it.sourceKey, it.sourceModifiedMs, it.userModified, it.customCoverPath)
            },
            dismissedPlaylistFiles = OfflinePlaylists.dismissed,
            importedPlaylists = imported.map { SavedPlaylist(it.id, it.title, it.songs) },
            recentlyPlayed = LocalPlayHistory.recentKeys.value,
            playCounts = LocalPlayHistory.playCounts.value,
            recentQueues = RecentQueues.queues.value,
            animatedCovers = CanvasLibrary.savedRecords(),
            coverSearch = LibraryCovers.saved(),
            genreSearch = LibraryGenres.saved(),
            // Those still waiting to be found on this phone are filed under placeholders, not in its library.
            songs = (songs + RestoredSongs.pending()).distinctBy { it.id },
        )
    }

    internal fun encodeBackup(file: BackupFile): String =
        json.encodeToString(BackupFile.serializer(), file)

    internal fun decodeBackup(text: String): BackupFile {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: error("That doesn't look like a ReChord backup")
        val rawApp = (root["app"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: error("That doesn't look like a ReChord backup")
        val file = runCatching { json.decodeFromJsonElement(BackupFile.serializer(), root) }
            .getOrElse { error("That doesn't look like a ReChord backup") }
        val knownApp = rawApp.equals(APP_TAG, ignoreCase = true) ||
            rawApp.equals("bitchord", ignoreCase = true)
        val hasPayload = file.settings.isNotEmpty() ||
            file.listening.isNotEmpty() ||
            file.localViewPrefs.isNotEmpty() ||
            file.playlists.isNotEmpty() ||
            file.importedPlaylists.isNotEmpty()
        require(knownApp || hasPayload) {
            "That backup is from another app"
        }
        require(file.version in 1..SCHEMA_VERSION) {
            if (file.version > SCHEMA_VERSION) {
                "That backup was written by a newer version of ReChord"
            } else {
                "That doesn't look like a ReChord backup"
            }
        }
        return file
    }

    /**
     * [file] with no trace of the old phone's file numbers left in it, and only
     * those of its songs that something in it refers to.
     */
    internal fun neutralized(file: BackupFile, coversDir: String): BackupFile {
        val neutral = SongIdentity.Neutralizer(file.songs, coversDir)
        val rest = json.encodeToJsonElement(BackupFile.serializer(), file.copy(songs = emptyList()))
        val clean = json.decodeFromJsonElement(
            BackupFile.serializer(),
            with(SongIdentity) { rest.rewritten { rewrittenText(it, neutral::rewrite) } },
        )
        return clean.copy(
            songs = file.songs.filter { song -> song.addresses().any { SongIdentity.placeholder(it) in neutral.used } },
        )
    }

    /**
     * Reads [source] and replaces what this device keeps with it.
     *
     * Validated before anything is written: a file that isn't one of ours, or is
     * from a schema this build can't read, is refused whole. A half-applied
     * import is worse than a refused one — it leaves settings from two devices
     * mixed together with nothing to say which came from where. Leaving the
     * page doesn't stop it either, for the same reason.
     */
    suspend fun importFrom(context: Context, source: Uri): Result<Summary> = withContext(Dispatchers.IO + NonCancellable) {
        val staged = File(context.cacheDir, "restored-covers")
        runCatching {
            staged.deleteRecursively()
            staged.mkdirs()
            val text = context.contentResolver.openInputStream(source)
                ?.use { read(it, staged) }
                ?: error("Couldn't open that file")
            val covers = coversDir(context)
            val file = neutralized(decodeBackup(text), covers.absolutePath)
            awaitStores()

            // First, so nothing that is about to name one of them finds it missing.
            covers.mkdirs()
            staged.listFiles().orEmpty().forEach { it.copyTo(File(covers, it.name), overwrite = true) }
            // Before the ids that need it, so being stopped halfway leaves nothing that can't be found again.
            RestoredSongs.expect(context, file.songs)

            ListeningStats.importAll(file.listening)
            AppSettings.importPrefs(file.settings.mapValues { it.value.decoded() })
            if (file.localViewPrefs.isNotEmpty()) restoreViewPrefs(context, file.localViewPrefs)
            // Shares AppSettings' preference file, so it has already been
            // overwritten by the line above — it just doesn't know yet.
            SearchHistory.reload()
            // A backup from before these were in one says nothing about them.
            if (file.complete) {
                OfflinePlaylists.restore(
                    file.playlists.map {
                        OfflinePlaylist(it.id, it.title, it.songs, it.sourceKey, it.sourceModifiedMs, it.userModified, it.cover)
                    },
                    file.dismissedPlaylistFiles,
                )
                LocalPlaylistStore.restore(file.importedPlaylists.map { LocalPlaylist(it.id, it.title, it.songs) })
                LocalPlayHistory.restore(file.recentlyPlayed, file.playCounts)
                RecentQueues.rewrite { file.recentQueues }
                file.coverSearch?.let(LibraryCovers::restore)
                file.genreSearch?.let(LibraryGenres::restore)
                AutoBackup.expectCovers(context, file.animatedCovers)
            }
            RestoredSongs.relinkSoon()
            Summary(
                months = file.listening.size,
                settings = file.settings.size + file.localViewPrefs.size,
                from = file.versionName,
                at = file.exportedAt,
            )
        }.also { staged.deleteRecursively() }
    }

    /** The JSON of a backup of either kind, with the pictures of a zip put in [covers]. */
    internal fun read(source: InputStream, covers: File): String {
        val input = source.buffered()
        input.mark(4)
        val zipped = input.read() == 'P'.code && input.read() == 'K'.code
        input.reset()
        if (!zipped) return input.readBytes().decodeToString()
        var text: String? = null
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val cover = entry.name.removePrefix(COVERS)
                when {
                    entry.name == ENTRY -> text = zip.readBytes().decodeToString()
                    // Named by us or not taken: a name with a path in it could land anywhere.
                    cover != entry.name && COVER_NAME.matches(cover) ->
                        File(covers, cover).outputStream().use { zip.copyTo(it) }
                }
            }
        }
        return text ?: error("That doesn't look like a ReChord backup")
    }

    private fun restoreViewPrefs(context: Context, values: Map<String, PrefValue>) {
        LocalMusicViewPrefs.prefs(context).edit().apply {
            clear()
            values.forEach { (key, raw) ->
                when (val value = raw.decoded()) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                    else -> Unit
                }
            }
        }.apply()
    }

    private fun coversDir(context: Context) = File(context.filesDir, "custom_art")

    /** What an import turned out to contain, for the line shown afterwards. */
    data class Summary(
        val months: Int,
        val settings: Int,
        val from: String,
        val at: String,
    )

    private const val APP_TAG = "rechord"
    internal const val NAME_PREFIX = "andys-music-"
    private const val ENTRY = "backup.json"
    private const val COVERS = "covers/"
    private val COVER_NAME = Regex("[A-Za-z0-9_-]+\\.jpg")
    private const val STORES_TIMEOUT_MS = 20_000L

    /**
     * Bump when the shape below stops being readable by an older build. A file
     * from a *newer* schema is refused rather than partially read; one from an
     * older schema is read as-is, since every field has a default.
     */
    private const val SCHEMA_VERSION = 1

    @OptIn(ExperimentalSerializationApi::class)
    @Serializable
    internal data class BackupFile(
        @EncodeDefault val app: String = APP_TAG,
        @EncodeDefault val version: Int = SCHEMA_VERSION,
        /** Which build wrote it — for the reader, not for any logic here. */
        val versionName: String = "",
        val exportedAt: String = "",
        val settings: Map<String, PrefValue> = emptyMap(),
        val listening: List<StoredBucket> = emptyList(),
        /** Optional Local Music view/scroll preferences; ignored by BitChord and older builds. */
        val localViewPrefs: Map<String, PrefValue> = emptyMap(),
        val playlists: List<SavedPlaylist> = emptyList(),
        val dismissedPlaylistFiles: Set<String> = emptySet(),
        val importedPlaylists: List<SavedPlaylist> = emptyList(),
        val recentlyPlayed: List<String> = emptyList(),
        val playCounts: Map<String, Int> = emptyMap(),
        val recentQueues: List<RecentQueue> = emptyList(),
        /** What each clip in the backup folder belongs to. */
        val animatedCovers: List<CanvasStore.Record> = emptyList(),
        val coverSearch: CoverProgress? = null,
        val genreSearch: GenreProgress? = null,
        /** Every device song the rest of the file may refer to; see [SongIdentity]. */
        val songs: List<SavedSong> = emptyList(),
    ) {
        /** Liked songs is a playlist that always exists, so a backup with none never knew of playlists. */
        val complete: Boolean get() = playlists.isNotEmpty()
    }

    @Serializable
    internal data class SavedPlaylist(
        val id: String,
        val title: String,
        val songs: List<Song> = emptyList(),
        val sourceKey: String? = null,
        val sourceModifiedMs: Long? = null,
        val userModified: Boolean = false,
        val cover: String? = null,
    )

    /** One preference, with the type it has to be restored as. */
    @Serializable
    data class PrefValue(
        val type: String,
        val value: String? = null,
        val values: List<String> = emptyList(),
    ) {
        fun decoded(): Any? = when (type) {
            BOOLEAN -> value?.toBooleanStrictOrNull()
            INT -> value?.toIntOrNull()
            LONG -> value?.toLongOrNull()
            FLOAT -> value?.toFloatOrNull()
            STRING -> value
            STRING_SET -> values.toSet()
            else -> null
        }

        companion object {
            /**
             * Numbers go out as strings on purpose. JSON has one number type and
             * every parser picks its own Kotlin type back off it, which is
             * exactly the ambiguity this whole class exists to remove.
             */
            fun of(value: Any?): PrefValue? = when (value) {
                is Boolean -> PrefValue(BOOLEAN, value.toString())
                is Int -> PrefValue(INT, value.toString())
                is Long -> PrefValue(LONG, value.toString())
                is Float -> PrefValue(FLOAT, value.toString())
                is String -> PrefValue(STRING, value)
                is Set<*> -> PrefValue(STRING_SET, values = value.filterIsInstance<String>())
                else -> null
            }

            private const val BOOLEAN = "bool"
            private const val INT = "int"
            private const val LONG = "long"
            private const val FLOAT = "float"
            private const val STRING = "string"
            private const val STRING_SET = "stringSet"
        }
    }
}
