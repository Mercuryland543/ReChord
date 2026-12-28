package com.music.bitchord.ui.screens

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.BitPerfectMode
import com.music.bitchord.data.settings.BuiltInDacMode
import com.music.bitchord.data.settings.ReplayGainMode
import com.music.bitchord.data.settings.SongChange
import com.music.bitchord.data.settings.UsbBufferProfile
import com.music.bitchord.data.settings.UsbCompatibilityMode
import com.music.bitchord.data.settings.UsbDsdMode
import com.music.bitchord.data.settings.WiredHiResDriver
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.AudioRouting
import com.music.bitchord.playback.audio.AudioFidelity
import com.music.bitchord.playback.audio.bitperfect.BitPerfectDriver
import com.music.bitchord.playback.audio.bitperfect.BitPerfectOutput
import com.music.bitchord.playback.audio.bitperfect.DirectUsbBlockReason
import com.music.bitchord.playback.audio.bitperfect.DsdTransportMode
import com.music.bitchord.playback.audio.bitperfect.usb.UsbDirectDevices
import com.music.bitchord.playback.audio.bitperfect.usb.UsbdacTelemetry
import com.music.bitchord.ui.components.BLUE_PATH_LABELS
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.components.directUsbBlockReasonText
import com.music.bitchord.ui.components.rememberLiveAudioFidelity
import com.music.bitchord.ui.icons.SfIcons
import kotlin.math.abs
import kotlin.math.roundToInt

/** How one song gives way to the next. */
@Composable
internal fun SettingsPageContext.TransitionsPage() {
    val page = stringResource(SettingsCategory.TRANSITIONS.title)
    val change = SongChange.of(prefs.smartFade, prefs.crossfade)
    val bypassed = prefs.bitPerfectReady
    val phase = rememberAutomixPreviewPhase(
        active = change == SongChange.DJ_MIX && !bypassed && !prefs.reduceAnimation,
    )
    SearchableSettingsGroup(
        search,
        page,
        footer = stringResource(R.string.bit_perfect_bypassed_footer).takeIf { bypassed && !prefs.dolbyAtmos },
    ) {
        val djMix = stringResource(R.string.automix)
        optionsRow(
            key = "song_change",
            icon = SfIcons.Tune,
            title = stringResource(R.string.song_change_title),
            explanation = stringResource(R.string.song_change_subtitle),
            options = listOf(stringResource(R.string.song_change_normal), stringResource(R.string.crossfade), djMix),
            selectedIndex = change.ordinal,
            onSelect = { AppSettings.setSongChange(SongChange.entries[it]) },
            // The words of what each choice brings with it, so a search finds the way there.
            "crossfade", "automix", "smart fade", "mix", "dj", "gapless",
            stringResource(R.string.automix_style), stringResource(R.string.automix_live_badge),
            stringResource(R.string.automix_blend_covers), stringResource(R.string.automix_performance),
            stringResource(R.string.automix_loudness_match), stringResource(R.string.automix_harmonic_aware),
            stringResource(R.string.automix_smart_queue_order), stringResource(R.string.crossfade_duration),
            bypassed = bypassed,
        )
    }
    if (change == SongChange.DJ_MIX) DjMixRows(page, bypassed, phase)
    if (change == SongChange.CROSSFADE) {
        SearchableSettingsGroup(search, page, header = stringResource(R.string.crossfade)) {
            val title = stringResource(R.string.crossfade_duration)
            val explanation = stringResource(R.string.crossfade_duration_subtitle)
            row(title, explanation, "crossfade", "seconds", key = "crossfade_duration") {
                BypassedByBitPerfect(bypassed) {
                    SliderRow(
                        icon = SfIcons.Clock,
                        title = title,
                        subtitle = explanation,
                        value = stringResource(R.string.seconds_short, prefs.crossfade),
                        sliderValue = prefs.crossfade.toFloat(),
                        onSliderValue = { AppSettings.setCrossfadeSeconds(it.roundToInt()) },
                        valueRange = SongChange.MIN_SECONDS.toFloat()..SongChange.MAX_SECONDS.toFloat(),
                        steps = SongChange.MAX_SECONDS - SongChange.MIN_SECONDS - 1,
                    )
                }
            }
        }
    }
    SearchableSettingsGroup(search, page, header = stringResource(R.string.playback_fade_header)) {
        val fadeTitle = stringResource(R.string.playback_fade)
        val fadeExplanation = stringResource(R.string.playback_fade_subtitle)
        row(fadeTitle, fadeExplanation, "fade", "play", "pause", "skip", "next", "previous", key = "playback_fade") {
            BypassedByBitPerfect(bypassed) {
                SliderRow(
                    icon = SfIcons.VolumeUp,
                    title = fadeTitle,
                    subtitle = fadeExplanation,
                    value = if (prefs.playbackFadeMs == 0) stringResource(R.string.off) else "${prefs.playbackFadeMs} ms",
                    sliderValue = (prefs.playbackFadeMs / 100).toFloat(),
                    onSliderValue = { AppSettings.setPlaybackFadeMs(it.roundToInt() * 100) },
                    valueRange = 0f..10f,
                    steps = 9,
                )
            }
        }
        switchRow(
            key = "skip_silence",
            icon = SfIcons.VolumeOff,
            title = stringResource(R.string.skip_silence),
            explanation = explained(
                stringResource(R.string.skip_silence_subtitle),
                stringResource(R.string.skip_silence_float_subtitle)
                    .takeIf { prefs.outputStatus.actualEncoding == AudioFormat.ENCODING_PCM_FLOAT },
            ),
            checked = prefs.skipSilence,
            onChange = AppSettings::setSkipSilence,
            "silence", "gap",
            bypassed = bypassed,
        )
    }
}

