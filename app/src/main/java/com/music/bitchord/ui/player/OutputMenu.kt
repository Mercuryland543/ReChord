package com.music.bitchord.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.headphones.SonyHeadphones
import com.music.bitchord.headphones.SonyHeadphonesLink.Phase
import com.music.bitchord.headphones.SonyHeadphonesLink.Problem
import com.music.bitchord.headphones.SonyHeadphonesLink.State
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Battery
import com.music.bitchord.headphones.SonyHeadphonesProtocol.NoiseMode
import com.music.bitchord.playback.audio.AudioFidelity
import com.music.bitchord.ui.components.CardShape
import com.music.bitchord.ui.components.GlassMenuSheet
import com.music.bitchord.ui.components.card
import com.music.bitchord.ui.components.iosMenuColors
import com.music.bitchord.ui.components.rememberLiveAudioFidelity
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.SfIcons
import dev.chrisbanes.haze.HazeState

private val TILE_GAP = 10.dp

/** The earbuds' levels for the player's capsule, while the earbuds are what is playing. */
@Composable
internal fun rememberSonyEarbuds(headphones: SonyHeadphones): EarbudsUi? {
    val state by headphones.state.collectAsStateWithLifecycle()
    val playing = PlayerPlatform.host.rememberAudioOutputs().firstOrNull { it.isActive }
    val known = state?.takeIf { it.left != null || it.right != null }
    if (known == null || playing?.kind != AudioOutputKind.BLUETOOTH) return null
    return EarbudsUi(
        left = known.left?.let { EarbudBatteryUi(it.percent, it.charging) },
        right = known.right?.let { EarbudBatteryUi(it.percent, it.charging) },
        description = stringResource(R.string.headphones_battery_description, known.left.label(), known.right.label()),
    )
}

private fun Battery?.label(): String = this?.let { "${it.percent}%" } ?: "–"

/**
 * Where the music comes out and how the earbuds treat the world outside: the
 * noise control and the batteries of a pair of WF-1000XM5, every output, the
 * volume, and the way into the audio pipeline.
 */
@Composable
internal fun OutputMenu(
    open: Boolean,
    headphones: SonyHeadphones,
    hazeState: HazeState,
    accountName: String?,
    onDismiss: () -> Unit,
    onOpenPipeline: () -> Unit,
) {
    GlassMenuSheet(
        item = Unit.takeIf { open },
        onDismiss = onDismiss,
        hazeState = hazeState,
        header = { MenuTitle(rememberAudioOutputTitle(accountName)) },
    ) {
        val outputs = PlayerPlatform.host.rememberAudioOutputs()
        val earbuds by headphones.state.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            // A watch comes and goes, and so does the app that was holding the earbuds.
            PlayerPlatform.host.refreshWatchOutput()
            headphones.retry()
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(TILE_GAP),
        ) {
            earbuds?.let { state ->
                if (state.phase == Phase.CONNECTED) {
                    NoiseTiles(state, onPick = headphones::setNoise)
                    BatteryCard(state)
                } else {
                    HeadphonesStatus(state.problem, onRetry = headphones::retry)
                }
            }
            OutputTiles(outputs, accountName)
            OutputVolumeBar(
                routeKey = outputs,
                ink = iosMenuColors().label,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CardShape)
                    .background(iosMenuColors().card)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
            PipelineTile(onOpenPipeline)
        }
    }
}

@Composable
private fun rememberAudioOutputTitle(accountName: String?): String {
    val watch by PlayerPlatform.host.watchOutput.collectAsStateWithLifecycle()
    val watchName = stringResource(R.string.output_watch)
    if (watch.active) return watch.name?.takeIf(String::isNotBlank) ?: watchName
    val playing = PlayerPlatform.host.rememberAudioOutputs().firstOrNull { it.isActive }
        ?: AudioOutputDevice(id = 0, name = "", kind = AudioOutputKind.PHONE)
    return outputLabel(playing, accountName)
}

