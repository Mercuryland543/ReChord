package com.music.bitchord.ui.components.pinch

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import com.music.bitchord.data.settings.LibraryViewType
import com.music.bitchord.ui.components.LibraryGridSpec
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How long the items take to catch up with the fingers, in milliseconds. */
private const val FOLLOW_MS = 40f

/** Let go past this much of the way, the list goes on to the next view; short of it, back. */
private const val KEEP_FROM = 0.3f

/** The longest a chosen view is waited for before the pinch gives up on it. */
private const val VIEW_WAIT_MS = 800L

/**
 * A pinch over a [PinchView]'s list. The next view is laid out as soon as it is
 * clear which way the fingers go, and everything on screen is then drawn
 * between where it was and where it now is — so the list itself is only ever
 * in one view, and nothing has to be laid out while the fingers move.
 */
internal class PinchViewState(
    private val scope: CoroutineScope,
    private val graphics: GraphicsContext,
) {
    var container: LayoutCoordinates? = null
    val cells = HashSet<PinchCell>()
    var animate = true
    var onStep: () -> Unit = {}

    private var grid: LibraryGridSpec? = null
    private var view: LibraryViewType? = null
    private var select: (LibraryViewType) -> Unit = {}
    private var scroller: PinchScroller? = null

    /** Bumped to have every item on screen draw itself into layers that outlast it. */
    var captures by mutableIntStateOf(0)
        private set
    var move by mutableStateOf<PinchMove?>(null)
        private set
    var progress by mutableFloatStateOf(0f)
        private set

    private var awaited: Awaited? = null
    private var job: Job? = null

    private var held = false
    private var base = 1f
    private var span = 1f
    private var centre = Offset.Zero

    /** What to do in the very composition that lays the list out as [step]. */
    private class Awaited(val step: Int, val apply: () -> Unit)

    fun onComposed(
        grid: LibraryGridSpec,
        view: LibraryViewType,
        select: (LibraryViewType) -> Unit,
        scroller: PinchScroller,
    ) {
        this.grid = grid
        this.view = view
        this.select = select
        this.scroller = scroller
        awaited?.takeIf { it.step == grid.pinchStep }?.let {
            awaited = null
            it.apply()
        }
    }

    fun pinchFrom(span: Float, centre: Offset) {
        held = true
        base = span
        this.span = span
        this.centre = centre
    }

    fun pinchTo(span: Float) {
        this.span = span
        if (job?.isActive == true) return
        val larger = pinchDirection(span / base) ?: return
        val next = grid?.pinchedTo(larger)
        if (next == null) {
            // Nothing past here; turning back counts from where the fingers turn.
            base = span
            return
        }
        if (animate) {
            job = scope.launch { follow(next, larger) }
        } else if (pinchFraction(span / base, larger) >= 1f) {
            job = scope.launch { jump(next) }
        }
    }

    fun letGo() {
        held = false
    }

    fun dispose() {
        job?.cancel()
        end()
    }

    private suspend fun jump(next: LibraryViewType) {
        val step = PINCH_LADDER.indexOf(next)
        val scroll = scrollFor(step)
        change(next, step) { scroll?.invoke() }
        base = span
        onStep()
    }

    private suspend fun follow(next: LibraryViewType, larger: Boolean) {
        val from = grid ?: return
        val fromView = view ?: return
        val list = scroller ?: return
        try {
            // One frame to ask and one to be sure it was drawn.
            captures++
            withFrameNanos {}
            withFrameNanos {}
            val shots = cells.mapNotNull { cell -> cell.takeShot()?.let { cell.index to it } }.toMap()
            val near = nearest()?.index ?: 0
            val step = PINCH_LADDER.indexOf(next)
            val scroll = scrollFor(step)
            val home = list.firstIndex to list.firstOffset
            val lattice = CoverLattice.of(
                shots.mapValues { it.value.cover }, from.columns, near, shots.values.firstOrNull()?.item?.height ?: 0f,
            )
            val upcoming = PinchMove(step, PINCH_LADDER[step].columns ?: 1, near, shots, lattice)
            progress = 0f
            val arrived = change(next, step) {
                scroll?.invoke()
                move = upcoming
            }
            if (!arrived) {
                shots.values.forEach(::release)
                return
            }
            var target = 0f
            var last = withFrameNanos { it }
            while (held && progress < 0.985f) {
                if (pinchDirection(span / base) == !larger) {
                    target = 0f
                    break
                }
                target = pinchFraction(span / base, larger)
                val now = withFrameNanos { it }
                val follow = 1f - exp(-(now - last) / 1_000_000f / FOLLOW_MS)
                last = now
                progress += (target - progress) * follow
            }
            val keep = target >= KEEP_FROM
            // A haptic as it lands on a view, and none for going back to the one it had.
            if (keep) onStep()
            animate(
                initialValue = progress,
                targetValue = if (keep) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.002f),
            ) { value, _ -> progress = value }
            if (!keep) {
                change(fromView, from.pinchStep) {
                    list.scrollTo(home.first, home.second)
                    end()
                }
            }
        } finally {
            end()
            // Still pinching: the next step is counted from here.
            base = span
        }
    }

    /** Asks for [next] and runs [apply] in the composition that brings it; false if none does. */
    private suspend fun change(next: LibraryViewType, step: Int, apply: () -> Unit): Boolean {
        var done by mutableStateOf(false)
        val waiting = Awaited(step) {
            apply()
            done = true
        }
        awaited = waiting
        select(next)
        withTimeoutOrNull(VIEW_WAIT_MS) { snapshotFlow { done }.first { it } }
        if (awaited === waiting) awaited = null
        return done
    }

    private fun end() {
        val over = move ?: return
        move = null
        over.shots.values.forEach(::release)
    }

    private fun release(shot: PinchShot) {
        graphics.releaseGraphicsLayer(shot.coverLayer)
        graphics.releaseGraphicsLayer(shot.restLayer)
    }

    /** The item the fingers are over, or nearest to. */
    private fun nearest(): PinchCell? = cells
        .mapNotNull { cell -> cell.itemRect()?.let { cell to (it.center - centre).getDistanceSquared() } }
        .minByOrNull { it.second }?.first

    /**
     * Keeps the item under the fingers where it is on screen. Null with the top
     * of the page still in view, which then stays put instead.
     */
    private fun scrollFor(step: Int): (() -> Unit)? {
        val list = scroller ?: return null
        val across = grid?.columns ?: return null
        val cell = nearest() ?: return null
        val top = cell.itemRect()?.center?.y ?: return null
        val row = list.rowAt(top) ?: return null
        if (list.firstIndex < list.leading(row, cell.index, across)) return null
        val index = list.rowOf(cell.index, PINCH_LADDER[step].columns ?: 1, row, cell.index, across)
        return { list.scrollTo(index, -row.top) }
    }

    fun newLayer(): GraphicsLayer = graphics.createGraphicsLayer()

    fun freeLayer(layer: GraphicsLayer) = graphics.releaseGraphicsLayer(layer)

    /** The items the new view has no room for, on their way off the screen. */
    fun DrawScope.drawLeaving() {
        val current = move ?: return
        val travelled = progress
        val staying = cells.mapNotNullTo(HashSet()) { cell -> cell.index.takeIf { cell.step == current.step && cell.itemRect() != null } }
        val to = current.arriving(this@PinchViewState) ?: return
        clipRect {
            current.shots.forEach { (index, shot) ->
                if (index in staying) return@forEach
                val cover = lerpRect(shot.cover, to.coverAt(index), travelled)
                if (cover.bottom < 0f || cover.top > size.height) return@forEach
                drawRest(shot, shot.restAt(cover), 1f - ramp(travelled, 0f, 0.45f))
                drawCover(shot.coverLayer, shot.cover.size, cover, 1f - ramp(travelled, 0.6f, 1f))
            }
        }
    }
}

