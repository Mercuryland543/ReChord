package com.music.bitchord.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.headphones.SonyHeadphonesLink
import com.music.bitchord.headphones.SonyHeadphonesLink.Phase
import com.music.bitchord.headphones.SonyHeadphonesLink.Problem
import com.music.bitchord.headphones.SonyHeadphonesProtocol.Battery
import com.music.bitchord.headphones.SonyHeadphonesProtocol.NoiseMode
import com.music.bitchord.ui.icons.SfIcons

/** Opens the page that tries out controlling WF-1000XM5 earbuds. */
@Composable
internal fun SonyHeadphonesTestRow(title: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        icon = SfIcons.Bluetooth,
        title = title,
        subtitle = stringResource(R.string.sony_test_subtitle),
        onClick = { open = true },
    )
    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            SonyHeadphonesTestPage(onClose = { open = false })
        }
    }
}

@Composable
private fun SonyHeadphonesTestPage(onClose: () -> Unit) {
    val context = LocalContext.current
    val link = remember { SonyHeadphonesLink(context.applicationContext) }
    DisposableEffect(link) { onDispose(link::close) }
    val state by link.state.collectAsStateWithLifecycle()
    // Connecting without it fails with the message that says how to grant it.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { link.connect() }

    SonyHeadphonesTestContent(
        state = state,
        onConnect = {
            if (bluetoothAllowed(context)) link.connect() else ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
        },
        onNoise = link::setNoise,
        onRefresh = link::refreshBattery,
        onCopy = {
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText("WF-1000XM5", state.report.joinToString("\n")))
        },
        onClose = onClose,
    )
}

@Composable
internal fun SonyHeadphonesTestContent(
    state: SonyHeadphonesLink.State,
    onConnect: () -> Unit,
    onNoise: (NoiseMode) -> Unit,
    onRefresh: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        TextButton(
            onClick = onClose,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onBackground),
            modifier = Modifier.padding(start = 8.dp),
        ) { Text(stringResource(R.string.close)) }
        SettingsPageTitle(stringResource(R.string.sony_test_title))
        Status(state, onConnect)
        if (state.phase == Phase.CONNECTED) {
            Batteries(state, onRefresh)
            NoiseModes(state, onNoise)
        }
        if (state.report.isNotEmpty()) Report(state.report, onCopy)
    }
}

@Composable
private fun Status(state: SonyHeadphonesLink.State, onConnect: () -> Unit) {
    val heading = when (state.phase) {
        Phase.IDLE -> null
        Phase.CONNECTING -> R.string.sony_test_connecting
        Phase.CONNECTED -> R.string.sony_test_connected
        Phase.FAILED -> R.string.sony_test_failed
    }
    Column(Modifier.padding(horizontal = 20.dp)) {
        if (heading != null) {
            Text(
                stringResource(heading),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(6.dp))
        }
        val detail = when (state.phase) {
            Phase.IDLE -> R.string.sony_test_before
            Phase.FAILED -> state.problem?.message()
            else -> null
        }
        if (detail != null) {
            Text(
                stringResource(detail),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.phase == Phase.IDLE || state.phase == Phase.FAILED) {
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onConnect,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                val label = if (state.phase == Phase.IDLE) R.string.sony_test_connect else R.string.sony_test_again
                Text(stringResource(label))
            }
        }
    }
}

@Composable
private fun Batteries(state: SonyHeadphonesLink.State, onRefresh: () -> Unit) {
    SettingsGroup(header = stringResource(R.string.sony_test_battery)) {
        BatteryRow(R.string.sony_test_left, state.left, state.batteryRead)
        RowDivider(ROW_INSET)
        BatteryRow(R.string.sony_test_right, state.right, state.batteryRead)
        RowDivider(ROW_INSET)
        BatteryRow(R.string.sony_test_case, state.case, state.batteryRead)
        RowDivider(ROW_INSET)
        SettingsRow(title = stringResource(R.string.sony_test_refresh), onClick = onRefresh, trailing = {})
    }
}

@Composable
private fun BatteryRow(label: Int, battery: Battery?, read: Boolean) {
    val value = when {
        battery == null -> stringResource(if (read) R.string.sony_test_no_level else R.string.sony_test_reading)
        battery.charging -> stringResource(R.string.sony_test_charging, battery.percent)
        else -> stringResource(R.string.sony_test_percent, battery.percent)
    }
    SettingsRow(
        title = stringResource(label),
        trailing = {
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Composable
private fun NoiseModes(state: SonyHeadphonesLink.State, onNoise: (NoiseMode) -> Unit) {
    SettingsGroup(
        header = stringResource(R.string.sony_test_noise),
        footer = if (state.changeFailed) stringResource(R.string.sony_test_change_failed) else null,
    ) {
        NoiseMode.entries.forEachIndexed { index, mode ->
            if (index > 0) RowDivider(ROW_INSET)
            SettingsRow(
                title = stringResource(
                    when (mode) {
                        NoiseMode.CANCELLING -> R.string.sony_test_cancelling
                        NoiseMode.AMBIENT -> R.string.sony_test_ambient
                        NoiseMode.OFF -> R.string.sony_test_off
                    },
                ),
                enabled = !state.changing,
                onClick = { onNoise(mode) },
                trailing = {
                    if (state.noise?.mode == mode) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun Report(lines: List<String>, onCopy: () -> Unit) {
    SettingsGroup(header = stringResource(R.string.sony_test_report)) {
        SelectionContainer(Modifier.padding(ROW_INSET)) {
            Text(
                lines.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RowDivider(ROW_INSET)
        SettingsRow(title = stringResource(R.string.sony_test_copy), onClick = onCopy, trailing = {})
    }
}

private fun Problem.message(): Int = when (this) {
    Problem.NO_PERMISSION -> R.string.sony_test_problem_permission
    Problem.BLUETOOTH_OFF -> R.string.sony_test_problem_bluetooth
    Problem.NOT_PAIRED -> R.string.sony_test_problem_paired
    Problem.NOT_CONNECTED -> R.string.sony_test_problem_connected
    Problem.NO_SERVICE -> R.string.sony_test_problem_service
    Problem.REFUSED -> R.string.sony_test_problem_refused
    Problem.SILENT -> R.string.sony_test_problem_silent
    Problem.DROPPED -> R.string.sony_test_problem_dropped
}

private fun bluetoothAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED
