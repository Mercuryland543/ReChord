package com.music.bitchord.data.genres

import android.net.Uri
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.Http
import com.music.bitchord.data.genres.LibraryGenresModel.Answer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/**
 * Asks the iTunes Search API, which needs no key and shares Apple Music's
 * catalogue, what genre a release is. The first hit is not trusted: searching
 * for a reggaetón hit can return its lullaby cover, so only a result by the
 * same artist with the same name counts, and otherwise there is no answer.
 */
internal object AppleGenres {

    private const val USER_AGENT = "ReChord/${BuildConfig.VERSION_NAME}"

    /** Between the two questions one item can take. */
    private const val PAUSE_MS = 5_000L
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun find(item: GenreItem): Answer {
        val album = item.first.album
        if (album != null && item.artist.isNotBlank()) {
            val results = search("${item.artist} $album", "album") ?: return Answer.None
            genreIn(results, "collectionName", album, item.artist)?.let { return Answer.Found(it) }
            delay(PAUSE_MS)
        }
        val (artist, title) = songToAsk(item.first) ?: return Answer.Missing
        val results = search("$artist $title", "song") ?: return Answer.None
        return genreIn(results, "trackName", title, artist)?.let { Answer.Found(it) } ?: Answer.Missing
    }

    /** A title such as "Artist - Song" knows better than the name of whoever uploaded it. */
    internal fun songToAsk(song: GenreSong): Pair<String, String>? {
        val parts = song.title.split(" - ", " – ", limit = 2).map(String::trim)
        if (parts.size == 2 && parts.all { foldedForMatch(it).isNotEmpty() } && !parts[0].all { it.isDigit() || it == '.' }) {
            // "Song - Remastered 2011" is the other way round, and has its artist.
            if (song.artist.isBlank() || !VERSION.containsMatchIn(parts[1])) return parts[0] to parts[1]
        }
        return if (song.artist.isBlank() || song.title.isBlank()) null else song.artist to song.title
    }

    /** Null when the service did not answer. */
    private suspend fun search(term: String, entity: String): List<JsonObject>? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://itunes.apple.com/search?term=${Uri.encode(term.take(200))}&entity=$entity&country=US&limit=25")
                .header("User-Agent", USER_AGENT)
                .build()
            Http.client.newCall(request).execute().use { response ->
                if (response.isSuccessful) parse(response.body?.string().orEmpty()) else null
            }
        }.getOrNull()
    }

    internal fun parse(body: String): List<JsonObject> =
        json.parseToJsonElement(body).jsonObject["results"]!!.jsonArray.map { it.jsonObject }

    internal fun genreIn(results: List<JsonObject>, nameField: String, name: String, artist: String): String? {
        val wanted = bareName(name)
        val by = credits(artist)
        return results.firstOrNull { result ->
            bareName(result.text(nameField)) == wanted && credits(result.text("artistName")).any(by::contains)
        }?.text("primaryGenreName")?.takeIf(String::isNotBlank)
    }

    private fun JsonObject.text(field: String): String = this[field]?.jsonPrimitive?.contentOrNull.orEmpty()

    /** [name] without "(Deluxe Edition)", "[feat. …]", " - Single" and the like. */
    private fun bareName(name: String): String =
        foldedForMatch(SUFFIX.replace(BRACKETS.replace(name, " "), " ")).ifEmpty { foldedForMatch(name) }

    /** The whole credit and whoever it names first, so "Metro Boomin, Future" is found under "Metro Boomin". */
    private fun credits(artist: String): Set<String> =
        setOf(foldedForMatch(artist), foldedForMatch(artist.split(JOINERS, limit = 2).first())) - ""

    private val BRACKETS = Regex("""\([^)]*\)|\[[^]]*]""")
    private val SUFFIX = Regex("""(?i)\s+-\s+(single|ep|remaster(ed)?|\d{4} remaster(ed)?|remastered \d{4}|deluxe.*)\s*$|\s+(feat|ft)\.?\s.*$""")
    private val VERSION = Regex("""(?i)\b(remaster\w*|remix|live|en vivo|version|versión|edit|mix|single|acoustic|bonus|mono|stereo|demo|instrumental)\b""")
    private val JOINERS = Regex("""(?i)\s*[,;&/]\s*|\s+(feat|ft)\.?\s+|\s+(featuring|with|con|y|x|and)\s+""")
}
