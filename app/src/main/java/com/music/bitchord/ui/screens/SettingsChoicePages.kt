package com.music.bitchord.ui.screens

import com.music.bitchord.ui.icons.SfIcons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.music.bitchord.data.SecureDns
import com.music.bitchord.data.SecureDnsMode
import com.music.bitchord.ui.components.IosSwitch
import androidx.compose.material3.Text
import com.music.bitchord.data.model.HomeSections
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.audio.bitperfect.BitPerfectOutput
import com.music.bitchord.data.settings.AutomixPerformanceMode
import com.music.bitchord.data.settings.AutomixStylePreset
import com.music.bitchord.R
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.DownloadQuality
import com.music.bitchord.data.settings.AppFont
import com.music.bitchord.data.settings.LyricsStyle
import com.music.bitchord.data.settings.NowPlayingLayout
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.ui.player.LyricsStyleSample
import com.music.bitchord.ui.player.NowPlayingLayoutPicker
import com.music.bitchord.ui.player.lyricsStyleLabel
import com.music.bitchord.ui.player.VinylAppearanceEditor
import com.music.bitchord.ui.player.SpeakerAppearanceEditor
import com.music.bitchord.ui.player.TapeDeckAppearanceEditor
import com.music.bitchord.ui.player.fullBleedArtworkAvailable
import java.util.Locale

@Composable
private fun HomeSectionSettings() {
    val overrides by AppSettings.homeSectionOverrides.collectAsStateWithLifecycle()
    val catalog by AppSettings.homeShelfCatalog.collectAsStateWithLifecycle()
    val featured = linkedMapOf(
        HomeSections.CAROUSEL to stringResource(R.string.home_show_carousel),
        HomeSections.CONTINUE to stringResource(R.string.home_continue_listening),
        HomeSections.RELEASE to stringResource(R.string.home_new_from_artists),
        HomeSections.SONG to stringResource(R.string.home_song_recommendations),
        HomeSections.ARTIST to stringResource(R.string.home_artist_recommendations),
    )
    val shelves = linkedMapOf(
        HomeSections.RECENTS to stringResource(R.string.home_recently_played),
        HomeSections.EXPLORE to stringResource(R.string.explore),
        HomeSections.RADIO to stringResource(R.string.radio),
        HomeSections.QUICK_PICKS to stringResource(R.string.shelf_quick_picks),
        HomeSections.MOODS to stringResource(R.string.find_your_mood),
        HomeSections.TOP_SONGS to stringResource(R.string.top_songs),
        HomeSections.TRENDING to stringResource(R.string.home_trending),
    )
    catalog.entries.sortedBy { it.value.lowercase(Locale.ROOT) }.forEach { (key, title) ->
        shelves.putIfAbsent(key, title)
    }
    HomeSectionSwitches(stringResource(R.string.home_featured_carousel), featured, overrides)
    HomeSectionSwitches(stringResource(R.string.home_shelves), shelves, overrides)
}

@Composable
private fun HomeSectionSwitches(title: String, sections: Map<String, String>, overrides: Map<String, Boolean>) {
    SettingsGroup(header = title) {
        sections.entries.forEachIndexed { index, (key, label) ->
            if (index > 0) RowDivider()
            val checked = HomeSections.visible(key, overrides)
            val sectionIcon = when (key) {
                HomeSections.CAROUSEL -> SfIcons.Appearance
                HomeSections.CONTINUE -> SfIcons.PlayCircle
                HomeSections.RELEASE -> SfIcons.AutoAwesome
                HomeSections.SONG -> SfIcons.MusicNote
                HomeSections.ARTIST -> SfIcons.Artist
                HomeSections.RECENTS -> SfIcons.History
                HomeSections.EXPLORE -> SfIcons.Apps
                HomeSections.RADIO -> SfIcons.Radio
                HomeSections.QUICK_PICKS -> SfIcons.PlaylistPlay
                HomeSections.MOODS -> SfIcons.Label
                HomeSections.TOP_SONGS -> SfIcons.BarChart
                HomeSections.TRENDING -> SfIcons.ShowChart
                else -> SfIcons.LibraryMusic
            }
            SettingsRow(
                icon = sectionIcon,
                title = label,
                checked = checked,
                trailing = { IosSwitch(checked = checked, onCheckedChange = { AppSettings.setHomeSectionVisible(key, it) }) },
                onClick = { AppSettings.setHomeSectionVisible(key, !checked) },
            )
        }
    }
}