/** What only applies while songs are mixed. */
@Composable
private fun SettingsPageContext.DjMixRows(page: String, bypassed: Boolean, phase: () -> Float) {
    val artwork by AppSettings.autoMixArtwork.collectAsStateWithLifecycle()
    val loudnessMatch by AppSettings.automixLoudnessMatch.collectAsStateWithLifecycle()
    val harmonicAware by AppSettings.automixHarmonicAware.collectAsStateWithLifecycle()
    val liveBadge by AppSettings.automixLiveBadge.collectAsStateWithLifecycle()
    val smartQueueOrder by AppSettings.automixSmartQueueOrder.collectAsStateWithLifecycle()

    SearchableSettingsGroup(search, page, header = stringResource(R.string.automix)) {
        openRow(
            key = "automix_style",
            icon = SfIcons.AutoAwesome,
            title = stringResource(R.string.automix_style),
            explanation = stringResource(R.string.automix_style_subtitle),
            "preset", "smooth", "rise", "fade", "club",
            value = prefs.automixStyle.localizedLabel(),
            bypassed = bypassed,
            preview = { AutomixStylePreview(preset = prefs.automixStyle, phase = phase) },
        ) { actions.onOpenChoice(SettingsChoiceKind.AUTOMIX_STYLE) }
        switchRow(
            key = "automix_badge",
            icon = Icons.Rounded.Notifications,
            title = stringResource(R.string.automix_live_badge),
            explanation = stringResource(R.string.automix_live_badge_subtitle),
            checked = liveBadge,
            onChange = AppSettings::setAutomixLiveBadge,
            "mixing", "badge",
            bypassed = bypassed,
            preview = { AutomixLiveBadgePreview(enabled = liveBadge, phase = phase) },
        )
        // One switch over the two saved ones: on only when both are, and neither
        // is touched until it is.
        val blendCovers = artwork.artTransition && artwork.miniPlayerTransition
        switchRow(
            key = "automix_covers",
            icon = SfIcons.Appearance,
            title = stringResource(R.string.automix_blend_covers),
            explanation = stringResource(R.string.automix_blend_covers_subtitle),
            checked = blendCovers,
            onChange = AppSettings::setAutoMixCoverTransitions,
            "artwork", "cover", "art transition", "mini player",
            bypassed = bypassed,
            preview = { AutomixArtTransitionPreview(enabled = blendCovers, phase = phase) },
        )
    }
    SearchableSettingsGroup(search, page, header = stringResource(R.string.automix_more_options)) {
        openRow(
            key = "automix_performance",
            icon = SfIcons.Performance,
            title = stringResource(R.string.automix_performance),
            explanation = stringResource(R.string.automix_performance_subtitle),
            "cpu", "battery", "analysis",
            value = prefs.automixPerformance.localizedLabel(),
            bypassed = bypassed,
            preview = { AutomixPerformancePreview(mode = prefs.automixPerformance) },
        ) { actions.onOpenChoice(SettingsChoiceKind.AUTOMIX_PERFORMANCE) }
        switchRow(
            key = "automix_loudness",
            icon = SfIcons.GraphicEq,
            title = stringResource(R.string.automix_loudness_match),
            explanation = stringResource(R.string.automix_loudness_match_subtitle),
            checked = loudnessMatch,
            onChange = AppSettings::setAutomixLoudnessMatch,
            "loudness", "volume",
            bypassed = bypassed,
            preview = { AutomixLoudnessMatchPreview(enabled = loudnessMatch) },
        )
        switchRow(
            key = "automix_harmonic",
            icon = SfIcons.MusicNote,
            title = stringResource(R.string.automix_harmonic_aware),
            explanation = stringResource(R.string.automix_harmonic_aware_subtitle),
            checked = harmonicAware,
            onChange = AppSettings::setAutomixHarmonicAware,
            "harmonic", "key",
            bypassed = bypassed,
            preview = { AutomixHarmonicKeyPreview(enabled = harmonicAware) },
        )
        switchRow(
            key = "automix_queue_order",
            icon = SfIcons.Reorder,
            title = stringResource(R.string.automix_smart_queue_order),
            explanation = stringResource(R.string.automix_smart_queue_order_subtitle),
            checked = smartQueueOrder,
            onChange = AppSettings::setAutomixSmartQueueOrder,
            "queue", "order", "tempo", "bpm",
            bypassed = bypassed,
            preview = { AutomixSmartQueuePreview(enabled = smartQueueOrder) },
        )
    }
}

/** How the music sounds, and where it comes from. */
@Composable
internal fun SettingsPageContext.SoundPage() {
    val page = stringResource(SettingsCategory.SOUND.title)
    val bypassed = prefs.bitPerfectReady
    val blockReason = rememberDirectUsbBlockReason(prefs)
    SearchableSettingsGroup(
        search,
        page,
        footer = stringResource(R.string.bit_perfect_bypassed_footer).takeIf { bypassed && !prefs.dolbyAtmos },
    ) {
        if (!fidelityPinned) fidelityRow(prefs, actions)
        openRow(
            key = "equalizer",
            icon = SfIcons.Sliders,
            title = stringResource(R.string.equalizer),
            explanation = stringResource(R.string.equalizer_subtitle),
            "eq", "bass", "treble",
            bypassed = bypassed,
            onClick = actions.onEqualizer,
        )
        switchRow(
            key = "spatial_audio",
            icon = SfIcons.SurroundSound,
            title = stringResource(R.string.spatial_audio),
            explanation = explained(
                stringResource(R.string.spatial_audio_subtitle),
                stringResource(R.string.spatial_audio_atmos_subtitle)
                    .takeIf { prefs.playingFormat?.isDolbyAtmos == true },
            ),
            checked = prefs.spatialAudio,
            onChange = AppSettings::setSpatialAudio,
            "surround", "3d",
            bypassed = bypassed,
        )
        switchRow(
            key = "loudness",
            icon = SfIcons.VolumeUp,
            title = stringResource(R.string.loudness_normalization),
            explanation = stringResource(R.string.loudness_normalization_subtitle),
            checked = prefs.loudnessNormalization,
            onChange = AppSettings::setLoudnessNormalization,
            "loudness", "volume", "normalize", "lufs", stringResource(R.string.loudness_off_on_speaker),
            bypassed = bypassed,
        )
        if (prefs.loudnessNormalization) {
            switchRow(
                key = "loudness_speaker",
                icon = Icons.Rounded.Speaker,
                title = stringResource(R.string.loudness_off_on_speaker),
                explanation = stringResource(R.string.loudness_off_on_speaker_subtitle),
                checked = prefs.loudnessOffOnSpeaker,
                onChange = AppSettings::setLoudnessOffOnSpeaker,
                "loudness", "speaker", "normalize",
                bypassed = bypassed,
            )
        }
    }
    SearchableSettingsGroup(search, page, header = "DAC") {
        val title = stringResource(R.string.usb_dac_audio)
        val explanation = stringResource(R.string.usb_dac_audio_explainer)
        val attached = tasks.dacAttached
        row(title, explanation, "usb", "dac", "driver", "dsd", "wired", "volume", key = "usb_dac") {
            Box(
                // Stands out while a DAC is plugged in: it is what is playing.
                if (attached) {
                    Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                } else {
                    Modifier
                },
            ) {
                SettingsRow(
                    icon = SfIcons.Usb,
                    title = title,
                    subtitle = explained(
                        explanation,
                        if (attached) blockReason?.let { directUsbBlockReasonText(it) } ?: dacReceives(prefs) else null,
                    ),
                    value = if (attached) {
                        prefs.outputStatus.deviceName.takeIf { prefs.outputStatus.isUsb && it.isNotBlank() }
                            ?: stringResource(R.string.connected)
                    } else {
                        stringResource(R.string.not_connected)
                    },
                    onClick = { actions.onOpenSection(SettingsCategory.USB_DAC_AUDIO) },
                )
            }
        }
    }
    SearchableSettingsGroup(search, page, header = stringResource(R.string.online_quality_header)) {
        openRow(
            key = "quality_wifi",
            icon = SfIcons.Wifi,
            title = stringResource(R.string.on_wifi),
            explanation = explained(
                stringResource(R.string.on_wifi_subtitle),
                stringResource(R.string.in_use).takeIf { prefs.metered == false },
            ),
            "wi-fi", "streaming quality", "lossless",
            value = prefs.wifiQuality.settingsLocalizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_WIFI) }
        openRow(
            key = "quality_cellular",
            icon = SfIcons.SignalCellularAlt,
            title = stringResource(R.string.on_mobile_data),
            explanation = explained(
                stringResource(R.string.on_mobile_data_subtitle),
                stringResource(R.string.in_use).takeIf { prefs.metered == true },
            ),
            "cellular", "streaming quality", "lossless",
            value = prefs.cellularQuality.settingsLocalizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_CELLULAR) }
    }
    SearchableSettingsGroup(search, page, header = stringResource(R.string.settings_advanced)) {
        openRow(
            key = "sources",
            icon = SfIcons.Cloud,
            title = stringResource(R.string.source),
            explanation = stringResource(R.string.sources_subtitle),
            "webdav", "smb", "jellyfin", "addon", "qobuz", "youtube", "lossless",
            // Settings of the sources' own page, which this search does not read.
            "direct", "prefetch", "dolby", "atmos", "surround", "e-ac-3", "seamless", "upgrade",
            stringResource(R.string.direct_source_stream), stringResource(R.string.seamless_quality_upgrade),
            stringResource(R.string.upgrade_length_slack), stringResource(R.string.add_addon),
            onClick = actions.onSources,
        )
        // Only by its own name: it can pick the wrong recording, so it isn't offered.
        row(SourceKind.JIOSAAVN.label, "saavn", key = "jiosaavn", searchOnly = true) {
            JioSaavnToggleRow(actions.onConfirmJioSaavn)
        }
        speedPitchRow(bypassed)
        val replayGain by AppSettings.replayGainMode.collectAsStateWithLifecycle()
        openRow(
            key = "replaygain",
            icon = SfIcons.MusicNote,
            title = stringResource(R.string.replaygain_title),
            explanation = stringResource(R.string.replaygain_subtitle),
            "gain", "preamp", "clipping", "local", "album", "track", "volume",
            stringResource(R.string.replaygain_preamp), stringResource(R.string.replaygain_prevent_clipping),
            value = replayGain.localizedLabel(),
            bypassed = bypassed,
        ) { actions.onOpenChoice(SettingsChoiceKind.REPLAY_GAIN) }
    }
}

