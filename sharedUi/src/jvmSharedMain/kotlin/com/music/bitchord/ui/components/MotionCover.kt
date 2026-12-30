package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.music.bitchord.data.canvas.CanvasArtwork
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.CoverMotion
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.player.CanvasArtworkPlayer
import com.music.bitchord.ui.rememberIsForeground
import com.music.bitchord.ui.screens.LocalArtworkMotion
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * What a cover is of, as far as finding its animated version goes: a song, or
 * a release when [title] is empty. [artists] holds every credit it might be
 * under, since a card's subtitle mixes the artist with the year and the kind.
 */
data class MotionSubject(
    val title: String,
    val artists: List<String>,
    val album: String?,
    val videoId: String? = null,
)

/** Null for a music video, whose picture is a frame of it and not a sleeve. */
fun Song.motionSubject(): MotionSubject? =
    if (isVideo) null else MotionSubject(title, listOf(artist), albumName, videoId)

fun ShelfItem.motionSubject(): MotionSubject? = when {
    isVideo -> null
    videoId != null -> MotionSubject(title, creditsIn(subtitle), albumTitle, videoId)
    else -> releaseSubject(title, subtitle)
}

fun BrowseItem.motionSubject(): MotionSubject? =
    if (type == BrowseType.ALBUM) releaseSubject(title, subtitle) else null

fun releaseSubject(title: String, subtitle: String): MotionSubject =
    MotionSubject(title = "", artists = creditsIn(subtitle), album = title)

/** "Album • Artist • 2024" as its parts. One that isn't an artist just matches nothing. */
internal fun creditsIn(subtitle: String): List<String> =
    subtitle.split('•', '·').map(String::trim).filter(String::isNotEmpty)

/**
 * [subject]'s animated cover, drawn over the still one it is laid on, while it
 * is this cover's turn. Nothing at all where there is no clip saved for it,
 * where the listener has these off, or outside a [CoverMotionHost].
 *
 * Only clips already on the phone: a list looks up as many covers as it has
 * rows, which neither the services they come from nor the connection should
 * have to answer for.
 */
@Composable
fun MotionCover(subject: MotionSubject?, modifier: Modifier) {
    val stage = LocalCoverMotionStage.current ?: return
    if (subject == null || stage.limit == 0) return
    val pageName = LocalMotionPageName.current
    val clip by produceState<CanvasArtwork?>(null, subject, pageName) {
        value = null
        // A row flung past is gone before it is worth asking about.
        delay(LOOKUP_DELAY_MS)
        val release = subject.title.isEmpty() && pageName != null
        value = AppUi.host.savedMotion(if (release) subject.copy(artists = subject.artists + pageName.orEmpty()) else subject)
    }
    clip?.let { StagedCover(stage, it, modifier) }
}

@Composable
private fun StagedCover(stage: CoverMotionStage, clip: CanvasArtwork, modifier: Modifier) {
    val cover = remember(stage, clip) { CoverMotionStage.Cover(clip.url) }
    val watched = LocalArtworkMotion.current
    SideEffect { stage.watch(cover, watched) }
    DisposableEffect(cover) {
        stage.enter(cover)
        onDispose { stage.leave(cover) }
    }
    Box(modifier.onGloballyPositioned { stage.moved(cover, it) }) {
        if (cover.playing) {
            CanvasArtworkPlayer(
                canvas = clip,
                isPlaying = true,
                modifier = Modifier.matchParentSize(),
                pausedForTransition = !watched,
            )
        }
    }
}

/**
 * The title of the page covers are on: an artist's page leaves their name off
 * its releases, so it is one more credit to look a release up under.
 */
val LocalMotionPageName = staticCompositionLocalOf<String?> { null }

/** The [CoverMotionStage] covers under it take turns on; null where covers never move. */
val LocalCoverMotionStage = staticCompositionLocalOf<CoverMotionStage?> { null }

/** Shares [motion]'s few decoders out among every [MotionCover] in [content]. One for the whole app. */
@Composable
fun CoverMotionHost(motion: CoverMotion, content: @Composable () -> Unit) {
    val stage = remember { CoverMotionStage() }
    val foreground = rememberIsForeground()
    LaunchedEffect(stage, motion, foreground) { stage.run(motion, foreground) }
    CompositionLocalProvider(LocalCoverMotionStage provides stage, content = content)
}

/**
 * Decides which covers in view play. Main thread only.
 *
 * Covers go on playing while the page scrolls, until they have left it. Ones
 * coming into view join in as it goes, but one at a time and only once they have
 * stayed a moment: building a player blocks the main thread, and a list flung
 * past would otherwise build one for each row.
 */
class CoverMotionStage internal constructor() {

    internal class Cover(val clip: String) {
        var playing by mutableStateOf(false)
        var watched = true
        var position = Offset.Unspecified
        var coordinates: LayoutCoordinates? = null
        var enteredAt = 0L
    }

    /** The most that may play at once; 0 is off. */
    var limit by mutableIntStateOf(0)
        private set

    private val covers = LinkedHashSet<Cover>()

    /** Clips playing outside this stage, on Home's own rows: they count towards [limit]. */
    private var others = 0

    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** When whatever last moved counts as at rest. */
    private var settledAt = 0L

