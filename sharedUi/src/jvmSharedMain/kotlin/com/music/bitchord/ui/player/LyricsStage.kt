package com.music.bitchord.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.graphics.argbPixels
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.icons.BitChordIcons
import dev.chrisbanes.haze.HazeState
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

/** The cover stays easy to make out, and the words still come first. */
const val DEFAULT_LYRICS_BACKDROP_BLUR = 30

private val MAX_BACKDROP_BLUR = 60.dp

/** Under this much blur asked for, a phone that cannot blur live shows the cover as it is. */
private const val UNBLURRED_LIMIT = 15

/**
 * What the song's menu asks of the lyrics. The menu lives outside the player,
 * and there is one player per process, so one of each — as [MixViewRequest].
 */
object LyricsMenuRequest {
    /** The control for how blurred the cover behind the lyrics is. */
    var adjustBackdrop by mutableStateOf(false)

    /** Picking lines for a card to share. */
    var pickForCard by mutableStateOf(false)
}

/** Takes up what [LyricsMenuRequest] asks for, opening the lyrics first if they are not up. */
@Composable
internal fun LyricsMenuRequests(
    lyricsOpen: Boolean,
    hasLyrics: Boolean,
    /** Looked for and not found, as opposed to still on their way. */
    lyricsUnavailable: Boolean,
    /** The timing drawer, which is judged against the words as well. */
    offsetOpen: Boolean,
    openLyrics: () -> Unit,
    beginPicking: () -> Unit,
) {
    val adjusting = LyricsMenuRequest.adjustBackdrop || offsetOpen
    val picking = LyricsMenuRequest.pickForCard
    val open by rememberUpdatedState(lyricsOpen)
    val ready by rememberUpdatedState(hasLyrics)
    val missing by rememberUpdatedState(lyricsUnavailable)
    val pick by rememberUpdatedState(beginPicking)
    LaunchedEffect(adjusting) {
        if (adjusting && !open) openLyrics()
    }
    val noLyrics = stringResource(Res.string.lyrics_not_available)
    LaunchedEffect(picking) {
        if (!picking) return@LaunchedEffect
        try {
            if (!missing && !open) {
                openLyrics()
                snapshotFlow { open }.first { it }
            }
            // Lyrics still loading are waited for, for as long as their panel stays up.
            snapshotFlow { ready || missing || !open }.first { it }
            if (missing) PlayerPlatform.host.showMessage(noLyrics) else if (ready && open) pick()
        } finally {
            LyricsMenuRequest.pickForCard = false
        }
    }
}

/** The blur for a setting of [percent]: gentle at first, where a small step shows most. */
internal fun lyricsBackdropRadius(percent: Int): Dp =
    MAX_BACKDROP_BLUR * (percent.coerceIn(0, 100) / 100f).pow(1.7f)

/** How much black a cover of this [luminance] (0..1) needs over it for white words to read. */
internal fun lyricsBackdropDim(luminance: Float): Float = 0.34f + 0.32f * luminance.coerceIn(0f, 1f)

internal fun averageLuminance(argb: IntArray): Float {
    if (argb.isEmpty()) return 0.5f
    var sum = 0.0
    for (pixel in argb) {
        sum += 0.2126 * (pixel shr 16 and 0xFF) + 0.7152 * (pixel shr 8 and 0xFF) + 0.0722 * (pixel and 0xFF)
    }
    return (sum / argb.size / 255.0).toFloat()
}

/**
 * The song's own cover across the whole screen behind the lyrics, playing where
 * it is an animated one, as blurred as the listener asked.
 *
 * Drawn over the player's ordinary backdrop, which is what shows through until
 * the cover is there, and wherever this has nothing to draw.
 */
@Composable
internal fun LyricsArtworkBackdrop(
    /** Only once the sleeve has settled: a screen-wide blur must not start on its movement. */
    visible: Boolean,
    art: PlayerArtwork,
    /** A small copy of the cover, to judge how bright it is. */
    tone: ImageBitmap?,
    canvas: CanvasArtwork?,
    isPlaying: Boolean,
    paused: Boolean,
    modifier: Modifier = Modifier,
) {
    val fade = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(if (visible) 320 else 200, easing = FastOutSlowInEasing),
        label = "lyricsArtworkBackdrop",
    )
    val mounted by remember { derivedStateOf { fade.value > 0f } }
    if (!visible && !mounted) return

    val percent = PlayerSettings.lyricsBackdropBlur.collectAsStateWithLifecycle()
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val unblurred by remember { derivedStateOf { percent.value < UNBLURRED_LIMIT } }
    if (!renderEffectBlurSupported && !unblurred) return

    val luminance = remember(tone) { tone?.let { averageLuminance(it.argbPixels()) } ?: 0.5f }
    val dim by animateFloatAsState(lyricsBackdropDim(luminance), tween(400), label = "lyricsBackdropDim")
    val density = LocalDensity.current
    Box(modifier.fillMaxSize()) {
        Crossfade(
            targetState = art,
            animationSpec = tween(400),
            label = "lyricsBackdropCover",
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fade.value },
        ) { cover ->
            AsyncImage(
                model = cover.request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(lyricsBackdropRadius(percent.value), BlurredEdgeTreatment.Rectangle),
            )
        }
        // A clip under a blur is blurred again on every frame it plays. That is
        // what this setting turns off, so the still cover stands in for it.
        val clip = canvas?.takeIf { !reduceDynamicBlur || unblurred }
        if (clip != null) {
            key(clip.url) {
                // On from where the sleeve's own copy of it stopped, rather than from the top.
                val startAt = remember { CanvasStills.current?.takeIf { it.url == clip.url }?.positionMs ?: 0L }
                CanvasArtworkPlayer(
                    canvas = clip,
                    isPlaying = isPlaying,
                    pausedForTransition = paused || !visible,
                    presentationAlpha = { fade.value },
                    blurRadiusPx = { with(density) { lyricsBackdropRadius(percent.value).toPx() } },
                    startPositionMs = startAt,
                    nowPlaying = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = dim),
                    0.6f to Color.Black.copy(alpha = dim),
                    1f to Color.Black.copy(alpha = (dim + 0.2f).coerceAtMost(0.85f)),
                ),
            )
        }
    }
}

