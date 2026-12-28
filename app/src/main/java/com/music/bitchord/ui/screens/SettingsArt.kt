package com.music.bitchord.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.ui.graphics.rememberCompactArtworkRequest
import com.music.bitchord.ui.icons.SfIcons
import kotlin.math.PI
import kotlin.math.cos

/** The drawing on a card of the main Settings page. */
internal enum class SettingsArt { MIX, SOUND, PLAYER, LOOK, LYRICS, QUEUE, MUSIC, YOUTUBE, STORAGE, ADVANCED, ABOUT }

private val Teal = Color(0xFF7FD3D6)
private val Pink = Color(0xFFFF5FA8)
private val YouTubeRed = Color(0xFFFF2D46)

/** How tall each bar of the waveform stands, against the tallest it could. */
private val BAR_HEIGHTS = floatArrayOf(.30f, .52f, .88f, .44f, .66f, .96f, .58f, .76f, .40f, .84f, .60f, .34f)

/** Stand-ins for covers, top to bottom. */
private val COVERS = listOf(
    listOf(Color(0xFFF2784B), Color(0xFF7B2A63), Color(0xFF12060F)),
    listOf(Color(0xFF7D2AE8), Color(0xFFE94F8A)),
    listOf(Color(0xFF0F5C70), Teal),
    listOf(Color(0xFFB03A48), Color(0xFF2B2F6B)),
    listOf(Color(0xFF3B1E6E), Pink),
    listOf(Color(0xFFFFC46B), Color(0xFFE0533D)),
)

/**
 * Seconds since the cards came to life, for their drawings to move by. Stands
 * still while [active] is false, or the app is not in front; about thirty
 * steps a second, which is plenty for drawings this small.
 */
@Composable
internal fun rememberArtClock(active: Boolean): () -> Float {
    val seconds = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(active, lifecycle) {
        if (!active) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last == 0L) last = now
                    val step = now - last
                    if (step >= FRAME_NANOS) {
                        // A stall must not make every drawing jump.
                        seconds.floatValue += step.coerceAtMost(MAX_STEP_NANOS) / 1e9f
                        last = now
                    }
                }
            }
        }
    }
    return remember { { seconds.floatValue } }
}

private const val FRAME_NANOS = 30_000_000L
private const val MAX_STEP_NANOS = 100_000_000L

/** 0 to 1 and back, easing at both ends, each way taking [period] seconds. */
internal fun swing(seconds: Float, period: Float): Float = (1f - cos(PI.toFloat() * seconds / period)) / 2f

/** 0 to 1 over [period] seconds, and again from 0. */
internal fun lap(seconds: Float, period: Float): Float = (seconds / period).mod(1f)

/** [covers] are the artwork of songs kept on this phone, for the card that shows them. */
@Composable
internal fun SettingsCardArt(art: SettingsArt, clock: () -> Float, covers: List<String>, modifier: Modifier = Modifier) {
    // A card scrolled out of sight stops asking for frames.
    var visible by remember { mutableStateOf(true) }
    val time = remember(clock) { { if (visible) clock() else 0f } }
    val ink = MaterialTheme.colorScheme.onBackground
    Box(
        modifier
            .clearAndSetSemantics {}
            .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty },
    ) {
        when (art) {
            SettingsArt.LYRICS -> LyricsArt(time, ink)
            SettingsArt.MUSIC -> MusicArt(time, covers)
            SettingsArt.LOOK -> LookArt(time)
            else -> {
                val cloud = rememberVectorPainter(SfIcons.Cloud)
                val note = rememberVectorPainter(SfIcons.MusicNote)
                Canvas(Modifier.fillMaxSize()) {
                    when (art) {
                        SettingsArt.MIX -> mix(time(), ink)
                        SettingsArt.SOUND -> bars(time(), BAR_HEIGHTS.asList().take(10), size.width) {
                            if (it % 3 == 0) Teal else ink.copy(alpha = .85f)
                        }
                        SettingsArt.PLAYER -> player(time(), ink)
                        SettingsArt.QUEUE -> fitted(120.dp) { queue(time(), ink) }
                        SettingsArt.YOUTUBE -> fitted(142.dp) { youTube(time()) }
                        SettingsArt.STORAGE -> storage(time(), ink, cloud)
                        SettingsArt.ADVANCED -> knobs(time(), ink)
                        SettingsArt.ABOUT -> about(time(), note)
                        else -> Unit
                    }
                }
            }
        }
    }
}

