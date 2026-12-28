package com.music.bitchord.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.SoundEffect
import com.music.bitchord.playback.SoundEffects
import com.music.bitchord.playback.SoundProfile
import com.music.bitchord.playback.SoundProfiles
import com.music.bitchord.playback.orbitSeconds
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.SfIcons
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow

/** What the listener last chose to edit for a song: its own sound, or the one for every song. */
private data class ScopeChoice(val songId: String, val own: Boolean)

/** Shared by the equaliser and its preset page. Holds for one song; the next starts afresh. */
private val scopeChoice = MutableStateFlow<ScopeChoice?>(null)

/**
 * Whose sound the equaliser screen is changing: [songId]'s own, or null for the general one. Without a
 * choice by the listener it is whichever one the song is being heard with.
 */
@Composable
internal fun rememberEditedSong(songId: String?): String? {
    val choice by scopeChoice.collectAsStateWithLifecycle()
    val sounds by AppSettings.songSounds.collectAsStateWithLifecycle()
    if (songId == null) return null
    val own = choice?.takeIf { it.songId == songId }?.own ?: (songId in sounds)
    return songId.takeIf { own }
}

/** The sound [songId] is heard with, kept up to date; the general one when null or when it has none. */
@Composable
internal fun rememberSoundProfile(songId: String?): SoundProfile {
    val sounds by AppSettings.songSounds.collectAsStateWithLifecycle()
    val general by SoundProfiles.general.collectAsStateWithLifecycle(initialValue = SoundProfiles.generalNow())
    return songId?.let(sounds::get) ?: general
}

/** Chooses between changing the sound of every song and that of the one playing. */
@Composable
internal fun SoundScopeSection(song: Song, editing: Boolean, hasOwn: Boolean) {
    val haptics = rememberHaptics()
    SegmentedControl(
        options = listOf(stringResource(R.string.sound_scope_all), stringResource(R.string.sound_scope_song)),
        selectedIndex = if (editing) 1 else 0,
        onSelect = { scopeChoice.value = ScopeChoice(song.videoId, own = it == 1) },
        modifier = Modifier.padding(horizontal = GROUP_INSET),
    )
    if (editing) {
        SettingsGroup(topSpacing = 14.dp) {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = song.title,
                subtitle = stringResource(if (hasOwn) R.string.sound_scope_song_set else R.string.sound_scope_song_unset),
            )
            if (hasOwn) {
                RowDivider()
                DestructiveRow(label = stringResource(R.string.sound_scope_song_clear)) {
                    haptics.play(Haptic.Select)
                    SoundProfiles.clear(song.videoId)
                    scopeChoice.value = null
                }
            }
        }
    } else if (hasOwn) {
        Text(
            text = stringResource(R.string.sound_scope_all_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = GROUP_INSET + 4.dp, end = GROUP_INSET + 4.dp, top = 10.dp),
        )
    }
}