@Composable
private fun NoiseTiles(state: State, onPick: (NoiseMode) -> Unit) {
    val haptics = rememberHaptics()
    // Lit as soon as it is asked for; it goes back by itself if the earbuds don't take it.
    val mode = state.changingTo ?: state.noise?.mode
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
    ) {
        NoiseMode.entries.forEach { choice ->
            NoiseTile(
                icon = when (choice) {
                    NoiseMode.CANCELLING -> SfIcons.NoiseCancelling
                    NoiseMode.AMBIENT -> SfIcons.AmbientSound
                    NoiseMode.OFF -> SfIcons.NoiseControlOff
                },
                label = stringResource(
                    when (choice) {
                        NoiseMode.CANCELLING -> R.string.headphones_noise_cancelling
                        NoiseMode.AMBIENT -> R.string.headphones_ambient
                        NoiseMode.OFF -> R.string.off
                    },
                ),
                active = choice == mode,
                enabled = state.changingTo == null,
                onClick = {
                    haptics.play(Haptic.Select)
                    onPick(choice)
                },
            )
        }
    }
    if (state.changeFailed) {
        Text(
            text = stringResource(R.string.headphones_change_failed),
            color = iosMenuColors().secondaryLabel,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

/** Lit the way iOS lights a control that is on: the pane turns solid and its ink flips. */
@Composable
private fun RowScope.NoiseTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = iosMenuColors()
    val ink = if (active) colors.fill else colors.label
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .heightIn(min = 92.dp)
            .menuTile(active = active, enabled = enabled && !active, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(28.dp))
        Text(
            text = label,
            color = ink,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Modifier.menuTile(active: Boolean, enabled: Boolean, role: Role, onClick: () -> Unit): Modifier {
    val colors = iosMenuColors()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    return clip(CardShape)
        .background(if (active) colors.label.copy(alpha = 0.92f) else colors.card)
        .background(if (pressed) colors.pressed else Color.Transparent)
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
        .semantics { if (role == Role.RadioButton) selected = active }
}

@Composable
private fun BatteryCard(state: State) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(iosMenuColors().card)
            .padding(horizontal = 6.dp, vertical = 12.dp),
    ) {
        BatteryLevel(SfIcons.EarbudLeft, stringResource(R.string.headphones_left), state.left)
        BatteryLevel(SfIcons.EarbudRight, stringResource(R.string.headphones_right), state.right)
        BatteryLevel(SfIcons.EarbudsCase, stringResource(R.string.headphones_case), state.case)
    }
}

@Composable
private fun RowScope.BatteryLevel(icon: ImageVector, label: String, battery: Battery?) {
    val colors = iosMenuColors()
    Row(
        Modifier.weight(1f).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.secondaryLabel, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                text = battery.label(),
                color = when {
                    battery?.charging == true -> if (colors.dark) Color(0xFF30D158) else Color(0xFF1E8E3E)
                    battery != null && battery.percent <= 20 -> if (colors.dark) Color(0xFFFF6961) else Color(0xFFC62828)
                    else -> colors.label
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                text = label,
                color = colors.secondaryLabel,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** What stands where the noise control would be until the earbuds answer. */
@Composable
private fun HeadphonesStatus(problem: Problem?, onRetry: () -> Unit) {
    val colors = iosMenuColors()
    Row(
        Modifier
            .fillMaxWidth()
            .menuTile(active = false, enabled = problem != null, role = Role.Button, onClick = onRetry)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (problem == null) SfIcons.Earbuds else SfIcons.Cached,
            contentDescription = null,
            tint = colors.label,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(
                when (problem) {
                    null -> R.string.headphones_connecting
                    Problem.NO_PERMISSION -> R.string.headphones_permission
                    Problem.BLUETOOTH_OFF, Problem.NOT_PAIRED, Problem.UNREACHABLE -> R.string.headphones_busy
                },
            ),
            color = colors.label,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

private class OutputChoice(
    val icon: ImageVector,
    val label: String,
    val active: Boolean,
    val onSelect: () -> Unit,
)

/** Every output two to a line, an odd last one taking the whole of its own. */
@Composable
private fun OutputTiles(outputs: List<AudioOutputDevice>, accountName: String?) {
    val haptics = rememberHaptics()
    val host = PlayerPlatform.host
    val watch by host.watchOutput.collectAsStateWithLifecycle()
    val choices = outputs.map { device ->
        OutputChoice(outputIcon(device), outputLabel(device, accountName), device.isActive) {
            host.selectAudioOutput(device.id)
        }
    }.toMutableList()
    if (watch.available || watch.active) {
        val name = watch.name?.takeIf(String::isNotBlank) ?: stringResource(R.string.output_watch)
        choices += OutputChoice(SfIcons.Watch, name, watch.active, host::selectWatchOutput)
    }
    choices.chunked(2).forEach { line ->
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
        ) {
            line.forEach { choice ->
                OutputTile(choice) {
                    haptics.play(Haptic.Select)
                    choice.onSelect()
                }
            }
        }
    }
}

private fun outputIcon(device: AudioOutputDevice): ImageVector = when {
    device.kind == AudioOutputKind.PHONE -> SfIcons.Phone
    device.kind == AudioOutputKind.BLUETOOTH && device.form == BluetoothForm.BUDS -> SfIcons.Earbuds
    device.kind == AudioOutputKind.BLUETOOTH && device.form == BluetoothForm.HEADPHONES -> SfIcons.Bluetooth
    else -> audioOutputIcon(device)
}

@Composable
private fun RowScope.OutputTile(choice: OutputChoice, onClick: () -> Unit) {
    val colors = iosMenuColors()
    val ink = if (choice.active) colors.fill else colors.label
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .menuTile(choice.active, enabled = !choice.active, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(choice.icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
            Spacer(Modifier.weight(1f))
            if (choice.active) {
                Icon(SfIcons.Check, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = choice.label,
            color = ink,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (choice.active) {
            Text(
                text = stringResource(R.string.output_playing_here),
                color = ink.copy(alpha = 0.7f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The way into the audio pipeline, with the score it opens on. */
@Composable
private fun PipelineTile(onClick: () -> Unit) {
    val colors = iosMenuColors()
    val haptics = rememberHaptics()
    val live = rememberLiveAudioFidelity()
    val format by PlayerPlatform.host.outputFormat.collectAsStateWithLifecycle()
    val assessment = live.assessment.takeIf { live.hasActiveTrack }
    Row(
        Modifier
            .fillMaxWidth()
            .menuTile(active = false, enabled = true, role = Role.Button) {
                haptics.play(Haptic.Tap)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FidelityGauge(assessment)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.audio_pipeline),
                color = colors.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = assessment?.let { "Fidelity ${it.score}/100 · ${it.grade}" }
                    ?: stringResource(R.string.live_audio_fidelity_idle),
                color = colors.label.copy(alpha = 0.85f),
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (format.summary.isNotBlank()) {
                Text(
                    text = format.summary,
                    color = colors.secondaryLabel,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(SfIcons.ChevronRight, contentDescription = null, tint = colors.secondaryLabel, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FidelityGauge(assessment: AudioFidelity.Assessment?) {
    val colors = iosMenuColors()
    val score = assessment?.score ?: 0
    // The pipeline's own pastels, which only read on dark glass.
    val ink = when {
        assessment == null || !colors.dark -> colors.label
        assessment.verification == AudioFidelity.Verification.VERIFIED -> Color(0xFF84D9AE)
        assessment.outputLabel == AudioFidelity.LABEL_BLUETOOTH -> Color(0xFF9DB4FF)
        assessment.verification == AudioFidelity.Verification.MODIFIED -> Color(0xFFFFB86B)
        else -> colors.label
    }
    Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            val corner = Offset(stroke.width / 2, stroke.width / 2)
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(colors.separator, 135f, 270f, useCenter = false, topLeft = corner, size = arc, style = stroke)
            if (score > 0) {
                drawArc(ink, 135f, 270f * score / 100f, useCenter = false, topLeft = corner, size = arc, style = stroke)
            }
        }
        Text(
            text = if (assessment == null) "–" else score.toString(),
            color = ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
