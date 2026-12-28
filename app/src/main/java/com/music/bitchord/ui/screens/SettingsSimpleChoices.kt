package com.music.bitchord.ui.screens

import android.widget.ImageView
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.AppIcon
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.BitPerfectMode
import com.music.bitchord.data.settings.BuiltInDacMode
import com.music.bitchord.data.settings.LibraryScrollStyle
import com.music.bitchord.data.settings.LocalIgnoreArticles
import com.music.bitchord.data.settings.LocalLegacyScanMode
import com.music.bitchord.data.settings.LocalMusicLayout
import com.music.bitchord.data.settings.OutputPcmMode
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.WiredHiResDriver
import com.music.bitchord.playback.audio.bitperfect.BitPerfectOutput
import com.music.bitchord.playback.audio.bitperfect.DacMemory
import com.music.bitchord.ui.components.labelRes
import androidx.compose.ui.res.painterResource

/**
 * The choices that are a plain list of options, or a few more settings, with
 * nothing of the page around them to know about. [onChosen] leaves the page.
 */
@Composable
internal fun SettingsSimpleChoice(choice: SettingsChoiceKind, onChosen: () -> Unit) {
    when (choice) {
        SettingsChoiceKind.USB_DRIVER -> UsbDriverChoice(onChosen)
        SettingsChoiceKind.WIRED_HIRES -> WiredHiResChoice(onChosen)
        SettingsChoiceKind.BUILT_IN_DAC -> BuiltInDacChoice(onChosen)
        SettingsChoiceKind.OUTPUT_PRECISION -> {
            val selected by AppSettings.outputPcmMode.collectAsStateWithLifecycle()
            ChoiceGroup(
                options = OutputPcmMode.entries,
                selected = selected,
                label = { it.label },
                footer = stringResource(R.string.output_precision_subtitle),
            ) {
                AppSettings.setOutputPcmMode(it)
                onChosen()
            }
        }
        SettingsChoiceKind.LEAD_IN -> LeadInChoice(onChosen)
        SettingsChoiceKind.USB_TUNING -> UsbTuningPage()
        SettingsChoiceKind.REPLAY_GAIN -> ReplayGainPage()
        SettingsChoiceKind.PLAYER_THEME -> {
            val selected by AppSettings.playerTheme.collectAsStateWithLifecycle()
            ChoiceGroup(
                options = PlayerTheme.entries,
                selected = selected,
                label = { it.localizedLabel() },
                detail = { it.description() },
                footer = stringResource(R.string.player_theme_subtitle),
            ) {
                AppSettings.setPlayerTheme(it)
                onChosen()
            }
        }
        SettingsChoiceKind.APP_ICON -> AppIconChoice()
        SettingsChoiceKind.LOCAL_LAYOUT -> {
            val selected by AppSettings.localMusicLayout.collectAsStateWithLifecycle()
            ChoiceGroup(
                options = listOf(LocalMusicLayout.HUB, LocalMusicLayout.TABS),
                selected = selected,
                label = { it.localizedLabel() },
                footer = stringResource(R.string.local_music_layout_subtitle),
            ) {
                AppSettings.setLocalMusicLayout(it)
                onChosen()
            }
        }
        SettingsChoiceKind.SCROLL_STYLE -> {
            val selected by AppSettings.libraryScrollStyle.collectAsStateWithLifecycle()
            ChoiceGroup(
                options = listOf(LibraryScrollStyle.ALPHABET, LibraryScrollStyle.SCROLL_BAR),
                selected = selected,
                label = { it.localizedLabel() },
                footer = stringResource(R.string.library_scroll_style_subtitle),
            ) {
                AppSettings.setLibraryScrollStyle(it)
                onChosen()
            }
        }
        SettingsChoiceKind.IGNORE_ARTICLES -> {
            val selected by AppSettings.localIgnoreArticles.collectAsStateWithLifecycle()
            ChoiceGroup(
                options = listOf(LocalIgnoreArticles.OFF, LocalIgnoreArticles.THE, LocalIgnoreArticles.THE_A_AN),
                selected = selected,
                label = { it.localizedLabel() },
                footer = stringResource(R.string.local_ignore_articles_subtitle),
            ) {
                AppSettings.setLocalIgnoreArticles(it)
                onChosen()
            }
        }
        SettingsChoiceKind.LEGACY_SCAN -> {
            val selected by AppSettings.localLegacyScanMode.collectAsStateWithLifecycle()
            ChoiceGroup(
                options = listOf(LocalLegacyScanMode.AUTO, LocalLegacyScanMode.ENABLED, LocalLegacyScanMode.DISABLED),
                selected = selected,
                label = { it.localizedLabel() },
                footer = explained(
                    stringResource(R.string.local_legacy_scan_explainer),
                    legacyScanDetected(selected),
                ),
            ) {
                AppSettings.setLocalLegacyScanMode(it)
                onChosen()
            }
        }
        SettingsChoiceKind.MIN_DURATION -> {
            val selected by AppSettings.localMusicMinDurationSec.collectAsStateWithLifecycle()
            ChoiceGroup(
                options = (0..AppSettings.MAX_LOCAL_MIN_DURATION_SEC step AppSettings.LOCAL_MIN_DURATION_STEP_SEC)
                    .toList(),
                selected = selected,
                label = { minDurationLabel(it) },
                footer = stringResource(R.string.local_min_duration_subtitle),
            ) {
                AppSettings.setLocalMusicMinDurationSec(it)
                onChosen()
            }
        }
        else -> Unit
    }
}

