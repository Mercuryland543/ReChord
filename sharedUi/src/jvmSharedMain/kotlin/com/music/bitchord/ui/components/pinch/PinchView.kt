package com.music.bitchord.ui.components.pinch

import com.music.bitchord.ui.components.motion.LocalGridReveal
import com.music.bitchord.ui.components.motion.ScrollStage
import com.music.bitchord.ui.components.motion.rememberGridReveal
import com.music.bitchord.ui.components.motion.revealInGrid
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.ui.components.LibraryGridSpec
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.player.PlayerSettings

/** Whether the rows here are the large ones, which carry every detail of their item. */
val LocalLargeRows = compositionLocalOf { false }

internal val LocalPinchView = compositionLocalOf<PinchViewState?> { null }
internal val LocalPinchGrid = compositionLocalOf<LibraryGridSpec?> { null }
internal val LocalPinchCell = compositionLocalOf<PinchCell?> { null }

/**
 * Lets the list in [content] change view with a pinch: fingers together for
 * more and smaller items, apart for fewer and larger ones, a step of
 * [PINCH_LADDER] at a time. The items follow the fingers from their place in
 * one view to their place in the next, and go back if let go early.
 *
 * [content] puts the modifier it is handed on its list, first in the chain, and
 * wraps each item in a [PinchItem]. A null [onSelect] is a list with one view only.
 */
@Composable
fun PinchView(
    grid: LibraryGridSpec,
    view: LibraryViewType,
    onSelect: ((LibraryViewType) -> Unit)?,
    scroller: PinchScroller,
    reduceAnimation: Boolean = PlayerSettings.reduceAnimation.collectAsStateWithLifecycle().value,
    content: @Composable (Modifier) -> Unit,
) {
    CompositionLocalProvider(LocalGridReveal provides rememberGridReveal()) {
        ScrollStage(vertical = true) { track ->
            PinchableView(grid, view, onSelect, scroller, reduceAnimation) { pinch -> content(track.then(pinch)) }
        }
    }
}

@Composable
private fun PinchableView(
    grid: LibraryGridSpec,
    view: LibraryViewType,
    onSelect: ((LibraryViewType) -> Unit)?,
    scroller: PinchScroller,
    reduceAnimation: Boolean,
    content: @Composable (Modifier) -> Unit,
) {
    if (onSelect == null) {
        CompositionLocalProvider(LocalPinchView provides null, LocalPinchGrid provides grid) { content(Modifier) }
        return
    }
    val scope = rememberCoroutineScope()
    val graphics = LocalGraphicsContext.current
    val haptics = rememberHaptics()
    val state = remember(scope, graphics) { PinchViewState(scope, graphics) }
    SideEffect {
        state.onStep = { haptics.play(Haptic.Tick) }
        state.animate = !reduceAnimation
        state.onComposed(grid, view, onSelect, scroller)
    }
    DisposableEffect(state) { onDispose(state::dispose) }
    CompositionLocalProvider(LocalPinchView provides state, LocalPinchGrid provides grid) {
        content(
            remember(state) {
                Modifier
                    .onPlaced { state.container = it }
                    .pinchGesture(state)
                    .drawWithContent {
                        drawContent()
                        with(state) { drawLeaving() }
                    }
            },
        )
    }
}

/**
 * One item of a [PinchView]'s list, [index] its place among them. Told from its
 * cover, which [pinchCover] marks: that is what travels, and the rest of the
 * item fades from one view's to the other's as it goes.
 */
@Composable
fun PinchItem(index: Int, content: @Composable () -> Unit) {
    val grid = LocalPinchGrid.current
    val state = LocalPinchView.current
    val large = grid?.large == true
    if (state == null || grid == null) {
        CompositionLocalProvider(LocalLargeRows provides large) {
            Column(Modifier.revealed(grid, index).fillMaxWidth()) { content() }
        }
        return
    }
    // A new composition per view, never one item resized: what was drawn of the
    // old one has to stay as it was while it fades.
    key(grid.pinchStep) {
        val cell = remember(state) { PinchCell(state, grid.pinchStep) }
        SideEffect { cell.index = index }
        DisposableEffect(cell) {
            state.cells += cell
            onDispose {
                state.cells -= cell
                cell.dispose()
            }
        }
        CompositionLocalProvider(LocalPinchCell provides cell, LocalLargeRows provides large) {
            Column(
                Modifier
                    .revealed(grid, index)
                    .fillMaxWidth()
                    .onPlaced { cell.item = it }
                    .drawWithContent { with(cell) { drawCell() } },
            ) { content() }
        }
    }
}

