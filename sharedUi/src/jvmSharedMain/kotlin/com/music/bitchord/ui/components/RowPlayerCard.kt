package com.music.bitchord.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.util.lerp
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.pause
import com.music.bitchord.sharedui.resources.play
import com.music.bitchord.sharedui.resources.widget_next
import com.music.bitchord.ui.components.pinch.pinchCardCover
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.player.PlayerPlayPauseGlyph
import com.music.bitchord.ui.player.PlayerSkipGlyph
import com.music.bitchord.ui.player.formatTime
import com.music.bitchord.ui.player.rememberPlayerPlayPauseMotion
import com.music.bitchord.ui.player.rememberPlayerSkipMotion
import com.music.bitchord.ui.screens.LocalArtworkMotion
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import kotlin.math.max
import kotlin.math.roundToInt

/** The card's margin inside its row, and its padding: together the row's own gutter, so the cover never moves. */
private val CARD_MARGIN_X = 6.dp
private val CARD_MARGIN_Y = 3.dp
private val CARD_PADDING = PAGE_GUTTER - CARD_MARGIN_X
private val CARD_CORNER = 20.dp
private val CARD_BUTTON = 44.dp
private val CARD_NEXT = 40.dp
private val CARD_GLYPH = 30.dp
private val CARD_ART_CORNER = 8.dp
private val LARGE_ART_CORNER = 16.dp
private val CARD_TEXT_GAP = 14.dp
private val NEXT_GLYPH = 25.dp
private val PROGRESS_HEIGHT = 4.dp
private val SWIPE_THRESHOLD = 72.dp

/** The cover's size in a plain row, and so in the card. */
val ROW_ART_SIZE = 52.dp

/**
 * [row], which becomes the small player while its song plays and it is on
 * screen — see [RowPlayer].
 *
 * Kept around the row for as long as it takes to shrink back once the song has
 * moved on, and [onReleased] says when that is.
 */
@Composable
internal fun RowPlayerRow(
    player: RowPlayer,
    song: Song,
    current: Boolean,
    onReleased: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** The row's own cover size, which the card keeps. */
    artSize: Dp = ROW_ART_SIZE,
    row: @Composable () -> Unit,
) {
    val slot = remember { RowPlayerSlot() }
    val pageVisible = LocalPlayingBarsMotion.current
    SideEffect {
        slot.artSize = artSize
        if (slot.pageVisible != pageVisible) {
            slot.pageVisible = pageVisible
            player.invalidate()
        }
    }
    DisposableEffect(player, current) {
        if (current) player.attach(slot)
        onDispose { player.detach(slot) }
    }
    val released by rememberUpdatedState(onReleased)
    LaunchedEffect(player, current) {
        if (current) return@LaunchedEffect
        snapshotFlow { player.holder !== slot && slot.hold.value == 0f }.first { it }
        released()
    }
    val grown by remember(slot) { derivedStateOf { slot.hold.value > 0f } }
    val held = player.holder === slot
    // An album's rows come without a cover, which the player's own song has.
    val shown = remember { arrayOf(song) }
    player.song?.let { if (current) shown[0] = it }
    val cardSong = if (song.thumbnailUrl != null || song.localAlbumArtwork != null) song else shown[0]
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned {
                slot.place(it)
                player.invalidate()
            },
        content = {
            Box(Modifier.graphicsLayer { alpha = (1f - slot.hold.value * 3f).coerceIn(0f, 1f) }) {
                // The card's own cover moves now; the one under it would only take a decoder.
                CompositionLocalProvider(LocalArtworkMotion provides (LocalArtworkMotion.current && !held)) { row() }
            }
            if (grown || held) {
                RowPlayerFace(
                    song = cardSong,
                    player = player,
                    look = AsRow,
                    artSize = artSize,
                    interactive = held,
                    onLongPress = onLongPress,
                    onArtPlaced = { slot.art = it },
                    modifier = Modifier
                        .graphicsLayer {
                            val flight = player.flight
                            alpha = if (flight != null && (flight.to === slot || flight.leaving === slot)) {
                                0f
                            } else {
                                ((slot.hold.value - 0.2f) / 0.8f).coerceIn(0f, 1f)
                            }
                        }
                        .drawBehind {
                            drawRoundRect(player.colors.card, cornerRadius = CornerRadius(CARD_CORNER.toPx()))
                        }
                        .clip(RoundedCornerShape(CARD_CORNER)),
                )
            }
        },
    ) { measurables, constraints ->
        val marginX = CARD_MARGIN_X.roundToPx()
        val marginY = CARD_MARGIN_Y.roundToPx()
        val plain = measurables[0].measure(constraints.copy(minHeight = 0))
        val card = max(plain.height, CARD_MIN_HEIGHT.roundToPx())
        slot.measured(card, marginX, marginY)
        val hold = slot.hold.value.coerceAtLeast(0f)
        val height = lerp(plain.height.toFloat(), (card + marginY * 2).toFloat(), hold).roundToInt()
        val face = measurables.getOrNull(1)?.measure(
            Constraints.fixed((plain.width - marginX * 2).coerceAtLeast(0), card),
        )
        layout(plain.width, height) {
            // Under the whole card there is nothing to see, and nothing left to press.
            if (hold < 1f || !held) plain.place(0, (height - plain.height) / 2)
            face?.place(marginX, (height - card) / 2)
        }
    }
}

