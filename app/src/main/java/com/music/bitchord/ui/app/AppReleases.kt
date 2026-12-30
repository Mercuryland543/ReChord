package com.music.bitchord.ui.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.icu.text.RelativeDateTimeFormatter
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.music.bitchord.R
import com.music.bitchord.data.home.ArtistRelease
import com.music.bitchord.data.home.ArtistReleases
import com.music.bitchord.data.home.ArtistReleasesStore
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.screens.LibraryHomeCard
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.SettingsRow
import com.music.bitchord.ui.screens.ShelfListRow
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything the library's artists have released lately, month by month, and whether to be told of more. */
@Composable
internal fun ReleasesPage(
    shell: AppShellState,
    viewModel: MainViewModel,
    actions: AppPlaybackActions,
    listPadding: PaddingValues,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ArtistReleasesStore.keepFresh() }
    val releases by ArtistReleasesStore.releases.collectAsStateWithLifecycle()
    val checking by ArtistReleasesStore.checking.collectAsStateWithLifecycle()
    val alerts by AppSettings.releaseAlerts.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val months = remember(releases, locale) { byMonth(releases.orEmpty(), locale) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
        item(key = "alerts") {
            SettingsGroup(topSpacing = 8.dp) {
                SettingsRow(
                    icon = Icons.Rounded.NewReleases,
                    title = stringResource(R.string.releases_alerts_title),
                    subtitle = stringResource(R.string.releases_alerts_subtitle),
                    checked = alerts,
                    trailing = { IosSwitch(checked = alerts, onCheckedChange = { setReleaseAlerts(context, it) }) },
                    onClick = { setReleaseAlerts(context, !alerts) },
                )
            }
        }
        if (releases?.isEmpty() == true) {
            item(key = "empty") {
                MessageState(stringResource(if (checking) R.string.releases_searching else R.string.releases_empty))
            }
        }
        months.forEach { (month, rows) ->
            item(key = "month-$month") {
                Text(
                    text = month,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER).padding(top = 22.dp, bottom = 6.dp),
                )
            }
            items(rows, key = { it.release.id }) { row ->
                val release = row.release
                ShelfListRow(
                    title = release.title,
                    subtitle = row.subtitle,
                    thumbnailUrl = release.coverUrl,
                    onClick = { openRelease(release, shell, viewModel) },
                    onLongPress = {
                        withReleasePage(release, shell, viewModel) { actions.onBrowseLongPress(it.shelfItem()) }
                    },
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER),
                )
            }
        }
    }
}

private class ReleaseRow(val release: ArtistRelease, val subtitle: String)

private fun byMonth(releases: List<ArtistRelease>, locale: Locale): List<Pair<String, List<ReleaseRow>>> {
    val title = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
    val day = DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
    return releases.mapNotNull { release -> ArtistReleases.dateOf(release.date)?.let { release to it } }
        .groupBy({ (_, date) -> YearMonth.from(date) }) { (release, date) ->
            ReleaseRow(release, listOfNotNull(release.artist, "Single".takeIf { release.single }, day.format(date)).joinToString(" • "))
        }
        .map { (month, rows) -> month.format(title).replaceFirstChar { it.titlecase(locale) } to rows }
}

/** Home's cards for [releases]: the artist under the title, and how long it has been out. */
@Composable
internal fun releaseCards(releases: List<ArtistRelease>): List<LibraryHomeCard> {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    return remember(releases, locale, today) {
        val ago = RelativeDateTimeFormatter.getInstance(locale)
        releases.take(HOME_CARDS).map { release ->
            LibraryHomeCard(
                id = release.id,
                title = release.title,
                subtitle = release.artist,
                artwork = listOf(release.coverUrl),
                badge = ArtistReleases.dateOf(release.date)?.let { ago.since(ChronoUnit.DAYS.between(it, today)) },
            )
        }
    }
}

private const val HOME_CARDS = 30

private fun RelativeDateTimeFormatter.since(days: Long): String {
    val last = RelativeDateTimeFormatter.Direction.LAST
    return when {
        days <= 0 -> format(RelativeDateTimeFormatter.Direction.THIS, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
        days == 1L -> format(last, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
        days < 30 -> format(days.toDouble(), last, RelativeDateTimeFormatter.RelativeUnit.DAYS)
        else -> format((days / 30).toDouble(), last, RelativeDateTimeFormatter.RelativeUnit.MONTHS)
    }
}

internal fun ArtistRelease.shelfItem() = ShelfItem(
    title = title,
    subtitle = artist,
    thumbnailUrl = coverUrl,
    videoId = null,
    browseId = browseId,
)

/** Opens its page on YouTube Music. */
internal fun openRelease(release: ArtistRelease, shell: AppShellState, viewModel: MainViewModel) =
    withReleasePage(release, shell, viewModel) {
        viewModel.openDetail(it.browseId.orEmpty(), it.title, it.artist, it.coverUrl, BrowseType.ALBUM)
    }

private var pageSearch: Job? = null

/**
 * Does [action] with [release] and its page, which is looked for first where
 * it is not known yet. Only what YouTube Music does not have ends in a search.
 */
internal fun withReleasePage(
    release: ArtistRelease,
    shell: AppShellState,
    viewModel: MainViewModel,
    action: (ArtistRelease) -> Unit,
) {
    // The last thing tapped is the one wanted.
    pageSearch?.cancel()
    if (release.browseId != null) return action(release)
    val place = { Triple(shell.selectedTab, viewModel.navigator.visibleEntry()?.id, viewModel.detailStack.value.size) }
    val tappedAt = place()
    pageSearch = viewModel.viewModelScope.launch {
        val notice = launch {
            delay(NOTICE_AFTER_MS)
            val context = viewModel.getApplication<Application>()
            Toast.makeText(context, R.string.releases_opening, Toast.LENGTH_SHORT).show()
        }
        val page = try {
            ArtistReleasesStore.pageOf(release)
        } finally {
            notice.cancel()
        }
        // Gone elsewhere meanwhile: nothing should open over that.
        if (place() != tappedAt) return@launch
        if (page != null) {
            action(release.copy(browseId = page))
        } else {
            viewModel.navigator.clear()
            shell.selectedTab = TAB_SEARCH
            viewModel.searchFor("${release.title} ${release.artist}")
        }
    }
}

private const val NOTICE_AFTER_MS = 400L

/** Turned on while Android keeps the app's notifications off, it leads to where they are turned on. */
internal fun setReleaseAlerts(context: Context, on: Boolean) {
    AppSettings.setReleaseAlerts(on)
    if (!on || NotificationManagerCompat.from(context).areNotificationsEnabled()) return
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }
}
