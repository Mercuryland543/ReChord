package com.music.bitchord.data.canvas

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * [CanvasLibrary]'s files: each clip once, named after the address it came
 * from, and a small record beside them for every song or album it belongs to.
 *
 * Clips are shared (every song on an album usually has the album's), so records
 * and clips are separate files rather than one per song. One record per file
 * also means a damaged one costs that record and nothing else. Everything is
 * written under a temporary name and moved into place, so a file that is here
 * is whole.
 */
internal class CanvasStore(val dir: File) {

    @Serializable
    internal data class Record(
        val key: String,
        val url: String,
        val fallbackUrl: String? = null,
        val portraitUrl: String? = null,
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val source: String = CanvasSource.OTHER.name,
    ) {
        fun artwork() = CanvasArtwork(
            url = url,
            fallbackUrl = fallbackUrl,
            title = title,
            artist = artist,
            album = album,
            source = CanvasSource.entries.firstOrNull { it.name == source } ?: CanvasSource.OTHER,
            portraitUrl = portraitUrl,
        )
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Clip file name to size. In memory so the main thread can ask without touching the disk. */
    private val clips = ConcurrentHashMap<String, Long>()

    /** By [recordName]. */
    private val records = ConcurrentHashMap<String, Record>()

    /**
     * [records] by what they are called, for [savedLike]: the library page asks
     * it about every album there is, and comparing each with every record would
     * take seconds. Null after a change, rebuilt by whoever asks next.
     */
    @Volatile private var names: Names? = null

    private class Names(val titles: Map<String, List<CanvasArtwork>>, val albums: Map<String, List<CanvasArtwork>>)

    private fun names(): Names = names ?: records.values.map(Record::artwork).let { all ->
        Names(
            titles = all.filter { it.title != null }.groupBy { it.title.orEmpty().normalizeForMatch() },
            albums = all.filter { it.belongsToAlbum && !it.album.isNullOrBlank() }
                .groupBy { it.album.orEmpty().normalizeForMatch() },
        )
    }.also { names = it }

    val clipCount: Int get() = clips.size
    val totalBytes: Long get() = clips.values.sum()

    fun load() {
        dir.mkdirs()
        for (file in dir.listFiles().orEmpty()) {
            when (file.extension) {
                "clip" -> clips[file.name] = file.length()
                "json" -> runCatching { json.decodeFromString<Record>(file.readText()) }
                    .onSuccess { records[file.name] = it }
                // Left by a download the app was closed in the middle of.
                "part" -> file.delete()
            }
        }
    }

    fun saved(key: String, spotify: Boolean?): CanvasArtwork? {
        val kinds = if (spotify == null) listOf(false, true) else listOf(spotify)
        return kinds.firstNotNullOfOrNull { kind ->
            records[recordName(key, kind)]?.artwork()?.takeIf(::anySaved)
        }
    }

    /**
     * The same track under another id (a different upload, a local copy), or
     * failing that a clip of its album: Apple's and Tidal's belong to the
     * release, so one song's is every song's. Held to [CanvasArtwork.matches],
     * and for the album to knowing the album on both sides.
     */
    fun savedLike(
        title: String,
        artist: String,
        album: String?,
        needsPortrait: Boolean,
        spotifyAllowed: Boolean,
    ): CanvasArtwork? {
        if (artist.isBlank()) return null
        fun usable(it: CanvasArtwork) = (spotifyAllowed || it.source != CanvasSource.SPOTIFY) &&
            it.artist != null && (!needsPortrait || it.portraitUrl != null || !it.belongsToAlbum) && anySaved(it)

        val names = names()
        val sameTitle = title.normalizeForMatch().takeIf(String::isNotEmpty)?.let(names.titles::get).orEmpty()
        val sameAlbum = album?.normalizeForMatch()?.takeIf(String::isNotEmpty)?.let(names.albums::get).orEmpty()
        return sameTitle.firstOrNull { usable(it) && it.matches(title, artist, album) }
            ?: sameAlbum.firstOrNull { usable(it) && it.copy(title = null).matches(title, artist, album) }
    }

    private val CanvasArtwork.belongsToAlbum: Boolean
        get() = source == CanvasSource.APPLE || url.contains("resources.tidal.com")

    fun local(artwork: CanvasArtwork): CanvasArtwork {
        if (!anySaved(artwork)) return artwork
        val square = fileUrl(artwork.url)
        val tall = fileUrl(artwork.portraitUrl)
        val other = fileUrl(artwork.fallbackUrl)
        return artwork.copy(
            url = square ?: artwork.url,
            portraitUrl = tall ?: artwork.portraitUrl,
            // Whatever is on the phone is the better second try, whichever way round.
            fallbackUrl = if (square != null) artwork.url else tall ?: other,
        )
    }

    fun localOnly(artwork: CanvasArtwork): CanvasArtwork? {
        val tall = fileUrl(artwork.portraitUrl)
        val url = fileUrl(artwork.url) ?: fileUrl(artwork.fallbackUrl) ?: tall ?: return null
        return artwork.copy(url = url, fallbackUrl = null, portraitUrl = tall)
    }

    fun isComplete(key: String, artwork: CanvasArtwork): Boolean {
        val record = records[recordName(key, artwork.source == CanvasSource.SPOTIFY)] ?: return false
        return record == record(key, artwork) && wanted(artwork).all { clips.containsKey(clipName(it)) }
    }

    /**
     * Fetches what is missing of [artwork] and records it under [key]. The
     * record is written only once there is a clip to go with it, so a failure
     * never replaces something that plays. Returns whether anything was kept.
     *
     * Not safe to run twice at once; [CanvasLibrary] is the one caller.
     */
    fun save(key: String, artwork: CanvasArtwork, fetch: (url: String, into: File) -> Boolean): Boolean {
        dir.mkdirs()
        for (url in wanted(artwork)) download(url, fetch)
        // The square can be the one that won't download or decode; its
        // alternate is what the player falls back on for the same reason.
        if (!clips.containsKey(clipName(artwork.url))) artwork.fallbackUrl?.let { download(it, fetch) }
        if (!anySaved(artwork)) return false

        val name = recordName(key, artwork.source == CanvasSource.SPOTIFY)
        val record = record(key, artwork)
        val previous = records[name]
        if (previous == record) return true
        write(name) { it.writeText(json.encodeToString(Record.serializer(), record)) }
        records[name] = record
        names = null
        if (previous != null) dropUnused(previous)
        return true
    }

    fun deleteAll() {
        records.clear()
        names = null
        clips.clear()
        dir.listFiles().orEmpty().forEach { it.delete() }
    }

    private fun wanted(artwork: CanvasArtwork): List<String> = listOfNotNull(artwork.url, artwork.portraitUrl).distinct()

    private fun download(url: String, fetch: (String, File) -> Boolean) {
        val name = clipName(url)
        if (clips.containsKey(name)) return
        val part = File(dir, "$name.part")
        try {
            if (!fetch(url, part) || part.length() == 0L) return
            val clip = File(dir, name)
            if (part.renameTo(clip)) clips[name] = clip.length()
        } finally {
            part.delete()
        }
    }

    private fun write(name: String, block: (File) -> Unit) {
        val part = File(dir, "$name.part")
        try {
            block(part)
            check(part.renameTo(File(dir, name))) { "could not move $name into place" }
        } finally {
            part.delete()
        }
    }

    /** A record was replaced: its clips go too, unless another song still plays them. */
    private fun dropUnused(old: Record) {
        val used = records.values.flatMapTo(HashSet()) { r -> urls(r).map(::clipName) }
        for (name in urls(old).map(::clipName)) {
            if (name !in used && clips.remove(name) != null) File(dir, name).delete()
        }
    }

    private fun urls(record: Record) = listOfNotNull(record.url, record.fallbackUrl, record.portraitUrl)

    private fun anySaved(artwork: CanvasArtwork): Boolean =
        listOfNotNull(artwork.url, artwork.portraitUrl, artwork.fallbackUrl).any { clips.containsKey(clipName(it)) }

    private fun fileUrl(url: String?): String? =
        url?.let(::clipName)?.takeIf(clips::containsKey)?.let { "file://" + File(dir, it).absolutePath }

    private fun record(key: String, a: CanvasArtwork) =
        Record(key, a.url, a.fallbackUrl, a.portraitUrl, a.title, a.artist, a.album, a.source.name)

    private fun recordName(key: String, spotify: Boolean) = hash("$key|spotify=$spotify") + ".json"

    /** Every record whose clip is here, for a backup. */
    fun savedRecords(): List<Record> = records.values.filter { anySaved(it.artwork()) }

    /** The clips themselves, by name. */
    fun clipFiles(): List<File> = clips.keys.map { File(dir, it) }

    companion object {
        /** What the clip from [url] is called, here and in a backup. */
        fun clipName(url: String) = hash(url) + ".clip"

        private fun hash(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }
    }
}