private val CARD_MIN_HEIGHT = ROW_ART_SIZE + 22.dp
private val AsRow: () -> Float = { 1f }

/**
 * The card while it travels, over the page and under the tab bar. Its host puts
 * this in a box the size of the window, and draws the mini player's own material
 * through [dockSurface] so the card leaves and lands without a change of surface.
 */
@Composable
fun RowPlayerFlightCard(player: RowPlayer, dockSurface: @Composable (Modifier) -> Unit) {
    val flight = player.flight ?: return
    val song = player.song ?: return
    val origin = remember { mutableStateOf(Offset.Zero) }
    Layout(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin.value = it.localToRoot(Offset.Zero) }
            .clearAndSetSemantics { },
        content = {
            // Whole throughout, with the card's colour coming in over it: two halves
            // faded across each other would let the rows underneath show through.
            dockSurface(Modifier)
            RowPlayerFace(
                song = song,
                player = player,
                look = flight::look,
                artSize = (flight.to ?: flight.leaving)?.artSize ?: ROW_ART_SIZE,
                interactive = false,
                onLongPress = null,
                onArtPlaced = null,
                modifier = Modifier.drawBehind {
                    val look = flight.look()
                    val corner = lerp(size.height / 2f, CARD_CORNER.toPx(), look)
                    drawRoundRect(player.colors.card, alpha = look, cornerRadius = CornerRadius(corner))
                },
            )
        },
    ) { measurables, constraints ->
        val rect = flight.rect()
        val size = Constraints.fixed(
            rect.width.roundToInt().coerceAtLeast(0),
            rect.height.roundToInt().coerceAtLeast(0),
        )
        val placeables = measurables.map { it.measure(size) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (rect.left - origin.value.x).roundToInt()
            val y = (rect.top - origin.value.y).roundToInt()
            placeables.forEach { it.place(x, y) }
        }
    }
}

/**
 * What the small player shows, at any point between the mini player ([look] 0)
 * and the row (1): the same cover, title and buttons throughout, moving from
 * where one has them to where the other does. The artist's name makes way for
 * the progress line. [look] is read in layout and draw only.
 */
