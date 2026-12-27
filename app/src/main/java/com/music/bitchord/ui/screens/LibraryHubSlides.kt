package com.music.bitchord.ui.screens

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.size.Scale
import coil3.size.Size
import coil3.toBitmap
import coil3.transform.Transformation
import com.music.bitchord.data.LocalArtwork
import com.music.bitchord.data.LocalGroup
import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.RECENT_LIMIT
import com.music.bitchord.data.listedGenres
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.LocalPlayingBarsMotion
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The covers that take turns, blurred, behind Library's category tiles.

/** Enough that a tile isn't seen repeating itself, few enough to keep decoded. */
internal const val HUB_SLIDES_PER_TILE = 8

/** One turn: a quarter of the tiles change at each, so a tile holds a cover for four of them. */
private const val TURN_MS = 2_500L
private const val TILES_PER_TURN = 4
private const val FADE_MS = 1_100

private const val SETTLE_MS = 500L

private const val SLIDE_PX = 64
private const val BLUR_RADIUS = 5
private const val BLUR_PASSES = 3

/**
 * Covers of what is in each category, at most [HUB_SLIDES_PER_TILE] of them. No album is used twice in
 * one tile, and a category of artists, genres, years or folders takes each cover from a different one.
 * The pick is random but settled by the library itself, so it is the same until the music changes.
 */
internal fun hubSlideCovers(
    songs: List<Song>,
    playlists: List<LocalGroup>,
    recentKeys: List<String>,
    playCounts: Map<String, Int>,
    isMissing: (String) -> Boolean = LocalArtwork::isKnownMissing,
): Map<LocalFolderTab, List<String>> {
    fun coverOf(song: Song): String? =
        (song.localAlbumArtwork?.takeIf(String::isNotBlank) ?: song.thumbnailUrl?.takeIf(String::isNotBlank))
            ?.takeUnless(isMissing)

    fun pick(from: Iterable<Song>, group: (Song) -> Any? = { it.videoId }): List<String> {
        val groups = HashSet<Any>()
        val albums = HashSet<String>()
        val covers = LinkedHashSet<String>()
        for (song in from) {
            val key = group(song) ?: continue
            val album = song.albumName?.takeIf(String::isNotBlank)?.lowercase() ?: song.videoId
            if (key in groups || album in albums) continue
            val cover = coverOf(song) ?: continue
            groups += key
            albums += album
            covers += cover
            if (covers.size == HUB_SLIDES_PER_TILE) break
        }
        return covers.toList()
    }

    val mixed = songs.shuffled(Random(songs.size))
    // Each category starts somewhere else in the mix, or they would all open on the same covers.
    fun mixFor(tab: LocalFolderTab): Iterable<Song> {
        val start = (mixed.size.toLong() * tab.ordinal / LocalFolderTab.entries.size).toInt()
        return Iterable { (mixed.asSequence().drop(start) + mixed.asSequence().take(start)).iterator() }
    }
    return LocalFolderTab.entries.associateWith { tab ->
        when (tab) {
            LocalFolderTab.SONGS, LocalFolderTab.ALBUMS -> pick(mixFor(tab))
            LocalFolderTab.HI_RES -> pick(mixFor(tab)) { song -> song.videoId.takeIf { song.sourceHiRes } }
            LocalFolderTab.ARTISTS -> pick(mixFor(tab)) { it.artist.lowercase() }
            LocalFolderTab.ALBUM_ARTISTS -> pick(mixFor(tab)) { (it.localAlbumArtist ?: it.artist).lowercase() }
            LocalFolderTab.GENRES -> pick(mixFor(tab)) { it.listedGenres().firstOrNull()?.lowercase() }
            LocalFolderTab.YEARS -> pick(mixFor(tab)) { song -> song.localYear?.takeIf { it > 0 } }
            LocalFolderTab.FOLDERS -> pick(mixFor(tab), LocalGroups::directoryOf)
            LocalFolderTab.RECENTLY_ADDED -> pick(songs.sortedByDescending { it.localDateAddedSeconds ?: 0L })
            LocalFolderTab.RECENTLY_PLAYED -> pick(LocalPlayHistory.resolveRecentlyPlayed(songs, recentKeys, RECENT_LIMIT))
            LocalFolderTab.MOST_PLAYED -> pick(LocalPlayHistory.resolveMostPlayed(songs, playCounts, recentKeys, RECENT_LIMIT))
            LocalFolderTab.PLAYLISTS ->
                (playlists.mapNotNull { list -> list.thumbnailUrl?.takeIf(String::isNotBlank)?.takeUnless(isMissing) } +
                    pick(playlists.flatMap { it.songs })).distinct().take(HUB_SLIDES_PER_TILE)
        }
    }
}

/** Which of [count] covers the tile at [position] shows after [turn] turns; neighbours change at different ones. */
internal fun hubSlideIndex(turn: Int, position: Int, count: Int): Int =
    (turn + TILES_PER_TURN - 1 - position % TILES_PER_TURN) / TILES_PER_TURN % count