/** One change of view as it happens: what was on screen, and where all of it stood. */
internal class PinchMove(
    val step: Int,
    private val columns: Int,
    private val near: Int,
    val shots: Map<Int, PinchShot>,
    val from: CoverLattice?,
) {
    private var to: CoverLattice? = null

    /** The new view's covers, measured once it has been laid out. */
    fun arriving(state: PinchViewState): CoverLattice? = to ?: run {
        val placed = state.cells.filter { it.step == step }
        val covers = placed.mapNotNull { cell -> cell.coverRect()?.let { cell.index to it } }.toMap()
        val height = placed.firstNotNullOfOrNull { it.itemRect()?.height } ?: 0f
        CoverLattice.of(covers, columns, near, height).also { to = it }
    }
}

/** An item as it was drawn before the view changed, and where, in the list's own coordinates. */
internal class PinchShot(
    val item: Rect,
    val cover: Rect,
    val coverLayer: GraphicsLayer,
    val restLayer: GraphicsLayer,
) {
    fun restAt(now: Rect): Offset = restAt(item, cover, now)
}

/** One item of the list in one view. */
internal class PinchCell(private val state: PinchViewState, val step: Int) {
    var index = 0
    var item: LayoutCoordinates? = null
    var cover: LayoutCoordinates? = null
    var cardCover: LayoutCoordinates? = null
    var cardColor = Color.Unspecified

