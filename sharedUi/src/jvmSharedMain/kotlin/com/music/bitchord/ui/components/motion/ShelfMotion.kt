package com.music.bitchord.ui.components.motion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.EffectStrength
import com.music.bitchord.data.settings.ScrollEffects
import com.music.bitchord.ui.player.PlayerSettings
import kotlin.math.abs

/** The movements covers may make; all off where nobody provides them, as on the desktop. */
val LocalScrollEffects = staticCompositionLocalOf { ScrollEffects.OFF }

/** What scrolls the cards under it, for them to tell how near its edges they are. */
@Stable
class ScrollStage internal constructor(internal val vertical: Boolean) {
    internal var coordinates: LayoutCoordinates? = null
}

internal val LocalScrollStage = staticCompositionLocalOf<ScrollStage?> { null }

/**
 * Lets the cards of the row or list in [content] move with its scrolling.
 * [content] puts the modifier it is handed on what scrolls.
 */
@Composable
fun ScrollStage(vertical: Boolean, content: @Composable (Modifier) -> Unit) {
    val stage = remember(vertical) { ScrollStage(vertical) }
    val track = remember(stage) { Modifier.onPlaced { stage.coordinates = it } }
    if (vertical) {
        CompositionLocalProvider(LocalScrollStage provides stage) { content(track) }
    } else {
        ShelfReveal { CompositionLocalProvider(LocalScrollStage provides stage) { content(track) } }
    }
}

/** Where a square card is across its row: -1 and 1 just past either end, 0 in the middle. */
@Stable
class DepthMotion internal constructor(internal val stage: ScrollStage, internal val strength: EffectStrength) {
    internal var across by mutableFloatStateOf(0f)
}

/** Null where a card stays as it is: outside a row, or with the movement off. */
@Composable
fun rememberDepthMotion(): DepthMotion? {
    val effects = LocalScrollEffects.current
    val stage = LocalScrollStage.current?.takeIf { effects.depth && !it.vertical } ?: return null
    return remember(stage, effects.strength) { DepthMotion(stage, effects.strength) }
}

/** The card itself: full size in the middle of the row and a little smaller towards its ends. */
fun Modifier.depthCard(motion: DepthMotion?): Modifier {
    motion ?: return this
    return onGloballyPositioned { at ->
        val row = motion.stage.coordinates?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        val centre = row.localPositionOf(at, Offset.Zero).x + at.size.width / 2f
        motion.across = acrossRow(centre, at.size.width.toFloat(), row.size.width.toFloat())
    }.graphicsLayer {
        val scale = depthScale(motion.across, motion.strength)
        scaleX = scale
        scaleY = scale
    }
}

/** What is inside the card's frame, which has to clip it: slides at a pace of its own. */
fun Modifier.depthArt(motion: DepthMotion?): Modifier {
    motion ?: return this
    return graphicsLayer {
        val slide = depthSlide(motion.across, motion.strength)
        // Just large enough to still fill the frame that far off its middle.
        val scale = 1f + 2f * abs(slide)
        scaleX = scale
        scaleY = scale
        translationX = slide * size.width
    }
}

/** How far a round picture is on its way off an edge: 0 in full view, 1 as good as gone. */
@Stable
class EdgeMotion internal constructor(
    internal val stage: ScrollStage,
    internal val strength: EffectStrength,
    internal val blurs: Boolean,
    internal val startInset: Float,
    internal val endInset: Float,
) {
    internal var gone by mutableFloatStateOf(0f)
}

/**
 * Null where a picture stays as it is. The insets are what the page's bars cover
 * of a list that runs under them, which is where its edges are to the eye.
 */
