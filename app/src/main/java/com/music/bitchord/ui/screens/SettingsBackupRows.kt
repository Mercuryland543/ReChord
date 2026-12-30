package com.music.bitchord.ui.screens

import android.content.Context
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.backup.AutoBackup
import com.music.bitchord.data.canvas.CanvasLibrary
import com.music.bitchord.ui.icons.SfIcons

/** The copies the app makes by itself: where to, what goes in them, and how the last one went. */
@Composable
internal fun SettingsPageContext.AutoBackupRows(page: String) {
    val context = LocalContext.current
    val state by AutoBackup.settings.collectAsStateWithLifecycle()
    val progress by AutoBackup.progress.collectAsStateWithLifecycle()
    val clips by CanvasLibrary.usage.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, page, header = stringResource(R.string.auto_backup_header)) {
        switchRow(
            key = "auto_backup_folder",
            icon = SfIcons.Folder,
            title = stringResource(R.string.auto_backup_folder),
            explanation = explained(
                stringResource(R.string.auto_backup_folder_subtitle),
                tasks.folderStatus ?: state.folder?.let { stringResource(R.string.auto_backup_saving_to, state.folderName) },
            ),
            checked = state.folder != null,
            onChange = { on -> if (on) tasks.launchers.chooseBackupFolder() else AutoBackup.forgetFolder(context) },
            "backup", "restore", "folder", "automatic",
        )
        switchRow(
            key = "auto_backup_cloud",
            icon = SfIcons.CloudUpload,
            title = stringResource(R.string.auto_backup_cloud),
            explanation = explained(
                stringResource(R.string.auto_backup_cloud_subtitle),
                tasks.cloudStatus ?: state.cloud?.let { stringResource(R.string.auto_backup_saving_to, state.cloudName) },
            ),
            checked = state.cloud != null,
            onChange = { on -> if (on) tasks.launchers.chooseCloudFile() else AutoBackup.forgetCloudFile(context) },
            "backup", "drive", "cloud", "automatic",
        )
        if (state.folder != null) {
            switchRow(
                key = "auto_backup_covers",
                icon = SfIcons.PlayCircle,
                title = stringResource(R.string.auto_backup_covers),
                explanation = stringResource(
                    R.string.auto_backup_covers_subtitle,
                    Formatter.formatShortFileSize(context, clips.bytes),
                ),
                checked = state.withCovers,
                onChange = { AutoBackup.setWithCovers(context, it) },
                "backup", "canvas", "animated", "covers",
            )
        }
        if (state.on) {
            openRow(
                key = "auto_backup_now",
                icon = SfIcons.Upload,
                title = stringResource(R.string.auto_backup_now),
                explanation = when (val now = progress) {
                    AutoBackup.Progress.Saving -> stringResource(R.string.auto_backup_saving)
                    is AutoBackup.Progress.Covers -> stringResource(R.string.auto_backup_covers_progress, now.done, now.total)
                    AutoBackup.Progress.Idle -> explained(
                        if (state.lastAt == 0L) stringResource(R.string.auto_backup_never)
                        else stringResource(R.string.auto_backup_last, backupTime(context, state.lastAt)),
                        state.lastError?.let { stringResource(R.string.auto_backup_failed, it) },
                    )
                },
                "backup",
                enabled = progress == AutoBackup.Progress.Idle,
            ) { AutoBackup.saveNow(context) }
        }
        if (state.folder != null) {
            openRow(
                key = "auto_backup_restore",
                icon = SfIcons.FileDownload,
                title = stringResource(R.string.auto_backup_restore),
                explanation = explained(stringResource(R.string.auto_backup_restore_subtitle), tasks.restoreStatus),
                "backup", "restore",
                onClick = tasks.launchers.restoreFromFolder,
            )
        }
    }
}

/** When a copy was made, as the phone writes dates. */
internal fun backupTime(context: Context, at: Long): String = DateUtils.formatDateTime(
    context,
    at,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)
