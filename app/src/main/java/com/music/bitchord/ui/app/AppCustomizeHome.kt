package com.music.bitchord.ui.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.home.Arrangement
import com.music.bitchord.data.settings.AppMode
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.ArrangeableRows
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.screens.LibraryHomeSection
import com.music.bitchord.ui.screens.SettingsGroup
import com.music.bitchord.ui.screens.icon
import java.time.LocalDate

private val sectionKey: (LibraryHomeSection) -> String = { it.name.lowercase(java.util.Locale.ROOT) }

private val tabKey: (Int) -> String = { id ->
    when (id) {
        TAB_HOME -> "home"
        TAB_LIBRARY -> "library"
        else -> "search"
    }
}

/** Home's sections in the listener's order. YouTube Music's is not one of them in local-only mode. */
internal fun homeSections(stored: String, localOnly: Boolean): List<Arrangement.Entry<LibraryHomeSection>> =
    Arrangement.read(stored, LibraryHomeSection.entries, sectionKey)
        .filterNot { localOnly && it.item == LibraryHomeSection.YOUTUBE }

/** [shown] as one string, with the section local-only mode leaves out of it put back where [stored] has it. */
internal fun homeArrangementOf(shown: List<Arrangement.Entry<LibraryHomeSection>>, stored: String): String {
    val before = homeSections(stored, localOnly = false)
    val complete = shown.toMutableList()
    before.forEachIndexed { index, entry ->
        if (shown.none { it.item == entry.item }) complete.add(index.coerceAtMost(complete.size), entry)
    }
    return Arrangement.write(complete, sectionKey)
}

/** The tabs that can be moved. Search is not among them: the bar draws its last tab as a button of its own. */
internal fun movableTabs(stored: String): List<Arrangement.Entry<Int>> =
    Arrangement.read(withLocalMusicInLibrary(stored), listOf(TAB_HOME, TAB_LIBRARY), tabKey)

/**
 * An arrangement saved while Local Music was a tab of its own. Library shows that music now, so where
 * Library was the one switched off it takes Local Music's place in the bar; otherwise it keeps its own.
 */
private fun withLocalMusicInLibrary(stored: String): String {
    val tokens = stored.split(',')
    return if ("local" in tokens && "library" !in tokens) {
        tokens.filter { it != "-library" }.joinToString(",") { if (it == "local") "library" else it }
    } else {
        stored
    }
}

/** What the bar shows: Home always, and the tab in use even where it is hidden, for as long as it is. */
internal fun bottomTabIds(stored: String, selectedTab: Int): List<Int> =
    movableTabs(stored)
        .filter { it.visible || it.item == TAB_HOME || it.item == selectedTab }
        .map { it.item } + TAB_SEARCH

/** Which of Home's sections and of the bar's tabs are shown, and their order. */
@Composable
internal fun CustomizeHomePage(
    listPadding: PaddingValues,
    /** Home can no longer be on the YouTube Music page: the way back to it went with the section. */
    onYouTubeHidden: () -> Unit,
) {
    val appMode by AppSettings.appMode.collectAsStateWithLifecycle()
    val localOnly = appMode == AppMode.LOCAL_ONLY
    val homeStored by AppSettings.homeArrangement.collectAsStateWithLifecycle()
    val tabsStored by AppSettings.tabArrangement.collectAsStateWithLifecycle()
    val sections = remember(homeStored, localOnly) { homeSections(homeStored, localOnly) }
    val tabs = remember(tabsStored) { movableTabs(tabsStored) }
    val titles = homeSectionTitles(
        stringResource(R.string.replay_year_summary_title, remember { LocalDate.now().year }.toString()),
    )
    val home = stringResource(R.string.home)
    val library = stringResource(R.string.library)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(listPadding)) {
        ArrangementGroup(
            header = stringResource(R.string.home_customize_sections),
            footer = stringResource(R.string.home_customize_sections_note),
            entries = sections,
            title = titles::getValue,
            icon = { it.icon },
            onChange = { entries ->
                AppSettings.setHomeArrangement(homeArrangementOf(entries, homeStored))
                if (entries.none { it.item == LibraryHomeSection.YOUTUBE && it.visible }) onYouTubeHidden()
            },
        )
        ArrangementGroup(
            header = stringResource(R.string.home_customize_tabs),
            footer = stringResource(R.string.home_customize_tabs_note),
            entries = tabs,
            title = { if (it == TAB_HOME) home else library },
            icon = { if (it == TAB_HOME) BitChordIcons.Home else BitChordIcons.TabLibrary },
            canHide = { it != TAB_HOME },
            onChange = { AppSettings.setTabArrangement(Arrangement.write(it, tabKey)) },
        )
        Spacer(Modifier.padding(bottom = 24.dp))
    }
}

@Composable
private fun <T : Any> ArrangementGroup(
    header: String,
    footer: String,
    entries: List<Arrangement.Entry<T>>,
    title: (T) -> String,
    icon: (T) -> ImageVector,
    onChange: (List<Arrangement.Entry<T>>) -> Unit,
    canHide: (T) -> Boolean = { true },
) {
    val byItem = entries.associateBy { it.item }
    val items = remember(entries) { entries.map { it.item } }
    SettingsGroup(header = header, footer = footer) {
        ArrangeableRows(items = items, onReorder = { order -> onChange(order.mapNotNull(byItem::get)) }) { item, handle ->
            ArrangementRow(
                title = title(item),
                icon = icon(item),
                visible = byItem[item]?.visible != false || !canHide(item),
                canHide = canHide(item),
                onVisible = { visible -> onChange(entries.map { if (it.item == item) it.copy(visible = visible) else it }) },
                handle = handle,
            )
        }
    }
}

@Composable
private fun ArrangementRow(
    title: String,
    icon: ImageVector,
    visible: Boolean,
    canHide: Boolean,
    onVisible: (Boolean) -> Unit,
    handle: @Composable () -> Unit,
) {
    // One height for every row, which the drag counts on, with room for two lines at any text size.
    val height = 56.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(height).padding(start = 4.dp, end = 16.dp),
    ) {
        handle()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .toggleable(value = visible, enabled = canHide, role = Role.Switch, onValueChange = onVisible)
                .fillMaxHeight(),
        ) {
            val tint = MaterialTheme.colorScheme.onBackground.copy(alpha = if (visible) 1f else 0.5f)
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = tint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            IosSwitch(checked = visible, onCheckedChange = null, enabled = canHide)
        }
    }
}
