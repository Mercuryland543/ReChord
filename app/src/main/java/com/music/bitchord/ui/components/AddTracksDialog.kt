package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.data.MAX_SONG_RATING
import com.music.bitchord.data.SongMark
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.model.Song
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** One way of filling the queue, as picked in [AddTracksDialog]. */
internal sealed interface AddTracksRequest {
    data object Random : AddTracksRequest
    data class TimeRange(val from: LocalDate, val to: LocalDate) : AddTracksRequest
    data class Mood(val mood: SongMood) : AddTracksRequest
    data class Rating(val minimum: Int) : AddTracksRequest
    data object Similar : AddTracksRequest
    data object Recommended : AddTracksRequest
}

private enum class AddTracksPage { MENU, TIME, MOOD, RATING }

private val TRACK_COUNTS = listOf(10, 25, 50, 100)

/**
 * The queue's "+": fills the queue by chance, by date, by mood, by stars, or
 * from what goes with the playing song. How many and where they land are asked
 * once, above every choice, and picking one closes the dialog.
 */
@Composable
internal fun AddTracksDialog(
    seed: Song?,
    marks: Map<String, SongMark>,
    onPick: (AddTracksRequest, Int, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(AddTracksPage.MENU) }
    var count by rememberSaveable { mutableIntStateOf(TRACK_COUNTS[1]) }
    var next by rememberSaveable { mutableStateOf(false) }
    var pickingDates by rememberSaveable { mutableStateOf(false) }
    val pick: (AddTracksRequest) -> Unit = { onPick(it, count, next) }

    if (pickingDates) {
        DateRangeDialog(
            onPick = { from, to -> pick(AddTracksRequest.TimeRange(from, to)) },
            onDismiss = { pickingDates = false },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (page == AddTracksPage.MENU) onDismiss() else page = AddTracksPage.MENU },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (page != AddTracksPage.MENU) {
                    IconButton(onClick = { page = AddTracksPage.MENU }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
                Text(
                    text = stringResource(
                        when (page) {
                            AddTracksPage.MENU -> R.string.add_tracks_title
                            AddTracksPage.TIME -> R.string.add_tracks_time_range
                            AddTracksPage.MOOD -> R.string.add_tracks_mood
                            AddTracksPage.RATING -> R.string.add_tracks_rating
                        },
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                when (page) {
                    AddTracksPage.MENU -> {
                        ChoiceChips(TRACK_COUNTS, count, label = { it.toString() }) { count = it }
                        Spacer(Modifier.size(8.dp))
                        ChoiceChips(
                            listOf(true, false),
                            next,
                            label = { stringResource(if (it) R.string.play_next else R.string.add_tracks_at_end) },
                        ) { next = it }
                        Spacer(Modifier.size(8.dp))
                        AddTracksMenu(
                            seed = seed,
                            onRandom = { pick(AddTracksRequest.Random) },
                            onPage = { page = it },
                            onSimilar = { pick(AddTracksRequest.Similar) },
                            onRecommended = { pick(AddTracksRequest.Recommended) },
                        )
                    }
                    AddTracksPage.TIME -> TimeRangeChoices(
                        onPick = { from, to -> pick(AddTracksRequest.TimeRange(from, to)) },
                        onCustom = { pickingDates = true },
                    )
                    AddTracksPage.MOOD -> MoodChoices(marks) { pick(AddTracksRequest.Mood(it)) }
                    AddTracksPage.RATING -> RatingChoices(marks) { pick(AddTracksRequest.Rating(it)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false)
            }
        },
    )
}

@Composable
private fun AddTracksMenu(
    seed: Song?,
    onRandom: () -> Unit,
    onPage: (AddTracksPage) -> Unit,
    onSimilar: () -> Unit,
    onRecommended: () -> Unit,
) {
    AddTracksRow(
        Icons.Rounded.Casino,
        stringResource(R.string.add_tracks_random),
        stringResource(R.string.add_tracks_random_subtitle),
        onClick = onRandom,
    )
    AddTracksRow(
        Icons.Rounded.DateRange,
        stringResource(R.string.add_tracks_time_range),
        stringResource(R.string.add_tracks_time_range_subtitle),
    ) { onPage(AddTracksPage.TIME) }
    AddTracksRow(
        Icons.Rounded.Mood,
        stringResource(R.string.add_tracks_mood),
        stringResource(R.string.add_tracks_mood_subtitle),
    ) { onPage(AddTracksPage.MOOD) }
    AddTracksRow(
        Icons.Rounded.Star,
        stringResource(R.string.add_tracks_rating),
        stringResource(R.string.add_tracks_rating_subtitle),
    ) { onPage(AddTracksPage.RATING) }
    if (seed == null) return
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 6.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
    AddTracksRow(
        Icons.Rounded.AutoAwesome,
        stringResource(R.string.add_tracks_similar),
        stringResource(R.string.add_tracks_similar_subtitle, seed.title),
        onClick = onSimilar,
    )
    AddTracksRow(
        Icons.Rounded.ThumbUp,
        stringResource(R.string.add_tracks_recommended),
        stringResource(R.string.add_tracks_recommended_subtitle, seed.title),
        onClick = onRecommended,
    )
}

@Composable
private fun TimeRangeChoices(onPick: (LocalDate, LocalDate) -> Unit, onCustom: () -> Unit) {
    val today = remember { LocalDate.now() }
    AddTracksRow(null, stringResource(R.string.add_tracks_today), null) { onPick(today, today) }
    AddTracksRow(null, stringResource(R.string.add_tracks_last_7_days), null) { onPick(today.minusDays(6), today) }
    AddTracksRow(null, stringResource(R.string.add_tracks_last_30_days), null) { onPick(today.minusDays(29), today) }
    AddTracksRow(null, stringResource(R.string.add_tracks_this_year), null) { onPick(today.withDayOfYear(1), today) }
    AddTracksRow(Icons.Rounded.DateRange, stringResource(R.string.add_tracks_choose_dates), null, onClick = onCustom)
}

@Composable
private fun MoodChoices(marks: Map<String, SongMark>, onPick: (SongMood) -> Unit) {
    val counts = remember(marks) {
        SongMood.entries.associateWith { mood -> marks.values.count { mood.name in it.moods } }
    }
    if (counts.values.all { it == 0 }) MarkingHint()
    SongMood.entries.forEach { mood ->
        val songs = counts.getValue(mood)
        AddTracksRow(
            icon = null,
            title = stringResource(mood.labelRes()),
            subtitle = pluralStringResource(R.plurals.add_tracks_marked_count, songs, songs),
            enabled = songs > 0,
        ) { onPick(mood) }
    }
}

@Composable
private fun RatingChoices(marks: Map<String, SongMark>, onPick: (Int) -> Unit) {
    val counts = remember(marks) {
        (MAX_SONG_RATING downTo 1).map { stars -> stars to marks.values.count { it.rating >= stars } }
    }
    if (counts.all { it.second == 0 }) MarkingHint()
    counts.forEach { (stars, songs) ->
        AddTracksRow(
            icon = null,
            title = if (stars == MAX_SONG_RATING) "★".repeat(stars)
            else stringResource(R.string.add_tracks_stars_or_more, "★".repeat(stars)),
            subtitle = pluralStringResource(R.plurals.add_tracks_marked_count, songs, songs),
            enabled = songs > 0,
        ) { onPick(stars) }
    }
}

/** Why the list below is all zeros: these two start empty and only the listener can fill them. */
@Composable
private fun MarkingHint() {
    Text(
        text = stringResource(R.string.add_tracks_marking_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun AddTracksRow(
    icon: ImageVector?,
    title: String,
    subtitle: String?,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One of a few, drawn as equal pills across the dialog. */
@Composable
private fun <T> ChoiceChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val chosen = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (chosen) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    )
                    .clickable(role = Role.RadioButton) { onSelect(option) }
                    .semantics { this.selected = chosen }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (chosen) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRangeDialog(onPick: (LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDateRangePickerState()
    val from = state.selectedStartDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = from != null,
                onClick = {
                    // One day picked is a range of that day. The picker counts in UTC days.
                    if (from != null) onPick(utcDay(from), utcDay(state.selectedEndDateMillis ?: from))
                },
            ) { Text(stringResource(R.string.add_tracks_confirm), maxLines = 1) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), maxLines = 1) }
        },
    ) {
        DateRangePicker(
            state = state,
            modifier = Modifier.weight(1f),
            title = {
                Text(
                    stringResource(R.string.add_tracks_choose_dates),
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                )
            },
        )
    }
}

private fun utcDay(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

internal fun SongMood.labelRes(): Int = when (this) {
    SongMood.ENERGETIC -> R.string.song_mood_energetic
    SongMood.HAPPY -> R.string.song_mood_happy
    SongMood.CALM -> R.string.song_mood_calm
    SongMood.SAD -> R.string.song_mood_sad
    SongMood.ROMANTIC -> R.string.song_mood_romantic
    SongMood.PARTY -> R.string.song_mood_party
    SongMood.FOCUS -> R.string.song_mood_focus
    SongMood.WORKOUT -> R.string.song_mood_workout
    SongMood.SLEEP -> R.string.song_mood_sleep
    SongMood.NOSTALGIC -> R.string.song_mood_nostalgic
}
