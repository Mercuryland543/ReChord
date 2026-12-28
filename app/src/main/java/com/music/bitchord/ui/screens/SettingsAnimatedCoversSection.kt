package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.canvas.CanvasLibrary
import com.music.bitchord.data.canvas.LibraryCovers
import com.music.bitchord.data.canvas.LibraryCovers.Phase
import com.music.bitchord.data.canvas.LibraryCovers.RowState
import com.music.bitchord.data.canvas.LibraryCoversModel
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.icons.SfIcons
import kotlin.math.roundToInt

/** Rows shown at first, and added by each tap on Show more: the page is not a lazy list. */
private const val PAGE_ROWS = 40

private enum class CoverFilter(val label: Int) {
    QUEUED(R.string.covers_in_queue),
    NEW(R.string.covers_new),
    SAVED(R.string.covers_saved),
    MISSING(R.string.covers_not_found),
    ;

    fun shows(row: LibraryCovers.Row): Boolean = when (this) {
        QUEUED -> row.state == RowState.QUEUED
        NEW -> row.isNew
        SAVED -> row.state == RowState.SAVED
        MISSING -> row.state == RowState.MISSING
    }
}

/**
 * The page that runs [LibraryCovers]: whether it is searching, how much of the
 * library has a moving cover and from where, and every album with its state.
 */
@Composable
internal fun SettingsAnimatedCoversSection(search: SettingsSearch) {
    val overview by LibraryCovers.overview.collectAsStateWithLifecycle()
    val usage by CanvasLibrary.usage.collectAsStateWithLifecycle()

    SearchableSettingsGroup(search, stringResource(SettingsCategory.ANIMATED_COVERS.title)) {
        // The player's page has this switch too, and a search shows that one.
        if (search.inPage) {
            val sweepTitle = stringResource(R.string.covers_library_search)
            row(sweepTitle, "canvas", "video", "artwork", "library") {
                SettingsRow(
                    icon = SfIcons.LibraryMusic,
                    title = sweepTitle,
                    subtitle = stringResource(R.string.covers_library_search_subtitle, LibraryCoversModel.DAILY_LIMIT),
                    checked = overview.enabled,
                    trailing = { IosSwitch(checked = overview.enabled, onCheckedChange = LibraryCovers::setEnabled) },
                    onClick = { LibraryCovers.setEnabled(!overview.enabled) },
                )
            }
        }
        if (overview.enabled) {
            val searchNowTitle = stringResource(R.string.covers_search_now)
            row(searchNowTitle, "canvas") {
                SettingsRow(
                    icon = SfIcons.Cached,
                    title = searchNowTitle,
                    subtitle = phaseLabel(overview.phase),
                    enabled = overview.phase in RUNNABLE,
                    onClick = LibraryCovers::searchNow,
                )
            }
            val limitTitle = stringResource(R.string.covers_space_limit)
            row(limitTitle, "canvas", "storage", "space") {
                // Held here while it is dragged, and saved once per whole step.
                var limit by remember(overview.limitGb) { mutableIntStateOf(overview.limitGb) }
                SliderRow(
                    icon = SfIcons.Storage,
                    title = limitTitle,
                    subtitle = stringResource(R.string.covers_space_limit_subtitle),
                    value = "$limit GB",
                    sliderValue = limit.toFloat(),
                    onSliderValue = {
                        val picked = it.roundToInt()
                        if (picked != limit) {
                            limit = picked
                            LibraryCovers.setLimitGb(picked)
                        }
                    },
                    valueRange = LibraryCoversModel.LIMITS_GB.first.toFloat()..LibraryCoversModel.LIMITS_GB.last.toFloat(),
                    steps = LibraryCoversModel.LIMITS_GB.count() - 2,
                )
            }
        }
        if (usage.clips > 0) {
            val savedTitle = stringResource(R.string.saved_animated_covers)
            row(savedTitle, "canvas", "delete", "free space") { SavedCoversRow(savedTitle, usage) }
        }
    }

    // The numbers and the list are about the library, not settings to be found.
    if (!search.inPage || overview.songs == 0) return

    val community = stringResource(R.string.covers_source_community)
    SettingsGroup(header = stringResource(R.string.covers_your_library)) {
        FigureRow(R.string.covers_songs, outOf(overview.songsWithCover, overview.songs))
        RowDivider(ROW_INSET)
        FigureRow(R.string.covers_albums, outOf(overview.albumsWithCover, overview.albums))
        overview.sources.forEach { (source, count) ->
            RowDivider(ROW_INSET)
            SettingsRow(title = source ?: community, trailing = { Figure(count.toString()) })
        }
    }

    var filter by rememberSaveable { mutableStateOf(CoverFilter.QUEUED) }
    var shown by rememberSaveable(filter) { mutableIntStateOf(PAGE_ROWS) }
    val rows = remember(overview.rows, filter) { overview.rows.filter(filter::shows) }
    SettingsGroup(
        footer = stringResource(R.string.covers_tap_hint)
            .takeIf { rows.isNotEmpty() && (filter == CoverFilter.QUEUED || filter == CoverFilter.MISSING) },
    ) {
        SegmentedControl(
            options = CoverFilter.entries.map { option ->
                "${stringResource(option.label)} ${overview.rows.count(option::shows)}"
            },
            selectedIndex = filter.ordinal,
            onSelect = { filter = CoverFilter.entries[it] },
            modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 10.dp),
        )
        if (rows.isEmpty()) SettingsRow(title = stringResource(R.string.covers_nothing_here), enabled = false)
        rows.take(shown).forEachIndexed { index, row ->
            if (index > 0) RowDivider(ROW_INSET)
            CoverRow(row, community)
        }
        if (rows.size > shown) {
            RowDivider(ROW_INSET)
            DestructiveRow(label = stringResource(R.string.covers_show_more), onClick = { shown += PAGE_ROWS })
        }
    }
}

@Composable
private fun CoverRow(row: LibraryCovers.Row, community: String) {
    SettingsRow(
        title = row.title,
        subtitle = "${row.artist} · ${pluralStringResource(R.plurals.song_count_plural, row.songs, row.songs)}",
        badge = stringResource(R.string.covers_new).takeIf { row.isNew },
        trailing = {
            Figure(
                when (row.state) {
                    RowState.SAVED -> row.source ?: community
                    RowState.QUEUED -> stringResource(R.string.covers_in_queue)
                    RowState.MISSING -> stringResource(R.string.covers_not_found)
                },
            )
        },
        onClick = { LibraryCovers.request(row.key) }.takeIf { row.state != RowState.SAVED },
    )
}

@Composable
internal fun FigureRow(label: Int, value: String) =
    SettingsRow(title = stringResource(label), trailing = { Figure(value) })

@Composable
internal fun Figure(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
)

@Composable
internal fun outOf(count: Int, total: Int): String = stringResource(R.string.covers_count_of, count, total)

/** The phases a tap on Search now can do something about. */
private val RUNNABLE = setOf(Phase.SCHEDULED, Phase.RESTING)

@Composable
private fun phaseLabel(phase: Phase): String = stringResource(
    when (phase) {
        Phase.OFF -> R.string.covers_phase_off
        Phase.SEARCHING -> R.string.covers_phase_searching
        Phase.SCHEDULED -> R.string.covers_phase_scheduled
        Phase.NO_NETWORK -> R.string.covers_phase_no_network
        Phase.RESTING -> R.string.covers_phase_resting
        Phase.DONE_TODAY -> R.string.covers_phase_done_today
        Phase.FULL -> R.string.covers_phase_full
        Phase.COMPLETE -> R.string.covers_phase_complete
    },
)