/** Mono and the grid of sound effects. They work whether or not the equaliser is switched on. */
@Composable
internal fun SoundEffectsSection(effects: SoundEffects, onChange: (SoundEffects) -> Unit) {
    val haptics = rememberHaptics()
    fun setMono(on: Boolean) {
        haptics.play(if (on) Haptic.ToggleOn else Haptic.ToggleOff)
        onChange(effects.copy(mono = on))
    }
    SettingsGroup {
        SettingsRow(
            icon = SfIcons.VolumeUp,
            title = stringResource(R.string.sound_mono),
            subtitle = stringResource(R.string.sound_mono_subtitle),
            trailing = { IosSwitch(checked = effects.mono, onCheckedChange = ::setMono) },
            onClick = { setMono(!effects.mono) },
        )
    }
    SettingsGroup(
        header = stringResource(R.string.sound_effects),
        footer = stringResource(R.string.sound_effects_footer),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(10.dp)) {
            // Large text needs the room more than a second column does.
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = (maxWidth / (150.dp * fontScale)).toInt().coerceIn(1, 4)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SoundEffect.entries.chunked(columns).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { effect ->
                            EffectTile(
                                effect = effect,
                                on = effects.isOn(effect),
                                percent = effects.percentOf(effect),
                                onToggle = { onChange(effects.with(effect, it)) },
                                onPercent = { onChange(effects.withPercent(effect, it)) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (effects.isActive) {
            RowDivider(startInset = 0.dp)
            DestructiveRow(label = stringResource(R.string.sound_effects_reset)) {
                haptics.play(Haptic.Select)
                onChange(effects.copy(mono = false, on = emptySet()))
            }
        }
    }
}

/**
 * One effect: a tap switches it, a sideways drag sets its strength, and the fill behind shows it.
 * Up and down still scroll the page.
 */
@Composable
internal fun EffectTile(
    effect: SoundEffect,
    on: Boolean,
    percent: Int,
    onToggle: (Boolean) -> Unit,
    onPercent: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The gesture outlives the composition that started it.
    val latestPercent by rememberUpdatedState(percent)
    val latestOnPercent by rememberUpdatedState(onPercent)
    var dragged by remember { mutableStateOf(0f) }

    val scheme = MaterialTheme.colorScheme
    val base by animateColorAsState(scheme.onSurface.copy(alpha = if (on) 0.10f else 0.05f), label = "effectTile")
    val fill by animateColorAsState(scheme.onSurface.copy(alpha = if (on) 0.16f else 0f), label = "effectFill")
    val content = if (on) scheme.onSurface else scheme.onSurfaceVariant

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(base)
            .drawBehind {
                val width = size.width * percent / 100f
                drawRect(fill, topLeft = Offset(if (rtl) size.width - width else 0f, 0f), size = Size(width, size.height))
            }
            .toggleable(value = on, role = Role.Switch) {
                haptics.play(if (it) Haptic.ToggleOn else Haptic.ToggleOff)
                onToggle(it)
            }
            .pointerInput(rtl) {
                detectHorizontalDragGestures(
                    onDragStart = { dragged = latestPercent.toFloat() },
                ) { change, amount ->
                    change.consume()
                    val step = amount / size.width * 100f * if (rtl) -1f else 1f
                    dragged = (dragged + step)
                        .coerceIn(SoundEffects.MIN_PERCENT.toFloat(), SoundEffects.MAX_PERCENT.toFloat())
                    val next = dragged.roundToInt()
                    if (next != latestPercent) {
                        if (next % 10 == 0) haptics.play(Haptic.Tick)
                        latestOnPercent(next)
                    }
                }
            }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(percent.toFloat(), 0f..100f)
                setProgress { value ->
                    latestOnPercent(value.roundToInt())
                    true
                }
            }
            .heightIn(min = 60.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = effect.icon(), contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = effect.label(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (on) {
                Text(
                    text = if (effect == SoundEffect.ORBIT) {
                        stringResource(R.string.sound_effect_orbit_speed, orbitSeconds(percent).roundToInt())
                    } else {
                        "$percent%"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun SoundEffect.label(): String = stringResource(
    when (this) {
        SoundEffect.BASS -> R.string.sound_effect_bass
        SoundEffect.REVERB -> R.string.sound_effect_reverb
        SoundEffect.SURROUND -> R.string.sound_effect_surround
        SoundEffect.ORBIT -> R.string.sound_effect_orbit
        SoundEffect.INSTRUMENTAL -> R.string.sound_effect_instrumental
        SoundEffect.COMPRESSOR -> R.string.sound_effect_compressor
        SoundEffect.CROSSFEED -> R.string.sound_effect_crossfeed
        SoundEffect.ECHO -> R.string.sound_effect_echo
        SoundEffect.TUBE -> R.string.sound_effect_tube
        SoundEffect.CHORUS -> R.string.sound_effect_chorus
    },
)

private fun SoundEffect.icon(): ImageVector = when (this) {
    SoundEffect.BASS -> SfIcons.GraphicEq
    SoundEffect.REVERB -> SfIcons.RadioButtonChecked
    SoundEffect.SURROUND -> SfIcons.SurroundSound
    SoundEffect.ORBIT -> SfIcons.Cached
    SoundEffect.INSTRUMENTAL -> SfIcons.MusicOff
    SoundEffect.COMPRESSOR -> SfIcons.Performance
    SoundEffect.CROSSFEED -> SfIcons.Shuffle
    SoundEffect.ECHO -> SfIcons.Radio
    SoundEffect.TUBE -> SfIcons.Brightness
    SoundEffect.CHORUS -> SfIcons.Groups
}