/** The drawer for how blurred the cover behind the lyrics is. Nothing dims, so the change is seen as it is made. */
@Composable
internal fun LyricsBackdropOverlay(hazeState: HazeState) {
    val open = LyricsMenuRequest.adjustBackdrop
    PlayerBackHandler(enabled = open) { LyricsMenuRequest.adjustBackdrop = false }
    if (!open) return
    val percent by PlayerSettings.lyricsBackdropBlur.collectAsStateWithLifecycle()
    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(Res.string.lyrics_backdrop_blur),
        titleGap = 4.dp,
        scrim = Color.Transparent,
        onDismiss = { LyricsMenuRequest.adjustBackdrop = false },
    ) {
        Text(
            text = stringResource(Res.string.lyrics_backdrop_blur_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThinSlider(
                value = percent / 100f,
                onValueChange = { PlayerSettings.setLyricsBackdropBlur((it * 100).roundToInt()) },
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$percent %",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.padding(start = 14.dp).widthIn(min = 52.dp),
            )
        }
    }
}

/**
 * The player's deck and the smaller one that stands in for it over the lyrics.
 *
 * [full] is kept composed and measured while [compact] is up, only not placed:
 * building it again on the way back would land on the sleeve's first frame of
 * moving.
 */
@Composable
internal fun LyricsDeckSwap(
    compact: Boolean,
    /** Read as it draws. The full deck goes with the sleeve on its way into the lyrics. */
    fullAlpha: () -> Float,
    compactDeck: @Composable () -> Unit,
    full: @Composable () -> Unit,
) {
    // Not ModulateAlpha: outside Android that bakes the alpha in as the layer records,
    // and a deck recorded at zero stays invisible.
    val currentAlpha by rememberUpdatedState(fullAlpha)
    Layout(
        contents = listOf(
            {
                Box(
                    Modifier.graphicsLayer {
                        alpha = currentAlpha()
                    },
                ) { full() }
            },
            {
                if (compact) {
                    val fadeIn = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { fadeIn.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
                    Box(
                        Modifier.graphicsLayer {
                            alpha = fadeIn.value
                        },
                    ) { compactDeck() }
                }
            },
        ),
    ) { (fullMeasurables, compactMeasurables), constraints ->
        val fullPlaceable = fullMeasurables.first().measure(constraints)
        val compactPlaceable = compactMeasurables.firstOrNull()?.measure(constraints)
        val shown = compactPlaceable ?: fullPlaceable
        layout(shown.width, shown.height) { shown.place(0, 0) }
    }
}

/**
 * The controls under the lyrics: the seek bar, the transport on one line with
 * the lyrics and queue glyphs, and the volume. About half the height of the
 * player's own deck, for more of the words and of the cover behind them.
 */
@Composable
internal fun LyricsCompactDeck(
    status: String,
    onStatusClick: () -> Unit,
    onCloseLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    scrubber: @Composable () -> Unit,
    transport: @Composable () -> Unit,
    /** Null where the volume bar is switched off. */
    volume: (@Composable () -> Unit)?,
    bottomPadding: Dp,
) {
    Column(
        modifier = Modifier.widthIn(max = PLAYER_MAX_WIDTH).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LyricsStatusWithChange(
            status = status,
            onStatusClick = onStatusClick,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        scrubber()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BottomGlyph(
                icon = BitChordIcons.LyricsQuote,
                contentDescription = stringResource(Res.string.close_lyrics),
                onClick = onCloseLyrics,
                highlighted = true,
            )
            Box(Modifier.weight(1f)) { transport() }
            BottomGlyph(
                icon = BitChordIcons.Queue,
                contentDescription = stringResource(Res.string.up_next),
                onClick = onOpenQueue,
                haptic = Haptic.Expand,
            )
        }
        if (volume != null) {
            Spacer(Modifier.height(2.dp))
            volume()
        }
        Spacer(Modifier.height(bottomPadding))
    }
}
