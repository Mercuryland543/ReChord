package com.music.bitchord.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.AppDiagnostics
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.LocalPlayHistory
import com.music.bitchord.data.backup.AutoBackup
import com.music.bitchord.data.backup.ReplaySync
import com.music.bitchord.data.queue.RecentQueues
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.Backup
import com.music.bitchord.data.stats.ListeningRecorder
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.TimeOfDayTasteStore
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.audio.bitperfect.BitPerfectOutput
import com.music.bitchord.ui.theme.AccentRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What Settings can be asking before it does something. One at a time. */
internal enum class SettingsConfirm {
    LOCAL_FOLDERS,
    CLEAR_LIBRARY,
    CLEAR_SONG_CACHE,
    RESET_DAC,
    IMPORT,
    RESTORE_FOLDER,
    RESET_STATS,
    PERFORMANCE_WARNING,
    PERFORMANCE_ENABLE,
}

/** The system screens Settings opens and waits for. */
@Immutable
internal class SettingsLaunchers(
    val exportData: () -> Unit,
    val importData: () -> Unit,
    val exportLog: () -> Unit,
    val battery: (Intent) -> Unit,
    val chooseBackupFolder: () -> Unit,
    val chooseCloudFile: () -> Unit,
    val restoreFromFolder: () -> Unit,
)

/**
 * What the pages of Settings are in the middle of: the question on screen, and
 * how the last export or import went.
 *
 * Those are shown on the row that did it rather than as a toast: a backup is
 * the one action here whose outcome nobody can check by looking at the app
 * afterwards. Held per direction, or an import's result reports itself under
 * the word "Export".
 */
@Stable
internal class SettingsTasks(
    confirmState: MutableState<SettingsConfirm?>,
    dacAttachedState: State<Boolean>,
    leadInState: State<Int?>,
) {
    var confirm by confirmState
    var exportStatus by mutableStateOf<String?>(null)
    var importStatus by mutableStateOf<String?>(null)
    var folderStatus by mutableStateOf<String?>(null)
    var cloudStatus by mutableStateOf<String?>(null)
    var restoreStatus by mutableStateOf<String?>(null)

    /** The copy in the backup folder that [SettingsConfirm.RESTORE_FOLDER] asks about. */
    var found by mutableStateOf<AutoBackup.Found?>(null)
    var resetStatsStatus by mutableStateOf<String?>(null)

    val dacAttached by dacAttachedState

    /** The silence sent before a song, or null where the DAC in use doesn't take one. */
    val leadIn by leadInState

    lateinit var launchers: SettingsLaunchers
}

@Composable
internal fun rememberSettingsTasks(): SettingsTasks {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val confirm = rememberSaveable { mutableStateOf<SettingsConfirm?>(null) }
    val dacAttached = BitPerfectOutput.dacAttached.collectAsStateWithLifecycle()
    val leadIn = BitPerfectOutput.leadInChoice.collectAsStateWithLifecycle()
    val tasks = remember { SettingsTasks(confirm, dacAttached, leadIn) }
    LaunchedEffect(Unit) { BitPerfectOutput.refreshDacAttached(context) }
    // An unplug closes the question for good: it must not come back with the next DAC.
    LaunchedEffect(tasks.dacAttached) {
        if (!tasks.dacAttached && tasks.confirm == SettingsConfirm.RESET_DAC) tasks.confirm = null
    }

    val battery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        tasks.confirm = SettingsConfirm.PERFORMANCE_ENABLE
    }
    // Both halves of the backup go through the system document picker rather
    // than a path of this app's own choosing. That is what puts the file
    // somewhere the user can actually find it, and it means neither direction
    // needs a storage permission: the grant arrives with the document.
    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { target ->
        if (target != null) scope.launch { tasks.exportStatus = exportBackup(context, target) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { source ->
        if (source != null) scope.launch { tasks.importStatus = importBackup(context, source) }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) scope.launch {
            tasks.folderStatus = null
            runCatching { AutoBackup.useFolder(context, tree) }
                .onSuccess { found -> if (found != null) tasks.askToRestore(found) }
                .onFailure { tasks.folderStatus = context.backupFailed(it) }
        }
    }
    val cloud = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { target ->
        if (target != null) scope.launch {
            tasks.cloudStatus = runCatching { AutoBackup.useCloudFile(context, target) }
                .exceptionOrNull()?.let(context::backupFailed)
        }
    }
    val log = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { target ->
        if (target != null) scope.launch { if (!writeDiagnosticLog(context, target)) reportLogError(context) }
    }
    tasks.launchers = remember(export, import, log, battery, folder, cloud) {
        SettingsLaunchers(
            exportData = { export.launch(Backup.suggestedName()) },
            importData = { import.launch(arrayOf("application/json", "text/plain", "*/*")) },
            exportLog = {
                runCatching { log.launch("rechord-diagnostics.txt") }.onFailure { reportLogError(context) }
            },
            battery = battery::launch,
            chooseBackupFolder = { folder.launch(null) },
            chooseCloudFile = { cloud.launch("${Backup.NAME_PREFIX}auto.zip") },
            restoreFromFolder = {
                scope.launch {
                    runCatching { AutoBackup.newestInFolder(context) }
                        .onSuccess { found ->
                            if (found != null) tasks.askToRestore(found)
                            else tasks.restoreStatus = context.getString(R.string.auto_backup_restore_none)
                        }
                        .onFailure { tasks.restoreStatus = context.backupFailed(it) }
                }
            },
        )
    }
    return tasks
}