/** [draw] made smaller where the card is narrower than the [wide] it was drawn for. */
private inline fun DrawScope.fitted(wide: Dp, crossinline draw: DrawScope.() -> Unit) {
    val fit = (size.width / wide.toPx()).coerceAtMost(1f)
    scale(fit, Offset(size.width / 2f, size.height / 2f)) {
        inset(horizontal = (size.width - size.width / fit) / 2f, vertical = 0f) { draw() }
    }
}

/** A row of beating bars, [width] across from [left]. */
private fun DrawScope.bars(
    time: Float,
    heights: List<Float>,
    width: Float,
    left: Float = 0f,
    color: (Int) -> Color,
) {
    val gap = 6.dp.toPx()
    val bar = (width - gap * (heights.size - 1)) / heights.size
    heights.forEachIndexed { index, height ->
        val beat = 1f - .55f * swing(time + (index * .37f) % 1.1f, 1.1f)
        val tall = size.height * height * beat
        drawRoundRect(
            color = color(index),
            topLeft = Offset(left + index * (bar + gap), (size.height - tall) / 2f),
            size = Size(bar, tall),
            cornerRadius = CornerRadius(bar / 2f),
        )
    }
}

/** One song's waveform thinning into the next one's, and the line between them passing over. */
private fun DrawScope.mix(time: Float, ink: Color) {
    val heights = BAR_HEIGHTS.asList()
    val inset = 14.dp.toPx()
    val overlap = 56.dp.toPx()
    val each = size.width - inset * 2 - overlap
    inset(horizontal = 0f, vertical = 12.dp.toPx()) {
        bars(time, heights.take(9), each, inset) { Teal.copy(alpha = 1f - it * .1f) }
        bars(time, heights.drop(3), each, inset + overlap) { Pink.copy(alpha = .2f + it * .1f) }
    }
    val line = 3.dp.toPx()
    drawRoundRect(
        color = ink,
        topLeft = Offset(inset + (size.width - inset * 2 - line) * lap(time + 1.2f, 5f), 0f),
        size = Size(line, size.height),
        cornerRadius = CornerRadius(line),
    )
}

/** The player: a cover fading into black, and the song going by. */
private fun DrawScope.player(time: Float, ink: Color) {
    val wide = 88.dp.toPx()
    val left = (size.width - wide) / 2f
    val corner = CornerRadius(16.dp.toPx())
    val phone = Path().apply {
        addRoundRect(RoundRect(Rect(left, 0f, left + wide, size.height), topLeft = corner, topRight = corner))
    }
    clipPath(phone) {
        drawRect(Color.Black)
        val cover = 58.dp.toPx()
        drawRect(Brush.verticalGradient(COVERS[0] + Color.Black, endY = cover), size = Size(size.width, cover))
        drawCircle(Color(0xFFFFD9A0), 10.dp.toPx(), Offset(left + wide * .7f, 17.dp.toPx()))
        val track = Size(wide - 20.dp.toPx(), 4.dp.toPx())
        val at = Offset(left + 10.dp.toPx(), 62.dp.toPx())
        val round = CornerRadius(track.height)
        drawRoundRect(Color.White.copy(alpha = .25f), at, track, round)
        drawRoundRect(Color.White, at, track.copy(width = track.width * (.08f + .92f * lap(time + 1.5f, 6f))), round)
    }
    drawPath(phone, ink.copy(alpha = .16f), style = Stroke(1.dp.toPx()))
}

