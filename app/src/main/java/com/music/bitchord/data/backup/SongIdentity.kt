package com.music.bitchord.data.backup

import com.music.bitchord.data.genres.foldedForMatch
import com.music.bitchord.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest
import kotlin.math.abs

/**
 * What a song on the phone was when it was backed up: enough to recognise the
 * same file on another phone.
 *
 * Everything the app remembers about a device song (its stars, its place in a
 * playlist, its plays) is filed under the number Android gave the file, and
 * another phone numbers its files differently: the same number there is some
 * other song. So nothing in a backup is put back under the old numbers. They
 * become [placeholder]s, which are nobody's, and each turns into the new
 * phone's own once [match] finds the song in its library.
 */
@Serializable
internal data class SavedSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val duration: String? = null,
    val uri: String? = null,
    val path: String? = null,
    val art: String? = null,
    val size: Long? = null,
    val clipStartMs: Long? = null,
) {
    /** The addresses this song may be filed or drawn under. A cover on the web is the same everywhere. */
    fun addresses(): List<String> = listOfNotNull(id, uri, path, art?.takeUnless { it.startsWith("http") })

    companion object {
        /** Null for a song that isn't on the phone: its id means the same on every phone. */
        fun of(song: Song): SavedSong? {
            if (song.localUri == null && song.localPath == null) return null
            return SavedSong(
                id = song.videoId,
                title = song.title,
                artist = song.artist,
                album = song.albumName,
                duration = song.durationText,
                uri = song.localUri,
                path = song.localPath,
                art = song.thumbnailUrl,
                size = song.localFileSizeBytes,
                clipStartMs = song.clipStartMs,
            )
        }
    }
}

internal object SongIdentity {

    private const val PLACEHOLDER_ROOT = "content://rechord.restored/"
    private val PLACEHOLDER = Regex("""content://rechord\.restored/[0-9a-f]{32}""")

    /** Android's own numbers for songs and album covers, wherever they turn up. */
    private val MEDIA_STORE = Regex("""content://media/[^/\s"|#=]+/audio/(?:media|albumart)/\d+""")

    private const val COVERS_DIR = "/files/custom_art/"

    fun placeholder(address: String): String =
        if (address.startsWith(PLACEHOLDER_ROOT)) address
        else PLACEHOLDER_ROOT + MessageDigest.getInstance("SHA-256").digest(address.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }

    /**
     * Takes the old phone's addresses out of a backup. [coversDir] is where
     * this install keeps the covers picked by hand.
     */
    class Neutralizer(songs: List<SavedSong>, private val coversDir: String) {
        private val known = HashMap<String, String>().apply {
            for (song in songs) for (address in song.addresses()) put(address, placeholder(address))
        }

        /** Every placeholder that ended up in what was rewritten. */
        val used = HashSet<String>()

        fun rewrite(text: String): String {
            if (text.length < 5) return text
            if ('\n' in text) return text.split('\n').joinToString("\n", transform = ::rewrite)
            val cover = text.lastIndexOf(COVERS_DIR)
            if (cover >= 0) {
                val scheme = if (text.startsWith("file://")) "file://" else ""
                return "$scheme$coversDir/${text.substring(cover + COVERS_DIR.length)}"
            }
            val found = whole(text) ?: MEDIA_STORE.replace(text) { placeholder(it.value) }
            PLACEHOLDER.findAll(found).forEach { used += it.value }
            return found
        }

        /** [text] when it is an address, or one with a prefix ("song|…") or a suffix ("…#0:90", "…=120"). */
        private fun whole(text: String): String? {
            known[text]?.let { return it }
            for (mark in SUFFIXES) {
                val at = text.lastIndexOf(mark)
                if (at > 0) known[text.substring(0, at)]?.let { return it + text.substring(at) }
            }
            val bar = text.indexOf('|')
            if (bar > 0) known[text.substring(bar + 1)]?.let { return text.substring(0, bar + 1) + it }
            return null
        }

        private companion object {
            val SUFFIXES = charArrayOf('#', '=')
        }
    }

    /** Puts the addresses in [found], by placeholder, where their placeholders are. */
    fun relinked(text: String, found: Map<String, String>): String =
        if (PLACEHOLDER_ROOT !in text) text else PLACEHOLDER.replace(text) { found[it.value] ?: it.value }

