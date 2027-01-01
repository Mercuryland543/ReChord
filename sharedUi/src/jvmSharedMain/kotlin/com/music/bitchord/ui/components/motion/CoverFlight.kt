package com.music.bitchord.ui.components.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.music.bitchord.data.settings.EffectStrength
import com.music.bitchord.ui.components.pinch.ramp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The [CoverFlights] of the app; null where pages just change, as on the desktop. */
val LocalCoverFlights = staticCompositionLocalOf<CoverFlights?> { null }

/** Which page a cover is on, as [CoverFlights.onPage] knows it. */
val LocalFlightPage = staticCompositionLocalOf { "" }

/**
 * Carries the cover of a tapped card over to the page it opens, and back to the
 * card when that page is left. Main thread only.
 *
 * It is a picture of the cover that travels, drawn over both pages, so neither
 * of them has to know about the other. Where either end is missing — the card
 * scrolled away, the page's header out of view — the pages change as they do
 * without it.
 */
@Stable
class CoverFlights {
    internal var enabled = false
    internal var strength = EffectStrength.DEFAULT
    internal var space: LayoutCoordinates? = null
    internal var scope: CoroutineScope? = null

    private val spots = LinkedHashSet<CoverSpot>()
    private val landings = LinkedHashSet<CoverLanding>()

    private var tapped: CoverOrigin? = null
    private val origins = LinkedHashMap<String, CoverOrigin>()
    private var page: String? = null
    private var depth = 0
    private var job: Job? = null

    internal var flight by mutableStateOf<CoverFlight?>(null)
        private set

    internal fun enter(spot: CoverSpot) { spots += spot }
    internal fun leave(spot: CoverSpot) { spots -= spot }
    internal fun enter(landing: CoverLanding) { landings += landing }
    internal fun leave(landing: CoverLanding) { landings -= landing }

    /** [card] was tapped: should that open a page, its cover is what goes there. */
    internal fun onTap(card: LayoutCoordinates) {
        tapped = null
        if (!enabled) return
        val bounds = rectOf(card) ?: return
        val spot = spots.firstOrNull { spot -> rectOf(spot.coordinates)?.let { bounds.contains(it.center) } == true } ?: return
        val rect = rectOf(spot.coordinates) ?: return
        tapped = CoverOrigin(spot.page, rect, spot.corner(rect), now()).also(spot::capture)
    }

    /** The page on top is now [key], [depth] pages in. Called once it has been composed. */
    fun onPage(key: String, depth: Int) {
        val from = page
        if (from == key) return
        val wasDepth = this.depth
        page = key
        this.depth = depth
        val origin = tapped?.takeIf { now() - it.at < TAP_COUNTS_MS }
        tapped = null
        stop()
        if (from == null || !enabled) return
        if (depth < wasDepth) {
            origins.remove(from)?.takeIf { it.page == key && it.image != null }?.let { fly(CoverFlight(it, from, returning = true), ::goBack) }
        } else if (depth > wasDepth && origin != null && origin.page == from) {
            origins[key] = origin
            // Each holds a picture: past a few pages in, the first ones are let go.
            while (origins.size > ORIGINS_KEPT) origins.remove(origins.keys.first())
            fly(CoverFlight(origin, key, returning = false), ::goIn)
        }
    }

    private fun fly(next: CoverFlight, course: suspend (CoverFlight) -> Unit) {
        val scope = scope ?: return
        flight = next
        job = scope.launch {
            try {
                course(next)
            } finally {
                next.spot?.hidden = false
                if (flight === next) flight = null
            }
        }
    }

    private fun stop() {
        job?.cancel()
        job = null
        flight?.spot?.hidden = false
        flight = null
    }

    private suspend fun goIn(flight: CoverFlight) {
        val ready = awaitWithin(READY_MS) { flight.origin.image != null && landingRect(flight.pageKey) != null }
        if (!ready) return
        flight.show(landingOf(flight.pageKey))
        flight.travel.animateTo(1f, tween(strength.openMs, easing = OPEN_EASING))
        // Only once the two are in the same place: any sooner and both are seen.
        flight.fade.animateTo(0f, tween(LAND_MS, easing = LinearEasing))
    }

    private suspend fun goBack(flight: CoverFlight) {
        val landing = landingOf(flight.pageKey) ?: return
        val from = rectOf(landing.coordinates) ?: return
        val space = space?.takeIf { it.isAttached } ?: return
        // Scrolled past, there is no cover on the page to send back.
        if (from.bottom < from.height * 0.4f || from.top > space.size.height) return
        flight.lastLanding = from
        flight.show(landing)
        var spot: CoverSpot? = null
        val found = awaitWithin(BACK_READY_MS) { spotAt(flight.origin).also { spot = it } != null }
        if (!found) {
            flight.fade.animateTo(0f, tween(FADE_MS))
            return
        }
        flight.spot = spot?.also { it.hidden = true }
        flight.travel.animateTo(1f, tween((strength.openMs * 0.85f).roundToInt(), easing = OPEN_EASING))
    }

