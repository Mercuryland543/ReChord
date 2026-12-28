package com.music.bitchord.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.genres.LibraryGenres
import com.music.bitchord.data.genres.LibraryGenres.Phase
import com.music.bitchord.data.genres.LibraryGenresModel
import com.music.bitchord.data.genres.LibraryGenresModel.State
import com.music.bitchord.data.genres.MainGenre
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.theme.AccentRed

/** Rows shown at first, and added by each tap on Show more: the page is not a lazy list. */
private const val PAGE_ROWS = 40

private enum class GenreFilter(val label: Int) {
    REVIEW(R.string.genres_to_review),
    DECIDED(R.string.genres_decided),
    NOT_FOUND(R.string.genres_not_found),
    ;

    fun shows(row: LibraryGenres.Row): Boolean = when (this) {
        REVIEW -> row.state == State.REVIEW
        DECIDED -> row.state == State.APPLIED || row.state == State.DECLINED
        NOT_FOUND -> row.state == State.NOT_FOUND
    }
}

/**
 * The page that runs [LibraryGenres]: whether genres are grouped and checked,
 * and every proposal, to be accepted, refused or taken back.
 */
@Composable
internal fun SettingsGenresSection(search: SettingsSearch) {
    val overview by LibraryGenres.overview.collectAsStateWithLifecycle()
    val grouped by AppSettings.groupLocalGenres.collectAsStateWithLifecycle()

    SearchableSettingsGroup(search, stringResource(SettingsCategory.GENRES.title)) {
        val groupTitle = stringResource(R.string.genres_group_title)
        row(groupTitle, "genre", "library", "local") {
            SettingsRow(
                icon = Icons.Rounded.Category,
                title = groupTitle,
                subtitle = stringResource(R.string.genres_group_subtitle),
                checked = grouped,
                trailing = { IosSwitch(checked = grouped, onCheckedChange = AppSettings::setGroupLocalGenres) },
                onClick = { AppSettings.setGroupLocalGenres(!grouped) },
            )
        }
        val checkTitle = stringResource(R.string.genres_check_title)
        row(checkTitle, "genre", "library", "apple music") {
            SettingsRow(
                icon = SfIcons.LibraryMusic,
                title = checkTitle,
                subtitle = stringResource(R.string.genres_check_subtitle, LibraryGenresModel.DAILY_LIMIT),
                checked = overview.enabled,
                trailing = { IosSwitch(checked = overview.enabled, onCheckedChange = LibraryGenres::setEnabled) },
                onClick = { LibraryGenres.setEnabled(!overview.enabled) },
            )
        }
        if (overview.enabled) {
            val searchNowTitle = stringResource(R.string.covers_search_now)
            row(searchNowTitle, "genre") {
                SettingsRow(
                    icon = SfIcons.Cached,
                    title = searchNowTitle,
                    subtitle = phaseLabel(overview.phase),
                    enabled = overview.phase == Phase.SCHEDULED || overview.phase == Phase.RESTING,
                    onClick = LibraryGenres::searchNow,
                )
            }
        }
    }

    // The numbers and the list are about the library, not settings to be found.
    if (!search.inPage || overview.songs == 0) return

    SettingsGroup(header = stringResource(R.string.covers_your_library)) {
        FigureRow(R.string.genres_songs_with, outOf(overview.songsWithGenre, overview.songs))
        RowDivider(ROW_INSET)
        FigureRow(R.string.genres_checked, outOf(overview.itemsChecked, overview.items))
    }

    var filter by rememberSaveable { mutableStateOf(GenreFilter.REVIEW) }
    var shown by rememberSaveable(filter) { mutableIntStateOf(PAGE_ROWS) }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    val rows = remember(overview.rows, filter) { overview.rows.filter(filter::shows) }

    SettingsGroup(footer = stringResource(R.string.genres_tap_hint).takeIf { rows.isNotEmpty() }) {
        SegmentedControl(
            options = GenreFilter.entries.map { option ->
                "${stringResource(option.label)} ${overview.rows.count(option::shows)}"
            },
            selectedIndex = filter.ordinal,
            onSelect = { filter = GenreFilter.entries[it] },
            modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 10.dp),
        )
        if (rows.isEmpty()) SettingsRow(title = stringResource(R.string.covers_nothing_here), enabled = false)
        if (rows.isNotEmpty()) BulkRows(filter, rows)
        rows.take(shown).forEachIndexed { index, row ->
            if (index > 0) RowDivider(ROW_INSET)
            GenreRow(row, onClick = { openKey = row.key })
        }
        if (rows.size > shown) {
            RowDivider(ROW_INSET)
            DestructiveRow(label = stringResource(R.string.covers_show_more), onClick = { shown += PAGE_ROWS })
        }
    }

    overview.rows.firstOrNull { it.key == openKey }?.let { row ->
        GenreDialog(row, onDismiss = { openKey = null })
    }
}