    /** [this] with [edit] applied to every piece of text in it, names included. */
    fun JsonElement.rewritten(edit: (String) -> String): JsonElement = when (this) {
        is JsonObject -> JsonObject(entries.associate { (key, value) -> edit(key) to value.rewritten(edit) })
        is JsonArray -> JsonArray(map { it.rewritten(edit) })
        is JsonPrimitive -> if (isString) JsonPrimitive(rewrittenText(content, edit)) else this
    }

    /** As [rewritten], for a setting: some are JSON themselves, and are read as such so quotes stay escaped. */
    fun rewrittenText(text: String, edit: (String) -> String): String {
        if (text.startsWith("{") || text.startsWith("[")) {
            val nested = runCatching { Json.parseToJsonElement(text) }.getOrNull()
            if (nested is JsonObject || nested is JsonArray) {
                val changed = nested.rewritten(edit)
                return if (changed == nested) text else changed.toString()
            }
        }
        return edit(text)
    }

    /**
     * Which of [library] each of [saved] is. The surest sign first: the same
     * number with the same name (this very phone), the same file, the same
     * place, and then the same tags with the same length. A song nothing
     * vouches for is left out rather than guessed.
     */
    fun match(saved: List<SavedSong>, library: List<Song>): Map<SavedSong, Song> {
        if (saved.isEmpty() || library.isEmpty()) return emptyMap()
        val byId = library.associateBy { it.videoId }
        val byFile = library.filter { it.localFileSizeBytes != null && it.localPath != null }
            .groupBy { fileKey(it.localPath.orEmpty(), it.localFileSizeBytes, it.clipStartMs) }
        val byPlace = library.filter { it.localPath != null }
            .groupBy { placeKey(it.localPath.orEmpty(), it.clipStartMs) }
        val byName = library.groupBy { nameKey(it.title, it.artist) }

        return buildMap {
            for (song in saved) {
                val name = nameKey(song.title, song.artist)
                val named = byName[name].orEmpty()
                val hit = byId[song.id]?.takeIf { nameKey(it.title, it.artist) == name }
                    ?: song.path?.let { byFile[fileKey(it, song.size, song.clipStartMs)] }?.let { closest(song, it) }
                    ?: song.path?.let { byPlace[placeKey(it, song.clipStartMs)] }?.singleOrNull()
                    ?: closest(song, named.filter { sameAlbum(it.albumName, song.album) && sameLength(it, song, orUnknown = true) })
                    ?: closest(song, named.filter { sameLength(it, song, orUnknown = false) })
                if (hit != null) put(song, hit)
            }
        }
    }

    private fun closest(song: SavedSong, among: List<Song>): Song? {
        if (among.size < 2) return among.firstOrNull()
        val length = seconds(song.duration)
        return among.minWith(
            compareBy<Song>(
                { if (sameAlbum(it.albumName, song.album)) 0 else 1 },
                { if (length == null) 0 else seconds(it.durationText)?.let { own -> abs(own - length) } ?: Int.MAX_VALUE },
                { if (it.localPath?.substringAfterLast('.') == song.path?.substringAfterLast('.')) 0 else 1 },
                { it.videoId },
            ),
        )
    }

    private fun sameAlbum(a: String?, b: String?) = foldedForMatch(a.orEmpty()) == foldedForMatch(b.orEmpty())

    private fun sameLength(a: Song, b: SavedSong, orUnknown: Boolean): Boolean {
        val own = seconds(a.durationText) ?: return orUnknown
        val other = seconds(b.duration) ?: return orUnknown
        return abs(own - other) <= 2
    }

    internal fun seconds(duration: String?): Int? {
        val parts = duration?.split(':')?.map { it.trim().toIntOrNull() ?: return null } ?: return null
        return parts.fold(0) { total, part -> total * 60 + part }.takeIf { it > 0 }
    }

    private fun nameKey(title: String, artist: String) = foldedForMatch(title) + "\u0000" + foldedForMatch(artist)

    private fun fileKey(path: String, size: Long?, clipStartMs: Long?) =
        "${path.substringAfterLast('/')}\u0000$size\u0000$clipStartMs"

    /** Below the storage it is on, whose own name differs between phones and between memory cards. */
    private fun placeKey(path: String, clipStartMs: Long?) =
        "${path.replaceFirst(Regex("^/storage/(emulated/\\d+|[^/]+)/"), "")}\u0000$clipStartMs"
}