/** Only grids come up cover by cover: rows of text doing so are hard to read. */
@Composable
private fun Modifier.revealed(grid: LibraryGridSpec?, index: Int): Modifier =
    if (grid?.isGrid == true) revealInGrid(index, grid.pinchStep) else this

/** Marks the cover of the [PinchItem] around it. */
@Composable
fun Modifier.pinchCover(): Modifier {
    val cell = LocalPinchCell.current ?: return this
    return onPlaced { cell.cover = it }
}

/**
 * Marks the cover a row shows on a card of its own, coloured [card], in place of
 * the one [pinchCover] marks for as long as it is there.
 */
@Composable
fun Modifier.pinchCardCover(card: Color): Modifier {
    val cell = LocalPinchCell.current ?: return this
    SideEffect { cell.cardColor = card }
    return onPlaced { cell.cardCover = it }
}

/** The list under a [PinchView], as far as keeping its place in it goes. */
interface PinchScroller {
    val firstIndex: Int
    val firstOffset: Int

    /** The place in the list of what is drawn [y] down it, and how far down that starts. */
    fun rowAt(y: Float): Row?

    fun scrollTo(index: Int, offset: Int)

    /** Where item [item] goes, when [row] holds item [seen] now, [seenAcross] to a row, and [across] will fit. */
    fun rowOf(item: Int, across: Int, row: Row, seen: Int, seenAcross: Int): Int

    /** How many places come before the first item. */
    fun leading(row: Row, seen: Int, seenAcross: Int): Int

    class Row(val index: Int, val top: Int)
}

/** For a list of rows, whether each holds an item or several side by side. */
class ListPinchScroller(private val state: LazyListState) : PinchScroller {
    override val firstIndex get() = state.firstVisibleItemIndex
    override val firstOffset get() = state.firstVisibleItemScrollOffset

    override fun rowAt(y: Float): PinchScroller.Row? {
        val info = state.layoutInfo
        val at = y + info.viewportStartOffset
        return info.visibleItemsInfo.firstOrNull { at >= it.offset && at < it.offset + it.size }
            ?.let { PinchScroller.Row(it.index, it.offset) }
    }

    override fun scrollTo(index: Int, offset: Int) = state.requestScrollToItem(index, offset)

    override fun leading(row: PinchScroller.Row, seen: Int, seenAcross: Int) = row.index - seen / seenAcross

    override fun rowOf(item: Int, across: Int, row: PinchScroller.Row, seen: Int, seenAcross: Int) =
        leading(row, seen, seenAcross) + item / across
}

/** For a grid, where every item has a place of its own; [leading] are the places before the first. */
class GridPinchScroller(private val state: LazyGridState, private val leading: Int) : PinchScroller {
    override val firstIndex get() = state.firstVisibleItemIndex
    override val firstOffset get() = state.firstVisibleItemScrollOffset

    override fun rowAt(y: Float): PinchScroller.Row? {
        val info = state.layoutInfo
        val at = y + info.viewportStartOffset
        return info.visibleItemsInfo.firstOrNull { at >= it.offset.y && at < it.offset.y + it.size.height }
            ?.let { PinchScroller.Row(it.index, it.offset.y) }
    }

    override fun scrollTo(index: Int, offset: Int) = state.requestScrollToItem(index, offset)

    override fun leading(row: PinchScroller.Row, seen: Int, seenAcross: Int) = leading

    override fun rowOf(item: Int, across: Int, row: PinchScroller.Row, seen: Int, seenAcross: Int) = leading + item
}

/**
 * Watched ahead of the list and its rows, so that a second finger ends whatever
 * the first had started: a scroll, a swipe on a row, a hold.
 */
private fun Modifier.pinchGesture(state: PinchViewState): Modifier = pointerInput(state) {
    awaitEachGesture {
        var pinching = false
        var owned = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            if (down.size >= 2) {
                val span = event.span()
                if (pinching) state.pinchTo(span) else state.pinchFrom(span, event.centre())
                pinching = true
                owned = true
            } else if (pinching) {
                pinching = false
                state.letGo()
            }
            if (owned) event.changes.forEach { it.consume() }
            if (down.isEmpty()) break
        }
        if (pinching) state.letGo()
    }
}

private fun PointerEvent.centre(): Offset {
    val down = changes.filter { it.pressed }
    return down.fold(Offset.Zero) { sum, change -> sum + change.position } / down.size.toFloat()
}

/** How far apart the fingers are: their mean distance from the middle of them. */
private fun PointerEvent.span(): Float {
    val centre = centre()
    val down = changes.filter { it.pressed }
    return (down.sumOf { (it.position - centre).getDistance().toDouble() } / down.size).toFloat().coerceAtLeast(1f)
}