/**
 * One of [SettingsChoiceKind]'s settings as a page: its options in a card,
 * the one in force ticked, and what the choice is about in the footer. A pick
 * is saved at once and [onChosen] then leaves the page, as the drawer this
 * replaces closed on one.
 */
@Composable
fun SettingsChoicePage(
    choice: SettingsChoiceKind,
    onChosen: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    currentArtwork: String? = null,
    windowWidth: Dp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp,
    windowHeight: Dp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp,
    onOpenChoice: (SettingsChoiceKind) -> Unit = {},
    onSpotifyCanvasAuth: () -> Unit = {},
) {
    // The vinyl editor, and the skin picker in landscape, keep their preview on
    // screen and scroll their own options, so the page around them must not.
    val appMode by AppSettings.appMode.collectAsStateWithLifecycle()
    val localOnly = appMode == com.music.bitchord.data.settings.AppMode.LOCAL_ONLY
    val landscapeWindow = windowWidth > windowHeight && windowWidth >= 560.dp
    val editorPage = choice == SettingsChoiceKind.VINYL_APPEARANCE || choice == SettingsChoiceKind.TAPE_DECK_APPEARANCE ||
        choice == SettingsChoiceKind.SPEAKER_APPEARANCE
    val fixedPage = editorPage || (
        landscapeWindow && choice in listOf(
            SettingsChoiceKind.NOW_PLAYING_LAYOUT,
            SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS,
            SettingsChoiceKind.VINYL_LAYOUT_SETTINGS,
            SettingsChoiceKind.POSTER_LAYOUT_SETTINGS,
            SettingsChoiceKind.TAPE_DECK_LAYOUT_SETTINGS,
            SettingsChoiceKind.SPEAKER_LAYOUT_SETTINGS,
        )
        )
    val pageScroll = rememberScrollState()
    // In landscape the tabs and mini player share one row, so a fixed page
    // reserves only that much instead of the scrolling pages' deeper clearance.
    val pagePadding = if (editorPage && !landscapeWindow) {
        val direction = LocalLayoutDirection.current
        PaddingValues(
            start = contentPadding.calculateStartPadding(direction),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(direction),
            bottom = 0.dp,
        )
    } else if (fixedPage && landscapeWindow) {
        val direction = LocalLayoutDirection.current
        val oneRow = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp
        PaddingValues(
            start = contentPadding.calculateStartPadding(direction),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(direction),
            bottom = minOf(contentPadding.calculateBottomPadding(), oneRow),
        )
    } else contentPadding
    Column(
        modifier
            .fillMaxWidth()
            .then(if (fixedPage) Modifier.fillMaxHeight() else Modifier.verticalScroll(pageScroll))
            .padding(pagePadding),
    ) {
        when (choice) {
            SettingsChoiceKind.AUDIO_QUALITY_WIFI, SettingsChoiceKind.AUDIO_QUALITY_CELLULAR -> {
                val wifi = choice == SettingsChoiceKind.AUDIO_QUALITY_WIFI
                val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
                val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
                ChoiceGroup(
                    // Best first — the option most people want shouldn't be last.
                    options = AudioQuality.entries.reversed(),
                    selected = if (wifi) wifiQuality else cellularQuality,
                    label = { it.settingsLocalizedLabel() },
                    detail = { stringResource(R.string.quality_hourly, it.detail, it.hourly) },
                    footer = stringResource(
                        R.string.audio_quality_connection,
                        stringResource(if (wifi) R.string.wifi else R.string.mobile_data).lowercase(Locale.getDefault()),
                    ),
                ) { quality ->
                    // Writes the one ceiling being edited and nothing else —
                    // which sources a rung consults is read per stream off the
                    // connection in force; see [AudioQuality.permits].
                    if (wifi) AppSettings.setAudioQualityWifi(quality) else AppSettings.setAudioQualityCellular(quality)
                    onChosen()
                }
            }

            // Priced per track rather than per hour, unlike the streaming
            // ceilings: a stream is paid for again on every replay, a download
            // once. Same list, different question.
            SettingsChoiceKind.DOWNLOAD_QUALITY -> {
                val selected by AppSettings.downloadQuality.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = DownloadQuality.entries.reversed(),
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = { stringResource(R.string.quality_per_track, it.detail, it.perTrack) },
                    footer = stringResource(R.string.download_quality_dialog_subtitle),
                ) { quality ->
                    AppSettings.setDownloadQuality(quality)
                    onChosen()
                }
            }

            SettingsChoiceKind.DOWNLOAD_SAVE_TO -> {
                DownloadSaveToChoicePage(onChosen = onChosen)
            }

            SettingsChoiceKind.DOWNLOAD_TEMPLATE -> {
                DownloadTemplateEditorPage(isPlaylist = false, onSaved = onChosen)
            }

            SettingsChoiceKind.DOWNLOAD_PLAYLIST_TEMPLATE -> {
                DownloadTemplateEditorPage(isPlaylist = true, onSaved = onChosen)
            }

            SettingsChoiceKind.AUTOMIX_PERFORMANCE -> {
                val selected by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = AutomixPerformanceMode.entries,
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = {
                        stringResource(
                            when (it) {
                                AutomixPerformanceMode.EFFICIENT -> R.string.automix_mode_efficient_subtitle
                                AutomixPerformanceMode.BALANCED -> R.string.automix_mode_balanced_subtitle
                                AutomixPerformanceMode.PERFORMANCE -> R.string.automix_mode_performance_subtitle
                            },
                        )
                    },
                    preview = { mode -> AutomixPerformancePreview(mode = mode, compact = true) },
                    footer = stringResource(R.string.automix_performance_warning),
                ) { mode ->
                    AppSettings.setAutomixPerformanceMode(mode)
                    onChosen()
                }
            }

            SettingsChoiceKind.AUTOMIX_STYLE -> {
                val selected by AppSettings.automixStylePreset.collectAsStateWithLifecycle()
                val smartFade by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
                val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
                val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
                val stylePreviewPhase = rememberAutomixPreviewPhase(
                    active = smartFade && !bitPerfectReady && !reduceAnimation,
                )
                ChoiceGroup(
                    options = AutomixStylePreset.entries,
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = {
                        stringResource(
                            when (it) {
                                AutomixStylePreset.AUTO -> R.string.automix_style_auto_subtitle
                                AutomixStylePreset.SMOOTH -> R.string.automix_style_smooth_subtitle
                                AutomixStylePreset.RISE -> R.string.automix_style_rise_subtitle
                                AutomixStylePreset.CLUB_BLEND -> R.string.automix_style_club_blend_subtitle
                                AutomixStylePreset.FADE -> R.string.automix_style_fade_subtitle
                            },
                        )
                    },
                    preview = { preset ->
                        AutomixStylePreview(
                            preset = preset,
                            phase = stylePreviewPhase,
                            compact = true,
                        )
                    },
                    footer = stringResource(R.string.automix_style_footer),
                ) { preset ->
                    AppSettings.setAutomixStylePreset(preset)
                    onChosen()
                }
            }

            SettingsChoiceKind.HOME -> HomeSectionSettings()
            SettingsChoiceKind.NOW_PLAYING_LAYOUT,
            SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS,
            SettingsChoiceKind.VINYL_LAYOUT_SETTINGS,
            SettingsChoiceKind.POSTER_LAYOUT_SETTINGS,
            SettingsChoiceKind.TAPE_DECK_LAYOUT_SETTINGS,
            SettingsChoiceKind.SPEAKER_LAYOUT_SETTINGS -> NowPlayingLayoutChoiceSection(
                choice = choice,
                fixedPage = fixedPage,
                localOnly = localOnly,
                currentArtwork = currentArtwork,
                windowWidth = windowWidth,
                windowHeight = windowHeight,
                onChosen = onChosen,
                onOpenChoice = onOpenChoice,
                onSpotifyCanvasAuth = onSpotifyCanvasAuth,
            )
            SettingsChoiceKind.VINYL_APPEARANCE -> {
                val appearance by AppSettings.vinylAppearance.collectAsStateWithLifecycle()
                val bottomClearance = if (landscapeWindow) 0.dp else contentPadding.calculateBottomPadding()
                VinylAppearanceEditor(
                    appearance, AppSettings::setVinylAppearance, currentArtwork,
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = ROW_INSET),
                    availableHeight = windowHeight,
                    bottomContentPadding = bottomClearance,
                )
            }
            SettingsChoiceKind.TAPE_DECK_APPEARANCE -> TapeDeckAppearancePage(
                currentArtwork, windowHeight, if (landscapeWindow) 0.dp else contentPadding.calculateBottomPadding(),
            )
            SettingsChoiceKind.SPEAKER_APPEARANCE -> SpeakerAppearancePage(
                currentArtwork, windowHeight, if (landscapeWindow) 0.dp else contentPadding.calculateBottomPadding(),
            )
            SettingsChoiceKind.LYRICS_STYLE -> {
                val style by AppSettings.lyricsStyle.collectAsStateWithLifecycle()
                LyricsStyleSample(style, Modifier.fillMaxWidth().padding(ROW_INSET))
                ChoiceGroup(
                    options = LyricsStyle.entries - LyricsStyle.DEFAULT,
                    selected = style,
                    label = { lyricsStyleLabel(it) },
                    footer = stringResource(R.string.lyrics_style_scope),
                    onSelect = AppSettings::setLyricsStyle,
                )
            }
            SettingsChoiceKind.FONT -> {
                val selected by AppSettings.appFont.collectAsStateWithLifecycle()
                ChoiceGroup(
                    options = AppFont.entries,
                    selected = selected,
                    label = { it.localizedLabel() },
                    detail = { it.description() },
                    footer = stringResource(R.string.font_footer),
                ) { font ->
                    AppSettings.setAppFont(font)
                    onChosen()
                }
            }

            SettingsChoiceKind.SECURE_DNS -> {
                SecureDnsChoiceSection(onChosen = onChosen)
            }

            else -> SettingsSimpleChoice(choice, onChosen)
        }
        if (!fixedPage) Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun SecureDnsChoiceSection(onChosen: () -> Unit) {
    val savedMode by AppSettings.secureDnsMode.collectAsStateWithLifecycle()
    val savedCustomUrl by AppSettings.secureDnsCustomUrl.collectAsStateWithLifecycle()
    var customExpanded by rememberSaveable { mutableStateOf(savedMode == SecureDnsMode.CUSTOM) }
    var draftUrl by rememberSaveable(savedCustomUrl) { mutableStateOf(savedCustomUrl) }
    var showError by rememberSaveable { mutableStateOf(false) }

    val saveCustom: () -> Unit = {
        val normalized = SecureDns.normalizeCustomUrl(draftUrl)
        if (normalized != null) {
            showError = false
            AppSettings.setSecureDns(SecureDnsMode.CUSTOM, normalized)
            onChosen()
        } else {
            showError = true
        }
    }

    ChoiceGroup(
        options = SecureDnsMode.entries,
        selected = if (customExpanded) SecureDnsMode.CUSTOM else savedMode,
        label = { it.localizedLabel() },
        detail = { mode ->
            when (mode) {
                SecureDnsMode.OFF -> stringResource(R.string.secure_dns_off_detail)
                SecureDnsMode.CUSTOM -> savedCustomUrl.ifBlank { stringResource(R.string.secure_dns_custom_detail) }
                else -> mode.endpointUrl.orEmpty().removePrefix("https://")
            }
        },
        footer = if (customExpanded) null else stringResource(R.string.secure_dns_footer),
    ) { picked ->
        if (picked == SecureDnsMode.CUSTOM) {
            customExpanded = true
            showError = false
        } else {
            customExpanded = false
            showError = false
            AppSettings.setSecureDnsMode(picked)
            onChosen()
        }
    }

    if (customExpanded) {
        Spacer(Modifier.height(12.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ROW_INSET),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = draftUrl,
                    onValueChange = {
                        draftUrl = it
                        if (showError) showError = false
                    },
                    label = { Text(stringResource(R.string.secure_dns_custom_url_label)) },
                    placeholder = { Text(stringResource(R.string.secure_dns_custom_url_placeholder)) },
                    singleLine = true,
                    isError = showError,
                    supportingText = if (showError) {
                        { Text(stringResource(R.string.secure_dns_custom_url_invalid)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { saveCustom() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(onClick = saveCustom) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.secure_dns_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = ROW_INSET + 4.dp, vertical = 12.dp),
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.NowPlayingLayoutChoiceSection(
    choice: SettingsChoiceKind,
    fixedPage: Boolean,
    localOnly: Boolean,
    currentArtwork: String?,
    windowWidth: Dp,
    windowHeight: Dp,
    onChosen: () -> Unit,
    onOpenChoice: (SettingsChoiceKind) -> Unit,
    onSpotifyCanvasAuth: () -> Unit,
) {
    val layout by AppSettings.nowPlayingLayout.collectAsStateWithLifecycle()
    var defaultHide by rememberSaveable { mutableStateOf(AppSettings.hideVolumeBar.value) }
    var vinylHide by rememberSaveable { mutableStateOf(AppSettings.hideVinylVolumeBar.value) }
    var posterHide by rememberSaveable { mutableStateOf(AppSettings.hidePosterVolumeBar.value) }
    var tapeDeckHide by rememberSaveable { mutableStateOf(AppSettings.hideTapeDeckVolumeBar.value) }
    var speakerHide by rememberSaveable { mutableStateOf(AppSettings.hideSpeakerVolumeBar.value) }
    var fullBleed by rememberSaveable { mutableStateOf(AppSettings.fullBleedArtwork.value) }
    var nativeAspect by rememberSaveable { mutableStateOf(AppSettings.nativeAspectArtwork.value) }
    var theme by rememberSaveable { mutableStateOf(AppSettings.playerTheme.value) }
    var cellular by rememberSaveable { mutableStateOf(AppSettings.canvasOverCellular.value) }
    var autoHide by rememberSaveable { mutableStateOf(AppSettings.spotifyCanvasAutoHide.value) }
    val coversEnabled by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val posterVisualizer by AppSettings.posterVisualizer.collectAsStateWithLifecycle()
    val posterInteractiveLyrics by AppSettings.posterInteractiveLyrics.collectAsStateWithLifecycle()
    val posterAnimatedArtwork by AppSettings.posterAnimatedArtwork.collectAsStateWithLifecycle()
    val vinylLandscapeFullDisc by AppSettings.vinylLandscapeFullDisc.collectAsStateWithLifecycle()
    val hideVolume: (NowPlayingLayout) -> Boolean = { skin ->
        when (skin) {
            NowPlayingLayout.DEFAULT -> defaultHide
            NowPlayingLayout.VINYL -> vinylHide
            NowPlayingLayout.POSTER -> posterHide
            NowPlayingLayout.TAPE_DECK -> tapeDeckHide
            NowPlayingLayout.SPEAKER -> speakerHide
        }
    }
    NowPlayingLayoutPicker(
        selected = layout,
        initialPage = when (choice) {
            SettingsChoiceKind.DEFAULT_LAYOUT_SETTINGS -> NowPlayingLayout.DEFAULT
            SettingsChoiceKind.VINYL_LAYOUT_SETTINGS -> NowPlayingLayout.VINYL
            SettingsChoiceKind.POSTER_LAYOUT_SETTINGS -> NowPlayingLayout.POSTER
            SettingsChoiceKind.TAPE_DECK_LAYOUT_SETTINGS -> NowPlayingLayout.TAPE_DECK
            SettingsChoiceKind.SPEAKER_LAYOUT_SETTINGS -> NowPlayingLayout.SPEAKER
            else -> layout
        },
        onApply = {
            AppSettings.applyNowPlayingLayoutSettings(
                it, defaultHide, vinylHide, posterHide, fullBleed, theme, cellular, autoHide, tapeDeckHide,
                speakerHide, nativeAspect,
            )
            onChosen()
        },
        onDismiss = onChosen,
        modifier = if (fixedPage) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
        showTitle = false,
        artwork = currentArtwork,
        hideVolumeFor = hideVolume,
        defaultArtworkFullBleed = fullBleed,
        defaultArtworkNativeAspect = nativeAspect,
        defaultPlayerTheme = theme,
        availableHeight = windowHeight,
        options = { skin ->
            Column(Modifier.fillMaxWidth()) {
                if (skin == NowPlayingLayout.VINYL) {
                    SettingsRow(
                        icon = SfIcons.Appearance,
                        title = stringResource(R.string.vinyl_appearance),
                        trailing = { Chevron() },
                        onClick = { onOpenChoice(SettingsChoiceKind.VINYL_APPEARANCE) },
                    )
                }
                if (skin == NowPlayingLayout.TAPE_DECK) {
                    TapeDeckAppearanceRow { onOpenChoice(SettingsChoiceKind.TAPE_DECK_APPEARANCE) }
                }
                if (skin == NowPlayingLayout.SPEAKER) {
                    SettingsRow(
                        icon = SfIcons.Appearance,
                        title = stringResource(R.string.speaker_appearance),
                        trailing = { Chevron() },
                        onClick = { onOpenChoice(SettingsChoiceKind.SPEAKER_APPEARANCE) },
                    )
                }
                val volumeHidden = hideVolume(skin)
                val setVolumeHidden: (Boolean) -> Unit = { hidden ->
                    when (skin) {
                        NowPlayingLayout.DEFAULT -> defaultHide = hidden
                        NowPlayingLayout.VINYL -> vinylHide = hidden
                        NowPlayingLayout.POSTER -> posterHide = hidden
                        NowPlayingLayout.TAPE_DECK -> tapeDeckHide = hidden
                        NowPlayingLayout.SPEAKER -> speakerHide = hidden
                    }
                }
                SettingsRow(
                    icon = SfIcons.VolumeOff,
                    title = stringResource(R.string.hide_volume_bar),
                    trailing = { IosSwitch(checked = volumeHidden, onCheckedChange = setVolumeHidden) },
                    onClick = { setVolumeHidden(!volumeHidden) },
                )
                if (skin == NowPlayingLayout.VINYL) {
                    SettingsRow(
                        icon = SfIcons.Album,
                        title = stringResource(R.string.vinyl_landscape_full_disc),
                        subtitle = stringResource(R.string.vinyl_landscape_full_disc_subtitle),
                        trailing = { IosSwitch(checked = vinylLandscapeFullDisc, onCheckedChange = AppSettings::setVinylLandscapeFullDisc) },
                        onClick = { AppSettings.setVinylLandscapeFullDisc(!vinylLandscapeFullDisc) },
                    )
                }
                if (skin == NowPlayingLayout.TAPE_DECK) TapeDeckWholeReelsRow()
                if (skin == NowPlayingLayout.POSTER) {
                    SettingsRow(
                        icon = SfIcons.GraphicEq,
                        title = stringResource(R.string.poster_visualizer),
                        subtitle = stringResource(R.string.poster_visualizer_subtitle),
                        trailing = { IosSwitch(checked = posterVisualizer, onCheckedChange = AppSettings::setPosterVisualizer) },
                        onClick = { AppSettings.setPosterVisualizer(!posterVisualizer) },
                    )
                    SettingsRow(
                        icon = SfIcons.Notes,
                        title = stringResource(R.string.synced_lyrics),
                        subtitle = stringResource(R.string.poster_live_lyrics_subtitle),
                        trailing = { IosSwitch(checked = syncedLyrics, onCheckedChange = AppSettings::setSyncedLyrics) },
                        onClick = { AppSettings.setSyncedLyrics(!syncedLyrics) },
                    )
                    SettingsRow(
                        icon = SfIcons.AutoAwesome,
                        title = stringResource(R.string.poster_interactive_lyrics),
                        subtitle = stringResource(R.string.poster_interactive_lyrics_subtitle),
                        trailing = { IosSwitch(checked = posterInteractiveLyrics, onCheckedChange = AppSettings::setPosterInteractiveLyrics) },
                        onClick = { AppSettings.setPosterInteractiveLyrics(!posterInteractiveLyrics) },
                    )
                    if (!localOnly) {
                        SettingsRow(
                            icon = SfIcons.AutoAwesome,
                            title = stringResource(R.string.poster_animated_artwork),
                            subtitle = stringResource(R.string.poster_animated_artwork_subtitle),
                            trailing = { IosSwitch(checked = posterAnimatedArtwork, onCheckedChange = AppSettings::setPosterAnimatedArtwork) },
                            onClick = { AppSettings.setPosterAnimatedArtwork(!posterAnimatedArtwork) },
                        )
                    }
                }
                if (skin == NowPlayingLayout.DEFAULT) {
                    if (fullBleedArtworkAvailable(windowWidth)) {
                        SettingsRow(
                            icon = SfIcons.Fullscreen,
                            title = stringResource(R.string.full_screen_cover_art),
                            subtitle = stringResource(R.string.full_screen_cover_art_subtitle),
                            trailing = { IosSwitch(checked = fullBleed, onCheckedChange = { fullBleed = it }) },
                            onClick = { fullBleed = !fullBleed },
                        )
                    }
                    if (!fullBleed || !fullBleedArtworkAvailable(windowWidth)) {
                        SettingsRow(
                            icon = SfIcons.Appearance,
                            title = stringResource(R.string.native_aspect_cover_art),
                            subtitle = stringResource(R.string.native_aspect_cover_art_subtitle),
                            trailing = { IosSwitch(checked = nativeAspect, onCheckedChange = { nativeAspect = it }) },
                            onClick = { nativeAspect = !nativeAspect },
                        )
                    }
                    SettingsRow(
                        icon = SfIcons.Gradient,
                        title = stringResource(R.string.player_theme),
                        subtitle = theme.description(),
                    )
                    SegmentedControl(
                        options = PlayerTheme.entries.map { it.localizedLabel() },
                        selectedIndex = theme.ordinal,
                        onSelect = { theme = PlayerTheme.entries[it] },
                        modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, top = 4.dp, bottom = 8.dp),
                    )
                    if (!localOnly) {
                        SettingsRow(
                            icon = SfIcons.AutoAwesome,
                            title = stringResource(R.string.animated_cover_art),
                            subtitle = stringResource(R.string.animated_cover_art_subtitle),
                            trailing = { IosSwitch(checked = coversEnabled, onCheckedChange = AppSettings::setAnimatedCanvas) },
                            onClick = { AppSettings.setAnimatedCanvas(!coversEnabled) },
                        )
                        if (coversEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onSpotifyCanvasAuth)
                                    .padding(start = TEXT_INSET, end = ROW_INSET, top = 4.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.integrate_spotify_canvas),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.width(16.dp))
                                Chevron()
                            }
                            SettingsSubRow(
                                stringResource(R.string.animated_cover_cellular),
                                checked = cellular,
                                onCheckedChange = { cellular = it },
                                icon = SfIcons.SignalCellularAlt,
                            )
                            SettingsSubRow(
                                stringResource(R.string.spotify_canvas_auto_hide),
                                checked = autoHide,
                                onCheckedChange = { autoHide = it },
                                subtitle = stringResource(R.string.spotify_canvas_auto_hide_subtitle),
                                icon = SfIcons.VisibilityOff,
                            )
                        }
                    }
                }
            }
        },
    )
}

/** Tape Deck layout options: opens the Tape Deck appearance page. */
@Composable
private fun TapeDeckAppearanceRow(onOpen: () -> Unit) {
    SettingsRow(
        icon = SfIcons.Appearance,
        title = stringResource(R.string.tape_deck_appearance),
        trailing = { Chevron() },
        onClick = onOpen,
    )
}

/**
 * Tape Deck layout options for landscape: whole reels instead of cropped by the screen edges and, with
 * whole reels, whether they sit level with each other instead of staggered. Portrait always keeps the
 * original cropped reels.
 */
@Composable
private fun TapeDeckWholeReelsRow() {
    val whole by AppSettings.tapeDeckWholeReels.collectAsStateWithLifecycle()
    val level by AppSettings.tapeDeckReelsLevel.collectAsStateWithLifecycle()
    SettingsRow(
        icon = SfIcons.Album,
        title = stringResource(R.string.tape_deck_whole_reels),
        subtitle = stringResource(R.string.tape_deck_whole_reels_subtitle),
        trailing = { IosSwitch(checked = whole, onCheckedChange = AppSettings::setTapeDeckWholeReels) },
        onClick = { AppSettings.setTapeDeckWholeReels(!whole) },
    )
    if (whole) {
        SettingsRow(
            icon = SfIcons.Album,
            title = stringResource(R.string.tape_deck_reels_level),
            subtitle = stringResource(R.string.tape_deck_reels_level_subtitle),
            trailing = { IosSwitch(checked = level, onCheckedChange = AppSettings::setTapeDeckReelsLevel) },
            onClick = { AppSettings.setTapeDeckReelsLevel(!level) },
        )
    }
}

/** The Tape Deck appearance page, laid out as the Vinyl one is. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.TapeDeckAppearancePage(
    artwork: String?,
    windowHeight: androidx.compose.ui.unit.Dp,
    bottomClearance: androidx.compose.ui.unit.Dp,
) {
    val appearance by AppSettings.tapeDeckAppearance.collectAsStateWithLifecycle()
    TapeDeckAppearanceEditor(
        appearance, AppSettings::setTapeDeckAppearance, artwork,
        Modifier.fillMaxWidth().weight(1f).padding(horizontal = ROW_INSET),
        availableHeight = windowHeight,
        bottomContentPadding = bottomClearance,
    )
}

/** The Speaker appearance page, laid out as the Tape Deck one is, with the cone's "Move with the music" switch. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SpeakerAppearancePage(
    artwork: String?,
    windowHeight: androidx.compose.ui.unit.Dp,
    bottomClearance: androidx.compose.ui.unit.Dp,
) {
    val appearance by AppSettings.speakerAppearance.collectAsStateWithLifecycle()
    SpeakerAppearanceEditor(
        appearance, AppSettings::setSpeakerAppearance, artwork,
        Modifier.fillMaxWidth().weight(1f).padding(horizontal = ROW_INSET),
        availableHeight = windowHeight,
        bottomContentPadding = bottomClearance,
    ) {
        val full = appearance.fullSpeaker
        SettingsRow(
            icon = SfIcons.Fullscreen,
            title = stringResource(R.string.speaker_show_whole),
            subtitle = stringResource(R.string.speaker_show_whole_subtitle),
            trailing = {
                IosSwitch(checked = full, onCheckedChange = { AppSettings.setSpeakerAppearance(appearance.copy(fullSpeaker = it)) })
            },
            onClick = { AppSettings.setSpeakerAppearance(appearance.copy(fullSpeaker = !full)) },
        )
        val moving = appearance.moveWithMusic
        SettingsRow(
            icon = SfIcons.GraphicEq,
            title = stringResource(R.string.speaker_move_with_music),
            subtitle = stringResource(R.string.speaker_move_with_music_subtitle),
            trailing = {
                IosSwitch(checked = moving, onCheckedChange = { AppSettings.setSpeakerAppearance(appearance.copy(moveWithMusic = it)) })
            },
            onClick = { AppSettings.setSpeakerAppearance(appearance.copy(moveWithMusic = !moving)) },
        )
    }
}
