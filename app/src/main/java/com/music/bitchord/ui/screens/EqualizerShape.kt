package com.music.bitchord.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.EqLayout
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the bands do, in words: one for each pair of them. */
private val RANGE_NAMES = listOf(
    R.string.equalizer_range_deep,
    R.string.equalizer_range_bass,
    R.string.equalizer_range_body,
    R.string.equalizer_range_voice,
    R.string.equalizer_range_clarity,
    R.string.equalizer_range_air,
)

/**
 * The manual tab's bands as one shape. Pulling it up or down near a point moves that band, drawing
 * across it sets every band passed, and a double tap puts one back to zero. A finger that lands away
 * from the line and goes up or down scrolls the page.
 *
 * While [flat] it lies down: that is what is being heard.
 */
@Composable
internal fun SoundShape(
    bands: List<Float>,
    enabled: Boolean,
    flat: Boolean,
    onChange: (List<Float>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = EqLayout.MANUAL_COUNT
    val values = List(count) { bands.getOrElse(it) { 0f } }
    var held by remember { mutableIntStateOf(-1) }
    val dragging = held >= 0
    val target = if (flat) List(count) { 0f } else values
    val shown = rememberShape(target, follow = dragging)

    // Low frequencies are on the left in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            Box(
                Modifier.fillMaxWidth().padding(start = ROW_INSET, end = ROW_INSET, bottom = 4.dp).clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                // Hidden rather than removed, or the shape would move under the finger.
                Text(
                    text = stringResource(R.string.equalizer_shape_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha(if (dragging) 0f else 1f),
                )
                if (dragging) {
                    Text(
                        text = "${formatFrequency(EqLayout.MANUAL_BANDS_HZ[held])} Hz  ·  ${formatGain(values[held])} dB",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(SHAPE_HEIGHT)) {
                ShapeCanvas(
                    shape = if (dragging) target else shown,
                    held = held,
                    modifier = Modifier
                        .fillMaxSize()
                        // Drawing may start at the edge, where a swipe would otherwise leave the page.
                        .systemGestureExclusion()
                        .shapeTouch(values, enabled && !flat, onHold = { held = it }, onChange = onChange),
                )
                // The same bands for a screen reader, each one adjustable.
                Row(Modifier.fillMaxSize()) {
                    values.forEachIndexed { index, value ->
                        val name = "${formatFrequency(EqLayout.MANUAL_BANDS_HZ[index])} Hz"
                        Box(
                            Modifier.weight(1f).fillMaxHeight().semantics {
                                contentDescription = name
                                stateDescription = "${formatGain(value)} dB"
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    value,
                                    -EqLayout.MANUAL_RANGE_DB..EqLayout.MANUAL_RANGE_DB,
                                    steps = (EqLayout.MANUAL_RANGE_DB * 2).toInt() - 1,
                                )
                                if (enabled) {
                                    setProgress { next ->
                                        // Plain half steps: the wide zero of a finger would swallow the first one.
                                        val step = (next * 2f).roundToInt() / 2f
                                        onChange(values.with(index, step.coerceIn(-EqLayout.MANUAL_RANGE_DB, EqLayout.MANUAL_RANGE_DB)))
                                        true
                                    }
                                } else {
                                    disabled()
                                }
                            },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics {}) {
                EqLayout.MANUAL_BANDS_HZ.forEachIndexed { index, hz ->
                    AxisLabel(formatFrequency(hz), lit = index == held, modifier = Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics {}) {
                RANGE_NAMES.forEachIndexed { index, name ->
                    AxisLabel(
                        stringResource(name),
                        lit = dragging && held * RANGE_NAMES.size / count == index,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** [target], reached by a short spring, or at once while a finger leads it. */
@Composable
private fun rememberShape(target: List<Float>, follow: Boolean): List<Float> {
    val still by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target, follow, still) {
        val from = shown
        if (follow || still || from == target) {
            shown = target
        } else {
            animate(0f, 1f, animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) { at, _ ->
                shown = List(target.size) { from[it] + (target[it] - from[it]) * at }
            }
        }
    }
    return shown
}

@Composable
private fun ShapeCanvas(shape: List<Float>, held: Int, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.onSurfaceVariant
    val knob = MaterialTheme.colorScheme.background
    val path = remember { Path() }
    Canvas(modifier) {
        val inset = SHAPE_INSET.toPx()
        val range = EqLayout.MANUAL_RANGE_DB
        fun yOf(db: Float) = gainToY(db, size.height, inset, range)
        val zero = yOf(0f)
        val step = size.width / shape.size

        for (db in listOf(range, 0f, -range)) {
            drawLine(
                guide.copy(alpha = if (db == 0f) 0.45f else 0.18f),
                Offset(0f, yOf(db)),
                Offset(size.width, yOf(db)),
                strokeWidth = 1.dp.toPx(),
            )
        }

        fun trace() {
            val points = (size.width / CURVE_STEP.toPx()).toInt().coerceAtLeast(shape.size)
            for (i in 0..points) {
                val x = size.width * i / points
                val y = yOf(smoothBands(shape, x / step - 0.5f))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        path.rewind()
        trace()
        path.lineTo(size.width, zero)
        path.lineTo(0f, zero)
        path.close()
        drawPath(path, ink.copy(alpha = 0.20f))
        path.rewind()
        trace()
        drawPath(path, ink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        shape.forEachIndexed { index, db ->
            val center = Offset((index + 0.5f) * step, yOf(db))
            val radius = if (index == held) 10.dp.toPx() else 5.dp.toPx()
            drawCircle(ink, radius, center)
            drawCircle(knob, radius - 2.dp.toPx(), center)
        }
    }
}

@Composable
private fun Modifier.shapeTouch(
    values: List<Float>,
    enabled: Boolean,
    onHold: (Int) -> Unit,
    onChange: (List<Float>) -> Unit,
): Modifier {
    val haptics = rememberHaptics()
    // The gesture outlives the composition that started it.
    val latest by rememberUpdatedState(values)
    val report by rememberUpdatedState(onChange)
    val hold by rememberUpdatedState(onHold)
    var lastTapMs by remember { mutableLongStateOf(0L) }
    var lastTapBand by remember { mutableIntStateOf(-1) }
    return pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val inset = SHAPE_INSET.toPx()
        val range = EqLayout.MANUAL_RANGE_DB
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = bandAt(down.position.x, size.width.toFloat(), latest.size)
            val fromLine = down.position.y - gainToY(latest[start], size.height.toFloat(), inset, range)
            val near = abs(fromLine) <= GRAB_REACH.toPx()
            var working = latest
            var band = start
            var pulling = false
            var drawing = false

            fun set(index: Int, db: Float) {
                val next = snapGain(db, range)
                if (next == working[index]) return
                working = working.with(index, next)
                haptics.play(Haptic.Tick)
                report(working)
            }
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    // Something above has taken the finger, such as the page that began to scroll.
                    if (!pulling && !drawing && change.isConsumed) break
                    if (!change.pressed) {
                        if (!pulling && !drawing) {
                            if (start == lastTapBand && change.uptimeMillis - lastTapMs <= DOUBLE_TAP_MS) {
                                lastTapMs = 0L
                                set(start, 0f)
                            } else {
                                lastTapMs = change.uptimeMillis
                                lastTapBand = start
                            }
                        }
                        change.consume()
                        break
                    }
                    val dx = abs(change.position.x - down.position.x)
                    val dy = abs(change.position.y - down.position.y)
                    if (!pulling && !drawing) {
                        when {
                            dx > viewConfiguration.touchSlop && dx > dy -> drawing = true
                            dy > viewConfiguration.touchSlop -> if (near) pulling = true else break
                            else -> continue
                        }
                        hold(start)
                        if (drawing) set(start, yToGain(down.position.y, size.height.toFloat(), inset, range))
                    }
                    change.consume()
                    val height = size.height.toFloat()
                    if (pulling) {
                        set(band, yToGain(change.position.y - fromLine, height, inset, range))
                    } else {
                        // A quick finger skips bands between two readings; they get what lies between.
                        val to = bandAt(change.position.x, size.width.toFloat(), working.size)
                        val db = yToGain(change.position.y, height, inset, range)
                        val from = working[band]
                        val distance = abs(to - band)
                        for (i in 1 until distance) {
                            set(band + if (to > band) i else -i, from + (db - from) * i / distance)
                        }
                        set(to, db)
                        band = to
                        hold(to)
                    }
                }
            } finally {
                hold(-1)
            }
        }
    }
}

@Composable
private fun AxisLabel(text: String, lit: Boolean, modifier: Modifier) {
    BasicText(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            color = if (lit) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (lit) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        // Twelve have to fit side by side, so these do not grow with the text size; the value held, above, does.
        autoSize = with(LocalDensity.current) {
            TextAutoSize.StepBased(minFontSize = 7.dp.toSp(), maxFontSize = 11.dp.toSp(), stepSize = 0.5.dp.toSp())
        },
        modifier = modifier.padding(horizontal = 1.dp),
    )
}

private fun List<Float>.with(index: Int, value: Float): List<Float> = List(size) { if (it == index) value else this[it] }

internal fun bandAt(x: Float, width: Float, count: Int): Int =
    if (width <= 0f) 0 else (x / width * count).toInt().coerceIn(0, count - 1)

internal fun gainToY(db: Float, height: Float, inset: Float, range: Float): Float =
    height / 2 - db / range * (height / 2 - inset)

internal fun yToGain(y: Float, height: Float, inset: Float, range: Float): Float =
    ((height / 2 - y) / (height / 2 - inset).coerceAtLeast(1f) * range).coerceIn(-range, range)

/**
 * The line through [bands] at [position], counted in bands. It passes through every one of them, and
 * between two it never leaves the span of their values, so it shows no boost that is not there.
 */
internal fun smoothBands(bands: List<Float>, position: Float): Float {
    val last = bands.lastIndex
    if (position <= 0f) return bands.first()
    if (position >= last) return bands[last]
    val i = position.toInt()
    val t = position - i
    val rise = bands[i + 1] - bands[i]
    fun slope(at: Int): Float {
        if (at == 0 || at == last) return 0f
        val before = bands[at] - bands[at - 1]
        val after = bands[at + 1] - bands[at]
        return if (before * after <= 0f) 0f else 2f * before * after / (before + after)
    }
    val t2 = t * t
    val t3 = t2 * t
    return bands[i] + rise * (3 * t2 - 2 * t3) + slope(i) * (t3 - 2 * t2 + t) + slope(i + 1) * (t3 - t2)
}

private val SHAPE_HEIGHT = 220.dp
private val SHAPE_INSET = 16.dp
private val CURVE_STEP = 3.dp

/** How far from the line a finger still takes hold of it. */
private val GRAB_REACH = 44.dp
private const val DOUBLE_TAP_MS = 300L