/** What comes next, one song at a time stepping forward. */
private fun DrawScope.queue(time: Float, ink: Color) {
    val cover = 24.dp.toPx()
    val gap = 6.dp.toPx()
    val top = (size.height - cover * 3 - gap * 2) / 2f
    repeat(3) { index ->
        val lapNow = lap(time - index * .35f, 4f)
        val hop = ((lapNow - .55f) / .2f).coerceIn(0f, 1f) * (1f - ((lapNow - .95f) / .05f).coerceIn(0f, 1f))
        val x = (index * 9).dp.toPx() + 7.dp.toPx() * hop
        val y = top + index * (cover + gap)
        cover(COVERS[2 + index], Offset(x, y), cover, 6.dp.toPx())
        val tall = 7.dp.toPx()
        drawRoundRect(
            color = ink.copy(alpha = if (index == 0) .95f else .3f),
            topLeft = Offset(x + cover + 8.dp.toPx(), y + (cover - tall) / 2f),
            size = Size(listOf(74, 58, 66)[index].dp.toPx(), tall),
            cornerRadius = CornerRadius(tall),
        )
    }
}

private fun DrawScope.cover(colors: List<Color>, at: Offset, side: Float, corner: Float) = drawRoundRect(
    brush = Brush.linearGradient(colors, at, at + Offset(side * .4f, side)),
    topLeft = at,
    size = Size(side, side),
    cornerRadius = CornerRadius(corner),
)

/** [draw] floating gently about [center]. */
private inline fun DrawScope.bob(time: Float, center: Offset, crossinline draw: DrawScope.() -> Unit) {
    val up = swing(time, 3f)
    val lift = -5.dp.toPx() * up
    withTransform({
        translate(top = lift)
        rotate(4f * up, center)
    }) { draw() }
}

private fun DrawScope.youTube(time: Float) {
    val side = 74.dp.toPx()
    val middle = size.width / 2f
    val top = 4.dp.toPx()
    cover(COVERS[3], Offset(middle - 60.dp.toPx(), top), side, 16.dp.toPx())
    cover(COVERS[5], Offset(middle - 16.dp.toPx(), top), side, 16.dp.toPx())
    val button = Offset(middle + 52.dp.toPx(), 62.dp.toPx())
    bob(time, button) {
        drawCircle(YouTubeRed, 18.dp.toPx(), button)
        val half = 7.dp.toPx()
        drawPath(
            Path().apply {
                moveTo(button.x - half * .7f, button.y - half)
                lineTo(button.x + half, button.y)
                lineTo(button.x - half * .7f, button.y + half)
                close()
            },
            Color.White,
        )
    }
}

/** How full the phone is, around a cloud for the copies. */
private fun DrawScope.storage(time: Float, ink: Color, cloud: VectorPainter) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val band = 14.dp.toPx()
    val radius = 30.dp.toPx()
    bob(time, center) {
        var start = -90f
        listOf(Teal to .38f, Pink to .18f, ink.copy(alpha = .16f) to .44f).forEach { (color, share) ->
            drawArc(
                color = color,
                startAngle = start,
                sweepAngle = 360f * share,
                useCenter = false,
                topLeft = center - Offset(radius, radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(band),
            )
            start += 360f * share
        }
    }
    icon(cloud, center, 24.dp.toPx(), ink)
}

private fun DrawScope.icon(painter: VectorPainter, center: Offset, side: Float, tint: Color) =
    translate(center.x - side / 2f, center.y - side / 2f) {
        with(painter) { draw(Size(side, side), colorFilter = ColorFilter.tint(tint)) }
    }

private fun DrawScope.knobs(time: Float, ink: Color) {
    val starts = listOf(.18f, .46f, .30f)
    val colors = listOf(Teal, ink, Pink)
    val inset = 6.dp.toPx()
    val wide = size.width - inset * 2
    repeat(3) { index ->
        val y = (15 + index * 27).dp.toPx()
        val tall = 6.dp.toPx()
        drawRoundRect(ink.copy(alpha = .2f), Offset(inset, y - tall / 2), Size(wide, tall), CornerRadius(tall))
        val at = starts[index] + (.72f - starts[index]) * swing(time + index * 1.3f, 3.4f)
        drawCircle(colors[index], 9.dp.toPx(), Offset(inset + wide * at, y))
    }
}

private fun DrawScope.about(time: Float, note: VectorPainter) {
    val side = 74.dp.toPx()
    val center = Offset(size.width / 2f, size.height / 2f)
    bob(time, center) {
        cover(COVERS[1], center - Offset(side / 2f, side / 2f), side, 22.dp.toPx())
        icon(note, center, 40.dp.toPx(), Color.White)
    }
}