    private suspend fun awaitWithin(ms: Long, ready: () -> Boolean): Boolean {
        val until = now() + ms
        while (!ready()) {
            if (now() > until) return false
            withFrameNanos {}
        }
        return true
    }

    /** The card [origin] was of, which is the one in its place now that its page is back. */
    private fun spotAt(origin: CoverOrigin): CoverSpot? = spots.firstOrNull { spot ->
        if (spot.page != origin.page) return@firstOrNull false
        val rect = rectOf(spot.coordinates) ?: return@firstOrNull false
        val slack = origin.rect.width * 0.2f
        abs(rect.center.x - origin.rect.center.x) < slack && abs(rect.center.y - origin.rect.center.y) < slack &&
            abs(rect.width - origin.rect.width) < slack
    }

    private fun landingOf(key: String): CoverLanding? =
        landings.lastOrNull { it.page == key && it.coordinates?.isAttached == true && (it.coordinates?.size?.width ?: 0) > 0 }

    internal fun landingRect(key: String): Rect? = rectOf(landingOf(key)?.coordinates)

    /** How much of a page's own cover shows, which waits for the one on its way to it. */
    internal fun landingAlpha(key: String): Float {
        val flight = flight?.takeIf { it.pageKey == key } ?: return 1f
        if (flight.returning) return if (flight.shown) 0f else 1f
        return if (flight.shown) ramp(1f - flight.fade.value, 0f, 0.5f) else 0f
    }

    internal fun rectOf(coordinates: LayoutCoordinates?): Rect? {
        val space = space?.takeIf { it.isAttached } ?: return null
        val at = coordinates?.takeIf { it.isAttached } ?: return null
        return space.localBoundingBoxOf(at, clipBounds = false)
    }

    private fun now(): Long = System.nanoTime() / 1_000_000
}

/** What was tapped: where it was, and a picture of it as soon as there is one. */
internal class CoverOrigin(val page: String, val rect: Rect, val corner: Float, val at: Long) {
    var image by mutableStateOf<ImageBitmap?>(null)
}

@Stable
internal class CoverFlight(val origin: CoverOrigin, val pageKey: String, val returning: Boolean) {
    /** 0 where it leaves from, 1 where it arrives. */
    val travel = Animatable(0f)
    val fade = Animatable(1f)
    var shown by mutableStateOf(false)
        private set
    var spot: CoverSpot? = null
    var lastLanding: Rect? = null
    private var landing: CoverLanding? = null
    val landingCorner: Float get() = landing?.cornerPx ?: 0f
    val bleeds: Boolean get() = landing?.bleeds == true

    fun show(landing: CoverLanding?) {
        this.landing = landing
        shown = true
    }
}

@Stable
internal class CoverSpot(val page: String, private val round: Boolean, private val cornerPx: Float) {
    var coordinates: LayoutCoordinates? = null
    var hidden by mutableStateOf(false)
    private var requests by mutableIntStateOf(0)
    private var handled = 0
    private var pending: CoverOrigin? = null

    fun corner(rect: Rect): Float = if (round) rect.minDimension / 2f else cornerPx

    fun capture(origin: CoverOrigin) {
        pending = origin
        requests++
    }

    fun ContentDrawScope.drawSpot(graphics: GraphicsContext, scope: CoroutineScope?) {
        if (!hidden) drawContent()
        // Reading the counter is what makes a tap redraw this.
        val request = requests
        if (request == handled) return
        handled = request
        val origin = pending ?: return
        pending = null
        scope ?: return
        val layer = graphics.createGraphicsLayer()
        val picture = this
        layer.record(size = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))) {
            clipRect { picture.drawContent() }
        }
        scope.launch {
            try {
                origin.image = layer.toImageBitmap()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // No picture, no flight: the page just opens.
            } finally {
                graphics.releaseGraphicsLayer(layer)
            }
        }
    }
}

@Stable
internal class CoverLanding(val page: String, val cornerPx: Float, val bleeds: Boolean) {
    var coordinates: LayoutCoordinates? = null
}

/**
 * Marks the cover of a card that opens a page: the artwork alone, without what
 * is laid over it, and outside of anything that moves it in its frame.
 */
