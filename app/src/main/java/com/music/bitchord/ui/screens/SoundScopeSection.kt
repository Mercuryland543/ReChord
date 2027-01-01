package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.AudioRouting
import com.music.bitchord.playback.DeviceSound
import com.music.bitchord.playback.HeadphoneCorrection
import com.music.bitchord.playback.SoundDevice
import com.music.bitchord.playback.SoundProfile
import com.music.bitchord.playback.SoundProfiles
import com.music.bitchord.playback.SoundTarget
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.SfIcons
import kotlinx.coroutines.flow.MutableStateFlow

private enum class Scope { GENERAL, DEVICE, SONG }

/** What the listener last chose to edit, while this song and output were the ones playing. */
private data class ScopeChoice(val songId: String?, val deviceKey: String?, val scope: Scope)

/** Shared by the equaliser and its preset page. The next song or output starts afresh. */
private val scopeChoice = MutableStateFlow<ScopeChoice?>(null)

/**
 * Whose sound the equaliser screen is changing. Without a choice by the listener it is whichever one
 * [songId] is being heard with.
 */
@Composable
internal fun rememberSoundTarget(songId: String?): SoundTarget {
    val choice by scopeChoice.collectAsStateWithLifecycle()
    val sounds by AppSettings.songSounds.collectAsStateWithLifecycle()
    val device by SoundProfiles.device.collectAsStateWithLifecycle()
    val saved = rememberDeviceSound()
    val output = device
    val scope = choice?.takeIf { it.songId == songId && it.deviceKey == output?.key }?.scope ?: when {
        saved?.original == true -> Scope.DEVICE
        songId != null && songId in sounds -> Scope.SONG
        saved?.profile != null -> Scope.DEVICE
        else -> Scope.GENERAL
    }
    return when {
        scope == Scope.SONG && songId != null -> SoundTarget.Song(songId)
        scope == Scope.DEVICE && output != null -> SoundTarget.Device(output)
        else -> SoundTarget.General
    }
}

/** What the output being played through remembers, or null when nothing. */
@Composable
internal fun rememberDeviceSound(): DeviceSound? {
    val device by SoundProfiles.device.collectAsStateWithLifecycle()
    val saved by AppSettings.deviceSounds.collectAsStateWithLifecycle()
    return device?.let { saved[it.key] }
}

/** The headphones' correction that plays on the current output, or null when none does. */
@Composable
internal fun rememberActiveHeadphones(): HeadphoneCorrection? = SoundProfiles.activeHeadphones(rememberDeviceSound())

@Composable
private fun rememberGeneralSound(): SoundProfile {
    val general by SoundProfiles.general.collectAsStateWithLifecycle(initialValue = SoundProfiles.generalNow())
    return general
}

/** The settings of [target], kept up to date; those it would start from while it has none of its own. */
@Composable
internal fun rememberSoundOf(target: SoundTarget): SoundProfile {
    val songs by AppSettings.songSounds.collectAsStateWithLifecycle()
    val devices by AppSettings.deviceSounds.collectAsStateWithLifecycle()
    val current = rememberDeviceSound()
    val general = rememberGeneralSound()
    return when (target) {
        SoundTarget.General -> null
        is SoundTarget.Song -> songs[target.id] ?: current?.profile
        is SoundTarget.Device -> devices[target.device.key]?.profile
    } ?: general
}

/** The sound [songId] is heard with on the current output, kept up to date. */
@Composable
internal fun rememberHeardSound(songId: String?): SoundProfile {
    val songs by AppSettings.songSounds.collectAsStateWithLifecycle()
    return SoundProfiles.resolve(songId?.let(songs::get), rememberDeviceSound(), rememberGeneralSound())
}

@Composable
internal fun soundDeviceName(device: SoundDevice): String = device.name.ifBlank {
    stringResource(
        when (device.kind) {
            AudioRouting.Kind.PHONE -> R.string.sound_device_speaker
            AudioRouting.Kind.WIRED -> R.string.sound_device_wired
            AudioRouting.Kind.USB -> R.string.sound_device_usb
            AudioRouting.Kind.BLUETOOTH -> R.string.sound_device_bluetooth
            AudioRouting.Kind.HDMI, AudioRouting.Kind.OTHER -> R.string.sound_device_hdmi
        },
    )
}

