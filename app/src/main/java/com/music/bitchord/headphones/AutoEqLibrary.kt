package com.music.bitchord.headphones

import android.content.Context
import com.music.bitchord.data.Http
import com.music.bitchord.playback.HeadphoneCatalog
import com.music.bitchord.playback.HeadphoneCorrection
import com.music.bitchord.playback.HeadphoneModel
import com.music.bitchord.playback.PeqParseResult
import com.music.bitchord.playback.PeqProfileParser
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The headphone corrections published by the AutoEq project (MIT licence).
 *
 * Only its index is kept, as a cache. The one correction chosen is saved with its output, so it
 * plays without a connection from then on.
 */
object AutoEqLibrary {

    private const val RESULTS_URL = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results"
    private const val INDEX_FILE = "autoeq_index.md"
    private const val MAX_INDEX_BYTES = 8L * 1024 * 1024
    private const val MAX_PROFILE_BYTES = 64L * 1024
    private val INDEX_AGE_MS = TimeUnit.DAYS.toMillis(30)

    private val indexLock = Mutex()

    /** Every model there is a correction for. An old list is used when a newer one cannot be had. */
    @Throws(IOException::class)
    suspend fun models(context: Context): List<HeadphoneModel> = withContext(Dispatchers.IO) {
        indexLock.withLock {
            val file = File(context.cacheDir, INDEX_FILE)
            val saved = readIndex(file)
            val age = System.currentTimeMillis() - file.lastModified()
            if (saved.isNotEmpty() && age in 0..INDEX_AGE_MS) return@withLock saved
            try {
                val text = fetch("$RESULTS_URL/INDEX.md", MAX_INDEX_BYTES)
                val models = HeadphoneCatalog.parse(text.lineSequence())
                if (models.isEmpty()) throw IOException("The AutoEq index has no models")
                // The list is already at hand; failing to keep it only means asking again next time.
                runCatching { save(file, text) }
                models
            } catch (e: IOException) {
                saved.ifEmpty { throw e }
            }
        }
    }

    /** The correction for [model], from its preferred measurement. */
    @Throws(IOException::class)
    suspend fun correctionFor(model: HeadphoneModel): HeadphoneCorrection = withContext(Dispatchers.IO) {
        val measurement = model.measurements.first()
        val text = fetch(profileUrl(measurement.path), MAX_PROFILE_BYTES)
        val profile = (PeqProfileParser.parse(text, model.name) as? PeqParseResult.Success)?.profiles?.firstOrNull()
        if (profile == null || profile.bands.isEmpty()) throw IOException("No filters for ${model.name}")
        HeadphoneCorrection(
            model = model.name,
            source = measurement.source,
            path = measurement.path,
            preampDb = profile.preampDb,
            bands = profile.bands,
        )
    }

    /** [path] comes percent-encoded from the index; its folder and its file share one name. */
    internal fun profileUrl(path: String): String =
        "$RESULTS_URL/$path/${path.substringAfterLast('/')}%20ParametricEQ.txt"

    private fun readIndex(file: File): List<HeadphoneModel> = runCatching {
        if (!file.isFile) return emptyList()
        file.bufferedReader().useLines { HeadphoneCatalog.parse(it) }
    }.getOrDefault(emptyList())

    private fun save(file: File, text: String) {
        val part = File(file.path + ".part")
        part.writeText(text)
        if (!part.renameTo(file)) part.delete()
    }

    private fun fetch(url: String, maxBytes: Long): String {
        val request = Request.Builder().url(url).build()
        Http.transportClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val source = response.body?.source() ?: throw IOException("Empty answer")
            if (source.request(maxBytes + 1)) throw IOException("Answer too large")
            return source.readUtf8()
        }
    }
}