/** A cover with the app's glass bar floating over it. */
@Composable
private fun LookArt(time: () -> Float) {
    val home = rememberVectorPainter(Icons.Rounded.Home)
    val library = rememberVectorPainter(SfIcons.LibraryMusic)
    val search = rememberVectorPainter(Icons.Rounded.Search)
    Canvas(Modifier.fillMaxSize()) {
        val left = size.width - 164.dp.toPx()
        val top = 20.dp.toPx()
        val side = 144.dp.toPx()
        val sleeve = Path().apply {
            addRoundRect(RoundRect(Rect(left, top, left + side, top + side + 40.dp.toPx()), CornerRadius(26.dp.toPx())))
        }
        clipPath(sleeve) {
            drawRect(Brush.verticalGradient(COVERS[1], top, top + side))
            drawCircle(Color(0xFFF7A6BF), side * .5f, Offset(left + side / 2f, top + side * .98f))
        }
        val bar = Size(142.dp.toPx(), 46.dp.toPx())
        val at = Offset(left - 14.dp.toPx(), 62.dp.toPx())
        val middle = at + Offset(bar.width / 2f, bar.height / 2f)
        bob(time(), middle) {
            val round = CornerRadius(bar.height / 2f)
            drawRoundRect(Color(0xFF141418).copy(alpha = .5f), at, bar, round)
            drawRoundRect(Color.White.copy(alpha = .4f), at, bar, round, Stroke(1.dp.toPx()))
            listOf(home, library, search).forEachIndexed { index, painter ->
                icon(painter, Offset(at.x + bar.width * (.2f + index * .3f), middle.y), 20.dp.toPx(), Color.White)
            }
        }
    }
}

/** Three lines of a song, lit in turn as they would be sung. */
@Composable
private fun LyricsArt(time: () -> Float, ink: Color) {
    val lines = stringResource(R.string.lyrics_art_sample).split('\n')
    // Part of the drawing: it has the room it has, whatever size text is set to.
    val density = LocalDensity.current
    val largest = with(density) { 17.dp.toSp() }
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)
    val widest = remember(lines, style, largest, density) {
        lines.maxOf { measurer.measure(it, style.copy(fontSize = largest), softWrap = false, maxLines = 1).size.width }
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        // All three shrink together until the longest one fits.
        val size = largest * (constraints.maxWidth * .98f / widest.coerceAtLeast(1)).coerceAtMost(1f)
        LyricLines(lines, style.copy(fontSize = size, lineHeight = size * 1.2f), time, ink)
    }
}

@Composable
private fun LyricLines(lines: List<String>, style: TextStyle, time: () -> Float, ink: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEachIndexed { index, line ->
            Text(
                text = line,
                style = style,
                color = ink,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    // Lit for a third of the lap, and dimming over the end of it.
                    val turn = lap(time() - index * 1.5f, 4.5f)
                    alpha = .35f + .65f * (1f - ((turn - .27f) / .08f).coerceIn(0f, 1f))
                },
            )
        }
    }
}

private const val WALL_COLUMNS = 4
private const val WALL_ROWS = 4

/** A wall of covers drifting past: the listener's own where there are some. */
@Composable
private fun MusicArt(time: () -> Float, covers: List<String>) {
    val pixels = with(LocalDensity.current) { 58.dp.roundToPx() }
    Column(
        modifier = Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .graphicsLayer {
                val drift = lap(time(), 32f).let { if (it < .5f) it * 2f else 2f - it * 2f }
                translationX = 14.dp.toPx() - 44.dp.toPx() * drift
                translationY = -18.dp.toPx() - 26.dp.toPx() * drift
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(WALL_ROWS) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(WALL_COLUMNS) { column ->
                    val index = row * WALL_COLUMNS + column
                    val tile = Modifier.size(58.dp).clip(RoundedCornerShape(13.dp))
                        .background(Brush.linearGradient(COVERS[(index * 5 + 1) % COVERS.size]))
                    if (covers.isEmpty()) {
                        Box(tile)
                    } else {
                        AsyncImage(
                            model = rememberCompactArtworkRequest(covers[index % covers.size], pixels),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = tile,
                        )
                    }
                }
            }
        }
    }
}
