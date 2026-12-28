package com.music.bitchord.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState

private val ISLAND_GLYPH_SIZE = 40.dp
private val OUTPUT_ISLAND_HEIGHT = 44.dp

/** The most [OutputIsland] takes, at 100% on both sides. */
internal val OUTPUT_ISLAND_MAX_WIDTH = 142.dp

/** Past this the levels would push the capsule into its neighbours. */
private const val MAX_LEVEL_FONT_SCALE = 1.15f
private const val LOW_BATTERY_PERCENT = 20

/**
 * The capsule beside the song's title: spatial audio, where the platform has
 * it, then whatever [content] adds — the star and the ⋯ menu. One frost sits
 * behind the lot. [showSpatial] is off where the title needs the room.
 */
@Composable
internal fun PlayerIsland(
    hazeState: HazeState?,
    overlayOpen: () -> Boolean,
    modifier: Modifier = Modifier,
    showSpatial: () -> Boolean = { true },
    content: @Composable RowScope.() -> Unit,
) {
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val autoMixHold = rememberAutoMixFrostHold()
    val spatial = PlayerPlatform.host.rememberSpatialAudio()
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .clip(CircleShape)
                .glassFrost(hazeState, flat = reduceDynamicBlur || overlayOpen() || autoMixHold())
                .glassRim(CircleShape),
        )
        Row(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (spatial != null && showSpatial()) {
                IslandGlyph(
                    icon = spatial.icon,
                    contentDescription = spatial.label,
                    onClick = spatial.onToggle,
                    onLongClick = spatial.onHold,
                    active = spatial.active,
                    enabled = spatial.enabled,
                    haptic = if (spatial.active) Haptic.ToggleOff else Haptic.ToggleOn,
                )
            }
            content()
        }
    }
}

/**
 * One control of a [PlayerIsland]. [active] lights a disc behind the glyph as
 * well as whatever the glyph itself changes to: white on glass has no tint
 * left to say it with.
 */
@Composable
internal fun IslandGlyph(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    haptic: Haptic = Haptic.Tap,
) {
    val haptics = rememberHaptics()
    val accent = LocalPlayerAccent.current
    val lit by animateFloatAsState(targetValue = if (active) 0.26f else 0f, label = "islandGlyph")
    Box(
        modifier = modifier
            .size(ISLAND_GLYPH_SIZE)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLongClick,
            ) {
                haptics.play(haptic)
                onClick()
            }
            .alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).background(accent.copy(alpha = lit), CircleShape))
        Crossfade(
            targetState = icon,
            animationSpec = tween(durationMillis = 180),
            label = "islandGlyphIcon",
        ) { glyph ->
            Icon(glyph, contentDescription, Modifier.size(20.dp), tint = accent)
        }
    }
}

/**
 * Where the sound is going: the output's glyph in a capsule of its own, with
 * the left earbud's battery on its left and the right one's on its right while
 * the headphones say what they are. [narrow] drops the percent signs.
 */
@Composable
internal fun OutputIsland(
    icon: ImageVector,
    iconSize: Dp,
    contentDescription: String,
    earbuds: EarbudsUi?,
    narrow: Boolean,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val accent = LocalPlayerAccent.current
    val fill = if (accent.luminance() > 0.5f) Color.Black else Color.White
    val spoken = listOfNotNull(contentDescription, earbuds?.description).joinToString(". ")
    // Left stays left whichever way the language reads: these are ears.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier
                .height(OUTPUT_ISLAND_HEIGHT)
                .widthIn(min = 68.dp)
                .clip(CircleShape)
                .background(fill.copy(alpha = 0.34f))
                .glassRim(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = contentDescription,
                ) {
                    haptics.play(Haptic.Tap)
                    onClick()
                }
                .then(if (reduceAnimation) Modifier else Modifier.animateContentSize())
                .padding(horizontal = 12.dp)
                .clearAndSetSemantics { this.contentDescription = spoken },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (earbuds != null) EarbudLevel(earbuds.left, narrow)
            Icon(icon, contentDescription = null, modifier = Modifier.size(iconSize), tint = accent)
            if (earbuds != null) EarbudLevel(earbuds.right, narrow)
        }
    }
}

/** A dash for an earbud that gives no level: in its case, or switched off. */
@Composable
private fun EarbudLevel(battery: EarbudBatteryUi?, narrow: Boolean) {
    val ink = LocalPlayerAccent.current
    val onDark = ink.luminance() > 0.5f
    val fontScale = LocalDensity.current.fontScale
    Text(
        text = battery?.let { if (narrow) "${it.percent}" else "${it.percent}%" } ?: "–",
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp * (MAX_LEVEL_FONT_SCALE / fontScale).coerceAtMost(1f),
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
        ),
        color = when {
            battery == null -> ink.copy(alpha = 0.6f)
            battery.charging -> if (onDark) Color(0xFF30D158) else Color(0xFF14532D)
            battery.percent <= LOW_BATTERY_PERCENT -> if (onDark) Color(0xFFFF6961) else Color(0xFF8E1B1B)
            else -> ink
        },
        maxLines = 1,
        softWrap = false,
    )
}

/** The output drawer: the platform's own menu where it has one, or [AudioOutputSheet]. */
@Composable
internal fun PlayerOutputOverlay(
    open: Boolean,
    hazeState: HazeState,
    accountName: String?,
    onDismiss: () -> Unit,
    onOpenPipeline: () -> Unit,
    onOpenCast: () -> Unit,
    onListenTogether: () -> Unit,
    castAllowed: Boolean,
) {
    val host = PlayerPlatform.host
    if (host.hasPlayerMenus) {
        // Mounted open or not: it animates its own way out.
        host.PlayerMenus(open, hazeState, accountName, onDismiss, onOpenPipeline)
    } else if (open) {
        AudioOutputSheet(
            hazeState = hazeState,
            accountName = accountName,
            onDismiss = onDismiss,
            onOpenPipeline = onOpenPipeline,
            onOpenCast = onOpenCast,
            onListenTogether = onListenTogether,
            castAllowed = castAllowed,
        )
    }
}
