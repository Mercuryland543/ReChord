package com.music.bitchord.ui.components

import android.content.res.Resources
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.LocalGroup
import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.MAX_SONG_RATING
import com.music.bitchord.data.OfflinePlaylist
import com.music.bitchord.data.SongMood
import com.music.bitchord.data.autoplaylists.AutoLibrary
import com.music.bitchord.data.autoplaylists.AutoOrder
import com.music.bitchord.data.autoplaylists.AutoPlaylist
import com.music.bitchord.data.autoplaylists.AutoPlaylists
import com.music.bitchord.data.autoplaylists.AutoPreset
import com.music.bitchord.data.autoplaylists.AutoRules
import com.music.bitchord.data.autoplaylists.parseAutoPlaylists
import com.music.bitchord.data.autoplaylists.serializeAutoPlaylists
import com.music.bitchord.data.listedGenres
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.toGroup
import com.music.bitchord.ui.MainViewModel
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/** The playlist whose rules are being edited, new or not; null while none is. */
internal val autoPlaylistBeingEdited = MutableStateFlow<AutoPlaylist?>(null)

/** The device's playlists as the app lists them: Liked, those that fill themselves, and the listener's own. */
@Composable
internal fun rememberDevicePlaylistGroups(playlists: List<OfflinePlaylist>): List<LocalGroup> {
    val filled by AutoPlaylists.filled.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    return remember(playlists, filled, resources, locale) {
        val automatic = filled.orEmpty().map { (playlist, songs) ->
            LocalGroup(
                browseId = playlist.browseId,
                title = playlist.displayTitle(resources),
                subtitle = playlist.rules.describe(resources, locale),
                thumbnailUrl = LocalGroups.bestCover(songs),
                type = BrowseType.PLAYLIST,
                songs = songs,
            )
        }
        val (liked, own) = playlists.partition { it.isLiked }
        liked.map { it.toGroup() } + automatic + own.map { it.toGroup() }
    }
}

internal fun AutoPlaylist.displayTitle(resources: Resources): String = title.ifBlank {
    resources.getString(
        when (AutoPreset.entries.firstOrNull { it.name == preset }) {
            AutoPreset.FORGOTTEN_ARTISTS -> R.string.auto_preset_forgotten_artists
            AutoPreset.UNHEARD -> R.string.auto_preset_unheard
            AutoPreset.FORGOTTEN_FAVORITES -> R.string.auto_preset_forgotten_favorites
            AutoPreset.UNRATED -> R.string.auto_preset_unrated
            null -> R.string.auto_playlist
        },
    )
}