private fun SettingsGroupScope.fidelityRow(prefs: SettingsPrefs, actions: SettingsActions) {
    row("fidelity", "score", "pipeline", "bitperfect", "usb", "dac", key = "fidelity") {
        LiveAudioFidelitySettingsCard(
            reduceAnimation = prefs.reduceAnimation,
            onOpenPipeline = actions.onAudioPipeline,
        )
    }
}

@Composable
private fun SettingsGroupScope.speedPitchRow(bypassed: Boolean) {
    var open by remember { mutableStateOf(false) }
    val speed by AppSettings.playbackSpeed.collectAsStateWithLifecycle()
    val pitch by AppSettings.playbackPitchSemitones.collectAsStateWithLifecycle()
    val tuning by AppSettings.concertTuning.collectAsStateWithLifecycle()
    openRow(
        key = "speed_pitch",
        icon = Icons.Rounded.Speed,
        title = stringResource(R.string.speed_pitch_title),
        explanation = stringResource(R.string.speed_pitch_subtitle),
        "tempo", "speed", "pitch", "432hz", "528", "528hz", "tuning",
        value = com.music.bitchord.playback.PlaybackTuning.formatSummary(speed, pitch, tuning),
        bypassed = bypassed,
    ) { open = true }
    if (open) com.music.bitchord.ui.components.SpeedPitchDialog(onDismiss = { open = false })
}

/** What the DAC is being sent right now, or null while nothing plays through it. */
@Composable
private fun dacReceives(prefs: SettingsPrefs): String? {
    if (!prefs.outputStatus.isUsb && !prefs.bitPerfectStatus.active) return null
    return outputFormat(prefs)
}

/** Why Direct USB isn't being used, and the DAC's presence looked at again when what decides it changes. */
@Composable
private fun rememberDirectUsbBlockReason(prefs: SettingsPrefs): DirectUsbBlockReason? {
    val context = LocalContext.current
    val reason by BitPerfectOutput.directUsbBlockReason.collectAsStateWithLifecycle()
    LaunchedEffect(
        prefs.bitPerfectMode, prefs.dolbyAtmos, prefs.wiredHiResDriver, prefs.builtInDacMode,
        prefs.softwareVolumeEnabled,
    ) {
        BitPerfectOutput.refreshDacAttached(context)
    }
    return BitPerfectOutput.visibleBlockReason(
        reason = reason,
        bitPerfectMode = prefs.bitPerfectMode,
        hasActiveTrack = prefs.playingFormat != null || prefs.bitPerfectStatus.active ||
            prefs.outputStatus.actualSampleRateHz != null,
    )
}

/** Everything about playing through a DAC. */
@Composable
internal fun SettingsPageContext.UsbDacPage() {
    val page = stringResource(SettingsCategory.USB_DAC_AUDIO.title)
    val blockReason = rememberDirectUsbBlockReason(prefs)
    SearchableSettingsGroup(search, page) {
        if (search.inPage && !fidelityPinned) fidelityRow(prefs, actions)
        val bitPerfectTitle = stringResource(R.string.bit_perfect_output)
        row(bitPerfectTitle, "usb", "dac", "exclusive", "hi-res", "bitperfect", key = "bit_perfect") {
            BitPerfectOutputRow(prefs = prefs, blockReason = blockReason)
        }
        DacVolumeRows(prefs, blockReason)
    }
    DacTechnicalRows(page)
    if (tasks.dacAttached) {
        SearchableSettingsGroup(search, page) {
            openRow(
                key = "reset_dac",
                icon = SfIcons.Revert,
                title = stringResource(R.string.reset_dac_settings),
                explanation = stringResource(R.string.reset_dac_settings_subtitle),
                "usb", "dac", "volume", "reset",
            ) { tasks.confirm = SettingsConfirm.RESET_DAC }
        }
    }
}

