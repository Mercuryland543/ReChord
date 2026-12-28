package com.music.bitchord.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.backdrop.highlight.Highlight
import com.music.bitchord.ui.components.backdrop.highlight.HighlightElement
import com.music.bitchord.ui.components.backdrop.internal.ShapeProvider
import com.music.bitchord.ui.player.PlayerBackHandler
import com.music.bitchord.ui.utils.containSheetGestures
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * True for a menu drawn on [GlassMenuSheet]: its groups are cards and its
 * player tools tiles, where a narrow panel has separators and rows.
 */
internal val LocalGlassMenu = staticCompositionLocalOf { false }

private val SheetShape = RoundedCornerShape(36.dp)
internal val CardShape = RoundedCornerShape(24.dp)

/** Wide enough to fill a phone; on a tablet or in landscape the sheet stays a column. */
private val SHEET_MAX_WIDTH = 560.dp
private val SHEET_MARGIN = 10.dp

/** How far down, of its own height, a drag has to take the sheet to close it. */
private const val DISMISS_FRACTION = 0.25f

/**
 * The slab over the blur. Thin enough for the cover's colours to come through,
 * thick enough that white labels still read over a white cover.
 */
private const val GLASS_ALPHA_DARK = 0.64f
private const val GLASS_ALPHA_LIGHT = 0.70f

/** The player's menus: labels at full strength, since these rows are not blended into the glass. */
private fun glassMenuColors(dark: Boolean): IosMenuColors = if (dark) {
    IosMenuColors(
        dark = true,
        fill = Color(0xFF1C1C1E),
        rim = Color.White.copy(alpha = 0.16f),
        label = Color.White,
        secondaryLabel = Color.White.copy(alpha = 0.72f),
        separator = Color.White.copy(alpha = 0.12f),
        pressed = Color.White.copy(alpha = 0.12f),
    )
} else {
    IosMenuColors(
        dark = false,
        fill = Color(0xFFF6F6F7),
        rim = Color.White.copy(alpha = 0.70f),
        label = Color(0xFF1A1A1A),
        secondaryLabel = Color(0xFF1A1A1A).copy(alpha = 0.62f),
        separator = Color.Black.copy(alpha = 0.09f),
        pressed = Color.Black.copy(alpha = 0.07f),
    )
}

/**
 * The player's song menu: a wide sheet of glass that floats up from the bottom
 * edge, blurring the player live off [hazeState] under it. Dragged down, tapped
 * outside or backed out of, it goes.
 *
 * [item] is non-null while the menu is wanted. The last one is kept so the
 * sheet can play its way out after the caller has let go of it, as
 * [IosMenuPopover] does. [header] stays put over [content], which scrolls.
 *
 * "Reduce animation" fades it in place of sliding it, and "Reduce dynamic blur"
 * makes the slab opaque.
 */
@Composable
internal fun <T : Any> GlassMenuSheet(
    item: T?,
    onDismiss: () -> Unit,
    hazeState: HazeState,
    header: @Composable (T) -> Unit,
    content: @Composable (T) -> Unit,
) {
    var last by remember { mutableStateOf<T?>(null) }
    if (item != null && item != last) SideEffect { last = item }
    val shown = item ?: last ?: return
    val open = item != null

    val context = LocalContext.current
    val appReduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemAnimationsOff = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = appReduceAnimation || systemAnimationsOff
    val progress = remember { Animatable(0f) }
    val drag = remember { SheetDrag() }
    LaunchedEffect(open) {
        if (open) {
            drag.offset = 0f
            // The opening frame composes every row; started on it, the spring
            // would jump across it.
            if (progress.value == 0f) {
                withFrameNanos { }
                withFrameNanos { }
            }
            progress.animateTo(
                1f,
                if (reduceMotion) {
                    tween(durationMillis = 120, easing = LinearEasing)
                } else {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)
                },
            )
        } else {
            progress.animateTo(0f, tween(durationMillis = if (reduceMotion) 100 else 200, easing = FastOutSlowInEasing))
            last = null
        }
    }

    // Not a plain BackHandler: inside the player's sheet that loses to the
    // sheet's own dismiss, and back would take the player down under the menu.
    PlayerBackHandler(enabled = open, onBack = onDismiss)

    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val settleAtOnce by rememberUpdatedState(reduceMotion)
    val release: () -> Unit = remember(drag, scope) {
        {
            if (drag.offset > drag.height * DISMISS_FRACTION) {
                dismiss()
            } else if (settleAtOnce) {
                drag.offset = 0f
            } else {
                drag.settling?.cancel()
                drag.settling = scope.launch {
                    Animatable(drag.offset).animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) {
                        drag.offset = value
                    }
                }
            }
        }
    }
    val listDrag = remember(drag, release) { drag.nestedScroll(release) }

    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = remember(dark) { glassMenuColors(dark) }

    BoxWithConstraints(Modifier.fillMaxSize().containSheetGestures()) {
        val sheetMaxHeight = maxHeight * 0.86f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (progress.value * (1f - drag.fraction)).coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = if (dark) 0.36f else 0.18f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = open,
                    onClick = onDismiss,
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = SHEET_MARGIN)
                .padding(top = 8.dp, bottom = SHEET_MARGIN)
                .graphicsLayer {
                    val p = progress.value
                    if (reduceMotion) {
                        alpha = p
                        translationY = drag.offset
                    } else {
                        // Past its own height, so nothing of it is left showing in the margin below.
                        translationY = (1f - p) * size.height * 1.25f + drag.offset
                    }
                }
                .widthIn(max = SHEET_MAX_WIDTH)
                .fillMaxWidth()
                .heightIn(max = sheetMaxHeight)
                .onSizeChanged { drag.height = it.height }
                .glassSheetSurface(colors, hazeState)
                // Taps between rows land on the sheet, not the scrim under it.
                .pointerInput(release) {
                    detectVerticalDragGestures(onDragEnd = release, onDragCancel = release) { _, delta ->
                        drag.moveBy(delta)
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .nestedScroll(listDrag),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 38.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(colors.label.copy(alpha = 0.30f)),
            )
            CompositionLocalProvider(
                LocalGlassMenu provides true,
                LocalIosMenuColors provides colors,
            ) {
                header(shown)
                content(shown)
            }
        }
    }
}

