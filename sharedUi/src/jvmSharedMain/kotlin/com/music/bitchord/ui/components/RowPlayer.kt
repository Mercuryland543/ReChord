package com.music.bitchord.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.player.PlayerDock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Decides who shows the small player: the row of the song that plays, or the
 * floating mini player once that row is not on screen. Never both.
 *
 * The rows report where they are, and so does the mini player. A row that comes
 * up from behind the mini player takes it in one movement, a card that travels
 * from one to the other; a row already in view when its page opens, or one that
 * leaves under the top bar, is too far for that, so it grows or shrinks in place
 * while the mini player sinks or rises.
 *
 * Positions are read in layout only, and who holds the player is asked once a
 * frame at most, so a scroll pays for the one row that is playing.
 */
@Stable
class RowPlayer {
    // What the player shows and does. Set by the host.
    var song: Song?
        get() = songState.value
        set(value) { if (songState.value != value) { songState.value = value; invalidate() } }
    private val songState = mutableStateOf<Song?>(null)
    var isPlaying by mutableStateOf(false)
    var isLoading by mutableStateOf(false)
    var controlsLocked by mutableStateOf(false)
    var durationMs: () -> Long = { 0L }
    var position: PlaybackPosition? by mutableStateOf(null)
    var colors by mutableStateOf(RowPlayerColors())
    var onExpand: () -> Unit = {}
    var onPlayPause: () -> Unit = {}
    var onNext: () -> Unit = {}
    var onPrevious: () -> Unit = {}
    var onBlockedControl: () -> Unit = {}

    /** The full player, which lands on the row's cover while a row holds the small one. */
    var dock: PlayerDock? = null
        set(value) {
            if (field === value) return
            field?.rowArt = null
            field = value
            value?.rowArt = { holder?.art?.takeIf { it.isAttached } }
        }

    /** False where the mini player has a place of its own, beside the tab bar in landscape. */
    var enabled = true
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Changes of hands happen without movement: reduced motion, or under the full player. */
    var still = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** The full player is up, and the page under it counts as if it were still on screen. */
    var playerOpen = false
        set(value) { if (field != value) { field = value; if (value) land(); invalidate() } }

    /** Nothing changes hands: the app is not on screen. */
    var paused = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Where the bars leave off at the foot of the page and at its head, in root pixels. */
    var bottomLine = Float.NaN
        set(value) { if (field != value) { field = value; invalidate() } }
    var topLine = 0f
        set(value) { if (field != value) { field = value; invalidate() } }
    var pixelsPerDp = 1f

    /** Which of the mini player's two shapes is the one at rest. */
    var dockInline: () -> Boolean = { false }

    /** The row that holds the player, null while the mini player does. */
    internal var holder: RowPlayerSlot? by mutableStateOf(null)
        private set
    internal var flight: RowPlayerFlight? by mutableStateOf(null)
        private set

    /** Whether a row holds the player, which leaves the mini player's place to the page. */
    val away: Boolean get() = holder != null

    /** The height the mini player gives back to the page above the tab bar, in pixels. */
    val clearedHeight: Int
        get() = if (!away || dockInline()) 0 else clearedByDock.floatValue.toInt()

    private val clearedByDock = mutableFloatStateOf(0f)

    /** 1 with the mini player in its place, 0 with it gone. */
    private val rise = Animatable(1f)
    private val dockShown by derivedStateOf { rise.value > 0.01f }

    private val slots = ArrayList<RowPlayerSlot>()
    private var expandedDock: Dock? = null
    private var inlineDock: Dock? = null
    private var scope: CoroutineScope? = null
    private var riseJob: Job? = null
    private var flightJob: Job? = null
    private val requests = Channel<Unit>(Channel.CONFLATED)

    private class Dock(val face: RowPlayerDockFace, val coordinates: LayoutCoordinates)

    internal fun attach(slot: RowPlayerSlot) {
        if (slot !in slots) slots += slot
        invalidate()
    }

    internal fun detach(slot: RowPlayerSlot) {
        slots -= slot
        invalidate()
    }

    /** Asks again who holds the player, once this frame is laid out. */
    internal fun invalidate() {
        requests.trySend(Unit)
    }

    /** Runs for as long as the mini player's host is on screen. */
    suspend fun run(scope: CoroutineScope) {
        this.scope = scope
        try {
            var settling = false
            while (true) {
                // Once more after things go quiet: a page sliding in moves
                // without telling its rows about the last of it.
                val asked = if (settling) {
                    withTimeoutOrNull(SETTLE_MS) { requests.receive() } != null
                } else {
                    requests.receive()
                    true
                }
                withFrameNanos { }
                evaluate()
                settling = asked
            }
        } finally {
            this.scope = null
        }
    }

    internal val dockFace: RowPlayerDockFace? get() = currentDock()?.face