/** Permission, the approval of a DAC stuck at full volume, and its volume. Each only while it applies. */
@Composable
private fun SettingsGroupScope.DacVolumeRows(prefs: SettingsPrefs, blockReason: DirectUsbBlockReason?) {
    val context = LocalContext.current
    with(prefs) {
        val hasVerifiedUsbHardwareVolume = dacVolume != null || usbHasHardwareVolume
            if (bitPerfectMode == BitPerfectMode.USB_DIRECT && blockReason == DirectUsbBlockReason.PERMISSION_NEEDED) {
                val grantTitle = stringResource(R.string.grant_usb_access)
                row(grantTitle, "usb", "permission", "dac", key = "usb_grant") {
                    SettingsRow(
                        icon = SfIcons.Usb,
                        title = grantTitle,
                        subtitle = stringResource(R.string.grant_usb_access_subtitle),
                        onClick = { UsbDirectDevices.requestPermission(context, force = true) },
                    )
                }
            }
            if (bitPerfectMode == BitPerfectMode.USB_DIRECT && blockReason == DirectUsbBlockReason.VOLUME_APPROVAL_NEEDED) {
                val fixedTitle = stringResource(R.string.allow_fixed_volume_dac)
                row(fixedTitle, "usb", "volume", "fixed", "dac", key = "usb_fixed_volume") {
                    SettingsRow(
                        icon = SfIcons.VolumeUp,
                        title = fixedTitle,
                        subtitle = stringResource(R.string.allow_fixed_volume_dac_subtitle),
                        onClick = { BitPerfectOutput.requestCurrentFixedVolumeApproval(context) },
                    )
                }
            }
            if ((fixedVolumeDevice != null || outputStatus.isUsb) && !hasVerifiedUsbHardwareVolume) {
                val level = softwareVolume
                val title = stringResource(R.string.dac_volume)
                row(title, "volume", "usb", "dac") {
                    if (level != null) {
                        SliderRow(
                            icon = SfIcons.VolumeUp,
                            title = title,
                            subtitle = stringResource(
                                if (bitPerfectStatus.driver == BitPerfectDriver.USB_DIRECT.label) {
                                    R.string.usb_volume_software_active
                                } else {
                                    R.string.dac_volume_software
                                },
                            ),
                            value = "${(level * 100).toInt()}%",
                            sliderValue = level,
                            onSliderValue = { com.music.bitchord.playback.audio.bitperfect.DacVolume.set(it) },
                            valueRange = 0f..1f,
                            steps = 0,
                        )
                    } else {
                        SettingsRow(
                            icon = SfIcons.VolumeUp,
                            title = title,
                            subtitle = stringResource(
                                when {
                                    bitPerfectStatus.driver == BitPerfectDriver.USB_DIRECT.label &&
                                        bitPerfectStatus.active -> R.string.usb_volume_fixed
                                    bitPerfectStatus.active -> R.string.usb_volume_android
                                    bitPerfectMode == BitPerfectMode.USB_DIRECT -> R.string.usb_volume_waiting
                                    else -> R.string.usb_volume_android
                                },
                            ),
                        )
                    }
                }
            }
            if (bitPerfectMode == BitPerfectMode.USB_DIRECT && fixedVolumeDevice != null && !hasVerifiedUsbHardwareVolume) {
                val title = stringResource(R.string.usb_software_volume)
                row(title, "volume", "usb", "dac", "software", divided = false) {
                    SettingsSubRow(
                        icon = SfIcons.VolumeUp,
                        title = title,
                        subtitle = stringResource(R.string.usb_software_volume_subtitle),
                        checked = softwareVolumeEnabled,
                        onCheckedChange = AppSettings::setUsbSoftwareVolume,
                    )
                }
            }

    }
}

@Composable
private fun SettingsPageContext.DacTechnicalRows(page: String) {
    val bitPerfectOn = prefs.bitPerfectMode != BitPerfectMode.OFF
    SearchableSettingsGroup(
        search,
        page,
        header = stringResource(R.string.usb_group_driver_precision),
        footer = stringResource(R.string.bit_perfect_bypassed_footer)
            .takeIf { search.inPage && prefs.bitPerfectReady && !prefs.dolbyAtmos },
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            openRow(
                key = "usb_driver",
                icon = SfIcons.Settings,
                title = stringResource(R.string.usb_dac_driver),
                explanation = stringResource(
                    if (tasks.dacAttached) R.string.usb_dac_driver_subtitle else R.string.usb_dac_driver_default_subtitle,
                ),
                "usb", "driver", "android 14", "direct", "dac",
                value = usbDriverLabel(prefs.usbBitPerfectDriver),
            ) { actions.onOpenChoice(SettingsChoiceKind.USB_DRIVER) }
        }
        openRow(
            key = "wired_hires",
            icon = Icons.Rounded.Headphones,
            title = stringResource(R.string.wired_hires_output),
            explanation = stringResource(R.string.wired_hires_output_subtitle),
            "wired", "headphone", "jack", "dap", "hi-res", "direct pcm", "quad dac", "fiio",
            value = wiredDriverLabel(prefs.wiredHiResDriver),
        ) { actions.onOpenChoice(SettingsChoiceKind.WIRED_HIRES) }
        openRow(
            key = "built_in_dac",
            icon = Icons.Rounded.Speaker,
            title = stringResource(R.string.built_in_dac_mode_title),
            explanation = builtInDacExplanation(prefs, tasks.dacAttached),
            "jack", "headphone", "built-in", "dac", "dap", "speaker", "detection", "override", "fiio", "hiby",
            value = builtInDacLabel(prefs.builtInDacMode),
        ) { actions.onOpenChoice(SettingsChoiceKind.BUILT_IN_DAC) }
        openRow(
            key = "output_precision",
            icon = SfIcons.GraphicEq,
            title = stringResource(R.string.output_precision),
            explanation = explained(stringResource(R.string.output_precision_subtitle), outputFormat(prefs)),
            "precision", "pcm", "bit depth", "float", "audiotrack",
            value = prefs.outputPcmMode.label,
            bypassed = prefs.bitPerfectReady,
        ) { actions.onOpenChoice(SettingsChoiceKind.OUTPUT_PRECISION) }
        if (bitPerfectOn && prefs.bitPerfectMode.isSupported) {
            switchRow(
                key = "match_dac_rate",
                icon = SfIcons.Waves,
                title = stringResource(R.string.convert_for_limited_dac),
                explanation = stringResource(R.string.convert_for_limited_dac_subtitle),
                checked = prefs.convertForLimitedDac,
                onChange = AppSettings::setConvertForLimitedDac,
                "convert", "resample", "sample rate", "dac", "limit",
            )
        }
        val leadIn = tasks.leadIn
        if (bitPerfectOn && leadIn != null) {
            openRow(
                key = "lead_in",
                icon = SfIcons.Clock,
                title = stringResource(R.string.lead_in_silence),
                explanation = stringResource(R.string.lead_in_silence_subtitle),
                "lead-in", "silence", "delay", "start", "pop", "usb", "dac",
                value = leadInLabel(leadIn),
            ) { actions.onOpenChoice(SettingsChoiceKind.LEAD_IN) }
        }
        if (prefs.bitPerfectMode == BitPerfectMode.USB_DIRECT) {
            openRow(
                key = "usb_tuning",
                icon = SfIcons.Tune,
                title = stringResource(R.string.usb_more_settings),
                explanation = stringResource(R.string.usb_more_settings_subtitle),
                "dsd", "dop", "native", "compatibility", "quirk", "buffer", "latency", "stutter", "clock",
                "rate", "reconnect", "pop",
                stringResource(R.string.usb_dsd_mode), stringResource(R.string.usb_compatibility_mode),
                stringResource(R.string.usb_buffer_profile), stringResource(R.string.usb_strict_clock_verification),
                stringResource(R.string.sample_rate_switching),
            ) { actions.onOpenChoice(SettingsChoiceKind.USB_TUNING) }
        }
    }
}

@Composable
internal fun usbDriverLabel(driver: BitPerfectMode): String = stringResource(
    if (driver == BitPerfectMode.USB_DIRECT) R.string.usb_dac_driver_direct else R.string.usb_dac_driver_android_14,
)

@Composable
internal fun wiredDriverLabel(driver: WiredHiResDriver): String = stringResource(
    when (driver) {
        WiredHiResDriver.AUTO -> R.string.wired_hires_auto
        WiredHiResDriver.DIRECT_PCM -> R.string.wired_hires_direct_pcm
        WiredHiResDriver.STANDARD_AUDIO_TRACK -> R.string.wired_hires_standard
    },
)

