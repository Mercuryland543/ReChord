package com.music.bitchord.ui.screens

import android.text.format.Formatter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.music.bitchord.R
import com.music.bitchord.data.canvas.CanvasLibrary
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.theme.AccentRed
import kotlinx.coroutines.launch

/** How much the saved animated covers take up, and the only way to remove them. */
@Composable
internal fun SavedCoversRow(title: String, usage: CanvasLibrary.Usage) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    SettingsRow(
        icon = SfIcons.AutoAwesome,
        title = title,
        subtitle = stringResource(
            R.string.saved_animated_covers_subtitle,
            usage.clips,
            Formatter.formatShortFileSize(context, usage.bytes),
        ),
        onClick = { confirming = true },
    )
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(title) },
            text = { Text(stringResource(R.string.saved_animated_covers_delete_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        scope.launch { CanvasLibrary.deleteAll() }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = AccentRed),
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirming = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