/** The rules that choose the songs, as the page's credit: "Rating: ★★★★ or more, Not listened to for: 3 months". */
internal fun AutoRules.describe(resources: Resources, locale: Locale): String {
    fun rule(title: Int, value: String) = "${resources.getString(title)}: $value"
    return listOfNotNull(
        rule(R.string.add_tracks_rating, starsLabel(stars, resources)).takeIf { stars != 0 },
        resources.getString(R.string.auto_rule_liked).takeIf { likedOnly },
        SongMood.entries.filter { it.name in moods }.joinToString(" / ") { resources.getString(it.labelRes()) }
            .takeIf { it.isNotEmpty() },
        rule(R.string.auto_rule_unheard, spanLabel(unheardDays, resources, locale)).takeIf { unheardDays > 0 },
        resources.getString(R.string.auto_rule_never).takeIf { unheardDays == AutoRules.NEVER },
        rule(R.string.auto_rule_artist_unheard, spanLabel(artistUnheardDays, resources, locale)).takeIf { artistUnheardDays != 0 },
        rule(R.string.auto_rule_plays, minPlays.toString()).takeIf { minPlays > 0 },
        rule(R.string.auto_rule_added_within, spanLabel(addedWithinDays, resources, locale)).takeIf { addedWithinDays > 0 },
        rule(R.string.auto_rule_added_before, spanLabel(addedBeforeDays, resources, locale)).takeIf { addedBeforeDays > 0 },
        genres.joinToString(" / ").takeIf { it.isNotEmpty() },
        decades.sorted().joinToString(" / ") { decadeLabel(it) }.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
}

private fun starsLabel(stars: Int, resources: Resources): String = when (stars) {
    0 -> resources.getString(R.string.auto_rule_any)
    AutoRules.UNRATED -> resources.getString(R.string.auto_rule_unrated)
    MAX_SONG_RATING -> "★".repeat(stars)
    else -> resources.getString(R.string.add_tracks_stars_or_more, "★".repeat(stars))
}

/** The choices of time are whole weeks, months or a year; ICU has the words for them in every language. */
private fun spanLabel(days: Int, resources: Resources, locale: Locale): String {
    if (days == 0) return resources.getString(R.string.auto_rule_any)
    if (days == AutoRules.NEVER) return resources.getString(R.string.auto_rule_never)
    val amount = when {
        days >= 365 -> Measure(days / 365, MeasureUnit.YEAR)
        days >= 30 -> Measure(days / 30, MeasureUnit.MONTH)
        days % 7 == 0 -> Measure(days / 7, MeasureUnit.WEEK)
        else -> Measure(days, MeasureUnit.DAY)
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE).format(amount)
}

private fun decadeLabel(decade: Int): String = "$decade–${decade + 9}"

private fun AutoOrder.labelRes(): Int = when (this) {
    AutoOrder.RANDOM -> R.string.auto_order_random
    AutoOrder.NEWEST -> R.string.sort_date_added
    AutoOrder.MOST_PLAYED -> R.string.local_most_played
    AutoOrder.LONGEST_UNHEARD -> R.string.auto_order_unheard
    AutoOrder.BEST_RATED -> R.string.auto_order_best_rated
    AutoOrder.TITLE -> R.string.sort_title
}

private val STARS = listOf(0, 5, 4, 3, 2, 1, AutoRules.UNRATED)
private val UNHEARD = listOf(0, 7, 30, 90, 180, 365, AutoRules.NEVER)
private val ADDED_WITHIN = listOf(0, 7, 30, 90, 365)
private val ADDED_BEFORE = listOf(0, 30, 90, 180, 365)
private val PLAYS = listOf(0, 1, 3, 5, 10, 25)
private val PER_ARTIST = listOf(0, 1, 2, 3, 5, 10)
private val LIMITS = listOf(0, 25, 50, 100, 200)
private const val MAX_GENRES = 24

private val playlistSaver = Saver<AutoPlaylist, String>(
    save = { serializeAutoPlaylists(listOf(it)) },
    restore = { parseAutoPlaylists(it).firstOrNull() },
)

/** What the library offers to choose from, the commonest genres first. */
private class LibraryChoices(val genres: List<String> = emptyList(), val decades: List<Int> = emptyList())

private fun choicesIn(songs: List<Song>): LibraryChoices {
    val names = HashMap<String, String>()
    val counts = HashMap<String, Int>()
    songs.forEach { song ->
        song.listedGenres().forEach { genre ->
            val key = genre.lowercase(Locale.ROOT)
            names.putIfAbsent(key, genre)
            counts.merge(key, 1, Int::plus)
        }
    }
    return LibraryChoices(
        genres = counts.entries.sortedByDescending { it.value }.take(MAX_GENRES).map { names.getValue(it.key) },
        decades = songs.mapNotNull { it.localYear?.takeIf { year -> year > 0 }?.let(AutoLibrary::decadeOf) }
            .distinct().sortedDescending(),
    )
}

/** Shows the editor while [autoPlaylistBeingEdited] asks for it. */
@Composable
internal fun AutoPlaylistEditorHost(viewModel: MainViewModel) {
    val editing by autoPlaylistBeingEdited.collectAsStateWithLifecycle()
    val playlist = editing ?: return
    val resources = LocalContext.current.resources
    AutoPlaylistEditor(
        initial = playlist,
        onSave = { saved ->
            val isNew = AutoPlaylists.get(saved.browseId) == null
            autoPlaylistBeingEdited.value = null
            AutoPlaylists.save(saved)
            val title = saved.displayTitle(resources)
            if (isNew) {
                viewModel.openDetail(browseId = saved.browseId, title = title, type = BrowseType.PLAYLIST)
            } else {
                viewModel.retitleDetail(saved.browseId, title)
            }
        },
        onDismiss = { autoPlaylistBeingEdited.value = null },
    )
}

/**
 * An automatic playlist's name and rules. Every choice is a tap, and how many
 * songs fit so far is counted as they are made.
 */
@Composable
private fun AutoPlaylistEditor(initial: AutoPlaylist, onSave: (AutoPlaylist) -> Unit, onDismiss: () -> Unit) {
    val resources = LocalContext.current.resources
    val scheme = MaterialTheme.colorScheme
    var draft by rememberSaveable(initial.id, stateSaver = playlistSaver) { mutableStateOf(initial) }
    val presetTitle = remember(initial, resources) { initial.copy(title = "").displayTitle(resources) }
    var name by rememberSaveable(initial.id) { mutableStateOf(initial.title.ifBlank { if (initial.preset != null) presetTitle else "" }) }
    val library by LocalLibraryIndex.songs.collectAsStateWithLifecycle()
    val choices by produceState(LibraryChoices(), library) {
        value = withContext(Dispatchers.Default) { choicesIn(library) }
    }
    val count by produceState<Int?>(null, draft.rules) {
        delay(PREVIEW_DELAY_MS)
        value = AutoPlaylists.preview(draft).size
    }

    // A stray tap outside would lose what was chosen so far; Back and Cancel still leave.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .width(maxWidth.coerceAtMost(560.dp))
                    .heightIn(max = maxHeight),
                shape = RoundedCornerShape(24.dp),
                color = scheme.surface,
                contentColor = scheme.onSurface,
                border = BorderStroke(1.dp, scheme.outline),
                tonalElevation = 0.dp,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        // The title scrolls away too: on its side, with the keyboard up, there is no room to keep it.
                        Text(
                            text = stringResource(R.string.auto_playlist),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(stringResource(R.string.playlist_name)) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = scheme.onSurface,
                                unfocusedBorderColor = scheme.outline,
                                focusedLabelColor = scheme.onSurface,
                                unfocusedLabelColor = scheme.onSurfaceVariant,
                                cursorColor = scheme.onSurface,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        RuleChoices(draft.rules, choices) { draft = draft.copy(rules = it) }
                    }
                    Text(
                        text = count?.let { pluralStringResource(R.plurals.song_count_plural, it, it) }.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            colors = ButtonDefaults.textButtonColors(contentColor = scheme.onSurface),
                        ) { Text(stringResource(R.string.cancel), maxLines = 1, softWrap = false) }
                        Button(
                            onClick = {
                                val typed = name.trim()
                                // Left as it was, a preset's name goes on following the app's language.
                                val kept = initial.preset != null && typed == presetTitle
                                onSave(draft.copy(title = if (kept) "" else typed))
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                            ),
                        ) { Text(stringResource(R.string.save), maxLines = 1, softWrap = false) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleChoices(rules: AutoRules, choices: LibraryChoices, onChange: (AutoRules) -> Unit) {
    val resources = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    val any = stringResource(R.string.auto_rule_any)
    val noLimit = stringResource(R.string.auto_rule_no_limit)
    fun span(days: Int) = spanLabel(days, resources, locale)
    var showsMore by rememberSaveable { mutableStateOf(rules.usesMore()) }

    Rule(stringResource(R.string.add_tracks_rating)) {
        STARS.forEach { stars ->
            Pill(starsLabel(stars, resources), rules.stars == stars) { onChange(rules.copy(stars = stars)) }
        }
        Pill(stringResource(R.string.auto_rule_liked), rules.likedOnly, Role.Checkbox) {
            onChange(rules.copy(likedOnly = !rules.likedOnly))
        }
    }
    Rule(stringResource(R.string.auto_rule_unheard)) {
        UNHEARD.forEach { days ->
            Pill(span(days), rules.unheardDays == days) { onChange(rules.copy(unheardDays = days)) }
        }
    }
    Rule(stringResource(R.string.add_tracks_mood)) {
        Pill(any, rules.moods.isEmpty()) { onChange(rules.copy(moods = emptySet())) }
        SongMood.entries.forEach { mood ->
            Pill(stringResource(mood.labelRes()), mood.name in rules.moods, Role.Checkbox) {
                onChange(rules.copy(moods = rules.moods.toggled(mood.name)))
            }
        }
    }
    val genres = choices.genres + rules.genres.filterNot { chosen -> choices.genres.any { it.equals(chosen, ignoreCase = true) } }
    if (genres.isNotEmpty()) {
        Rule(stringResource(R.string.sort_genre)) {
            Pill(any, rules.genres.isEmpty()) { onChange(rules.copy(genres = emptySet())) }
            genres.forEach { genre ->
                val stored = rules.genres.firstOrNull { it.equals(genre, ignoreCase = true) }
                Pill(genre, stored != null, Role.Checkbox) { onChange(rules.copy(genres = rules.genres.toggled(stored ?: genre))) }
            }
        }
    }
    if (!showsMore) {
        TextButton(
            onClick = { showsMore = true },
            contentPadding = PaddingValues(0.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) { Text(stringResource(R.string.auto_rule_more), fontWeight = FontWeight.SemiBold) }
    } else {
        Rule(stringResource(R.string.auto_rule_artist_unheard)) {
            UNHEARD.forEach { days ->
                Pill(span(days), rules.artistUnheardDays == days) { onChange(rules.copy(artistUnheardDays = days)) }
            }
        }
        Rule(stringResource(R.string.auto_rule_plays)) {
            PLAYS.forEach { plays ->
                Pill(if (plays == 0) any else plays.toString(), rules.minPlays == plays) { onChange(rules.copy(minPlays = plays)) }
            }
        }
        Rule(stringResource(R.string.auto_rule_added_within)) {
            ADDED_WITHIN.forEach { days ->
                Pill(span(days), rules.addedWithinDays == days) { onChange(rules.copy(addedWithinDays = days)) }
            }
        }
        Rule(stringResource(R.string.auto_rule_added_before)) {
            ADDED_BEFORE.forEach { days ->
                Pill(span(days), rules.addedBeforeDays == days) { onChange(rules.copy(addedBeforeDays = days)) }
            }
        }
        val decades = (choices.decades + rules.decades).distinct()
        if (decades.isNotEmpty()) {
            Rule(stringResource(R.string.auto_rule_decade)) {
                Pill(any, rules.decades.isEmpty()) { onChange(rules.copy(decades = emptySet())) }
                decades.forEach { decade ->
                    Pill(decadeLabel(decade), decade in rules.decades, Role.Checkbox) {
                        onChange(rules.copy(decades = rules.decades.toggled(decade)))
                    }
                }
            }
        }
        Rule(stringResource(R.string.auto_rule_per_artist)) {
            PER_ARTIST.forEach { most ->
                Pill(if (most == 0) noLimit else most.toString(), rules.perArtist == most) { onChange(rules.copy(perArtist = most)) }
            }
        }
    }
    Rule(stringResource(R.string.auto_rule_order)) {
        AutoOrder.entries.forEach { order ->
            Pill(stringResource(order.labelRes()), rules.order == order) { onChange(rules.copy(order = order)) }
        }
    }
    Rule(stringResource(R.string.auto_rule_limit)) {
        LIMITS.forEach { most ->
            Pill(if (most == 0) noLimit else most.toString(), rules.limit == most) { onChange(rules.copy(limit = most)) }
        }
    }
}

/** Whether one of the rules kept behind "More rules" is set. */
private fun AutoRules.usesMore(): Boolean = artistUnheardDays != 0 || minPlays > 0 || addedWithinDays > 0 ||
    addedBeforeDays > 0 || decades.isNotEmpty() || perArtist > 0

private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Rule(title: String, choices: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { choices() }
    }
}

@Composable
private fun Pill(label: String, chosen: Boolean, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (chosen) ink else ink.copy(alpha = 0.08f))
            .clickable(role = role, onClick = onClick)
            .semantics { selected = chosen }
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (chosen) MaterialTheme.colorScheme.surface else ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val PREVIEW_DELAY_MS = 150L