@Composable
internal fun builtInDacLabel(mode: BuiltInDacMode): String = stringResource(
    when (mode) {
        BuiltInDacMode.AUTO -> R.string.built_in_dac_mode_auto
        BuiltInDacMode.BUILT_IN_DAC -> R.string.built_in_dac_mode_jack
        BuiltInDacMode.PHONE_SPEAKER -> R.string.built_in_dac_mode_speaker
    },
)

@Composable
internal fun leadInLabel(millis: Int): String = when {
    millis == 0 -> stringResource(R.string.off)
    millis % 1_000 == 0 -> "${millis / 1_000} s"
    else -> "%.1f s".format(millis / 1_000f)
}

/** What the automatic detection makes of the phone's own output, followed as things are plugged in. */
@Composable
internal fun builtInDacExplanation(prefs: SettingsPrefs, dacAttached: Boolean): String {
    val context = LocalContext.current
    val builtInDacMode = prefs.builtInDacMode
    val outputStatus = prefs.outputStatus
    var outputDevicesRevision by remember { mutableStateOf(0) }
    DisposableEffect(context) {
        val audio = context.getSystemService(AudioManager::class.java)
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                outputDevicesRevision++
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                outputDevicesRevision++
            }
        }
        audio?.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        onDispose { audio?.unregisterAudioDeviceCallback(cb) }
    }
    val autoDetection = remember(
        builtInDacMode,
        outputDevicesRevision,
        outputStatus.routeKind,
        outputStatus.activeDeviceId,
        dacAttached,
    ) {
        AudioRouting.detectBuiltInAutoState(context)
    }
    val builtInDacSubtitle = when (builtInDacMode) {
        BuiltInDacMode.AUTO -> when (autoDetection) {
            AudioRouting.BuiltInAutoDetection.WIRED_JACK ->
                stringResource(R.string.built_in_dac_mode_subtitle_auto_wired)
            AudioRouting.BuiltInAutoDetection.BUILT_IN_JACK ->
                stringResource(R.string.built_in_dac_mode_subtitle_auto_builtin)
            AudioRouting.BuiltInAutoDetection.SPEAKER ->
                stringResource(R.string.built_in_dac_mode_subtitle_auto_speaker)
        }
        BuiltInDacMode.BUILT_IN_DAC -> stringResource(R.string.built_in_dac_mode_subtitle_jack)
        BuiltInDacMode.PHONE_SPEAKER -> stringResource(R.string.built_in_dac_mode_subtitle_speaker)
    }

    return builtInDacSubtitle
}

/** The format leaving the phone now, or null while it isn't known. */
private fun outputFormat(prefs: SettingsPrefs): String? {
    val bitPerfectStatus = prefs.bitPerfectStatus
    val outputStatus = prefs.outputStatus
    return when {
        bitPerfectStatus.dacOutputVerified || bitPerfectStatus.exclusiveOutputVerified ||
            bitPerfectStatus.androidMixerOutputVerified -> {
            val activeDsd = bitPerfectStatus.verification?.dsdMode
                ?.takeIf { bitPerfectStatus.active && it != DsdTransportMode.NONE }
            when {
                activeDsd != null -> {
                    val dsdShort = UsbdacTelemetry.dsdRateShortLabel(
                        bitPerfectStatus.verification?.dsdBitRate ?: bitPerfectStatus.sourceRateHz,
                    )
                    val label = if (activeDsd == DsdTransportMode.NATIVE_DSD) "Native $dsdShort" else "DoP $dsdShort"
                    "$label · ${bitPerfectStatus.driver}"
                }
                bitPerfectStatus.wireIsFloat ->
                    "Float32 (${bitPerfectStatus.validOutputBits}-bit) · " +
                        "${bitPerfectStatus.sampleRateHz / 1000.0} kHz · ${bitPerfectStatus.driver}"
                else ->
                    "${bitPerfectStatus.outputBits}-bit PCM · " +
                        "${bitPerfectStatus.sampleRateHz / 1000.0} kHz · ${bitPerfectStatus.driver}"
            }
        }
        !bitPerfectStatus.active && outputStatus.actualEncoding != null ->
            listOfNotNull(
                AudioOutputStatus.encodingLabel(outputStatus),
                outputStatus.actualSampleRateHz?.let { "${it / 1000.0} kHz" },
                outputStatus.deviceName,
            ).joinToString(" · ")

        else -> null
    }
}

/** Direct USB's fine adjustments, each saved for the DAC in use. */
@Composable
internal fun UsbTuningPage() {
    val context = LocalContext.current
    val dsdMode by BitPerfectOutput.usbDsdModeChoice.collectAsStateWithLifecycle()
    val compatibility by BitPerfectOutput.usbCompatibilityChoice.collectAsStateWithLifecycle()
    val bufferProfile by BitPerfectOutput.usbBufferProfileChoice.collectAsStateWithLifecycle()
    val strictClock by BitPerfectOutput.usbStrictClockChoice.collectAsStateWithLifecycle()
    val reconnect by BitPerfectOutput.reconnectOnRateChange.collectAsStateWithLifecycle()
    SearchableSettingsGroup(SettingsSearch("", inPage = true), stringResource(R.string.usb_more_settings)) {
        val dsdModes = listOf(UsbDsdMode.AUTO, UsbDsdMode.NATIVE, UsbDsdMode.DOP, UsbDsdMode.PCM)
        optionsRow(
            key = "usb_dsd",
            icon = SfIcons.Waves,
            title = stringResource(R.string.usb_dsd_mode),
            explanation = stringResource(R.string.usb_dsd_mode_subtitle),
            options = listOf(
                stringResource(R.string.usb_dsd_auto),
                stringResource(R.string.usb_dsd_native),
                stringResource(R.string.usb_dsd_dop),
                stringResource(R.string.usb_dsd_pcm),
            ),
            selectedIndex = dsdModes.indexOf(dsdMode).coerceAtLeast(0),
            onSelect = { BitPerfectOutput.chooseUsbDsdMode(context, dsdModes[it]) },
        )
        val compatibilities = listOf(UsbCompatibilityMode.STANDARD, UsbCompatibilityMode.EXTENDED)
        optionsRow(
            key = "usb_compatibility",
            icon = SfIcons.Usb,
            title = stringResource(R.string.usb_compatibility_mode),
            explanation = stringResource(R.string.usb_compatibility_mode_subtitle),
            options = listOf(
                stringResource(R.string.usb_compatibility_standard),
                stringResource(R.string.usb_compatibility_extended),
            ),
            selectedIndex = compatibilities.indexOf(compatibility).coerceAtLeast(0),
            onSelect = { BitPerfectOutput.chooseUsbCompatibilityMode(context, compatibilities[it]) },
        )
        val profiles = listOf(UsbBufferProfile.BALANCED, UsbBufferProfile.LOW_LATENCY, UsbBufferProfile.LOW_CPU)
        optionsRow(
            key = "usb_buffer",
            icon = SfIcons.Performance,
            title = stringResource(R.string.usb_buffer_profile),
            explanation = stringResource(R.string.usb_buffer_profile_subtitle),
            options = listOf(
                stringResource(R.string.usb_buffer_balanced),
                stringResource(R.string.usb_buffer_low_latency),
                stringResource(R.string.usb_buffer_low_cpu),
            ),
            selectedIndex = profiles.indexOf(bufferProfile).coerceAtLeast(0),
            onSelect = { BitPerfectOutput.chooseUsbBufferProfile(context, profiles[it]) },
        )
        switchRow(
            key = "usb_clock",
            icon = SfIcons.Clock,
            title = stringResource(R.string.usb_strict_clock_verification),
            explanation = stringResource(R.string.usb_strict_clock_verification_subtitle),
            checked = strictClock,
            onChange = { BitPerfectOutput.chooseUsbStrictClockVerification(context, it) },
        )
        reconnect?.let { reconnects ->
            optionsRow(
                key = "usb_rate_switching",
                icon = SfIcons.FrameRate,
                title = stringResource(R.string.sample_rate_switching),
                explanation = stringResource(R.string.sample_rate_switching_subtitle),
                options = listOf(
                    stringResource(R.string.sample_rate_keep_dac),
                    stringResource(R.string.sample_rate_reconnect),
                ),
                selectedIndex = if (reconnects) 1 else 0,
                onSelect = { BitPerfectOutput.chooseRateSwitching(context, it == 1) },
            )
        }
    }
}