private fun SoundDevice.icon(): ImageVector = when (kind) {
    AudioRouting.Kind.PHONE -> SfIcons.Phone
    AudioRouting.Kind.USB -> SfIcons.Usb
    AudioRouting.Kind.WIRED, AudioRouting.Kind.BLUETOOTH -> SfIcons.Bluetooth
    AudioRouting.Kind.HDMI, AudioRouting.Kind.OTHER -> SfIcons.VolumeUp
}

/** Chooses between the sound of everything, of the output connected, and of the song playing. */
@Composable
internal fun SoundScopeSection(song: Song?, device: SoundDevice?, target: SoundTarget) {
    val haptics = rememberHaptics()
    val songs by AppSettings.songSounds.collectAsStateWithLifecycle()
    val saved = rememberDeviceSound()
    val songId = song?.videoId?.takeIf { it.isNotBlank() }
    val songHasOwn = songId != null && songId in songs
    val scopes = listOfNotNull(
        Scope.GENERAL,
        Scope.DEVICE.takeIf { device != null },
        Scope.SONG.takeIf { songId != null },
    )
    val current = when (target) {
        SoundTarget.General -> Scope.GENERAL
        is SoundTarget.Device -> Scope.DEVICE
        is SoundTarget.Song -> Scope.SONG
    }
    SegmentedControl(
        options = scopes.map {
            stringResource(
                when (it) {
                    Scope.GENERAL -> R.string.sound_scope_general
                    Scope.DEVICE -> R.string.sound_scope_device
                    Scope.SONG -> R.string.sound_scope_song
                },
            )
        },
        selectedIndex = scopes.indexOf(current),
        onSelect = { scopeChoice.value = ScopeChoice(songId, device?.key, scopes[it]) },
        modifier = Modifier.padding(horizontal = GROUP_INSET),
    )

    fun clear() {
        haptics.play(Haptic.Select)
        SoundProfiles.clear(target)
        scopeChoice.value = ScopeChoice(songId, device?.key, current)
    }

    when {
        target is SoundTarget.Device -> SettingsGroup(topSpacing = 14.dp) {
            val original = saved?.original == true
            fun setOriginal(on: Boolean) {
                haptics.play(if (on) Haptic.ToggleOn else Haptic.ToggleOff)
                SoundProfiles.setOriginal(target.device, on)
                // Stays here, whatever the switch makes the song be heard with.
                scopeChoice.value = ScopeChoice(songId, target.device.key, Scope.DEVICE)
            }
            SettingsRow(
                icon = target.device.icon(),
                title = soundDeviceName(target.device),
                subtitle = stringResource(
                    if (saved?.hasOwnSound == true) R.string.sound_scope_song_set else R.string.sound_scope_song_unset,
                ),
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Waves,
                title = stringResource(R.string.sound_original),
                subtitle = stringResource(R.string.sound_original_subtitle),
                trailing = { IosSwitch(checked = original, onCheckedChange = ::setOriginal) },
                onClick = { setOriginal(!original) },
            )
            if (saved?.hasOwnSound == true) {
                RowDivider()
                DestructiveRow(label = stringResource(R.string.sound_scope_device_clear)) { clear() }
            }
        }
        target is SoundTarget.Song && song != null -> SettingsGroup(topSpacing = 14.dp) {
            SettingsRow(
                icon = SfIcons.MusicNote,
                title = song.title,
                subtitle = stringResource(
                    when {
                        songHasOwn -> R.string.sound_scope_song_set
                        saved?.profile != null -> R.string.sound_scope_song_unset_device
                        else -> R.string.sound_scope_song_unset
                    },
                ),
            )
            if (songHasOwn) {
                RowDivider()
                DestructiveRow(label = stringResource(R.string.sound_scope_song_clear)) { clear() }
            }
        }
    }

    // Says so when what is changed here is not what is being heard.
    val note = when {
        target !is SoundTarget.Device && saved?.original == true -> R.string.sound_original_note
        target !is SoundTarget.Song && songHasOwn && saved?.original != true -> R.string.sound_scope_all_note
        target is SoundTarget.General && saved?.profile != null && !songHasOwn -> R.string.sound_scope_device_note
        else -> null
    }
    if (note != null) {
        Text(
            text = stringResource(note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = GROUP_INSET + 4.dp, end = GROUP_INSET + 4.dp, top = 10.dp),
        )
    }
}