    private fun currentDock(): Dock? {
        val inline = inlineDock?.takeIf { it.coordinates.isAttached }
        val expanded = expandedDock?.takeIf { it.coordinates.isAttached }
        return if (dockInline()) inline ?: expanded else expanded ?: inline
    }

    internal fun dockRect(): Rect? = currentDock()?.coordinates?.rectInRoot()

    internal fun reportDock(face: RowPlayerDockFace, coordinates: LayoutCoordinates) {
        if (face.inline) {
            inlineDock = Dock(face, coordinates)
        } else {
            expandedDock = Dock(face, coordinates)
            clearedByDock.floatValue = coordinates.size.height + DOCK_GAP.value * pixelsPerDp
        }
    }

    private fun evaluate() {
        if (paused) return
        val before = holder
        val next = if (song == null || !enabled || bottomLine.isNaN()) {
            null
        } else {
            slots.firstOrNull { it === before && fits(it, holds = true) }
                ?: slots.firstOrNull { it !== before && fits(it, holds = false) }
        }
        if (next !== before) {
            val dockRect = dockRect()
            // The same row laid out anew, as a pinch does: the list moves it, not the player.
            val relaid = before != null && next != null && before.attachedRect() == null
            val moves = !still && !playerOpen && !relaid
            val flies = moves && song != null && dockRect != null && when {
                flight != null -> true
                before == null -> next?.wasBelow == true
                next != null -> true
                else -> before.attachedRect()?.let { it.bottom > bottomLine } ?: before.wasLow(bottomLine)
            }
            val from = flight?.rect() ?: if (before == null) {
                dockRect
            } else {
                // A row flung far past the edge leaves from there.
                (before.attachedRect() ?: before.lastRect)?.let { rect ->
                    val over = rect.bottom - bottomLine - rect.height
                    if (over > 0f) rect.translate(0f, -over) else rect
                }
            }
            val fromLook = flight?.look() ?: if (before == null) 0f else 1f
            holder = next
            before?.let { settle(it, held = false, moves = moves) }
            next?.let { settle(it, held = true, moves = moves) }
            if (flies && from != null) {
                fly(from, fromLook, before, next)
            } else {
                land()
                raise(if (next == null) 1f else 0f, moves)
            }
        }
        for (slot in slots) {
            val rect = slot.attachedRect() ?: continue
            slot.lastRect = rect
            slot.wasBelow = rect.bottom > bottomLine
        }
    }

    /** With slack for the row that already holds it, so a row at the edge doesn't pass it back and forth. */
    private fun fits(slot: RowPlayerSlot, holds: Boolean): Boolean {
        if (!slot.pageVisible && !playerOpen) return false
        val rect = slot.attachedRect() ?: return false
        return rowHoldsPlayer(rect, slot.rootWidth(), topLine, bottomLine, pixelsPerDp, holds)
    }

    private fun settle(slot: RowPlayerSlot, held: Boolean, moves: Boolean) {
        val target = if (held) 1f else 0f
        scope?.launch { slot.hold.animateTo(target, if (moves) MOVE else snap()) }
    }

    private fun raise(target: Float, moves: Boolean) {
        riseJob?.cancel()
        riseJob = scope?.launch { rise.animateTo(target, if (moves) MOVE else snap()) }
    }

    private fun fly(from: Rect, fromLook: Float, leaving: RowPlayerSlot?, to: RowPlayerSlot?) {
        flightJob?.cancel()
        riseJob?.cancel()
        val next = RowPlayerFlight(this, from, fromLook, leaving, to)
        flight = next
        flightJob = scope?.launch {
            rise.snapTo(0f)
            next.progress.animateTo(1f, MOVE)
            if (flight === next) land()
        }
    }

    /** Ends a flight where it was going. */
    private fun land() {
        val landing = flight ?: return
        val job = flightJob
        flightJob = null
        scope?.launch {
            if (landing.to == null) {
                if (holder == null) rise.snapTo(1f)
            } else if (holder === landing.to) {
                landing.to.hold.snapTo(1f)
            }
            if (flight === landing) flight = null
            job?.cancel()
        }
    }

    /**
     * The mini player's place on screen, which stays reported while the mini
     * player itself is gone: not placed, so neither drawn nor touched.
     */
    fun Modifier.dockPlace(face: RowPlayerDockFace): Modifier = this
        .onGloballyPositioned { reportDock(face, it) }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                if (dockShown) {
                    placeable.placeWithLayer(0, 0) {
                        val shown = rise.value
                        alpha = shown.coerceIn(0f, 1f)
                        translationY = (1f - shown) * DOCK_SINK.toPx()
                        val scale = 0.92f + 0.08f * shown
                        scaleX = scale
                        scaleY = scale
                    }
                }
            }
        }

    private companion object {
        /** One spring for all of it: the card, the row's growth and the mini player arrive together. */
        val MOVE: AnimationSpec<Float> = spring(dampingRatio = 0.82f, stiffness = 330f)
        const val SETTLE_MS = 400L
        val DOCK_GAP = 8.dp
        val DOCK_SINK = 28.dp
    }
}