/** ReplayGain: how it is applied and, while it is, by how much. */
@Composable
internal fun ReplayGainPage() {
    val mode by AppSettings.replayGainMode.collectAsStateWithLifecycle()
    val preampDb by AppSettings.replayGainPreampDb.collectAsStateWithLifecycle()
    val preventClipping by AppSettings.replayGainPreventClipping.collectAsStateWithLifecycle()
    ChoiceGroup(
        options = ReplayGainMode.entries,
        selected = mode,
        label = { it.localizedLabel() },
        footer = stringResource(R.string.replaygain_subtitle),
        onSelect = AppSettings::setReplayGainMode,
    )
    if (mode == ReplayGainMode.OFF) return
    SearchableSettingsGroup(SettingsSearch("", inPage = true), stringResource(R.string.replaygain_title)) {
        val preampTitle = stringResource(R.string.replaygain_preamp)
        row(preampTitle, key = "replaygain_preamp") {
            SliderRow(
                icon = SfIcons.Tune,
                title = preampTitle,
                subtitle = stringResource(R.string.replaygain_preamp_subtitle),
                value = stringResource(R.string.loudness_gain_db, String.format(java.util.Locale.US, "%+.1f", preampDb)),
                sliderValue = preampDb,
                onSliderValue = AppSettings::setReplayGainPreampDb,
                valueRange = -6f..6f,
                steps = 23,
            )
        }
        switchRow(
            key = "replaygain_clipping",
            icon = SfIcons.VolumeUp,
            title = stringResource(R.string.replaygain_prevent_clipping),
            explanation = stringResource(R.string.replaygain_prevent_clipping_subtitle),
            checked = preventClipping,
            onChange = AppSettings::setReplayGainPreventClipping,
        )
    }
}

@Composable
internal fun ReplayGainMode.localizedLabel(): String = stringResource(
    when (this) {
        ReplayGainMode.OFF -> R.string.replaygain_mode_off
        ReplayGainMode.TRACK -> R.string.replaygain_mode_track
        ReplayGainMode.ALBUM -> R.string.replaygain_mode_album
        ReplayGainMode.SMART -> R.string.replaygain_mode_smart
    },
)

/** Songs saved from the internet: how good, where, under what name. */
@Composable
internal fun SettingsPageContext.DownloadsPage() {
    SearchableSettingsGroup(search, stringResource(SettingsCategory.DOWNLOADS.title)) {
        openRow(
            key = "download_quality",
            icon = SfIcons.Download,
            title = stringResource(R.string.download_quality),
            explanation = stringResource(R.string.download_quality_subtitle, prefs.downloadQuality.perTrack),
            "offline", "lossless",
            value = prefs.downloadQuality.localizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.DOWNLOAD_QUALITY) }
        switchRow(
            key = "download_wifi",
            icon = SfIcons.Wifi,
            title = stringResource(R.string.download_wifi_only),
            explanation = explained(
                stringResource(R.string.download_wifi_only_subtitle),
                stringResource(R.string.blocking).takeIf { prefs.wifiOnlyDownloads && prefs.metered == true },
            ),
            checked = prefs.wifiOnlyDownloads,
            onChange = AppSettings::setWifiOnlyDownloads,
            "wi-fi", "cellular",
        )
        openRow(
            key = "download_folder",
            icon = SfIcons.Folder,
            title = stringResource(R.string.download_save_to),
            explanation = stringResource(R.string.download_save_to_subtitle),
            "music folder", "storage", "sd card", "folder", "private",
            value = downloadSaveModeValueLabel(prefs.downloadSaveMode, prefs.downloadFolderUri),
        ) { actions.onOpenChoice(SettingsChoiceKind.DOWNLOAD_SAVE_TO) }
        openRow(
            key = "download_template",
            icon = SfIcons.Pencil,
            title = stringResource(R.string.download_template_title),
            explanation = explained(stringResource(R.string.download_template_explainer), prefs.downloadTemplate),
            "template", "folder", "naming", "album", "artist",
        ) { actions.onOpenChoice(SettingsChoiceKind.DOWNLOAD_TEMPLATE) }
        openRow(
            key = "download_playlist_template",
            icon = SfIcons.PlaylistPlay,
            title = stringResource(R.string.download_playlist_template_title),
            explanation = explained(
                stringResource(R.string.download_playlist_template_explainer), prefs.downloadPlaylistTemplate,
            ),
            "playlist", "template", "folder", "naming",
        ) { actions.onOpenChoice(SettingsChoiceKind.DOWNLOAD_PLAYLIST_TEMPLATE) }
        switchRow(
            key = "download_sync",
            icon = SfIcons.Cached,
            title = stringResource(R.string.sync_downloaded_playlists),
            explanation = stringResource(R.string.sync_downloaded_playlists_subtitle),
            checked = prefs.syncDownloadedPlaylists,
            onChange = AppSettings::setSyncDownloadedPlaylists,
            "playlist", "new songs", "background", "automatic",
        )
        switchRow(
            key = "download_liked",
            icon = SfIcons.Heart,
            title = stringResource(R.string.download_liked_songs),
            explanation = stringResource(R.string.download_liked_songs_subtitle),
            checked = prefs.downloadLikedSongs,
            onChange = AppSettings::setDownloadLikedSongs,
            "liked", "favorites", "offline", "automatic",
        )
    }
}

@Composable
private fun JioSaavnToggleRow(onConfirmJioSaavn: () -> Unit) {
    val configs by SourceRegistry.configs.collectAsStateWithLifecycle()
    val jio = configs.firstOrNull { it.kind == SourceKind.JIOSAAVN } ?: return
    val toggle: (Boolean) -> Unit = { enabled ->
        if (enabled && !jio.enabled) onConfirmJioSaavn() else SourceRegistry.setEnabled(jio.id, enabled)
    }
    SettingsRow(
        icon = SfIcons.GraphicEq,
        title = SourceKind.JIOSAAVN.label,
        subtitle = stringResource(R.string.jiosaavn_mismatch_warning),
        checked = jio.enabled,
        trailing = { IosSwitch(checked = jio.enabled, onCheckedChange = toggle) },
        onClick = { toggle(!jio.enabled) },
    )
}