@Composable
private fun UsbDriverChoice(onChosen: () -> Unit) {
    val context = LocalContext.current
    val selected by AppSettings.usbBitPerfectDriver.collectAsStateWithLifecycle()
    ChoiceGroup(
        options = listOf(BitPerfectMode.USB_ANDROID, BitPerfectMode.USB_DIRECT),
        selected = selected,
        label = { usbDriverLabel(it) },
        detail = { it.description() },
        footer = stringResource(R.string.usb_dac_driver_subtitle),
    ) {
        BitPerfectOutput.chooseUsbDriver(context, it)
        onChosen()
    }
}

@Composable
private fun WiredHiResChoice(onChosen: () -> Unit) {
    val selected by AppSettings.wiredHiResDriver.collectAsStateWithLifecycle()
    ChoiceGroup(
        options = listOfNotNull(
            WiredHiResDriver.AUTO,
            WiredHiResDriver.DIRECT_PCM.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q },
            WiredHiResDriver.STANDARD_AUDIO_TRACK,
        ),
        selected = selected,
        label = { wiredDriverLabel(it) },
        footer = stringResource(R.string.wired_hires_output_subtitle),
    ) {
        AppSettings.setWiredHiResDriver(it)
        onChosen()
    }
}

@Composable
private fun BuiltInDacChoice(onChosen: () -> Unit) {
    val context = LocalContext.current
    val prefs = rememberSettingsPrefs()
    val dacAttached by BitPerfectOutput.dacAttached.collectAsStateWithLifecycle()
    ChoiceGroup(
        options = listOf(BuiltInDacMode.AUTO, BuiltInDacMode.BUILT_IN_DAC, BuiltInDacMode.PHONE_SPEAKER),
        selected = prefs.builtInDacMode,
        label = { builtInDacLabel(it) },
        footer = builtInDacExplanation(prefs, dacAttached),
    ) {
        if (it != prefs.builtInDacMode) {
            AppSettings.setBuiltInDacMode(it)
            BitPerfectOutput.onBuiltInDacModeChanged(context)
        }
        onChosen()
    }
}

@Composable
private fun LeadInChoice(onChosen: () -> Unit) {
    val context = LocalContext.current
    val selected by BitPerfectOutput.leadInChoice.collectAsStateWithLifecycle()
    ChoiceGroup(
        options = DacMemory.LEAD_IN_CHOICES_MS.toList(),
        selected = selected,
        label = { leadInLabel(it ?: 0) },
        footer = stringResource(R.string.lead_in_silence_subtitle),
    ) {
        BitPerfectOutput.chooseLeadIn(context, it ?: 0)
        onChosen()
    }
}

/** The launcher icons, as they look there. A tap applies one at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppIconChoice() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(AppIcon.current(context)) }
    SettingsGroup(footer = stringResource(R.string.app_icon_subtitle), topSpacing = CARD_GAP) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(ROW_INSET),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon.entries.forEach { option ->
                AppIconOption(option, selected = option == current) {
                    if (current != option) {
                        current = option
                        AppIcon.apply(context, option)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIconOption(option: AppIcon, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .width(88.dp)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.background(primary.copy(alpha = 0.12f)).border(1.5.dp, primary.copy(alpha = 0.55f), shape)
                } else {
                    Modifier
                },
            )
            .selectable(selected = selected, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // A glass/neon foreground holds the finished icon in its own shape on the
        // central 72 of 108 dp: drawing natively at 96 dp inside a clipped 64 dp box
        // keeps full bitmap sharpness without downscaling then stretching 1.5x.
        val preview = option.previewRes
        if (preview == null) {
            AndroidView(
                factory = { ImageView(it) },
                update = { it.setImageResource(option.iconRes) },
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)),
            )
        } else {
            Box(Modifier.size(64.dp).clipToBounds(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(preview),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.requiredSize(96.dp),
                )
            }
        }
        Text(
            text = stringResource(option.labelRes),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