private const val SIDE_SLACK_DP = 2f
private const val TOP_SLACK_DP = 12f
private const val TOP_SLACK_HELD_DP = 44f
private const val BOTTOM_SLACK_HELD_DP = 16f

/**
 * Whether the row whose card is or would be [card] is far enough into the page
 * to show the player: clear of the bars above [topLine] and below [bottomLine],
 * and not on a page still sliding in or out.
 *
 * The row that already [holds] it gets some slack, so one at the edge doesn't
 * pass it back and forth.
 */
internal fun rowHoldsPlayer(
    card: Rect,
    rootWidth: Float,
    topLine: Float,
    bottomLine: Float,
    pixelsPerDp: Float,
    holds: Boolean,
): Boolean {
    val side = SIDE_SLACK_DP * pixelsPerDp
    if (card.left < -side || card.right > rootWidth + side) return false
    val above = (if (holds) TOP_SLACK_HELD_DP else TOP_SLACK_DP) * pixelsPerDp
    val below = if (holds) BOTTOM_SLACK_HELD_DP * pixelsPerDp else 0f
    return card.top >= topLine - above && card.bottom <= bottomLine + below
}

/** The colours of the card a row becomes, from the playing song's cover. */
@Stable
data class RowPlayerColors(
    val card: Color = Color(0xFF2C2C2E),
    val content: Color = Color.White,
    val secondary: Color = Color(0xB3FFFFFF),
    /** What is written on the mini player, which the card starts from. */
    val dockContent: Color = Color.White,
)

/** How the mini player lays its contents out, for the card to start from exactly there. */
@Stable
data class RowPlayerDockFace(
    val inline: Boolean,
    val art: Dp,
    val artCorner: Dp,
    val start: Dp,
    val end: Dp,
    val textGap: Dp,
    /** The title's size over the one it has in a row. */
    val titleScale: Float,
    val button: Dp,
    val playGlyph: Dp,
    val buttonGap: Dp,
    val hasNext: Boolean,
)

/** One row of the playing song. */
@Stable
internal class RowPlayerSlot {
    /** 0 as a plain row, 1 as the player. */
    val hold = Animatable(0f)
    var art: LayoutCoordinates? = null
    var artSize = ROW_ART_SIZE
    var pageVisible = true
    var wasBelow = false
    var lastRect: Rect? = null

    private var coordinates: LayoutCoordinates? = null
    private var cardHeight = 0f
    private var margin = Offset.Zero

    fun place(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    fun measured(cardHeight: Int, marginX: Int, marginY: Int) {
        this.cardHeight = cardHeight.toFloat()
        margin = Offset(marginX.toFloat(), marginY.toFloat())
    }

    /**
     * The card this row is or would be. By the height it grows to rather than the
     * one it has: growing must not be what moves a row past the line that made it grow.
     */
    fun attachedRect(): Rect? {
        val at = coordinates?.takeIf { it.isAttached } ?: return null
        val corner = at.localToRoot(margin)
        return Rect(corner.x, corner.y, corner.x + at.size.width - margin.x * 2, corner.y + cardHeight)
    }

    fun wasLow(line: Float): Boolean = lastRect?.let { it.bottom > line } == true

    fun rootWidth(): Float {
        var root = coordinates ?: return 0f
        while (true) root = root.parentLayoutCoordinates ?: break
        return root.size.width.toFloat()
    }
}

/** The card on its way between the mini player and a row, or between two rows. */
@Stable
internal class RowPlayerFlight(
    private val player: RowPlayer,
    private val from: Rect,
    private val fromLook: Float,
    val leaving: RowPlayerSlot?,
    val to: RowPlayerSlot?,
) {
    val progress = Animatable(0f)
    private var target: Rect = from

    /** Where the card is, following an end that a scroll may still be moving. */
    fun rect(): Rect {
        val end = if (to != null) to.attachedRect() else player.dockRect()
        if (end != null) target = end
        return lerp(from, target, progress.value)
    }

    /** 0 as the mini player draws it, 1 as a row does. */
    fun look(): Float {
        val end = if (to != null) 1f else 0f
        return (fromLook + (end - fromLook) * progress.value).coerceIn(0f, 1f)
    }
}

private fun LayoutCoordinates.rectInRoot(): Rect {
    val corner = localToRoot(Offset.Zero)
    return Rect(corner.x, corner.y, corner.x + size.width, corner.y + size.height)
}

/** The [RowPlayer] of the page's host; null where rows never hold the player. */
val LocalRowPlayer = staticCompositionLocalOf<RowPlayer?> { null }