@Composable
internal fun PinnedAudioFidelityScaffold(
    scrollState: ScrollState,
    contentPadding: PaddingValues,
    reduceAnimation: Boolean,
    onOpenAudioPipeline: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(pinned: Boolean) -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Pin on portrait phones and tablets (>= 460dp tall). On short landscape / DAP / Car
        // screens (< 460dp), let the whole page scroll cleanly so floating top/bottom bars
        // never squeeze the settings viewport.
        val pinFidelity = maxHeight >= 460.dp
        if (pinFidelity) {
            val startPad = contentPadding.calculateStartPadding(layoutDirection)
            val endPad = contentPadding.calculateEndPadding(layoutDirection)
            val isScrolled by remember(scrollState) { derivedStateOf { scrollState.value > 0 } }
            val dividerAlpha by animateFloatAsState(
                targetValue = if (isScrolled) 1f else 0f,
                animationSpec = tween(durationMillis = if (reduceAnimation) 0 else 160),
                label = "pinnedFidelityDividerAlpha",
            )
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(
                            top = contentPadding.calculateTopPadding() + 4.dp,
                            start = startPad,
                            end = endPad,
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GROUP_INSET)
                            .clip(GroupShape)
                            .background(settingsCardColor()),
                    ) {
                        LiveAudioFidelitySettingsCard(
                            reduceAnimation = reduceAnimation,
                            onOpenPipeline = onOpenAudioPipeline,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.graphicsLayer { alpha = dividerAlpha },
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(
                            start = startPad,
                            end = endPad,
                            bottom = contentPadding.calculateBottomPadding(),
                        ),
                ) {
                    content(true)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(contentPadding),
            ) {
                content(false)
            }
        }
    }
}

@Composable
private fun BitPerfectOutputRow(
    prefs: SettingsPrefs,
    blockReason: DirectUsbBlockReason?,
) {
    with(prefs) {
        val bitPerfectEnabled = bitPerfectMode != BitPerfectMode.OFF
        SettingsRow(
            icon = SfIcons.Usb,
            title = stringResource(R.string.bit_perfect_output),
            subtitle = explained(stringResource(R.string.bit_perfect_explainer), when {
                !bitPerfectEnabled -> null
                blockReason != null -> directUsbBlockReasonText(blockReason)
                softwareVolume != null && bitPerfectStatus.driver == BitPerfectDriver.USB_DIRECT.label ->
                    stringResource(R.string.usb_volume_software_inexact)
                bitPerfectStatus.dacOutputVerified || bitPerfectStatus.exclusiveOutputVerified ||
                    bitPerfectStatus.androidMixerOutputVerified ->
                    bitPerfectSubtitle(bitPerfectMode, bitPerfectStatus)
                bitPerfectStatus.fallbackReason != null ->
                    bitPerfectSubtitle(bitPerfectMode, bitPerfectStatus)
                outputStatus.deviceName.isNotBlank() ->
                    "${stringResource(R.string.bit_perfect_standard_output)} · ${outputStatus.deviceName}"
                else -> bitPerfectSubtitle(bitPerfectMode, bitPerfectStatus)
            }),
            checked = bitPerfectEnabled,
            trailing = {
                IosSwitch(
                    checked = bitPerfectEnabled,
                    onCheckedChange = AppSettings::setBitPerfectEnabled,
                )
            },
            onClick = { AppSettings.setBitPerfectEnabled(!bitPerfectEnabled) },
        )
    }
}

/**
 * Hands the device's own effect panel this app's audio session.
 *
 * Shared with [EqualizerScreen], which offers the same escape hatch a second
 * time next to the equaliser it might be an alternative to.
 */
