package com.music.bitchord.ui.components.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.settings.EffectStrength
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The covers of one page that are still to come up, in turns: each waits for the
 * one before it, but never for long, so a list flung past is not left empty.
 */
@Stable
class RevealPage(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var nextAt = 0L

    /** How long the cover asking now has to wait, in milliseconds. */
    internal fun turn(): Long {
        val time = now()
        val at = nextAt.coerceIn(time, time + LONGEST_WAIT_MS)
        nextAt = at + STAGGER_MS
        return at - time
    }

    internal fun time(): Long = now()
}

/** Null where covers are simply there: with the movement off, or on a page gone back to. */
val LocalRevealPage = staticCompositionLocalOf<RevealPage?> { null }

/** Keeps every row where it was left, for its covers to be found there by the one that comes back. */
@Stable
class ShelfStates internal constructor(private val states: HashMap<String, LazyListState>) {
    constructor() : this(HashMap())

    internal fun of(key: String): LazyListState = states.getOrPut(key) { LazyListState() }

    companion object {
        val Saver = Saver<ShelfStates, HashMap<String, IntArray>>(
            save = { kept ->
                kept.states.mapValuesTo(HashMap()) { (_, state) ->
                    intArrayOf(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                }
            },
            restore = { saved ->
                ShelfStates(saved.mapValuesTo(HashMap()) { (_, at) -> LazyListState(at[0], at[1]) })
            },
        )
    }
}

val LocalShelfStates = staticCompositionLocalOf<ShelfStates?> { null }

/** The scroll position of the row known as [key] on its page, which is the row's own unless covers go back to it. */
@Composable
fun rememberShelfState(key: String): LazyListState {
    val own = rememberLazyListState()
    val kept = LocalShelfStates.current?.takeIf { LocalScrollEffects.current.open } ?: return own
    val page = LocalFlightPage.current
    return remember(kept, page, key) { kept.of("$page|$key") }
}

/** One row's first time on screen: only the cards it opens with come up, not those swiped to. */
@Stable
internal class ShelfOpening(private val page: RevealPage, private val seen: ShelfSeen) {
    private val before = seen.value
    private var openedAt = -1L

    fun claims(): Boolean = !before && (openedAt < 0L || page.time() - openedAt < OPENING_MS)

    fun turn(): Long {
        if (openedAt < 0L) openedAt = page.time()
        seen.value = true
        return page.turn()
    }
}

/** Kept with the row's place in the list, so scrolling back up to it does not play it again. */
internal class ShelfSeen(var value: Boolean) {
    companion object {
        val Saver = Saver<ShelfSeen, Boolean>({ it.value }, { ShelfSeen(it) })
    }
}

private val LocalShelfOpening = staticCompositionLocalOf<ShelfOpening?> { null }

@Composable
internal fun ShelfReveal(content: @Composable () -> Unit) {
    val page = LocalRevealPage.current
    if (page == null) {
        CompositionLocalProvider(LocalShelfOpening provides null, content = content)
        return
    }
    val seen = rememberSaveable(saver = ShelfSeen.Saver) { ShelfSeen(false) }
    val opening = remember(page, seen) { ShelfOpening(page, seen) }
    CompositionLocalProvider(LocalShelfOpening provides opening, content = content)
}

/** A card of a sideways row. */
@Composable
fun Modifier.revealInShelf(): Modifier {
    val opening = LocalShelfOpening.current ?: return this
    val rise = remember(opening) { if (opening.claims()) Rise() else null } ?: return this
    return rising(rise, opening::turn)
}

/** How far down a grid has been seen: what is above that has come up already. */
@Stable
internal class GridReveal(private val page: RevealPage) {
    private var furthest = -1
    private var view = Int.MIN_VALUE
    private var quietUntil = 0L

    /** [view] tells one layout of the grid from another: changing it is a movement of its own. */
    fun claims(index: Int, view: Int): Boolean {
        if (view != this.view) {
            if (this.view != Int.MIN_VALUE) quietUntil = page.time() + VIEW_CHANGE_MS
            this.view = view
        }
        return index > furthest && page.time() >= quietUntil
    }

    fun seen(index: Int) {
        if (index > furthest) furthest = index
    }

    fun turn(): Long = page.turn()
}

internal val LocalGridReveal = staticCompositionLocalOf<GridReveal?> { null }

@Composable
internal fun rememberGridReveal(): GridReveal? {
    val page = LocalRevealPage.current
    return remember(page) { page?.let(::GridReveal) }
}

@Composable
internal fun Modifier.revealInGrid(index: Int, view: Int): Modifier {
    val grid = LocalGridReveal.current ?: return this
    val rise = remember(grid) { if (grid.claims(index, view)) Rise() else null }
    if (rise == null) return onPlaced { grid.seen(index) }
    return rising(rise) {
        grid.seen(index)
        grid.turn()
    }
}

private class Rise {
    var shown by mutableFloatStateOf(0f)
    var started = false
}

/** Starts when it is placed, which a list does not do to what it only prepares ahead. */
@Composable
private fun Modifier.rising(rise: Rise, turn: () -> Long): Modifier {
    val scope = rememberCoroutineScope()
    val strength = LocalScrollEffects.current.strength
    return onPlaced {
        if (rise.started) return@onPlaced
        rise.started = true
        val wait = turn()
        scope.launch {
            delay(wait)
            animate(0f, 1f, animationSpec = tween(RISE_MS, easing = RISE_EASING)) { value, _ -> rise.shown = value }
        }
    }.graphicsLayer {
        val shown = rise.shown
        alpha = (shown * 1.6f).coerceAtMost(1f)
        translationY = (1f - shown) * strength.riseFrom.toPx()
        val scale = 1f - (1f - shown) * strength.riseShrink
        scaleX = scale
        scaleY = scale
    }
}

private val EffectStrength.riseFrom: Dp
    get() = when (this) {
        EffectStrength.SUBTLE -> 18.dp
        EffectStrength.MEDIUM -> 34.dp
        EffectStrength.STRONG -> 56.dp
    }

private val EffectStrength.riseShrink: Float
    get() = when (this) {
        EffectStrength.SUBTLE -> 0.03f
        EffectStrength.MEDIUM -> 0.07f
        EffectStrength.STRONG -> 0.14f
    }

private val RISE_EASING = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private const val RISE_MS = 420
private const val STAGGER_MS = 45L
private const val LONGEST_WAIT_MS = 240L

/** How long after a row shows up its cards still count as the ones it opened with. */
private const val OPENING_MS = 250L

/** Past a pinch from one view to the next. */
private const val VIEW_CHANGE_MS = 900L
