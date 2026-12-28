package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.IosSwitch

/** What every page of Settings draws from: the values saved, the search, and what a row can ask for. */
internal class SettingsPageContext(
    val prefs: SettingsPrefs,
    val search: SettingsSearch,
    val actions: SettingsActions,
    val tasks: SettingsTasks,
    val windowWidth: Dp,
    /** The live quality card is held over the page rather than being its first row. */
    val fidelityPinned: Boolean,
)

/** Everything Settings opens outside itself. */
@Immutable
internal class SettingsActions(
    val onAccount: () -> Unit,
    val onEqualizer: () -> Unit,
    val onReplay: () -> Unit,
    val onDriveBackup: () -> Unit,
    val onLyricsSources: () -> Unit,
    val onTranslationLanguage: () -> Unit,
    val onSources: () -> Unit,
    val onSpotifyCanvas: () -> Unit,
    val onAppLanguage: () -> Unit,
    val onEditSignatureApi: () -> Unit,
    val onAudioPipeline: () -> Unit,
    val onConfirmJioSaavn: () -> Unit,
    val onOpenSection: (SettingsCategory) -> Unit,
    val onOpenChoice: (SettingsChoiceKind) -> Unit,
)

/**
 * A setting that is on or off. Its [title] and [explanation] are both searched,
 * along with [keywords]; [bypassed] fades it while Bit-Perfect output leaves it out.
 */
internal fun SettingsGroupScope.switchRow(
    key: String,
    icon: ImageVector,
    title: String,
    explanation: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    vararg keywords: String,
    enabled: Boolean = true,
    bypassed: Boolean = false,
    /** Drawn under the row, in its card: a picture of what it does. */
    preview: (@Composable () -> Unit)? = null,
) = row(title, explanation, *keywords, key = key) {
    BypassedByBitPerfect(bypassed) {
        SettingsRow(
            icon = icon,
            title = title,
            subtitle = explanation,
            enabled = enabled,
            trailing = { IosSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
            onClick = { onChange(!checked) },
            checked = checked,
        )
        preview?.invoke()
    }
}

/** A setting that opens something: a page, a dialog, another app. [value] is what it is set to now. */
internal fun SettingsGroupScope.openRow(
    key: String,
    icon: ImageVector,
    title: String,
    explanation: String,
    vararg keywords: String?,
    value: String? = null,
    enabled: Boolean = true,
    bypassed: Boolean = false,
    preview: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) = row(title, explanation, *keywords, key = key) {
    BypassedByBitPerfect(bypassed) {
        SettingsRow(
            icon = icon,
            title = title,
            subtitle = explanation,
            value = value,
            enabled = enabled,
            onClick = onClick,
        )
        preview?.invoke()
    }
}

/** A setting whose few options fit in its own card, side by side across it. */
internal fun SettingsGroupScope.optionsRow(
    key: String,
    icon: ImageVector,
    title: String,
    explanation: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    vararg keywords: String,
    bypassed: Boolean = false,
) = row(title, explanation, *options.toTypedArray(), *keywords, key = key) {
    BypassedByBitPerfect(bypassed) {
        SettingsRow(icon = icon, title = title, subtitle = explanation)
        SegmentedControl(
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
        )
    }
}

/** An explanation, and under it what is going on right now. */
internal fun explained(explanation: String, status: String?): String =
    if (status.isNullOrBlank()) explanation else "$explanation\n$status"