internal fun openEqualizer(context: Context, sessionId: Int) {
    val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, context.getString(R.string.no_equalizer), Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun LiveAudioFidelitySettingsCard(
    reduceAnimation: Boolean,
    onOpenPipeline: () -> Unit,
    compact: Boolean = false,
) {
    val live = rememberLiveAudioFidelity()
    val context = LocalContext.current
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val assessment = live.assessment
    val isBluePath = assessment.outputLabel in BLUE_PATH_LABELS
    val accent = when {
        assessment.verification == AudioFidelity.Verification.VERIFIED ->
            if (darkTheme) Color(0xFF84D9AE) else Color(0xFF0B7A4B)
        assessment.outputLabel == AudioFidelity.LABEL_BLUETOOTH ->
            if (darkTheme) Color(0xFF9DB4FF) else Color(0xFF3B5CCC)
        assessment.verification == AudioFidelity.Verification.MODIFIED ->
            if (darkTheme) Color(0xFFFFB86B) else Color(0xFF9A4D00)
        isBluePath ->
            if (darkTheme) Color(0xFF74C7FF) else Color(0xFF0E63B8)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val warnAccent = if (darkTheme) Color(0xFFFFB86B) else Color(0xFF9A4D00)
    val trackRing = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val animatedTarget by animateFloatAsState(
        targetValue = assessment.score.toFloat(),
        animationSpec = tween(durationMillis = 500),
        label = "settingsFidelityScore",
    )
    val animatedScore = if (reduceAnimation) assessment.score.toFloat() else animatedTarget
    val blockReason = live.blockReason
    if (compact) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(onClick = onOpenPipeline)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (live.hasActiveTrack) {
                Box(
                    modifier = Modifier
                        .widthIn(min = 34.dp)
                        .background(accent.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .border(0.5.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = animatedScore.roundToInt().toString(),
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.W700,
                        ),
                        color = accent,
                    )
                }
                Text(
                    text = blockReason?.let { directUsbBlockReasonText(it) }
                        ?: live.formatLine
                        ?: "${assessment.outputLabel} · ${assessment.grade}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = if (blockReason != null) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (blockReason != null) warnAccent else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Icon(
                    imageVector = SfIcons.GraphicEq,
                    contentDescription = null,
                    tint = if (blockReason != null) warnAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = blockReason?.let { directUsbBlockReasonText(it) }
                        ?: "${stringResource(R.string.live_audio_fidelity_title)} · ${stringResource(R.string.live_audio_fidelity_idle)}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = if (blockReason != null) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (blockReason != null) warnAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(R.string.live_audio_fidelity_tap_details),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp),
            )
        }
        return
    }
    val fixLabel = when (blockReason) {
        DirectUsbBlockReason.DOLBY_ATMOS -> stringResource(R.string.turn_off_dolby_atmos)
        DirectUsbBlockReason.PERMISSION_NEEDED -> stringResource(R.string.grant_usb_access)
        DirectUsbBlockReason.VOLUME_APPROVAL_NEEDED -> stringResource(R.string.usb_allow_fixed_volume_action)
        DirectUsbBlockReason.UNSUPPORTED_FORMAT ->
            if (!live.convertForLimitedDac) stringResource(R.string.bit_perfect_action_match_dac_rate) else null
        DirectUsbBlockReason.TEMPORARY_HOLD ->
            if (live.bitPerfectMode == BitPerfectMode.USB_DIRECT) {
                stringResource(R.string.bit_perfect_action_retry_direct_usb)
            } else {
                null
            }
        else -> null
    }
    val onFix: (() -> Unit)? = when (blockReason) {
        DirectUsbBlockReason.DOLBY_ATMOS -> ({ AppSettings.setDolbyAtmos(false) })
        DirectUsbBlockReason.PERMISSION_NEEDED -> ({ UsbDirectDevices.requestPermission(context, force = true) })
        DirectUsbBlockReason.VOLUME_APPROVAL_NEEDED -> ({ BitPerfectOutput.requestCurrentFixedVolumeApproval(context) })
        DirectUsbBlockReason.UNSUPPORTED_FORMAT ->
            if (!live.convertForLimitedDac) ({ BitPerfectOutput.enableFormatMatching(context) }) else null
        DirectUsbBlockReason.TEMPORARY_HOLD ->
            if (live.bitPerfectMode == BitPerfectMode.USB_DIRECT) ({ BitPerfectOutput.retryDirectUsb(context) }) else null
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenPipeline)
            .padding(horizontal = 16.dp, vertical = if (live.hasActiveTrack) 12.dp else 10.dp),
    ) {
        if (live.hasActiveTrack) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(54.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        val stroke = 4.dp.toPx()
                        val inset = stroke / 2f
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        val topLeft = Offset(inset, inset)
                        drawArc(
                            color = trackRing,
                            startAngle = 135f,
                            sweepAngle = 270f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        val sweep = 270f * (animatedScore / 100f).coerceIn(0f, 1f)
                        if (sweep > 0f) {
                            drawArc(
                                color = accent,
                                startAngle = 135f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round),
                            )
                        }
                    }
                    Text(
                        text = animatedScore.roundToInt().toString(),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.W700,
                        ),
                        color = accent,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .background(accent.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                                .border(0.5.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = assessment.outputLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = accent,
                            )
                        }
                        Text(
                            text = assessment.grade,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    live.formatLine?.let { line ->
                        Text(
                            text = line,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = stringResource(R.string.live_audio_fidelity_tap_details),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = SfIcons.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.live_audio_fidelity_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.live_audio_fidelity_idle),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = stringResource(R.string.live_audio_fidelity_tap_details),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (blockReason != null) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(warnAccent.copy(alpha = if (darkTheme) 0.12f else 0.10f), RoundedCornerShape(10.dp))
                    .border(0.5.dp, warnAccent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .then(
                        if (onFix != null) {
                            Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onFix)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = directUsbBlockReasonText(blockReason),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = warnAccent,
                )
                if (fixLabel != null && onFix != null) {
                    Text(
                        text = fixLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

/**
 * A setting the bit-perfect output bypasses, faded and closed to touch while
 * that output is ready. With the mode on but its DAC unplugged the setting
 * works, and looks it.
 *
 * Only the touches that would change something are taken, so the page still
 * scrolls when a swipe starts on one of these rows: the press and the
 * release (no ripple, no click, no switch flip) and a sideways drag (no
 * slider). A vertical drag is left alone, and the list's scrolling still
 * starts from a press that was taken, so it scrolls as from any other row.
 */
@Composable
internal fun BypassedByBitPerfect(bypassed: Boolean, content: @Composable () -> Unit) {
    val alpha by animateFloatAsState(if (bypassed) 0.38f else 1f, label = "bypassed")
    // A Column, not a Box: a row can be several stacked pieces (a title row
    // and its control), and a Box would draw them over one another.
    Column(
        Modifier
            .alpha(alpha)
            .then(
                if (bypassed) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                            var sideways: Boolean? = null
                            var travel = Offset.Zero
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { change ->
                                    when {
                                        change.changedToUpIgnoreConsumed() -> change.consume()
                                        change.positionChanged() -> {
                                            travel += change.positionChange()
                                            if (sideways == null && travel.getDistance() > viewConfiguration.touchSlop / 2) {
                                                sideways = abs(travel.x) > abs(travel.y)
                                            }
                                            if (sideways == true) change.consume()
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        content()
    }
}

/**
 * What the exclusive output is doing now, rather than what was asked of it:
 * a mode can be on while the playing track still goes through the mixer.
 */
@Composable
internal fun bitPerfectSubtitle(mode: BitPerfectMode, status: BitPerfectOutput.Status): String {
    val dsdMode = status.verification?.dsdMode?.takeIf { status.active && it != DsdTransportMode.NONE }
    return when {
        mode == BitPerfectMode.OFF || !mode.isSupported -> mode.description()
        dsdMode != null -> {
            val dsdShort = UsbdacTelemetry.dsdRateShortLabel(status.verification?.dsdBitRate ?: status.sourceRateHz)
            val prefix = if (dsdMode == DsdTransportMode.NATIVE_DSD) "Native $dsdShort" else "DoP $dsdShort"
            "${status.deviceName.orEmpty()} · $prefix"
        }
        status.active && status.dacLimited -> stringResource(
            R.string.bit_perfect_status_dac_limited,
            status.deviceName.orEmpty(),
            "%.1f".format(status.sampleRateHz / 1000.0),
            status.outputBits,
        )
        status.active && !status.exact -> stringResource(
            if (mode == BitPerfectMode.USB_ANDROID) R.string.bit_perfect_status_usb_pcm_changed
            else R.string.bit_perfect_status_inexact,
            status.deviceName.orEmpty(),
        )
        status.active && status.wireIsFloat ->
            "${status.deviceName.orEmpty()} · ${"%.1f".format(status.sampleRateHz / 1000.0)} kHz · Float32"
        status.active -> stringResource(
            R.string.bit_perfect_status_active,
            status.deviceName.orEmpty(),
            "%.1f".format(status.sampleRateHz / 1000.0),
            status.outputBits,
        )
        mode == BitPerfectMode.USB_ANDROID && status.fallbackReason == BitPerfectOutput.NO_ANDROID_MIXER_PROFILE ->
            stringResource(R.string.bit_perfect_usb_no_profiles)
        mode == BitPerfectMode.USB_ANDROID && status.fallbackReason == BitPerfectOutput.ANDROID_MIXER_FORMAT_MISMATCH ->
            stringResource(R.string.bit_perfect_usb_format_mismatch)
        mode == BitPerfectMode.USB_ANDROID && status.fallbackReason == BitPerfectOutput.ANDROID_MIXER_REJECTED ->
            stringResource(R.string.bit_perfect_usb_request_failed)
        status.fallbackReason == "exclusive_unavailable" ||
            status.fallbackReason == BitPerfectOutput.DIRECT_ROUTED_TO_MIXER ->
            stringResource(R.string.bit_perfect_standard_output)
        status.fallbackReason != null -> stringResource(R.string.bit_perfect_status_unavailable, status.fallbackReason)
        mode == BitPerfectMode.USB_ANDROID -> stringResource(R.string.bit_perfect_status_usb_waiting)
        else -> stringResource(R.string.bit_perfect_status_waiting)
    }
}
