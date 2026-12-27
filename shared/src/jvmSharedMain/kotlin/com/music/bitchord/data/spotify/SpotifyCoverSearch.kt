package com.music.bitchord.data.spotify

import com.music.bitchord.data.Http
import com.music.bitchord.data.canvas.SpotifyCanvasQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A cover Spotify shows for a track, with the track it was found on. */
data class SpotifyCover(
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val url: String,
)

/**
 * Finds covers on Spotify by asking the web player's own `searchTracks` query.
 *
 * Needs no account: the embed page hands every visitor a guest token. A signed-in listener's own
 * token ([SpotifyLibrary.auth]) is only the second try, since minting it takes a WebView.
 */
object SpotifyCoverSearch {

    private const val OPERATION = "searchTracks"
    private const val WEB_PLAYER = "https://open.spotify.com/"
    private const val CDN = "https://open.spotifycdn.com/cdn/build/web-player/"

    /** Any public track will do: only the guest token on its page is read. */
    private const val EMBED_PAGE = "https://open.spotify.com/embed/track/4cOdK2wGLETKBW3PvgPWqT"

    /** The query's hash as of October 2026; [liveHash] replaces it once Spotify retires it. */
    private const val KNOWN_HASH = "b02683192a98dde7966b5e6655a79eeb62713eab703eda9902c932818dd52751"
    private const val RESULT_LIMIT = 30
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/122.0.0.0 Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile private var hash = KNOWN_HASH

    /** One entry per distinct cover, best match first. Throws when Spotify can't be asked. */
    suspend fun search(query: String): List<SpotifyCover> = withContext(Dispatchers.IO) {
        val term = query.trim()
        if (term.isEmpty()) return@withContext emptyList()
        try {
            val token = get(EMBED_PAGE)?.let(::guestTokenIn) ?: error("Spotify gave no guest token")
            ask(term, SpotifyLibrary.Tokens(token, null))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val account = SpotifyLibrary.auth?.tokens() ?: throw e
            ask(term, account)
        }
    }

    /**
     * The largest file Spotify keeps of a cover. Search answers stop at 640 px; the original is
     * served beside it but isn't listed, so it's used only once the server confirms it.
     */
    suspend fun sharpest(url: String): String = withContext(Dispatchers.IO) {
        val original = originalSizeOf(url) ?: return@withContext url
        val request = Request.Builder().url(original).head().header("User-Agent", USER_AGENT).build()
        val exists = runCatching {
            Http.transportClient.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        if (exists) original else url
    }

    private fun ask(term: String, tokens: SpotifyLibrary.Tokens): List<SpotifyCover> {
        val first = post(term, tokens)
        if (!isStaleHash(first)) return parse(first)
        hash = liveHash() ?: error("Spotify changed its search")
        return parse(post(term, tokens))
    }

    private fun post(term: String, tokens: SpotifyLibrary.Tokens): JsonObject {
        val body = buildJsonObject {
            put("operationName", OPERATION)
            putJsonObject("variables") {
                put("searchTerm", term)
                put("offset", 0)
                put("limit", RESULT_LIMIT)
                put("numberOfTopResults", 5)
                put("includeAudiobooks", false)
                put("includePreReleases", false)
                put("includeAuthors", false)
            }
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", hash)
                }
            }
        }
        val request = Request.Builder()
            .url(SpotifyCanvasQuery.ENDPOINT)
            .post(body.toString().toRequestBody(mediaType))
            .header("Authorization", "Bearer ${tokens.bearer}")
            .header("Accept", "application/json")
            .header("App-platform", "WebPlayer")
            .header("Origin", "https://open.spotify.com")
            .header("Referer", WEB_PLAYER)
            .header("User-Agent", USER_AGENT)
            .apply { tokens.clientToken?.let { header("Client-Token", it) } }
            .build()
        Http.transportClient.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            // A retired hash can be reported with an error status, and has to reach [ask].
            if (root != null && (response.isSuccessful || isStaleHash(root))) return root
            error("Spotify search failed (${response.code})")
        }
    }

    /** The search route is its own script, named in the main bundle's table of chunks. */
    private fun liveHash(): String? {
        val html = get(WEB_PLAYER) ?: return null
        for (script in SpotifyCanvasQuery.webPlayerScripts(html).take(8)) {
            val bundle = get(script) ?: continue
            SpotifyCanvasQuery.findQueryHash(bundle, OPERATION)?.let { return it }
            for (chunk in searchChunksIn(bundle)) {
                get(CDN + chunk)?.let { SpotifyCanvasQuery.findQueryHash(it, OPERATION) }?.let { return it }
            }
        }
        return null
    }

    private fun get(url: String): String? = runCatching {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        Http.transportClient.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
    }.getOrNull()

    // ---- Reading what Spotify sends -------------------------------------

    private val GUEST_TOKEN = Regex(""""accessToken"\s*:\s*"([^"]+)"""")

    internal fun guestTokenIn(embedPage: String): String? = GUEST_TOKEN.find(embedPage)?.groupValues?.get(1)

    internal fun searchChunksIn(bundle: String): List<String> {
        val id = Regex("""(\d+):"xpui-routes-search"""").find(bundle)?.groupValues?.get(1) ?: return emptyList()
        return Regex("""\b$id:"([0-9a-f]{8})"""").findAll(bundle)
            .map { "xpui-routes-search.${it.groupValues[1]}.js" }.toList()
    }

    internal fun isStaleHash(root: JsonObject): Boolean =
        (root["errors"] as? JsonArray).orEmpty().any {
            it.at("message").text()?.contains("PersistedQueryNotFound", ignoreCase = true) == true
        }

    internal fun parse(root: JsonObject): List<SpotifyCover> {
        val items = root.at("data", "searchV2", "tracksV2", "items") as? JsonArray
            ?: error(root.at("errors").first().at("message").text() ?: "Spotify search came back empty")
        return items.mapNotNull { entry ->
            val track = entry.at("item", "data")
            val title = track.at("name").text()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val uri = track.at("uri").text() ?: return@mapNotNull null
            val album = track.at("albumOfTrack")
            // Listed in no fixed order, so by width rather than position.
            val url = (album.at("coverArt", "sources") as? JsonArray).orEmpty()
                .maxByOrNull { (it.at("width") as? JsonPrimitive)?.intOrNull ?: 0 }
                .at("url").text() ?: return@mapNotNull null
            SpotifyCover(
                trackId = uri.substringAfterLast(':'),
                title = title,
                artist = (track.at("artists", "items") as? JsonArray).orEmpty()
                    .mapNotNull { it.at("profile", "name").text() }.joinToString(", "),
                album = album.at("name").text(),
                url = url,
            )
        }.distinctBy { it.url }
    }

    private const val LARGEST_LISTED = "/ab67616d0000b273"
    private const val ORIGINAL = "/ab67616d000082c1"

    internal fun originalSizeOf(url: String): String? =
        if (LARGEST_LISTED in url) url.replace(LARGEST_LISTED, ORIGINAL) else null

    private fun JsonElement?.at(vararg path: String): JsonElement? =
        path.fold(this) { element, key -> (element as? JsonObject)?.get(key) }

    private fun JsonElement?.first(): JsonElement? = (this as? JsonArray)?.firstOrNull()

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
}