    private var captured = state.captures
    private var shot: PinchShot? = null
    private var coverLayer: GraphicsLayer? = null
    private var restLayer: GraphicsLayer? = null

    fun itemRect(): Rect? = item?.inContainer()

    /** An item without a cover travels whole. */
    fun coverRect(): Rect? = cardCover?.inContainer() ?: cover?.inContainer() ?: itemRect()

    private fun LayoutCoordinates.inContainer(): Rect? {
        val container = state.container?.takeIf { it.isAttached } ?: return null
        if (!isAttached) return null
        return Rect(container.localPositionOf(this, Offset.Zero), size.toSize())
    }

    /** Hands over what was drawn when it was last asked for. */
    fun takeShot(): PinchShot? = shot.also { shot = null }

    fun dispose() {
        shot?.let {
            state.freeLayer(it.coverLayer)
            state.freeLayer(it.restLayer)
        }
        shot = null
        freeLayers()
    }

    private fun freeLayers() {
        coverLayer?.let(state::freeLayer)
        restLayer?.let(state::freeLayer)
        coverLayer = null
        restLayer = null
    }

    fun ContentDrawScope.drawCell() {
        if (state.captures != captured) {
            captured = state.captures
            val at = itemRect()
            val art = coverRect()
            if (at != null && art != null) {
                val picture = state.newLayer()
                val rest = state.newLayer()
                recordParts(picture, rest, at, art)
                dispose()
                shot = PinchShot(at, art, picture, rest)
            }
        }
        val move = state.move
        if (move == null || move.step != step) {
            freeLayers()
            drawContent()
            return
        }
        val at = itemRect()
        val art = coverRect()
        val was = move.shots[index]
        val start = was?.cover ?: move.from?.coverAt(index)
        if (at == null || art == null || start == null) {
            drawContent()
            return
        }
        val progress = state.progress
        val picture = coverLayer ?: state.newLayer().also { coverLayer = it }
        val rest = restLayer ?: state.newLayer().also { restLayer = it }
        recordParts(picture, rest, at, art)
        val now = lerpRect(start, art, progress)
        translate(-at.left, -at.top) {
            if (was != null) {
                drawRest(was, was.restAt(now), 1f - ramp(progress, 0f, 0.45f))
            }
            rest.alpha = if (was == null) 1f else ramp(progress, 0.35f, 0.9f)
            val restAt = restAt(at, art, now)
            translate(restAt.x, restAt.y) { drawLayer(rest) }
            if (was != null) drawCover(was.coverLayer, was.cover.size, now, 1f - ramp(progress, 0.75f, 1f))
            drawCover(picture, art.size, now, if (was == null) 1f else ramp(progress, 0.1f, 0.7f))
        }
    }

    /** Draws the item into two layers: its cover, and everything else. */
    private fun ContentDrawScope.recordParts(picture: GraphicsLayer, rest: GraphicsLayer, at: Rect, art: Rect) {
        val inside = art.translate(-at.topLeft)
        val draw = this
        picture.record(size = art.size.rounded()) {
            // A layer's size does not hold in what is drawn past it.
            clipRect { translate(-inside.left, -inside.top) { draw.drawContent() } }
        }
        rest.record(size = at.size.rounded()) {
            // The cover is not yet the size of the hole it leaves in its card.
            if (cardCover?.isAttached == true) drawRect(cardColor, inside.topLeft, inside.size)
            clipRect(inside.left, inside.top, inside.right, inside.bottom, ClipOp.Difference) { draw.drawContent() }
        }
    }
}

private fun Size.rounded() = IntSize(width.roundToInt().coerceAtLeast(1), height.roundToInt().coerceAtLeast(1))

private fun DrawScope.drawRest(shot: PinchShot, at: Offset, alpha: Float) {
    if (alpha <= 0f) return
    shot.restLayer.alpha = alpha
    translate(at.x, at.y) { drawLayer(shot.restLayer) }
}

/** [layer], a cover drawn at [size], fitted to [to]. */
private fun DrawScope.drawCover(layer: GraphicsLayer, size: Size, to: Rect, alpha: Float) {
    if (alpha <= 0f) return
    layer.alpha = alpha
    translate(to.left, to.top) {
        scale(to.width / size.width, to.height / size.height, pivot = Offset.Zero) { drawLayer(layer) }
    }
}