/** The sheet's drag, shared by its header and by a list pulled past its top. */
private class SheetDrag {
    var offset by mutableFloatStateOf(0f)
    var height = 0

    /** The spring back to rest, called off as soon as a finger moves the sheet again. */
    var settling: Job? = null

    fun moveBy(delta: Float) {
        settling?.cancel()
        offset = (offset + delta).coerceAtLeast(0f)
    }

    val fraction: Float get() = if (height > 0) (offset / height).coerceIn(0f, 1f) else 0f

    fun nestedScroll(release: () -> Unit) = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = pushBack(available)

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available.y > 0f) moveBy(available.y)
            return available
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (offset <= 0f) return Velocity.Zero
            release()
            return available
        }

        /** An upward scroll first returns the sheet to where it stood, then moves the list. */
        private fun pushBack(available: Offset): Offset {
            if (offset <= 0f || available.y >= 0f) return Offset.Zero
            val used = available.y.coerceAtLeast(-offset)
            moveBy(used)
            return Offset(0f, used)
        }
    }
}

/**
 * The glass itself: the player blurred under a tinted slab, a sheen falling
 * from the top edge, and the lit rim of [Highlight]. Drawn whatever the app's
 * own Liquid Glass switch says: that one is for the bars, and costs a lens this
 * has no need of.
 */
@Composable
private fun Modifier.glassSheetSurface(colors: IosMenuColors, hazeState: HazeState): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val shape = SheetShape
    if (reduceDynamicBlur || !isGlassSupported()) {
        return iosMenuShadow(shape)
            .clip(shape)
            .background(colors.fill)
            .border(GLASS_EDGE_WIDTH, colors.rim, shape)
    }
    val style = remember(colors) {
        menuFrost(colors.fill, alpha = if (colors.dark) GLASS_ALPHA_DARK else GLASS_ALPHA_LIGHT)
    }
    val sheen = remember(colors) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (colors.dark) 0.10f else 0.35f),
            0.22f to Color.White.copy(alpha = 0f),
        )
    }
    return iosMenuShadow(shape)
        .clip(shape)
        .optimizedHazeEffect(state = hazeState, style = style)
        .background(sheen)
        .then(remember { HighlightElement(shapeProvider = ShapeProvider { shape }, highlight = { Highlight.Default }) })
        .border(GLASS_EDGE_WIDTH, colors.rim, shape)
}

/** The fill of a card on the sheet: a second, lighter pane over the glass. */
internal val IosMenuColors.card: Color
    get() = if (dark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.55f)

/**
 * One group of a menu's rows: a card on [GlassMenuSheet], or on a narrow panel
 * the rows themselves, under a separator unless they lead the menu.
 */
@Composable
internal fun MenuGroup(leads: Boolean, content: @Composable ColumnScope.() -> Unit) {
    if (LocalGlassMenu.current) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .clip(CardShape)
                .background(iosMenuColors().card)
                .padding(vertical = 5.dp),
            content = content,
        )
    } else {
        if (!leads) IosMenuSeparator()
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/** One of the player's own tools, as [GlassMenuTiles] lays them out. */
internal class GlassMenuTool(
    val icon: ImageVector,
    val label: String,
    val value: String? = null,
    val description: String? = null,
    val onClick: () -> Unit,
)

/** [tools] two to a line, an odd last one taking the whole of its own. */
@Composable
internal fun GlassMenuTiles(tools: List<GlassMenuTool>) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tools.chunked(2).forEach { line ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                line.forEach { GlassMenuTile(it) }
            }
        }
    }
}

@Composable
private fun RowScope.GlassMenuTile(tool: GlassMenuTool) {
    val colors = iosMenuColors()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(CardShape)
            .background(colors.card)
            .background(if (pressed) colors.pressed else Color.Transparent)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = tool.onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(tool.icon, contentDescription = null, tint = colors.label, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = tool.value.orEmpty(),
                color = colors.secondaryLabel,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = tool.label,
            color = colors.label,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (tool.description != null) {
            Text(
                text = tool.description,
                color = colors.secondaryLabel,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