private fun SettingsTasks.askToRestore(copy: AutoBackup.Found) {
    found = copy
    confirm = SettingsConfirm.RESTORE_FOLDER
}

private fun Context.backupFailed(error: Throwable): String =
    getString(R.string.auto_backup_failed, error.message ?: getString(R.string.unknown_error))

private suspend fun restoreFound(context: Context, found: AutoBackup.Found): String =
    AutoBackup.restore(context, found).fold(
        onSuccess = { context.getString(R.string.auto_backup_restored) },
        onFailure = {
            context.getString(R.string.import_failed, it.message ?: context.getString(R.string.unknown_error))
        },
    )

private suspend fun exportBackup(context: Context, target: Uri): String =
    Backup.exportTo(context, target).fold(
        onSuccess = { months -> context.getString(R.string.export_succeeded, context.countOfMonths(months)) },
        onFailure = {
            context.getString(R.string.export_failed, it.message ?: context.getString(R.string.unknown_error))
        },
    )

private suspend fun importBackup(context: Context, source: Uri): String =
    Backup.importFrom(context, source).fold(
        onSuccess = {
            context.getString(R.string.import_succeeded, context.countOfMonths(it.months), it.from)
        },
        onFailure = {
            context.getString(R.string.import_failed, it.message ?: context.getString(R.string.unknown_error))
        },
    )

private suspend fun writeDiagnosticLog(context: Context, target: Uri): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        checkNotNull(context.contentResolver.openOutputStream(target, "wt")).bufferedWriter().use {
            it.write(AppDiagnostics.report(context))
        }
    }.isSuccess
}

private fun reportLogError(context: Context) =
    Toast.makeText(context, R.string.diagnostic_report_error, Toast.LENGTH_SHORT).show()