@Composable
fun Modifier.coverSpot(corner: Dp, round: Boolean = false): Modifier {
    val flights = LocalCoverFlights.current ?: return this
    val page = LocalFlightPage.current
    val graphics = LocalGraphicsContext.current
    val cornerPx = with(LocalDensity.current) { corner.toPx() }
    val spot = remember(flights, page, round, cornerPx) { CoverSpot(page, round, cornerPx) }
    DisposableEffect(flights, spot) {
        flights.enter(spot)
        onDispose { flights.leave(spot) }
    }
    return onPlaced { spot.coordinates = it }
        .drawWithContent { with(spot) { drawSpot(graphics, flights.scope) } }
}

/** Marks the cover a page opens with. [bleeds] where its foot dissolves into the page. */
@Composable
fun Modifier.coverLanding(corner: Dp, bleeds: Boolean = false): Modifier {
    val flights = LocalCoverFlights.current ?: return this
    val page = LocalFlightPage.current
    val cornerPx = with(LocalDensity.current) { corner.toPx() }
    val landing = remember(flights, page, cornerPx, bleeds) { CoverLanding(page, cornerPx, bleeds) }
    DisposableEffect(flights, landing) {
        flights.enter(landing)
        onDispose { flights.leave(landing) }
    }
    return onPlaced { landing.coordinates = it }
        .graphicsLayer { alpha = flights.landingAlpha(page) }
}

/** Draws the cover on its way. Goes over the pages and under the bars. */
@Composable
fun CoverFlightOverlay(flights: CoverFlights, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val effects = LocalScrollEffects.current
    SideEffect {
        flights.scope = scope
        flights.enabled = effects.open
        flights.strength = effects.strength
    }
    val outline = remember { Path() }
    Canvas(modifier.fillMaxSize().onPlaced { flights.space = it }) {
        val flight = flights.flight?.takeIf { it.shown } ?: return@Canvas
        val image = flight.origin.image ?: return@Canvas
        val travel = flight.travel.value
        // 0 at the card, 1 at the page's cover, whichever way it goes.
        val open = if (flight.returning) 1f - travel else travel
        val landing = flights.landingRect(flight.pageKey)?.also { flight.lastLanding = it } ?: flight.lastLanding ?: return@Canvas
        val card = flight.spot?.let { flights.rectOf(it.coordinates) } ?: flight.origin.rect
        val rect = lerp(card, landing, open)
        val corner = flight.origin.corner + (flight.landingCorner - flight.origin.corner) * open
        val alpha = if (flight.returning) flight.fade.value else ramp(flight.fade.value, 0f, 0.5f)
        drawCover(image, rect, corner, alpha, dissolve = if (flight.bleeds) ramp(open, 0.35f, 0.85f) else 0f, outline)
    }
}

private fun DrawScope.drawCover(image: ImageBitmap, rect: Rect, corner: Float, alpha: Float, dissolve: Float, outline: Path) {
    if (alpha <= 0f || rect.width < 1f || rect.height < 1f) return
    outline.rewind()
    outline.addRoundRect(RoundRect(rect, CornerRadius(corner.coerceIn(0f, rect.minDimension / 2f))))
    val canvas = drawContext.canvas
    if (dissolve > 0f) canvas.saveLayer(rect, Paint())
    clipPath(outline) {
        val from = cropTo(image.width, image.height, rect.size)
        drawImage(
            image = image,
            srcOffset = IntOffset(from.left.roundToInt(), from.top.roundToInt()),
            srcSize = IntSize(from.width.roundToInt().coerceAtLeast(1), from.height.roundToInt().coerceAtLeast(1)),
            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
            alpha = alpha,
        )
    }
    if (dissolve > 0f) {
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black,
                1f to Color.Black.copy(alpha = 1f - dissolve),
                startY = rect.top + rect.height * 0.5f,
                endY = rect.bottom,
            ),
            topLeft = rect.topLeft,
            size = rect.size,
            blendMode = BlendMode.DstIn,
        )
        canvas.restore()
    }
}

/** The middle of a [width] by [height] picture that fills [to] without being stretched. */
internal fun cropTo(width: Int, height: Int, to: Size): Rect {
    val scale = minOf(width / to.width, height / to.height)
    val size = Size(to.width * scale, to.height * scale)
    return Rect(Offset((width - size.width) / 2f, (height - size.height) / 2f), size)
}

private val EffectStrength.openMs: Int
    get() = when (this) {
        EffectStrength.SUBTLE -> 360
        EffectStrength.MEDIUM -> 460
        EffectStrength.STRONG -> 600
    }

private val OPEN_EASING = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)

/** How long after a tap a page may take to open and still be what it opened. */
private const val TAP_COUNTS_MS = 700L

/** How long a cover waits for the other end of its way to be there. */
private const val READY_MS = 260L

/** Less on the way back, where the cover stands over a page that is already showing. */
private const val BACK_READY_MS = 90L
private const val FADE_MS = 120

/** How long the page's own cover takes to stand in for the one that arrived. */
private const val LAND_MS = 130
private const val ORIGINS_KEPT = 6