/** What can be done to every row of [filter] at once. */
@Composable
private fun BulkRows(filter: GenreFilter, rows: List<LibraryGenres.Row>) {
    when (filter) {
        GenreFilter.REVIEW -> {
            val missing = rows.count { it.lacksGenre }
            if (missing in 1..<rows.size) {
                DestructiveRow(
                    label = stringResource(R.string.genres_apply_missing, missing),
                    onClick = { LibraryGenres.applyAll(onlyMissing = true) },
                )
                RowDivider(ROW_INSET)
            }
            DestructiveRow(
                label = stringResource(R.string.genres_apply_all, rows.size),
                onClick = { LibraryGenres.applyAll(onlyMissing = false) },
            )
            RowDivider(ROW_INSET)
        }
        GenreFilter.DECIDED -> if (rows.any { it.state == State.APPLIED }) {
            var confirming by rememberSaveable { mutableStateOf(false) }
            DestructiveRow(label = stringResource(R.string.genres_undo_last), onClick = LibraryGenres::undoLast)
            RowDivider(ROW_INSET)
            DestructiveRow(label = stringResource(R.string.genres_undo_all), onClick = { confirming = true })
            RowDivider(ROW_INSET)
            if (confirming) UndoAllDialog(onDismiss = { confirming = false })
        }
        GenreFilter.NOT_FOUND -> Unit
    }
}

@Composable
private fun UndoAllDialog(onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.genres_undo_all)) },
    text = { Text(stringResource(R.string.genres_undo_all_warning)) },
    confirmButton = {
        TextButton(
            onClick = {
                onDismiss()
                LibraryGenres.undoAll()
            },
            colors = ButtonDefaults.textButtonColors(contentColor = AccentRed),
        ) { Text(stringResource(R.string.genres_undo_all)) }
    },
    dismissButton = { CancelButton(onDismiss) },
)

@Composable
private fun CancelButton(onClick: () -> Unit) = TextButton(
    onClick = onClick,
    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
) { Text(stringResource(R.string.cancel)) }

@Composable
private fun GenreRow(row: LibraryGenres.Row, onClick: () -> Unit) {
    val songs = pluralStringResource(R.plurals.song_count_plural, row.songs, row.songs)
    val change = when (row.state) {
        State.DECLINED -> "${before(row)} · ${stringResource(R.string.genres_kept)}"
        State.NOT_FOUND -> before(row)
        else -> stringResource(R.string.genres_change, before(row), named(row))
    }
    SettingsRow(
        title = row.title,
        subtitle = listOf(row.artist, songs).filter(String::isNotBlank).joinToString(" · ") + "\n" + change,
        onClick = onClick,
    )
}

/** Every way out for one row: the proposal, what was there, or any genre of the list. */
@Composable
private fun GenreDialog(row: LibraryGenres.Row, onDismiss: () -> Unit) {
    fun choose(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.title, maxLines = 2) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val proposed = row.after?.takeIf { row.state == State.REVIEW }
                if (proposed != null) {
                    // Apple Music's own wording is kept, for the detail and in case the list changes.
                    val name = row.detail ?: proposed.label
                    Option(stringResource(R.string.genres_use, named(row)), strong = true, onClick = choose { LibraryGenres.apply(row.key, name) })
                    Option(stringResource(R.string.genres_keep, before(row)), strong = true, onClick = choose { LibraryGenres.decline(row.key) })
                }
                if (row.state == State.APPLIED || row.state == State.DECLINED) {
                    Option(stringResource(R.string.genres_undo), strong = true, onClick = choose { LibraryGenres.undo(row.key) })
                }
                Text(
                    text = stringResource(R.string.genres_choose),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                MainGenre.entries.forEach { genre ->
                    Option(genre.label, strong = false, onClick = choose { LibraryGenres.apply(row.key, genre.label) })
                }
            }
        },
        confirmButton = { CancelButton(onDismiss) },
    )
}

@Composable
private fun Option(label: String, strong: Boolean, onClick: () -> Unit) = Box(
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
    contentAlignment = Alignment.CenterStart,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (strong) FontWeight.SemiBold else null,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun before(row: LibraryGenres.Row): String =
    row.before.joinToString(", ") { it.label }.ifEmpty { stringResource(R.string.genres_none) }

private fun named(row: LibraryGenres.Row): String =
    listOfNotNull(row.after?.label, row.detail?.let { "($it)" }).joinToString(" ")

@Composable
private fun phaseLabel(phase: Phase): String = stringResource(
    when (phase) {
        Phase.OFF, Phase.SCHEDULED -> R.string.covers_phase_scheduled
        Phase.LOCAL_ONLY -> R.string.genres_phase_local_only
        Phase.SEARCHING -> R.string.covers_phase_searching
        Phase.RESTING -> R.string.covers_phase_resting
        Phase.DONE_TODAY -> R.string.covers_phase_done_today
        Phase.COMPLETE -> R.string.covers_phase_complete
    },
)
