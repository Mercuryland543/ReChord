package com.music.bitchord.data.deezer

import com.music.bitchord.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

data class DeezerTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String,
    val durationMs: Int,
)

/** An album, EP or single. [date] is ISO, and Deezer's own word for [kind] is kept as it is. */
data class DeezerRelease(
    val id: String,
    val title: String,
    val kind: String,
    val date: String,
    val coverUrl: String?,
)

/** [code] is Deezer's own where it gave one, else the HTTP status. */
class DeezerException(val code: Int) : Exception("Deezer answered $code") {
    /** Too many questions at once: the same one is answered a few seconds later. */
    val isQuota: Boolean get() = code == QUOTA || code == 429

    private companion object {
        const val QUOTA = 4
    }
}

/**
 * The part of Deezer's public API that finds songs like another one, and what an artist has released. It needs
 * no account and no key, and plays nothing.
 */
class DeezerCatalog(private val apiUrl: HttpUrl = "https://api.deezer.com".toHttpUrl()) {

    suspend fun search(query: String): List<DeezerTrack> =
        parseDeezerTracks(get("search", "q" to query, "limit" to "10"))

    /** The radio of an artist: songs of theirs among those of artists like them. */
    suspend fun artistRadio(artistId: String): List<DeezerTrack> =
        parseDeezerTracks(get("artist/$artistId/radio", "limit" to "$RADIO_SIZE"))

    /** Everything [artistId] has released, best known first: Deezer cannot be asked for the newest alone. */
    suspend fun releases(artistId: String): List<DeezerRelease> =
        parseDeezerReleases(get("artist/$artistId/albums", "limit" to "$DISCOGRAPHY_SIZE"))

    private suspend fun get(path: String, vararg query: Pair<String, String>): JsonObject? =
        withContext(Dispatchers.IO) {
            val url = apiUrl.newBuilder().addPathSegments(path)
                .apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }.build()
            Http.transportClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) throw DeezerException(response.code)
                Json.parseToJsonElement(response.body?.string().orEmpty()) as? JsonObject
            }
        }

    private companion object {
        const val RADIO_SIZE = 40
        const val DISCOGRAPHY_SIZE = 1_000
    }
}

/** Deezer reports its failures, a spent quota among them, in the body of an HTTP 200. */
private fun rowsOf(answer: JsonObject?): List<JsonObject> {
    (answer?.get("error") as? JsonObject)?.let { error ->
        val code = (error["code"] as? JsonPrimitive)?.intOrNull ?: -1
        if (code == NO_DATA) return emptyList()
        throw DeezerException(code)
    }
    val data = answer?.get("data") as? JsonArray ?: throw DeezerException(-1)
    return data.filterIsInstance<JsonObject>()
}

internal fun parseDeezerReleases(answer: JsonObject?): List<DeezerRelease> = rowsOf(answer).mapNotNull { release ->
    DeezerRelease(
        id = release.text("id") ?: return@mapNotNull null,
        title = release.text("title") ?: return@mapNotNull null,
        kind = release.text("record_type").orEmpty(),
        date = release.text("release_date") ?: return@mapNotNull null,
        coverUrl = release.text("cover_big"),
    )
}

internal fun parseDeezerTracks(answer: JsonObject?): List<DeezerTrack> =
    rowsOf(answer).mapNotNull { track ->
        val artist = track["artist"] as? JsonObject ?: return@mapNotNull null
        DeezerTrack(
            id = track.text("id") ?: return@mapNotNull null,
            title = track.text("title") ?: return@mapNotNull null,
            artist = artist.text("name") ?: return@mapNotNull null,
            artistId = artist.text("id") ?: return@mapNotNull null,
            durationMs = (track["duration"] as? JsonPrimitive)?.intOrNull?.times(1_000) ?: 0,
        )
    }

/** What Deezer answers for something it does not have. */
private const val NO_DATA = 800

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
