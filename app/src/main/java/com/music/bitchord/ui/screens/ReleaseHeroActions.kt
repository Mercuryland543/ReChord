package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.ui.components.liquidGlassRim
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.icons.SfIcons

/**
 * The buttons under a full-bleed sleeve: Play by name, then a pill each for
 * Shuffle, Play next and whichever of saving or downloading the page offers.
 */
@Composable
internal fun ReleaseHeroActions(
    height: Dp,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onPlayNext: () -> Unit,
    /** Null where the release can't be saved. */
    library: LibraryState?,
    onToggleLibrary: (() -> Unit)?,
    onDownloadAll: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .widthIn(max = RELEASE_ACTIONS_MAX_WIDTH)
            .fillMaxWidth()
            .padding(horizontal = HEADER_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionPill(
            icon = BitChordIcons.Play,
            label = stringResource(R.string.play),
            onClick = onPlay,
            filled = true,
            size = height,
            modifier = Modifier.weight(2f),
        )
        val pill = Modifier.weight(1f).height(height)
        IconPill(BitChordIcons.Shuffle, stringResource(R.string.shuffle), Haptic.Resume, onShuffle, pill)
        IconPill(SfIcons.PlayNext, stringResource(R.string.play_next), Haptic.Tap, onPlayNext, pill)
        if (library != null && onToggleLibrary != null) {
            IconPill(
                icon = if (library.saved) BitChordIcons.Check else BitChordIcons.Plus,
                contentDescription = stringResource(
                    if (library.saved) R.string.remove_from_library else R.string.add_to_library,
                ),
                haptic = if (library.saved) Haptic.ToggleOff else Haptic.ToggleOn,
                onClick = onToggleLibrary,
                modifier = pill,
            )
        }
        onDownloadAll?.let {
            IconPill(Icons.Rounded.Download, stringResource(R.string.download_all), Haptic.Tap, it, pill)
        }
    }
}

/** [CircleIconButton]'s glass, stretched to the width it is given. */
@Composable
private fun IconPill(
    icon: ImageVector,
    contentDescription: String,
    haptic: Haptic,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
            .liquidGlassRim(CircleShape)
            .border(1.dp, Color.White.copy(alpha = TOP_RELEASE_EDGE_ALPHA), CircleShape)
            .clickable(role = Role.Button) {
                haptics.play(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = LocalContentColor.current,
            modifier = Modifier.size(20.dp),
        )
    }
}