    /** Until when nothing is to be built or let go of, for a page change to play out. */
    private var heldUntil = 0L

    internal fun enter(cover: Cover) {
        cover.enteredAt = now()
        covers += cover
        settleIn(SETTLE_MS)
    }

    internal fun leave(cover: Cover) {
        covers -= cover
        cover.playing = false
        settleIn(SETTLE_MS)
    }

    internal fun moved(cover: Cover, coordinates: LayoutCoordinates) {
        cover.coordinates = coordinates
        val position = coordinates.positionInWindow()
        if (position == cover.position) return
        cover.position = position
        settleIn(SETTLE_MS)
    }

    /** Whether the page the cover is on is being looked at, rather than under the player. */
    internal fun watch(cover: Cover, watched: Boolean) {
        if (cover.watched == watched) return
        cover.watched = watched
        // Past the player's slide.
        hold()
    }

    internal fun otherClip(playing: Boolean) {
        others += if (playing) 1 else -1
        settleIn(SETTLE_MS)
    }

    private fun hold() {
        heldUntil = now() + PAGE_CHANGE_MS
        settleIn(PAGE_CHANGE_MS)
    }

    private fun settleIn(ms: Long) {
        settledAt = maxOf(settledAt, now() + ms)
        wake.trySend(Unit)
    }

    internal suspend fun run(motion: CoverMotion, foreground: Boolean) {
        limit = motion.limit
        if (!foreground || motion == CoverMotion.OFF) {
            // Off screen the phone may take the decoders back, so none is kept to return to.
            covers.forEach { it.playing = false }
            return
        }
        hold()
        val random = if (motion == CoverMotion.SOME) Random.Default else null
        for (signal in wake) {
            do {
                val left = settledAt - now()
                if (left > 0) delay(minOf(left, STEP_MS))
                if (now() >= heldUntil) share(random, atRest = settledAt <= now())
            } while (settledAt > now())
        }
    }

    private suspend fun share(random: Random?, atRest: Boolean) {
        val room = (limit - others).coerceAtLeast(1)
        val shown = covers.filter { it.watched }.associateWith { it.shareInView() }.filterValues { it > 0f }
        // Mid-scroll a cover plays right to the edge. At rest one that is mostly
        // off it only keeps its place if no cover in full view wants it.
        val (inView, leaving) = shown.keys.partition { cover ->
            if (cover.playing && !atRest) return@partition true
            shown.getValue(cover) >= IN_VIEW_SHARE && (atRest || now() - cover.enteredAt >= MIN_STAY_MS)
        }
        val chosen = chooseCovers(
            visible = inView.sortedWith(compareBy({ it.position.y }, { it.position.x })),
            isPlaying = { it.playing },
            clipOf = { it.clip },
            room = room,
            random = random,
        )
        val kept = chosen + leaving.filter { it.playing }.take(room - chosen.size)
        covers.forEach { if (it.playing && it !in kept) it.playing = false }
        for (cover in chosen) {
            if (cover.playing) continue
            if (cover in covers) cover.playing = true
            // Moving, the next one waits for the next step.
            if (!atRest) return
            delay(START_GAP_MS)
            // The page moved again: whoever is still in view gets asked then.
            if (settledAt > now()) return
        }
    }

    private fun Cover.shareInView(): Float {
        val at = coordinates?.takeIf { it.isAttached } ?: return 0f
        val area = at.size.width.toFloat() * at.size.height
        if (area <= 0f) return 0f
        return at.boundsInWindow().let { it.width.coerceAtLeast(0f) * it.height.coerceAtLeast(0f) } / area
    }

    private fun now(): Long = System.nanoTime() / 1_000_000
}

/**
 * Which of [visible], in reading order, get to play. Those playing already stay,
 * so a cover never stops for another to start; the rest of the [room] goes top
 * to bottom, or by lot when [random] is given. Songs of one album share a clip,
 * and a clip nobody is playing goes before a second copy of one.
 */
internal fun <T> chooseCovers(
    visible: List<T>,
    isPlaying: (T) -> Boolean,
    clipOf: (T) -> Any,
    room: Int,
    random: Random?,
): List<T> {
    val (playing, waiting) = visible.partition(isPlaying)
    val kept = playing.take(room)
    val clips = kept.mapTo(HashSet(), clipOf)
    val (fresh, repeats) = (if (random != null) waiting.shuffled(random) else waiting).partition { clips.add(clipOf(it)) }
    return kept + (fresh + repeats).take(room - kept.size)
}

private const val LOOKUP_DELAY_MS = 150L

/** How long everything has to hold still to be at rest. */
private const val SETTLE_MS = 300L

/** How long a cover has to have been on the page to start mid-scroll: one flung past is gone by then. */
private const val MIN_STAY_MS = 600L

/** How often covers are looked over while the page moves. */
private const val STEP_MS = 200L
private const val PAGE_CHANGE_MS = 1_000L

/** Between one player being built and the next, so they don't all land on one frame. */
private const val START_GAP_MS = 120L

/** How much of a cover has to be on screen for it to count as in view. */
private const val IN_VIEW_SHARE = 0.6f