@Stable
internal class HubSlides(private val covers: State<Map<LocalFolderTab, List<String>>>, private val turn: State<Int>) {
    fun coverOf(tab: LocalFolderTab, position: Int): String? =
        covers.value[tab]?.takeIf { it.isNotEmpty() }?.let { it[hubSlideIndex(turn.value, position, it.size)] }
}

/** The last covers worked out, so that coming back to Library doesn't start from plain tiles. */
private var lastCovers: Map<LocalFolderTab, List<String>> = emptyMap()

/** The covers for [songs], and the clock that turns them: stopped while the page is out of sight or motion is reduced. */
@Composable
internal fun rememberHubSlides(songs: List<Song>, playlists: List<LocalGroup>): HubSlides {
    val recentKeys by LocalPlayHistory.recentKeys.collectAsStateWithLifecycle()
    val playCounts by LocalPlayHistory.playCounts.collectAsStateWithLifecycle()
    val missingRevision by LocalArtwork.negativeCacheRevision.collectAsStateWithLifecycle()
    val covers = produceState(lastCovers, songs, playlists, recentKeys, playCounts, missingRevision) {
        // Covers found missing come in bursts while a library is first read.
        if (value.isNotEmpty()) delay(SETTLE_MS)
        value = withContext(Dispatchers.Default) { hubSlideCovers(songs, playlists, recentKeys, playCounts) }
        lastCovers = value
    }
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val moving = LocalPlayingBarsMotion.current && !reduceAnimation
    val turn = remember { mutableIntStateOf(0) }
    LaunchedEffect(moving) {
        while (moving) {
            delay(TURN_MS)
            turn.intValue = (turn.intValue + 1) % Int.MAX_VALUE
        }
    }
    return remember(covers, turn) { HubSlides(covers, turn) }
}

/** [cover] blurred, once it is ready: the one before it stays until then, and for good if it can't be read. */
@Composable
internal fun rememberHubSlide(cover: String?): ImageBitmap? {
    val context = LocalContext.current
    var slide by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(cover) {
        if (cover == null) slide = null else loadSlide(context, cover)?.let { slide = it }
    }
    return slide
}

private suspend fun loadSlide(context: Context, cover: String): ImageBitmap? {
    val request = ImageRequest.Builder(context)
        .data(if (cover.startsWith("localcover:")) cover else cover.artworkAt(SLIDE_PX))
        .size(SLIDE_PX)
        .scale(Scale.FILL)
        .allowHardware(false)
        .transformations(SlideBlur)
        .build()
    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
    return result?.image?.toBitmap()?.asImageBitmap()
}

@Composable
internal fun HubSlideBackground(slide: ImageBitmap?, modifier: Modifier = Modifier) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    Crossfade(
        targetState = slide,
        animationSpec = if (reduceAnimation) snap() else tween(FADE_MS),
        label = "hubSlide",
        modifier = modifier,
    ) { image ->
        if (image != null) {
            // The page's own colour over the cover, so the names read on any of them in either theme.
            val veil = MaterialTheme.colorScheme.background
            Box(Modifier.fillMaxSize()) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(veil.copy(alpha = 0.45f), veil.copy(alpha = 0.70f)))),
                )
            }
        }
    }
}

/**
 * The blur, done once on a cover the size of a thumbnail and kept with it in the image cache. Drawn up to
 * a tile's size it is as soft as a live blur, and costs what any small picture does on every Android version.
 */
private object SlideBlur : Transformation() {
    override val cacheKey = "hubSlide:$SLIDE_PX:$BLUR_RADIUS:$BLUR_PASSES"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val small = Bitmap.createScaledBitmap(input, SLIDE_PX, SLIDE_PX, true)
        val pixels = IntArray(SLIDE_PX * SLIDE_PX)
        small.getPixels(pixels, 0, SLIDE_PX, 0, 0, SLIDE_PX, SLIDE_PX)
        boxBlur(pixels, SLIDE_PX, SLIDE_PX, BLUR_RADIUS, BLUR_PASSES)
        return Bitmap.createBitmap(pixels, SLIDE_PX, SLIDE_PX, Bitmap.Config.ARGB_8888)
    }
}

/** Blurs opaque ARGB [pixels] in place: [passes] box blurs each way, which together come close to a Gaussian. */
internal fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int) {
    val line = IntArray(maxOf(width, height))
    fun blurLine(start: Int, step: Int, length: Int) {
        for (i in 0 until length) line[i] = pixels[start + i * step]
        for (i in 0 until length) {
            var red = 0
            var green = 0
            var blue = 0
            for (offset in -radius..radius) {
                val color = line[(i + offset).coerceIn(0, length - 1)]
                red += color shr 16 and 0xFF
                green += color shr 8 and 0xFF
                blue += color and 0xFF
            }
            val count = radius * 2 + 1
            pixels[start + i * step] =
                (0xFF shl 24) or (red / count shl 16) or (green / count shl 8) or (blue / count)
        }
    }
    repeat(passes) {
        for (y in 0 until height) blurLine(y * width, 1, width)
        for (x in 0 until width) blurLine(x, width, height)
    }
}
