package com.music.bitchord.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.playback.SoundProfiles
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.SfIcons
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Plays the music without the equaliser and the headphones' correction for as long as it is held.
 * A screen reader, which cannot hold, switches it instead.
 */
@Composable
internal fun CompareSoundRow(enabled: Boolean, modifier: Modifier = Modifier) {
    val comparing by SoundProfiles.comparing.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(scheme.onSurface.copy(alpha = if (comparing) 0.20f else 0.08f), label = "compareFill")

    // Whatever ends the hold, the sound must come back.
    DisposableEffect(enabled) { onDispose { SoundProfiles.setComparing(false) } }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ROW_INSET, vertical = 12.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        // A finger that is only scrolling past must not touch the sound.
                        val left = withTimeoutOrNull(SCROLL_WAIT_MS) { tryAwaitRelease() }
                        if (left == null) {
                            haptics.play(Haptic.Select)
                            SoundProfiles.setComparing(true)
                            try {
                                tryAwaitRelease()
                            } finally {
                                SoundProfiles.setComparing(false)
                            }
                        }
                    },
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) {
                    onClick {
                        SoundProfiles.setComparing(!SoundProfiles.comparing.value)
                        true
                    }
                } else {
                    disabled()
                }
            }
            .heightIn(min = 52.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(SfIcons.Waves, contentDescription = null, tint = scheme.onSurface, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(if (comparing) R.string.equalizer_comparing else R.string.equalizer_compare),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

private const val SCROLL_WAIT_MS = 120L