/** The question [tasks] is asking, if any. */
@Composable
internal fun SettingsDialogsHost(prefs: SettingsPrefs, tasks: SettingsTasks) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val close = { tasks.confirm = null }
    when (tasks.confirm) {
        null -> Unit
        SettingsConfirm.LOCAL_FOLDERS -> LocalFolderPickerDialog(
            initialMode = prefs.localMusicScanMode,
            initialFolders = prefs.localMusicFolders,
            initialExcludedFolders = prefs.localMusicExcludedFolders,
            onConfirm = { mode, folders, excluded ->
                close()
                AppSettings.setLocalMusicFolders(folders)
                AppSettings.setLocalMusicExcludedFolders(excluded)
                AppSettings.setLocalMusicScanMode(mode)
                LocalLibraryIndex.startScan(context, forceFull = false, restart = true)
            },
            onDismiss = close,
        )
        SettingsConfirm.CLEAR_LIBRARY -> SettingsQuestion(
            title = R.string.local_clear_library_confirm_title,
            text = R.string.local_clear_library_confirm_message,
            confirm = R.string.local_clear_library,
            destructive = true,
            onDismiss = close,
        ) { scope.launch { LocalLibraryIndex.clearLibrary(context) } }
        // Everything in the Cached songs folder goes with it, so say so first.
        SettingsConfirm.CLEAR_SONG_CACHE -> SettingsQuestion(
            title = R.string.clear_song_cache_title,
            text = R.string.clear_song_cache_warning,
            confirm = R.string.clear,
            onDismiss = close,
        ) {
            AudioCache.clear {
                Toast.makeText(context, R.string.song_cache_cleared, Toast.LENGTH_SHORT).show()
            }
        }
        SettingsConfirm.RESET_DAC -> SettingsQuestion(
            title = R.string.reset_dac_settings,
            text = R.string.reset_dac_settings_warning,
            confirm = R.string.reset_dac_settings_confirm,
            onDismiss = close,
        ) { BitPerfectOutput.resetSavedDacSettings(context) }
        // Asked before the picker opens rather than after a file is chosen: what
        // is being confirmed is that this device's own history is about to be
        // thrown away, and that is true whichever file gets picked.
        SettingsConfirm.IMPORT -> SettingsQuestion(
            title = R.string.import_backup_title,
            text = R.string.import_backup_warning,
            confirm = R.string.choose_file,
            onDismiss = close,
            onConfirm = tasks.launchers.importData,
        )
        SettingsConfirm.RESTORE_FOLDER -> {
            val found = tasks.found
            // The question outlives the app being closed; what it was about doesn't.
            if (found == null) LaunchedEffect(Unit) { close() }
            else SettingsQuestion(
                title = R.string.auto_backup_restore_title,
                text = R.string.auto_backup_restore_text,
                confirm = R.string.drive_restore_action,
                dismiss = R.string.not_yet,
                onDismiss = close,
                content = { Text(stringResource(R.string.auto_backup_restore_text, backupTime(context, found.at))) },
            ) {
                scope.launch {
                    tasks.restoreStatus = context.getString(R.string.auto_backup_restoring)
                    tasks.restoreStatus = restoreFound(context, found)
                }
            }
        }
        SettingsConfirm.RESET_STATS -> ResetStatsQuestion(onDismiss = close) { includeLocal ->
            scope.launch {
                resetStats(context, includeLocal)
                tasks.resetStatsStatus = context.getString(R.string.reset_listening_stats_done)
            }
        }
        SettingsConfirm.PERFORMANCE_WARNING -> SettingsQuestion(
            title = R.string.high_performance_before_enabling,
            text = R.string.high_performance_battery_warning,
            confirm = R.string.open_battery_settings,
            onDismiss = close,
        ) {
            val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", context.packageName, null))
            tasks.launchers.battery(
                details.takeIf { it.resolveActivity(context.packageManager) != null }
                    ?: Intent(Settings.ACTION_SETTINGS),
            )
        }
        SettingsConfirm.PERFORMANCE_ENABLE -> SettingsQuestion(
            title = R.string.enable_high_performance_title,
            text = R.string.enable_high_performance_confirmation,
            confirm = R.string.enable,
            dismiss = R.string.not_yet,
            onDismiss = close,
        ) { AppSettings.setHighPerformanceMode(true) }
    }
}

private suspend fun resetStats(context: Context, includeLocal: Boolean) {
    ListeningRecorder.resetSession()
    ListeningStats.clearAll()
    withContext(Dispatchers.IO) {
        ReplaySync.clearSynced(context)
        TimeOfDayTasteStore.clear(context)
    }
    if (includeLocal) {
        LocalPlayHistory.clear()
        RecentQueues.clear()
    }
}

/** A question with two answers. [onDismiss] closes it, before [onConfirm] as well. */
@Composable
private fun SettingsQuestion(
    @StringRes title: Int,
    @StringRes text: Int,
    @StringRes confirm: Int,
    onDismiss: () -> Unit,
    @StringRes dismiss: Int = R.string.cancel,
    destructive: Boolean = false,
    content: @Composable () -> Unit = { Text(stringResource(text)) },
    onConfirm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surface,
        titleContentColor = scheme.onSurface,
        textContentColor = scheme.onSurfaceVariant,
        tonalElevation = 0.dp,
        title = { Text(stringResource(title)) },
        text = content,
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (destructive) AccentRed else scheme.onSurface,
                ),
            ) { Text(stringResource(confirm)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = scheme.onSurface),
            ) { Text(stringResource(dismiss)) }
        },
    )
}

@Composable
private fun ResetStatsQuestion(onDismiss: () -> Unit, onConfirm: (includeLocal: Boolean) -> Unit) {
    var includeLocal by remember { mutableStateOf(false) }
    SettingsQuestion(
        title = R.string.reset_listening_stats_title,
        text = R.string.reset_listening_stats_warning,
        confirm = R.string.reset_listening_stats_confirm,
        destructive = true,
        onDismiss = onDismiss,
        content = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.reset_listening_stats_warning))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { includeLocal = !includeLocal }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = includeLocal, onCheckedChange = { includeLocal = it })
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.reset_listening_stats_include_local),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
    ) { onConfirm(includeLocal) }
}