@Composable
fun rememberEdgeMotion(startInset: Dp = 0.dp, endInset: Dp = 0.dp): EdgeMotion? {
    val effects = LocalScrollEffects.current
    val stage = LocalScrollStage.current?.takeIf { effects.edges } ?: return null
    val reduceBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val (start, end) = with(LocalDensity.current) { startInset.toPx() to endInset.toPx() }
    return remember(stage, effects.strength, reduceBlur, start, end) {
        EdgeMotion(stage, effects.strength, blurs = !reduceBlur, startInset = start, endInset = end)
    }
}

/** The whole card: smaller and fainter the further it is past the edge. */
fun Modifier.edgeCard(motion: EdgeMotion?): Modifier {
    motion ?: return this
    return onGloballyPositioned { at ->
        val list = motion.stage.coordinates?.takeIf { it.isAttached } ?: return@onGloballyPositioned
        val corner = list.localPositionOf(at, Offset.Zero)
        val vertical = motion.stage.vertical
        val size = (if (vertical) at.size.height else at.size.width).toFloat()
        val centre = (if (vertical) corner.y else corner.x) + size / 2f
        val end = (if (vertical) list.size.height else list.size.width) - motion.endInset
        motion.gone = pastEdge(centre, size, motion.startInset, end)
    }.graphicsLayer {
        val gone = motion.gone
        val scale = 1f - gone * motion.strength.edgeShrink
        scaleX = scale
        scaleY = scale
        alpha = 1f - gone * motion.strength.edgeFade
    }
}

/** The picture alone, outside of what clips it to its circle: out of focus past the edge. */
fun Modifier.edgeArt(motion: EdgeMotion?): Modifier {
    if (motion == null || !motion.blurs) return this
    return graphicsLayer {
        // In whole steps, so a slow drag doesn't build a new blur for every pixel of it.
        val radius = (motion.gone * motion.strength.edgeBlur.toPx()).toInt().toFloat()
        // Android draws it from version 12 on and leaves it out before.
        renderEffect = if (radius >= 1f) BlurEffect(radius, radius, TileMode.Decal) else null
    }
}

internal fun acrossRow(centre: Float, size: Float, row: Float): Float {
    val reach = (row + size) / 2f
    return if (reach <= 0f) 0f else ((centre - row / 2f) / reach).coerceIn(-1f, 1f)
}

internal fun depthScale(across: Float, strength: EffectStrength): Float =
    1f - across * across * strength.depthShrink

/** As a share of the frame's width, against the way the card is going. */
internal fun depthSlide(across: Float, strength: EffectStrength): Float = -across * strength.depthSlide

/** Starts as the first of a picture goes past the edge, so one at rest inside it is never touched. */
internal fun pastEdge(centre: Float, size: Float, start: Float, end: Float): Float {
    if (size <= 0f) return 0f
    val inside = minOf(centre - start, end - centre) / size
    return ((0.5f - inside) / 0.8f).coerceIn(0f, 1f)
}

private val EffectStrength.depthShrink: Float
    get() = when (this) {
        EffectStrength.SUBTLE -> 0.07f
        EffectStrength.MEDIUM -> 0.12f
        EffectStrength.STRONG -> 0.20f
    }

private val EffectStrength.depthSlide: Float
    get() = when (this) {
        EffectStrength.SUBTLE -> 0.07f
        EffectStrength.MEDIUM -> 0.12f
        EffectStrength.STRONG -> 0.18f
    }

private val EffectStrength.edgeShrink: Float
    get() = when (this) {
        EffectStrength.SUBTLE -> 0.22f
        EffectStrength.MEDIUM -> 0.34f
        EffectStrength.STRONG -> 0.48f
    }

private val EffectStrength.edgeFade: Float
    get() = when (this) {
        EffectStrength.SUBTLE -> 0.30f
        EffectStrength.MEDIUM -> 0.45f
        EffectStrength.STRONG -> 0.60f
    }

private val EffectStrength.edgeBlur: Dp
    get() = when (this) {
        EffectStrength.SUBTLE -> 4.dp
        EffectStrength.MEDIUM -> 7.dp
        EffectStrength.STRONG -> 11.dp
    }
