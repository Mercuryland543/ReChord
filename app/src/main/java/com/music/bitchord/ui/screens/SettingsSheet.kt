package com.music.bitchord.ui.screens

import com.music.bitchord.ui.icons.SfIcons
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.snapshotFlow
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.SearchField
import com.music.bitchord.data.model.Account
import com.music.bitchord.R
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.flow.drop

/**
 * The search of the main page: opened from the top bar, which is not part of
 * the page, and kept while one of the pages it found is open.
 */
internal object SettingsSearchField {
    var open by mutableStateOf(false)
        private set
    var query by mutableStateOf("")

    fun open() {
        open = true
    }

    /** Leaves the search. False when there was none to leave. */
    fun close(): Boolean {
        val wasOpen = open
        open = false
        query = ""
        return wasOpen
    }
}

/**
 * Settings: the main page with a card per subject, or one of those subjects as
 * a page — cards of settings, each with what it does written under its name.
 */
@Composable
internal fun SettingsScreen(
    /** The page this is, or null for the main one. */
    section: SettingsCategory?,
    actions: SettingsActions,
    signedIn: Boolean,
    account: Account?,
    /** The window's width, for the gates that depend on it. */
    windowWidth: Dp,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val prefs = rememberSettingsPrefs()
    val tasks = rememberSettingsTasks()
    val scroll = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    if (section == SettingsCategory.SOUND || section == SettingsCategory.USB_DAC_AUDIO) {
        PinnedAudioFidelityScaffold(
            scrollState = scroll,
            contentPadding = contentPadding,
            reduceAnimation = prefs.reduceAnimation,
            onOpenAudioPipeline = actions.onAudioPipeline,
            modifier = modifier,
        ) { pinned ->
            SettingsPageContext(prefs, SettingsSearch("", inPage = true), actions, tasks, windowWidth, pinned)
                .Page(section)
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(contentPadding),
        ) {
            if (section == null) {
                MainPage(prefs, tasks, actions, account.takeIf { signedIn }, windowWidth, scroll)
            } else {
                SettingsPageContext(prefs, SettingsSearch("", inPage = true), actions, tasks, windowWidth, false)
                    .Page(section)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    SettingsDialogsHost(prefs, tasks)
}

@Composable
private fun MainPage(
    prefs: SettingsPrefs,
    tasks: SettingsTasks,
    actions: SettingsActions,
    account: Account?,
    windowWidth: Dp,
    scroll: ScrollState,
) {
    val query = SettingsSearchField.query
    if (SettingsSearchField.open) {
        val focus = remember { FocusRequester() }
        BackHandler { SettingsSearchField.close() }
        // Not on coming back from a page the search found: the results are what is wanted then.
        LaunchedEffect(Unit) { if (SettingsSearchField.query.isEmpty()) focus.requestFocus() }
        SearchField(
            query = query,
            onQueryChange = { SettingsSearchField.query = it },
            onSubmit = {},
            focusRequester = focus,
            placeholder = stringResource(R.string.settings_search_hint),
            modifier = Modifier.padding(start = GROUP_INSET, end = GROUP_INSET, bottom = 4.dp),
        )
    }
    // What is left after a keystroke is a different list, and where the last one
    // was scrolled to means nothing in it. The first value is only the page
    // coming back, with its own place already restored.
    LaunchedEffect(Unit) {
        snapshotFlow { SettingsSearchField.open to SettingsSearchField.query }.drop(1).collect { scroll.scrollTo(0) }
    }
    if (query.isBlank()) {
        SettingsHome(prefs, account, actions, windowWidth)
        return
    }
    // Made fresh on every pass rather than remembered: it tallies the rows that
    // answered to the query, and has to start from zero each time that changes.
    val search = SettingsSearch(query)
    val page = SettingsPageContext(prefs, search, actions, tasks, windowWidth, false)
    page.AccountSearchRow()
    SettingsCategory.entries.forEach { category ->
        // A list of names rather than of settings.
        if (category != SettingsCategory.CREDITS) page.Page(category)
    }
    if (!search.anyMatch) MessageState(stringResource(R.string.settings_search_empty, query))
}

/** The rows of [category]. The same ones are drawn on its page and in a search. */
@Composable
private fun SettingsPageContext.Page(category: SettingsCategory) {
    when (category) {
        SettingsCategory.TRANSITIONS -> TransitionsPage()
        SettingsCategory.SOUND -> SoundPage()
        SettingsCategory.PLAYER -> PlayerPage()
        SettingsCategory.LOOK -> LookPage()
        SettingsCategory.LYRICS -> LyricsPage()
        SettingsCategory.QUEUE -> QueuePage()
        SettingsCategory.MY_MUSIC -> MyMusicPage()
        SettingsCategory.YOUTUBE -> YouTubePage()
        SettingsCategory.STORAGE_BACKUP -> StoragePage()
        SettingsCategory.ADVANCED -> AdvancedPage()
        SettingsCategory.ABOUT -> AboutPage()
        SettingsCategory.USB_DAC_AUDIO -> UsbDacPage()
        SettingsCategory.DOWNLOADS -> DownloadsPage()
        SettingsCategory.GENRES -> SettingsGenresSection(search)
        SettingsCategory.ANIMATED_COVERS -> SettingsAnimatedCoversSection(search)
        SettingsCategory.CREDITS -> CreditsSection()
    }
}

/** The account card, as a row a search can find by the services behind it. */
@Composable
private fun SettingsPageContext.AccountSearchRow() {
    val title = stringResource(R.string.account_integrations)
    SearchableSettingsGroup(search, title) {
        openRow(
            key = "account",
            icon = SfIcons.Person,
            title = title,
            explanation = stringResource(R.string.account_integrations_subtitle),
            "discord", "scrobbling", "last.fm", "listenbrainz", "spotify", "google", "youtube",
            onClick = actions.onAccount,
        )
    }
}
