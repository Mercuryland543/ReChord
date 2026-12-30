package com.music.bitchord.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.PlayerReads
import com.music.bitchord.ui.components.NAV_BAR_LIFT
import com.music.bitchord.ui.components.RowPlayer
import com.music.bitchord.ui.components.RowPlayerColors
import com.music.bitchord.ui.components.RowPlayerFlightCard
import com.music.bitchord.ui.components.floatingBarInsets
import com.music.bitchord.ui.components.glassContentColor
import com.music.bitchord.ui.components.liquidGlass
import com.music.bitchord.ui.components.rememberRemoteArtworkUrl
import com.music.bitchord.ui.components.topBarHeight
import com.music.bitchord.ui.player.PlayerDock
import com.music.bitchord.ui.rememberIsForeground
import com.music.bitchord.ui.theme.rememberArtworkPalette

/** The tab row's height, the same in both bars, and the air a row keeps from it. */
private val TAB_ROW_HEIGHT = 62.dp
private val TAB_ROW_GAP = 4.dp

/**
 * Keeps the shell's [RowPlayer] told of the player and of the page's edges, and
 * draws the card on its way between the mini player and a row. Goes under the
 * floating bars, which the card passes behind.
 */
@Composable
internal fun RowPlayerHost(
    shell: AppShellState,
    actions: AppPlaybackActions,
    player: PlayerReads,
    controller: MediaController?,
    portrait: Boolean,
    glassActive: Boolean,
    activeDock: PlayerDock?,
    playPauseBusy: Boolean,
    controlsLocked: Boolean,
    onExpand: () -> Unit,
) {
    val rowPlayer = shell.rowPlayer
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val foreground = rememberIsForeground()
    val palette = rememberArtworkPalette(rememberRemoteArtworkUrl(player.song), artPx = CARD_ART_PX)
    val dockContent = if (glassActive) glassContentColor() else MaterialTheme.colorScheme.onBackground
    val colors = remember(palette, dockContent) {
        RowPlayerColors(
            card = palette.elevated,
            content = palette.onBackground,
            secondary = palette.onBackgroundVariant,
            dockContent = dockContent,
        )
    }
    val density = LocalDensity.current
    val belowBars = floatingBarInsets.asPaddingValues().calculateBottomPadding() +
        NAV_BAR_LIFT + TAB_ROW_HEIGHT + TAB_ROW_GAP
    val topBar = topBarHeight()

    val song = player.song
    val playing = player.isPlaying
    val open = shell.showNowPlaying
    SideEffect {
        rowPlayer.song = song
        rowPlayer.isPlaying = playing
        rowPlayer.isLoading = playPauseBusy
        rowPlayer.controlsLocked = controlsLocked
        rowPlayer.position = player.position
        rowPlayer.durationMs = { player.durationMs }
        rowPlayer.colors = colors
        rowPlayer.dock = activeDock
        rowPlayer.dockInline = { glassActive && shell.navBarScroll.isInline }
        rowPlayer.onExpand = onExpand
        rowPlayer.onPlayPause = actions::togglePlayPause
        rowPlayer.onNext = { controller?.seekToNextMediaItem() }
        rowPlayer.onPrevious = { controller?.seekToPrevious() }
        rowPlayer.onBlockedControl = actions::showHostOnlyNotice
        rowPlayer.pixelsPerDp = density.density
        rowPlayer.paused = !foreground
        rowPlayer.still = reduceAnimation
        rowPlayer.playerOpen = open
        rowPlayer.enabled = portrait
    }
    LaunchedEffect(rowPlayer) { rowPlayer.run(this) }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                val top = it.localToRoot(Offset.Zero).y
                with(density) {
                    rowPlayer.topLine = top + topBar.toPx()
                    rowPlayer.bottomLine = top + it.size.height - belowBars.toPx()
                }
            },
    ) {
        RowPlayerFlightCard(rowPlayer) { modifier ->
            val pill = remember { RoundedCornerShape(percent = 50) }
            Box(
                if (glassActive) modifier.liquidGlass(shape = pill)
                else modifier.background(MaterialTheme.colorScheme.surface, pill),
            )
        }
    }
}