@Composable
private fun RowPlayerFace(
    song: Song,
    player: RowPlayer,
    look: () -> Float,
    artSize: Dp,
    interactive: Boolean,
    onLongPress: (() -> Unit)?,
    onArtPlaced: ((LayoutCoordinates) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val large = artSize > ROW_ART_SIZE
    val artCorner = if (large) LARGE_ART_CORNER else CARD_ART_CORNER
    val colors = player.colors
    val content = { lerp(colors.dockContent, colors.content, look()) }
    val still = player.still
    val nextMotion = rememberPlayerSkipMotion(active = interactive, reduceMotion = still)
    val playMotion = rememberPlayerPlayPauseMotion(
        isPlaying = player.isPlaying,
        active = interactive && !player.isLoading,
        reduceMotion = still,
    )
    // Changes over once, halfway, rather than composing the card on every frame.
    val asRow by remember(look) { derivedStateOf { look() > 0.5f } }
    val tint = if (asRow) colors.content else colors.dockContent
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Layout(
        modifier = modifier.then(
            if (interactive) {
                Modifier
                    .rowPlayerSwipe(player)
                    .longPressMenuClickable(onClick = { player.onExpand() }, onLongClick = onLongPress)
            } else {
                Modifier
            },
        ),
        content = {
            Box(
                Modifier
                    .then(if (onArtPlaced != null) Modifier.onPlaced(onArtPlaced).pinchCardCover(colors.card) else Modifier)
                    .graphicsLayer {
                        // The full player's cover is on its way to or from here.
                        alpha = if (onArtPlaced != null && player.dock?.coversMiniArt == true) 0f else 1f
                        val from = player.dockFace?.artCorner ?: artCorner
                        shape = RoundedCornerShape(
                            lerpDp(from, artCorner, look()),
                        )
                        clip = true
                    },
            ) { 
                if (large) {
                    SongRowArtwork(song, Modifier.fillMaxSize(), CARD_ART_PX, LARGE_ROW_COVER_SHAPE)
                } else {
                    SongRowArtwork(song, Modifier.fillMaxSize())
                }
            }
            ExplicitSongTitle(
                song = song,
                style = MaterialTheme.typography.titleMedium,
                color = tint,
                badgeColor = colors.secondary,
                fadeOverflow = !(large && onArtPlaced != null),
                maxLines = if (large && onArtPlaced != null) 2 else 1,
                modifier = Modifier.graphicsLayer {
                    val scale = lerp(player.dockFace?.titleScale ?: 1f, 1f, look())
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0f)
                },
            )
            Box(Modifier.graphicsLayer { alpha = (1f - look() * 2.5f).coerceIn(0f, 1f) }) {
                if (!interactive && onArtPlaced == null) {
                    FadingLine(
                        text = song.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.dockContent.copy(alpha = 0.7f),
                    )
                }
            }
            Box(
                Modifier
                    .graphicsLayer { alpha = ((look() - 0.4f) / 0.6f).coerceIn(0f, 1f) }
                    .drawBehind {
                        val duration = player.durationMs()
                        val at = player.position?.positionMs ?: 0L
                        val part = if (duration > 0) (at.toFloat() / duration).coerceIn(0f, 1f) else 0f
                        val round = CornerRadius(size.height / 2f)
                        drawRoundRect(colors.content.copy(alpha = 0.24f), cornerRadius = round)
                        val done = max(size.width * part, size.height)
                        drawRoundRect(
                            colors.content,
                            topLeft = Offset(if (rtl) size.width - done else 0f, 0f),
                            size = Size(done, size.height),
                            cornerRadius = round,
                        )
                    },
            )
            Elapsed(player, colors.secondary, Modifier.graphicsLayer { alpha = ((look() - 0.4f) / 0.6f).coerceIn(0f, 1f) })
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .drawBehind { drawCircle(content().copy(alpha = 0.16f * look())) }
                    .then(
                        if (interactive && !player.isLoading) {
                            Modifier.clickable {
                                haptics.play(if (player.isPlaying) Haptic.Pause else Haptic.Resume)
                                playMotion.onTap()
                                player.onPlayPause()
                            }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (player.isLoading) {
                    CircularProgressIndicator(color = tint, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    PlayerPlayPauseGlyph(
                        motion = playMotion,
                        play = Icons.Rounded.PlayArrow,
                        pause = Icons.Rounded.Pause,
                        playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                        pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                        contentDescription = stringResource(if (player.isPlaying) Res.string.pause else Res.string.play),
                        tint = tint,
                        modifier = Modifier
                            .size(CARD_GLYPH)
                            .graphicsLayer {
                                val scale = lerp((player.dockFace?.playGlyph ?: CARD_GLYPH) / CARD_GLYPH, 1f, look())
                                scaleX = scale
                                scaleY = scale
                            },
                    )
                }
            }
            Box(
                modifier = Modifier
                    .graphicsLayer { alpha = if (player.dockFace?.hasNext == false) look() else 1f }
                    .clip(CircleShape)
                    .then(
                        if (interactive) {
                            Modifier.clickable(enabled = !player.controlsLocked) {
                                haptics.play(Haptic.SkipNext)
                                nextMotion.onTap()
                                player.onNext()
                            }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PlayerSkipGlyph(
                    motion = nextMotion,
                    contentDescription = stringResource(Res.string.widget_next),
                    tint = tint.copy(alpha = if (player.controlsLocked) 0.3f else 1f),
                    modifier = Modifier.size(NEXT_GLYPH).graphicsLayer { scaleY = 0.85f },
                )
            }
        },
    ) { measurables, constraints ->
        val t = look()
        val from = player.dockFace
        fun mix(docked: Dp?, row: Dp): Float = lerp((docked ?: row).toPx(), row.toPx(), t)
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val art = mix(from?.art, artSize).roundToInt()
        val start = mix(from?.start, CARD_PADDING).roundToInt()
        val end = mix(from?.end, CARD_PADDING).roundToInt()
        val button = mix(from?.button, CARD_BUTTON).roundToInt()
        val next = mix(if (from?.hasNext == false) 0.dp else from?.button, CARD_NEXT).roundToInt()
        val gap = mix(from?.buttonGap, 2.dp).roundToInt()
        val textX = start + art + mix(from?.textGap, CARD_TEXT_GAP).roundToInt()
        val nextX = width - end - next
        val playX = nextX - (if (next > 0) gap else 0) - button
        val textWidth = (playX - textX - 8.dp.roundToPx()).coerceAtLeast(0)
        val titleScale = lerp(from?.titleScale ?: 1f, 1f, t)

        val artwork = measurables[0].measure(Constraints.fixed(art, art))
        val title = measurables[1].measure(Constraints(maxWidth = (textWidth / titleScale).roundToInt()))
        val artist = measurables[2].measure(Constraints(maxWidth = textWidth))
        val elapsed = measurables[4].measure(Constraints(maxWidth = textWidth))
        val line = measurables[3].measure(
            Constraints.fixed(
                (textWidth - elapsed.width - 10.dp.roundToPx()).coerceAtLeast(0),
                PROGRESS_HEIGHT.roundToPx(),
            ),
        )
        val play = measurables[5].measure(Constraints.fixed(button, button))
        val skip = measurables[6].measure(Constraints.fixed(next.coerceAtLeast(1), next.coerceAtLeast(1)))

        layout(width, height) {
            val titleHeight = title.height * titleScale
            val second = lerp(artist.height.toFloat(), elapsed.height.toFloat() + 3.dp.toPx(), t)
            val top = (height - titleHeight - second) / 2f
            artwork.placeRelative(start, (height - art) / 2)
            title.placeRelative(textX, top.roundToInt())
            artist.placeRelative(textX, (top + titleHeight).roundToInt())
            val lineTop = top + titleHeight + 3.dp.toPx()
            line.placeRelative(textX, (lineTop + (elapsed.height - line.height) / 2f).roundToInt())
            elapsed.placeRelative(textX + textWidth - elapsed.width, lineTop.roundToInt())
            play.placeRelative(playX, (height - button) / 2)
            skip.placeRelative(nextX, (height - skip.height) / 2)
        }
    }
}

/** On its own, so the seconds passing recompose a number and not the card. */
@Composable
private fun Elapsed(player: RowPlayer, color: Color, modifier: Modifier) {
    val text by remember(player) { derivedStateOf { formatTime(player.position?.positionMs ?: 0L) } }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
    )
}

/** Sideways through the queue, as on the mini player. */
@Composable
private fun Modifier.rowPlayerSwipe(player: RowPlayer): Modifier {
    val haptics = rememberHaptics()
    return pointerInput(player) {
        var dragged = 0f
        detectHorizontalDragGestures(
            onDragStart = { dragged = 0f },
            onHorizontalDrag = { change, amount ->
                change.consume()
                dragged += amount
            },
            onDragEnd = {
                val threshold = SWIPE_THRESHOLD.toPx()
                when {
                    dragged > -threshold && dragged < threshold -> Unit
                    player.controlsLocked -> player.onBlockedControl()
                    dragged < 0f -> {
                        haptics.play(Haptic.SkipNext)
                        player.onNext()
                    }
                    else -> {
                        haptics.play(Haptic.SkipPrevious)
                        player.onPrevious()
                    }
                }
            },
        )
    }
}
