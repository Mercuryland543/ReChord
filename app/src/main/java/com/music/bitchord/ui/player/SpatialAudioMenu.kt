package com.music.bitchord.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.playback.SoundEffect
import com.music.bitchord.playback.SoundEffects
import com.music.bitchord.playback.SoundProfiles
import com.music.bitchord.playback.audio.bitperfect.BitPerfectOutput
import com.music.bitchord.ui.components.GlassMenuSheet
import com.music.bitchord.ui.components.iosMenuColors
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.screens.EffectTile
import com.music.bitchord.ui.screens.rememberDeviceSound
import com.music.bitchord.ui.screens.rememberHeardSound
import dev.chrisbanes.haze.HazeState

/** The effects that place the music around the listener, the button's own first. */
private val SPACE_EFFECTS = listOf(
    SoundEffect.SURROUND,
    SoundEffect.ORBIT,
    SoundEffect.REVERB,
    SoundEffect.CROSSFEED,
)

/** Changes the sound the playing song is heard with: its own, its output's, or everybody's. */
private fun changeEffects(change: (SoundEffects) -> SoundEffects) {
    if (SoundProfiles.isOriginal()) return
    SoundProfiles.edit(SoundProfiles.sourceOf(SoundProfiles.playingId.value)) { it.copy(effects = change(it.effects)) }
}

@Composable
internal fun rememberSpatialAudioButton(onHold: () -> Unit): SpatialAudioUi {
    val playing by SoundProfiles.playingId.collectAsStateWithLifecycle()
    // A stream handed to the DAC untouched has no room for an effect.
    val bitPerfect by BitPerfectOutput.ready.collectAsStateWithLifecycle()
    val bypassed = bitPerfect || rememberDeviceSound()?.original == true
    val on = rememberHeardSound(playing).effects.isOn(SoundEffect.SURROUND)
    return SpatialAudioUi(
        icon = SfIcons.SpatialAudio,
        label = stringResource(R.string.spatial_audio),
        active = on && !bypassed,
        enabled = !bypassed,
        onToggle = { changeEffects { it.with(SoundEffect.SURROUND, !on) } },
        onHold = onHold,
    )
}

/** How strong the spatial audio is, and the other effects that go with it. */
@Composable
internal fun SpatialAudioMenu(open: Boolean, hazeState: HazeState, onDismiss: () -> Unit) {
    GlassMenuSheet(
        item = Unit.takeIf { open },
        onDismiss = onDismiss,
        hazeState = hazeState,
        header = { MenuTitle(stringResource(R.string.spatial_audio)) },
    ) {
        val playing by SoundProfiles.playingId.collectAsStateWithLifecycle()
        val effects = rememberHeardSound(playing).effects
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SPACE_EFFECTS.forEach { effect ->
                EffectTile(
                    effect = effect,
                    on = effects.isOn(effect),
                    percent = effects.percentOf(effect),
                    onToggle = { on -> changeEffects { it.with(effect, on) } },
                    onPercent = { percent -> changeEffects { it.withPercent(effect, percent) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                text = stringResource(R.string.spatial_menu_hint),
                color = iosMenuColors().secondaryLabel,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
internal fun MenuTitle(text: String) {
    Text(
        text = text,
        color = iosMenuColors().label,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 10.dp),
    )
}
