package com.music.bitchord.ui.screens

import com.music.bitchord.data.settings.CoverMotion
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import com.music.bitchord.R
import com.music.bitchord.data.LocalDuplicateDetector
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.LocalStorageVolumes
import com.music.bitchord.data.canvas.LibraryCovers
import com.music.bitchord.data.canvas.LibraryCoversModel
import com.music.bitchord.data.lyrics.translationLanguageName
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.KeepScreenOnMode
import com.music.bitchord.data.settings.LibraryScrollStyle
import com.music.bitchord.data.settings.LocalIgnoreArticles
import com.music.bitchord.data.settings.LocalLegacyScanMode
import com.music.bitchord.data.settings.LocalMusicLayout
import com.music.bitchord.data.settings.LocalMusicScanMode
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.ui.app.setReleaseAlerts
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.languageDisplayNameRes
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.performance.resolvePerformanceRefreshRate
import com.music.bitchord.ui.performance.supportedPerformanceRefreshRates
import com.music.bitchord.ui.player.fullBleedArtworkAvailable
import com.music.bitchord.ui.player.lyricsStyleLabel
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The player: its cover, its colours and what is drawn on it. */
@Composable
internal fun SettingsPageContext.PlayerPage() {
    val page = stringResource(SettingsCategory.PLAYER.title)
    val fullBleed by AppSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val nativeAspect by AppSettings.nativeAspectArtwork.collectAsStateWithLifecycle()
    val theme by AppSettings.playerTheme.collectAsStateWithLifecycle()
    val hideVolumeBar by AppSettings.hideVolumeBar.collectAsStateWithLifecycle()
    val fullBleedFits = fullBleedArtworkAvailable(windowWidth)
    SearchableSettingsGroup(search, page) {
        switchRow(
            key = "player_full_bleed",
            icon = SfIcons.Fullscreen,
            title = stringResource(R.string.full_screen_cover_art),
            explanation = stringResource(R.string.full_screen_cover_art_subtitle),
            checked = fullBleed,
            onChange = AppSettings::setFullBleedArtwork,
            // Keeps the words of the row it hides, so a search still finds the way to it.
            "artwork", "cover", "aspect", "native", stringResource(R.string.native_aspect_cover_art),
            enabled = fullBleedFits,
        )
        if (!fullBleed || !fullBleedFits) {
            switchRow(
                key = "player_native_aspect",
                icon = SfIcons.Appearance,
                title = stringResource(R.string.native_aspect_cover_art),
                explanation = stringResource(R.string.native_aspect_cover_art_subtitle),
                checked = nativeAspect,
                onChange = AppSettings::setNativeAspectArtwork,
                "artwork", "cover", "aspect", "ratio", "native", "scale", "square",
            )
        }
        openRow(
            key = "player_theme",
            icon = SfIcons.Gradient,
            title = stringResource(R.string.player_theme),
            explanation = stringResource(R.string.player_theme_subtitle),
            "theme", "background", "colour", "color",
            value = theme.localizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.PLAYER_THEME) }
        // Saved the other way round, as "hide".
        switchRow(
            key = "player_volume_bar",
            icon = SfIcons.VolumeUp,
            title = stringResource(R.string.volume_bar),
            explanation = stringResource(R.string.volume_bar_subtitle),
            checked = !hideVolumeBar,
            onChange = { AppSettings.setHideVolumeBar(!it) },
            "volume", "slider", "hide",
        )
        switchRow(
            key = "player_total_duration",
            icon = SfIcons.Clock,
            title = stringResource(R.string.show_total_duration),
            explanation = stringResource(R.string.show_total_duration_subtitle),
            checked = prefs.showTotalDuration,
            onChange = AppSettings::setShowTotalDuration,
            "seek bar", "remaining time", "duration", "song length",
        )
        switchRow(
            key = "player_status_bar",
            icon = SfIcons.WebAssetOff,
            title = stringResource(R.string.hide_status_bar_in_player),
            explanation = stringResource(R.string.hide_status_bar_in_player_subtitle),
            checked = prefs.hideStatusBarInPlayer,
            onChange = AppSettings::setHideStatusBarInPlayer,
            "status bar", "immersive", "fullscreen",
        )
        switchRow(
            key = "player_song_status",
            icon = SfIcons.VisibilityOff,
            title = stringResource(R.string.hide_song_status),
            explanation = stringResource(R.string.hide_song_status_subtitle),
            checked = prefs.hideSongStatus,
            onChange = AppSettings::setHideSongStatus,
            "source", "played by",
        )
    }
    AnimatedCoverRows(page)
}

/** Moving covers on the player, and what only applies while they are on. */
@Composable
private fun SettingsPageContext.AnimatedCoverRows(page: String) {
    val animatedCovers by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val overCellular by AppSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val coverMotion by AppSettings.coverMotion.collectAsStateWithLifecycle()
    val autoHide by AppSettings.spotifyCanvasAutoHide.collectAsStateWithLifecycle()
    val library by LibraryCovers.overview.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, page, header = stringResource(R.string.animated_covers)) {
        switchRow(
            key = "player_animated_covers",
            icon = SfIcons.Video,
            title = stringResource(R.string.animated_cover_art),
            explanation = stringResource(R.string.animated_cover_art_subtitle),
            checked = animatedCovers,
            onChange = AppSettings::setAnimatedCanvas,
            "canvas", "video", "spotify", "cellular", "mobile data", "auto hide", "motion",
        )
        if (animatedCovers) {
            optionsRow(
                key = "cover_motion",
                icon = SfIcons.Apps,
                title = stringResource(R.string.cover_motion),
                explanation = stringResource(R.string.cover_motion_subtitle),
                options = CoverMotion.entries.map { stringResource(it.label()) },
                selectedIndex = coverMotion.ordinal,
                onSelect = { AppSettings.setCoverMotion(CoverMotion.entries[it]) },
                "canvas", "video", "motion", "home", "queue", "battery",
            )
        }
        switchRow(
            key = "player_covers_library",
            icon = SfIcons.LibraryMusic,
            title = stringResource(R.string.covers_library_search),
            explanation = stringResource(R.string.covers_library_search_subtitle, LibraryCoversModel.DAILY_LIMIT),
            checked = library.enabled,
            onChange = LibraryCovers::setEnabled,
            "canvas", "video", "library", "daily",
        )
        openRow(
            key = "player_covers_space",
            icon = SfIcons.Storage,
            title = stringResource(R.string.covers_space_limit),
            explanation = stringResource(R.string.covers_space_limit_subtitle),
            "canvas", "storage", "space", stringResource(R.string.saved_animated_covers),
            value = "${library.limitGb} GB",
        ) { actions.onOpenSection(SettingsCategory.ANIMATED_COVERS) }
        if (animatedCovers) {
            switchRow(
                key = "player_canvas_auto_hide",
                icon = SfIcons.VisibilityOff,
                title = stringResource(R.string.spotify_canvas_auto_hide),
                explanation = stringResource(R.string.spotify_canvas_auto_hide_subtitle),
                checked = autoHide,
                onChange = AppSettings::setSpotifyCanvasAutoHide,
                "spotify", "canvas", "auto hide",
            )
            openRow(
                key = "player_spotify_canvas",
                icon = SfIcons.Extension,
                title = stringResource(R.string.integrate_spotify_canvas),
                explanation = stringResource(R.string.integrate_spotify_canvas_subtitle),
                "spotify", "canvas",
                onClick = actions.onSpotifyCanvas,
            )
            switchRow(
                key = "player_canvas_cellular",
                icon = SfIcons.SignalCellularAlt,
                title = stringResource(R.string.animated_cover_cellular),
                explanation = stringResource(R.string.animated_cover_cellular_subtitle),
                checked = overCellular,
                onChange = AppSettings::setCanvasOverCellular,
                "canvas", "cellular", "mobile data",
            )
        }
    }
}

private fun CoverMotion.label(): Int = when (this) {
    CoverMotion.ALL -> R.string.cover_motion_all
    CoverMotion.SOME -> R.string.cover_motion_some
    CoverMotion.OFF -> R.string.cover_motion_off
}

/** How the whole app looks. */
@Composable
internal fun SettingsPageContext.LookPage() {
    val page = stringResource(SettingsCategory.LOOK.title)
    val keepScreenOn by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, page) {
        optionsRow(
            key = "theme",
            icon = Icons.Rounded.LightMode,
            title = stringResource(R.string.theme),
            explanation = stringResource(R.string.theme_subtitle),
            options = ThemeMode.entries.map { it.localizedLabel() },
            selectedIndex = ThemeMode.entries.indexOf(prefs.theme),
            onSelect = { AppSettings.setThemeMode(ThemeMode.entries[it]) },
            "dark mode", "light mode", "amoled", "black",
        )
        openRow(
            key = "font",
            icon = SfIcons.Font,
            title = stringResource(R.string.font),
            explanation = stringResource(R.string.font_subtitle),
            "typeface", "sf pro", "legacy",
            value = prefs.appFont.localizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.FONT) }
        openRow(
            key = "app_icon",
            icon = SfIcons.Apps,
            title = stringResource(R.string.app_icon),
            explanation = stringResource(R.string.app_icon_subtitle),
            "icon", "launcher", "logo",
        ) { actions.onOpenChoice(SettingsChoiceKind.APP_ICON) }
        val language = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            ?: Locale.getDefault().toLanguageTag()
        openRow(
            key = "language",
            icon = SfIcons.Language,
            title = stringResource(R.string.app_language),
            explanation = stringResource(R.string.app_language_subtitle),
            "language", "locale", "translate",
            value = stringResource(languageDisplayNameRes(language)),
            onClick = actions.onAppLanguage,
        )
        optionsRow(
            key = "keep_screen_on",
            icon = Icons.Rounded.Visibility,
            title = stringResource(R.string.keep_screen_on),
            explanation = stringResource(R.string.keep_screen_on_subtitle),
            options = KeepScreenOnMode.entries.map { it.localizedLabel() },
            selectedIndex = KeepScreenOnMode.entries.indexOf(keepScreenOn),
            onSelect = { AppSettings.setKeepScreenOn(KeepScreenOnMode.entries[it]) },
            "awake", "sleep", "timeout", "display", "now playing", "screen",
        )
    }
    GlassAndMotionRows(page)
    CoverMovementRows(page)
    ReleasePageRows(page)
}

@Composable
private fun SettingsPageContext.GlassAndMotionRows(page: String) {
    val glassSupported = isGlassSupported()
    SearchableSettingsGroup(search, page, header = stringResource(R.string.look_glass_header)) {
        switchRow(
            key = "liquid_glass",
            icon = SfIcons.AutoAwesome,
            title = stringResource(R.string.liquid_glass),
            explanation = stringResource(
                if (glassSupported) R.string.liquid_glass_subtitle else R.string.liquid_glass_unavailable,
            ),
            checked = prefs.liquidGlass,
            onChange = AppSettings::setLiquidGlass,
            "glass", "blur", "refraction",
            stringResource(R.string.glass_performance), stringResource(R.string.progressive_blur),
            enabled = glassSupported,
        )
        // They qualify the glass, so they are only there while it is on.
        // Progressive blur has its own switch because it costs frames of its own.
        if (prefs.liquidGlass && glassSupported) {
            switchRow(
                key = "glass_performance",
                icon = SfIcons.Performance,
                title = stringResource(R.string.glass_performance),
                explanation = stringResource(R.string.glass_performance_subtitle),
                checked = prefs.glassPerformance,
                onChange = AppSettings::setGlassPerformance,
                "glass", "performance", "refraction", "frosted", "lag",
            )
            switchRow(
                key = "progressive_blur",
                icon = SfIcons.BlurOn,
                title = stringResource(R.string.progressive_blur),
                explanation = stringResource(R.string.progressive_blur_subtitle),
                checked = prefs.progressiveBlur,
                onChange = AppSettings::setProgressiveBlur,
                "blur", "status bar", "top",
            )
        }
        switchRow(
            key = "reduce_blur",
            icon = SfIcons.BlurOff,
            title = stringResource(R.string.reduce_dynamic_blur),
            explanation = stringResource(R.string.reduce_dynamic_blur_subtitle),
            checked = prefs.reduceDynamicBlur,
            onChange = AppSettings::setReduceDynamicBlur,
            "blur", "performance",
        )
        switchRow(
            key = "blend_effects",
            icon = SfIcons.Gradient,
            title = stringResource(R.string.disable_blend_effects),
            explanation = stringResource(R.string.disable_blend_effects_subtitle),
            checked = prefs.disableBlendEffects,
            onChange = AppSettings::setDisableBlendEffects,
            "blend", "blending", "colour", "color", "tint", "player", "menu",
        )
        switchRow(
            key = "reduce_animation",
            icon = SfIcons.MotionPhotosOff,
            title = stringResource(R.string.reduce_animation),
            explanation = stringResource(R.string.reduce_animation_subtitle),
            checked = prefs.reduceAnimation,
            onChange = AppSettings::setReduceAnimation,
            "motion", "animation",
        )
    }
}

/** The pages of albums, playlists and artists. */
@Composable
private fun SettingsPageContext.ReleasePageRows(page: String) {
    SearchableSettingsGroup(search, page, header = stringResource(R.string.look_releases_header)) {
        // Listed at every width: the page itself keeps the framed sleeve
        // wherever a square the window's width wouldn't fit — see [ReleaseHeader].
        switchRow(
            key = "detail_cover",
            icon = SfIcons.Fullscreen,
            title = stringResource(R.string.full_screen_detail_cover),
            explanation = stringResource(R.string.full_screen_detail_cover_subtitle),
            checked = prefs.fullBleedDetailArtwork,
            onChange = AppSettings::setFullBleedDetailArtwork,
            "artwork", "album", "playlist", "cover",
        )
        switchRow(
            key = "detail_mesh",
            icon = SfIcons.Gradient,
            title = stringResource(R.string.detail_mesh_background),
            explanation = stringResource(R.string.detail_mesh_background_subtitle),
            checked = prefs.detailMeshBackground,
            onChange = AppSettings::setDetailMeshBackground,
            "mesh", "artwork", "album", "artist", "gradient", "blend",
        )
        switchRow(
            key = "signatures",
            icon = SfIcons.Draw,
            title = stringResource(R.string.artist_signatures),
            explanation = stringResource(R.string.artist_signatures_subtitle),
            checked = prefs.signatureApiEnabled,
            onChange = AppSettings::setSignatureApiEnabled,
            "signature", "artist", "logo",
        )
        if (prefs.signatureApiEnabled) {
            openRow(
                key = "signatures_url",
                icon = SfIcons.Pencil,
                title = stringResource(R.string.artist_signatures_url),
                explanation = prefs.signatureApiUrl.ifBlank {
                    stringResource(R.string.artist_signatures_unconfigured)
                },
                "signature", "api", "url",
                onClick = actions.onEditSignatureApi,
            )
        }
    }
}

/** The words of the song. */
@Composable
internal fun SettingsPageContext.LyricsPage() {
    val page = stringResource(SettingsCategory.LYRICS.title)
    val synced = prefs.syncedLyrics
    SearchableSettingsGroup(search, page) {
        // Carries the keywords of the rows that only appear once it is on,
        // so searching "lrclib" or "translation" while off still finds the toggle.
        switchRow(
            key = "synced_lyrics",
            icon = SfIcons.Notes,
            title = stringResource(R.string.synced_lyrics),
            explanation = stringResource(R.string.synced_lyrics_subtitle),
            checked = synced,
            onChange = AppSettings::setSyncedLyrics,
            "lyrics", "translation", "lrclib", "poster",
        )
        if (synced) {
            // Saved the other way round, as "hide".
            switchRow(
                key = "lyrics_preview",
                icon = Icons.Rounded.Visibility,
                title = stringResource(R.string.lyrics_on_player),
                explanation = stringResource(R.string.lyrics_on_player_subtitle),
                checked = !prefs.hideLyricsPreview,
                onChange = { AppSettings.setHideLyricsPreview(!it) },
                "lyrics", "hide", "preview",
            )
        }
        openRow(
            key = "lyrics_style",
            icon = SfIcons.AutoAwesome,
            title = stringResource(R.string.lyrics_style),
            explanation = stringResource(R.string.lyrics_style_subtitle),
            "lyrics", "motion", "karaoke",
            value = lyricsStyleLabel(prefs.lyricsStyle),
        ) { actions.onOpenChoice(SettingsChoiceKind.LYRICS_STYLE) }
        if (synced) {
            switchRow(
                key = "lyrics_blur",
                icon = SfIcons.BlurOn,
                title = stringResource(R.string.blur_unfocused_lyrics),
                explanation = stringResource(R.string.blur_unfocused_lyrics_subtitle),
                checked = prefs.lyricsBlur,
                onChange = AppSettings::setLyricsBlur,
                "lyrics", "blur",
            )
            // The sources are third-party services reached on the user's own
            // connection, which is the part worth being able to narrow.
            val sources = prefs.lyricsSources.sortedBy { it.ordinal }.joinToString(", ") { it.label }
            openRow(
                key = "lyrics_sources",
                icon = SfIcons.Reorder,
                title = stringResource(R.string.lyrics_sources),
                explanation = explained(
                    stringResource(R.string.lyrics_sources_subtitle),
                    sources.ifEmpty { stringResource(R.string.no_lyrics_sources_enabled) },
                ),
                "lyrics", "lrclib",
                onClick = actions.onLyricsSources,
            )
        }
    }
    if (synced) TranslationRows(page)
}

@Composable
private fun SettingsPageContext.TranslationRows(page: String) {
    SearchableSettingsGroup(search, page, header = stringResource(R.string.lyrics_translation_header)) {
        openRow(
            key = "translation_language",
            icon = SfIcons.Translate,
            title = stringResource(R.string.translation_language),
            explanation = stringResource(R.string.translation_language_explainer),
            "lyrics", "translate",
            value = if (prefs.translationLanguage.isBlank()) {
                stringResource(R.string.system)
            } else {
                translationLanguageName(
                    prefs.translationLanguage,
                    AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault(),
                )
            },
            onClick = actions.onTranslationLanguage,
        )
        switchRow(
            key = "auto_translate",
            icon = SfIcons.Language,
            title = stringResource(R.string.auto_translate_lyrics),
            explanation = stringResource(R.string.auto_translate_lyrics_subtitle),
            checked = prefs.autoTranslateLyrics,
            onChange = AppSettings::setAutoTranslateLyrics,
            "lyrics", "translate", "translation", "auto",
        )
        switchRow(
            key = "auto_romanize",
            icon = Icons.Rounded.Mic,
            title = stringResource(R.string.auto_romanize_lyrics),
            explanation = stringResource(R.string.auto_romanize_lyrics_subtitle),
            checked = prefs.autoRomanizeLyrics,
            onChange = AppSettings::setAutoRomanizeLyrics,
            "lyrics", "romanize", "pronunciation",
        )
        switchRow(
            key = "swap_translated",
            icon = Icons.Rounded.SwapVert,
            title = stringResource(R.string.swap_translated_lyrics),
            explanation = stringResource(R.string.swap_translated_lyrics_subtitle),
            checked = prefs.swapTranslatedLyrics,
            onChange = AppSettings::setSwapTranslatedLyrics,
            "lyrics", "swap", "translated", "romanized", "original", "primary",
        )
    }
}

/** What plays next, and when it stops. */
@Composable
internal fun SettingsPageContext.QueuePage() {
    SearchableSettingsGroup(search, stringResource(SettingsCategory.QUEUE.title)) {
        switchRow(
            key = "swipe_next",
            icon = SfIcons.PlaylistPlay,
            title = stringResource(R.string.play_next_on_swipe),
            explanation = stringResource(R.string.play_next_on_swipe_subtitle),
            checked = prefs.swipeToPlayNext,
            onChange = AppSettings::setSwipeToPlayNext,
            "swipe", "queue",
        )
        switchRow(
            key = "queue_history",
            icon = SfIcons.History,
            title = stringResource(R.string.show_queue_history),
            explanation = stringResource(R.string.show_queue_history_subtitle),
            checked = prefs.showQueueHistory,
            onChange = AppSettings::setShowQueueHistory,
            "player", "queue", "history", "previously played",
        )
        switchRow(
            key = "dont_repeat",
            icon = Icons.Rounded.Repeat,
            title = stringResource(R.string.dont_repeat_songs),
            explanation = stringResource(R.string.dont_repeat_songs_subtitle),
            checked = prefs.dontRepeatSuggestions,
            onChange = AppSettings::setDontRepeatSuggestions,
            "radio", "suggestions", "autoplay",
        )
        switchRow(
            key = "next_album",
            icon = SfIcons.Album,
            title = stringResource(R.string.continue_next_album),
            explanation = stringResource(R.string.continue_next_album_subtitle),
            checked = prefs.continueNextAlbum,
            onChange = AppSettings::setContinueNextAlbum,
            "album", "next", "continue", "local",
        )
        switchRow(
            key = "play_in_order",
            icon = SfIcons.Shuffle,
            title = stringResource(R.string.play_resets_shuffle),
            explanation = stringResource(R.string.play_resets_shuffle_subtitle),
            checked = prefs.playResetsShuffle,
            onChange = AppSettings::setPlayResetsShuffle,
            "shuffle", "order", "play",
        )
        switchRow(
            key = "sleep_fade",
            icon = SfIcons.SleepTimer,
            title = stringResource(R.string.sleep_timer_fade_out),
            explanation = stringResource(R.string.sleep_timer_fade_out_subtitle),
            checked = prefs.sleepTimerFadeOut,
            onChange = AppSettings::setSleepTimerFadeOut,
            "sleep", "timer", "fade", "bedtime",
        )
        switchRow(
            key = "stop_on_close",
            icon = SfIcons.MusicOff,
            title = stringResource(R.string.stop_music_on_close),
            explanation = stringResource(R.string.stop_music_on_close_subtitle),
            checked = prefs.stopOnTaskRemoved,
            onChange = AppSettings::setStopOnTaskRemoved,
            "notification", "background", "recents",
        )
    }
}

/** The songs kept on this phone. */
@Composable
internal fun SettingsPageContext.MyMusicPage() {
    val context = LocalContext.current
    val page = stringResource(SettingsCategory.MY_MUSIC.title)
    val releaseAlerts by AppSettings.releaseAlerts.collectAsStateWithLifecycle()
    val scanned = prefs.localMusicScanMode != LocalMusicScanMode.NOT_CONFIGURED
    SearchableSettingsGroup(search, page) {
        openRow(
            key = "local_folders",
            icon = SfIcons.Folder,
            title = stringResource(R.string.local_music_folder),
            explanation = explained(
                stringResource(R.string.local_music_folder_subtitle),
                when (prefs.localMusicScanMode) {
                    LocalMusicScanMode.NOT_CONFIGURED -> stringResource(R.string.local_not_scanned_yet)
                    LocalMusicScanMode.ALL_FOLDERS -> stringResource(R.string.all_audio_folders)
                    LocalMusicScanMode.SPECIFIC_FOLDERS -> when (prefs.localMusicFolders.size) {
                        0 -> stringResource(R.string.local_no_folders_selected)
                        1 -> prefs.localMusicFolders.first().label
                        else -> stringResource(R.string.local_start_scan_folders, prefs.localMusicFolders.size)
                    }
                },
            ),
            "folder", "offline", "files", "sd", "usb", "ssd",
        ) { tasks.confirm = SettingsConfirm.LOCAL_FOLDERS }
        if (scanned) {
            openRow(
                key = "local_rescan",
                icon = SfIcons.Cached,
                title = stringResource(R.string.local_full_rescan),
                explanation = stringResource(R.string.local_full_rescan_subtitle),
                "rescan", "refresh", "index", "local",
            ) { LocalLibraryIndex.startScan(context, forceFull = true) }
        }
        openRow(
            key = "local_genres",
            icon = Icons.Rounded.Category,
            title = stringResource(R.string.local_tab_genres),
            explanation = stringResource(R.string.genres_row_subtitle),
            "genre", "library",
        ) { actions.onOpenSection(SettingsCategory.GENRES) }
        openRow(
            key = "downloads",
            icon = SfIcons.Download,
            title = stringResource(R.string.downloads),
            explanation = stringResource(R.string.downloads_row_subtitle),
            "offline", "download",
        ) { actions.onOpenSection(SettingsCategory.DOWNLOADS) }
        switchRow(
            key = "release_alerts",
            icon = Icons.Rounded.NewReleases,
            title = stringResource(R.string.releases_alerts_title),
            explanation = stringResource(R.string.releases_alerts_subtitle),
            checked = releaseAlerts,
            onChange = { setReleaseAlerts(context, it) },
            "notification", "new", "release", "album", "single", "artist",
        )
    }
    LibraryViewRows(page)
    LibraryContentRows(page)
    LibraryCleanupRows(page, scanned)
}

@Composable
private fun SettingsPageContext.LibraryViewRows(page: String) {
    val ignoreArticles by AppSettings.localIgnoreArticles.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, page, header = stringResource(R.string.music_view_header)) {
        openRow(
            key = "local_layout",
            icon = Icons.Rounded.GridView,
            title = stringResource(R.string.local_music_layout),
            explanation = stringResource(R.string.local_music_layout_subtitle),
            "local", "menu", "tabs", "pills", "hub", "layout",
            value = prefs.localMusicLayout.localizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.LOCAL_LAYOUT) }
        openRow(
            key = "scroll_style",
            icon = Icons.Rounded.SwapVert,
            title = stringResource(R.string.library_scroll_style_title),
            explanation = stringResource(R.string.library_scroll_style_subtitle),
            "scroll", "bar", "alphabet", "index", "fast", "a-z",
            value = prefs.libraryScrollStyle.localizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.SCROLL_STYLE) }
        openRow(
            key = "ignore_articles",
            icon = Icons.Rounded.Sort,
            title = stringResource(R.string.local_ignore_articles_title),
            explanation = stringResource(R.string.local_ignore_articles_subtitle),
            "articles", "the", "sort", "alphabet", "local",
            value = ignoreArticles.localizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.IGNORE_ARTICLES) }
    }
}

@Composable
private fun SettingsPageContext.LibraryContentRows(page: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hiddenSongs by AppSettings.localMusicIgnoredUris.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, page, header = stringResource(R.string.music_included_header)) {
        switchRow(
            key = "filter_non_music",
            icon = SfIcons.FilterAlt,
            title = stringResource(R.string.filter_non_music_audio),
            explanation = stringResource(R.string.filter_non_music_audio_subtitle),
            checked = prefs.filterNonMusicAudio,
            onChange = AppSettings::setFilterNonMusicAudio,
            "podcast", "recording", "voice", "wav", stringResource(R.string.local_min_duration_title),
        )
        if (prefs.filterNonMusicAudio) {
            openRow(
                key = "min_duration",
                icon = SfIcons.Clock,
                title = stringResource(R.string.local_min_duration_title),
                explanation = stringResource(R.string.local_min_duration_subtitle),
                "duration", "short", "tolerance", "seconds", "recording",
                value = minDurationLabel(prefs.localMusicMinDurationSec),
            ) { actions.onOpenChoice(SettingsChoiceKind.MIN_DURATION) }
        }
        switchRow(
            key = "nomedia",
            icon = SfIcons.Folder,
            title = stringResource(R.string.local_respect_nomedia_title),
            explanation = stringResource(R.string.local_respect_nomedia_subtitle),
            checked = prefs.localMusicRespectNomedia,
            onChange = AppSettings::setLocalMusicRespectNomedia,
            "nomedia", "hidden", "scan", "folder", "skip",
        )
        if (hiddenSongs.isNotEmpty() && prefs.localMusicScanMode != LocalMusicScanMode.NOT_CONFIGURED) {
            openRow(
                key = "restore_hidden",
                icon = SfIcons.Revert,
                title = stringResource(R.string.local_restore_hidden_songs),
                explanation = stringResource(R.string.local_restore_hidden_subtitle, hiddenSongs.size),
                "hidden", "ignored", "restore", "local",
            ) {
                scope.launch {
                    LocalLibraryIndex.restoreHiddenSongs(context)
                    Toast.makeText(context, R.string.local_hidden_songs_restored, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun SettingsPageContext.LibraryCleanupRows(page: String, scanned: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val checkDuplicates by AppSettings.localCheckDuplicatesOnScan.collectAsStateWithLifecycle()
    val clearing by LocalLibraryIndex.clearing.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, page, header = stringResource(R.string.music_cleanup_header)) {
        switchRow(
            key = "check_duplicates",
            icon = SfIcons.ContentCopy,
            title = stringResource(R.string.local_check_duplicates_title),
            explanation = stringResource(R.string.local_check_duplicates_subtitle),
            checked = checkDuplicates,
            onChange = AppSettings::setLocalCheckDuplicatesOnScan,
            "duplicate", "duplicates", "copy", "clean", "storage", "scan",
        )
        if (scanned) {
            openRow(
                key = "find_duplicates",
                icon = Icons.Rounded.Search,
                title = stringResource(R.string.local_find_duplicates_now),
                explanation = stringResource(R.string.local_find_duplicates_now_subtitle),
                "duplicate", "duplicates", "find", "clean", "storage",
            ) { scope.launch { findDuplicates(context) } }
            AllFilesAccessRow()
        }
        openRow(
            key = "legacy_scan",
            icon = SfIcons.Storage,
            title = stringResource(R.string.local_legacy_scan_title),
            explanation = explained(
                stringResource(R.string.local_legacy_scan_explainer),
                legacyScanDetected(prefs.localLegacyScanMode),
            ),
            "legacy", "external", "ssd", "sd", "usb", "car", "storage",
            value = prefs.localLegacyScanMode.localizedLabel(),
        ) { actions.onOpenChoice(SettingsChoiceKind.LEGACY_SCAN) }
        if (scanned) {
            openRow(
                key = "clear_library",
                icon = SfIcons.DeleteSweep,
                title = stringResource(if (clearing) R.string.local_clearing_library else R.string.local_clear_library),
                explanation = stringResource(R.string.local_clear_library_confirm_message),
                "clear", "reset", "local", "library",
                enabled = !clearing,
            ) { tasks.confirm = SettingsConfirm.CLEAR_LIBRARY }
        }
    }
}

private suspend fun findDuplicates(context: Context) {
    val songs = LocalLibraryIndex.get(context)
    val groups = withContext(Dispatchers.Default) {
        LocalDuplicateDetector.findDuplicates(songs = songs, dismissedSignatures = emptySet())
    }
    if (groups.isEmpty()) {
        Toast.makeText(context, R.string.local_no_duplicates_found, Toast.LENGTH_SHORT).show()
    } else {
        LocalMusicDialogRequests.duplicateSelectionState.value = DuplicateDialogSelectionState()
        LocalMusicDialogRequests.duplicateGroupsTarget.value = groups
    }
}

/** Android's "all files" permission, where this version has one and a screen for it. */
@Composable
private fun SettingsGroupScope.AllFilesAccessRow() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val context = LocalContext.current
    val intent = remember(context) {
        Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
    }
    val canOpen = remember(context) { intent.resolveActivity(context.packageManager) != null }
    if (!canOpen) return
    openRow(
        key = "all_files",
        icon = Icons.Rounded.Lock,
        title = stringResource(R.string.local_all_files_access_title),
        explanation = explained(
            stringResource(R.string.local_all_files_access_explainer),
            stringResource(
                if (Environment.isExternalStorageManager()) R.string.local_all_files_access_granted
                else R.string.local_all_files_access_not_granted,
            ),
        ),
        "all files", "storage", "permission", "tags", "local",
    ) { runCatching { context.startActivity(intent) } }
}

/** The drives the app is reading by itself, or null while Android finds the songs. */
@Composable
internal fun legacyScanDetected(mode: LocalLegacyScanMode): String? {
    val context = LocalContext.current
    val internal = stringResource(R.string.local_storage_internal)
    val volumes = remember(mode, internal) {
        if (LocalStorageVolumes.shouldUseLegacyScan(context, mode)) {
            LocalStorageVolumes.readableVolumeSummary(context, internal)
        } else {
            null
        }
    }
    return volumes
}

@Composable
internal fun minDurationLabel(seconds: Int): String =
    if (seconds == 0) stringResource(R.string.local_min_duration_off) else stringResource(R.string.seconds_short, seconds)

@Composable
internal fun LocalLegacyScanMode.localizedLabel(): String = stringResource(
    when (this) {
        LocalLegacyScanMode.AUTO -> R.string.local_legacy_scan_auto
        LocalLegacyScanMode.ENABLED -> R.string.local_legacy_scan_enabled
        LocalLegacyScanMode.DISABLED -> R.string.local_legacy_scan_disabled
    },
)

@Composable
internal fun LocalMusicLayout.localizedLabel(): String = stringResource(
    when (this) {
        LocalMusicLayout.HUB -> R.string.local_music_layout_hub
        LocalMusicLayout.TABS -> R.string.local_music_layout_tabs
    },
)

@Composable
internal fun LibraryScrollStyle.localizedLabel(): String = stringResource(
    when (this) {
        LibraryScrollStyle.ALPHABET -> R.string.library_scroll_style_alphabet
        LibraryScrollStyle.SCROLL_BAR -> R.string.library_scroll_style_bar
    },
)

@Composable
internal fun LocalIgnoreArticles.localizedLabel(): String = stringResource(
    when (this) {
        LocalIgnoreArticles.OFF -> R.string.local_ignore_articles_off
        LocalIgnoreArticles.THE -> R.string.local_ignore_articles_the
        LocalIgnoreArticles.THE_A_AN -> R.string.local_ignore_articles_all
    },
)

/** What YouTube Music brings to the app, and what is kept out. */
@Composable
internal fun SettingsPageContext.YouTubePage() {
    val filterAi by AppSettings.filterAiMusic.collectAsStateWithLifecycle()
    val aiAllowlist by AppSettings.aiFilterAllowlist.collectAsStateWithLifecycle()
    SearchableSettingsGroup(search, stringResource(SettingsCategory.YOUTUBE.title)) {
        switchRow(
            key = "filter_ai",
            icon = SfIcons.AutoAwesome,
            title = stringResource(R.string.filter_ai_music),
            explanation = stringResource(R.string.filter_ai_music_subtitle),
            checked = filterAi,
            onChange = AppSettings::setFilterAiMusic,
            "ai", "filter", "slop", "hide", "generated", "block",
        )
        if (aiAllowlist.isNotEmpty()) {
            openRow(
                key = "ai_allowlist",
                icon = SfIcons.Check,
                title = stringResource(R.string.ai_filter_clear_allowlist),
                explanation = explained(
                    stringResource(R.string.ai_filter_allowlist_subtitle),
                    stringResource(R.string.ai_filter_allowlist_count, aiAllowlist.size),
                ),
                "ai", "allowlist", "reset", "not ai",
                onClick = AppSettings::clearAiAllowlist,
            )
        }
        switchRow(
            key = "music_only",
            icon = SfIcons.MusicNote,
            title = stringResource(R.string.prefer_music_only),
            explanation = stringResource(R.string.prefer_music_only_subtitle),
            checked = prefs.preferMusicOnly,
            onChange = AppSettings::setPreferMusicOnly,
            "video", "audio", "music video", "convert", "song",
        )
        switchRow(
            key = "hide_videos",
            icon = SfIcons.Video,
            title = stringResource(R.string.hide_home_videos),
            explanation = stringResource(R.string.hide_home_videos_subtitle),
            checked = prefs.hideHomeVideos,
            onChange = AppSettings::setHideHomeVideos,
            "video", "music video", "feed", "home",
        )
        switchRow(
            key = "square_thumbnails",
            icon = SfIcons.Appearance,
            title = stringResource(R.string.square_video_thumbnails),
            explanation = stringResource(R.string.square_video_thumbnails_subtitle),
            checked = prefs.squareVideoThumbnails,
            onChange = AppSettings::setSquareVideoThumbnails,
            "video", "thumbnail", "cover", "artwork", "player",
        )
        switchRow(
            key = "best_part",
            icon = Icons.Rounded.Whatshot,
            title = stringResource(R.string.show_best_part),
            explanation = stringResource(R.string.show_best_part_subtitle),
            checked = prefs.bestPart,
            onChange = AppSettings::setShowBestPart,
            "best part", "chorus", "skip", "replayed", "highlight",
        )
        switchRow(
            key = "version_alignment",
            icon = SfIcons.GraphicEq,
            title = stringResource(R.string.smart_version_alignment),
            explanation = stringResource(R.string.smart_version_alignment_subtitle),
            checked = prefs.smartVersionAlignment,
            onChange = AppSettings::setSmartVersionAlignment,
            "alignment", "sync", "waveform", "video", "audio", "skit", "intro",
        )
        openRow(
            key = "home_sections",
            icon = Icons.Rounded.ViewCarousel,
            title = stringResource(R.string.home_sections_title),
            explanation = stringResource(R.string.home_sections_subtitle),
            "carousel", "recommendations", "shelves", "home", "trending", "quick picks",
        ) { actions.onOpenChoice(SettingsChoiceKind.HOME) }
    }
}

/** What the app keeps on the phone, its copies, its numbers, and how hard it works. */
@Composable
internal fun SettingsPageContext.StoragePage() {
    val page = stringResource(SettingsCategory.STORAGE_BACKUP.title)
    CacheRows(page)
    AutoBackupRows(page)
    SearchableSettingsGroup(search, page, header = stringResource(R.string.storage_backup_header)) {
        val driveTitle = stringResource(R.string.drive_backup_title)
        row(driveTitle, "backup", "restore", "google", "drive", "cloud", "sync", key = "drive_backup") {
            DriveBackupSettingsRow(title = driveTitle, onClick = actions.onDriveBackup)
        }
        openRow(
            key = "export_data",
            icon = SfIcons.FileUpload,
            title = stringResource(R.string.export_data),
            explanation = explained(stringResource(R.string.export_data_subtitle), tasks.exportStatus),
            "backup",
            onClick = tasks.launchers.exportData,
        )
        openRow(
            key = "import_data",
            icon = SfIcons.FileDownload,
            title = stringResource(R.string.import_data),
            explanation = explained(stringResource(R.string.import_data_subtitle), tasks.importStatus),
            "backup", "restore",
        ) { tasks.confirm = SettingsConfirm.IMPORT }
    }
    SearchableSettingsGroup(search, page, header = stringResource(R.string.storage_stats_header)) {
        openRow(
            key = "replay",
            icon = SfIcons.BarChart,
            title = stringResource(R.string.replay),
            explanation = stringResource(R.string.replay_subtitle),
            "stats", "history", "wrapped",
            onClick = actions.onReplay,
        )
        switchRow(
            key = "replay_genres",
            icon = SfIcons.LocalOffer,
            title = stringResource(R.string.work_out_genres),
            explanation = stringResource(
                if (prefs.replayGenres) R.string.replay_genres_enabled_subtitle
                else R.string.replay_genres_disabled_subtitle,
            ),
            checked = prefs.replayGenres,
            onChange = AppSettings::setReplayGenres,
            "genre", "replay",
        )
        openRow(
            key = "reset_stats",
            icon = SfIcons.DeleteSweep,
            title = stringResource(R.string.reset_listening_stats),
            explanation = explained(stringResource(R.string.reset_listening_stats_subtitle), tasks.resetStatsStatus),
            "reset", "clear", "delete", "replay", "stats", "history",
        ) { tasks.confirm = SettingsConfirm.RESET_STATS }
    }
    PerformanceRows(page)
}

@Composable
private fun SettingsPageContext.CacheRows(page: String) {
    val context = LocalContext.current
    val unlimited = prefs.cacheLimitBytes == AppSettings.UNLIMITED_CACHE_LIMIT_BYTES
    val limitMb = if (unlimited) CACHE_UNLIMITED_STOP_MB else (prefs.cacheLimitBytes / (1024 * 1024)).toInt()
    val limitLabel = if (unlimited) stringResource(R.string.song_cache_unlimited) else formatCacheSize(limitMb)
    SearchableSettingsGroup(search, page, header = stringResource(R.string.storage_phone_header)) {
        val limitTitle = stringResource(R.string.song_cache_limit)
        row(limitTitle, "cache", "space", "unlimited", key = "cache_limit") {
            SliderRow(
                icon = SfIcons.Storage,
                title = limitTitle,
                subtitle = when {
                    unlimited -> stringResource(R.string.song_cache_unlimited_subtitle)
                    limitMb > CACHE_WARNING_MB -> stringResource(R.string.song_cache_large_subtitle, limitLabel)
                    else -> stringResource(R.string.song_cache_limit_subtitle)
                },
                value = limitLabel,
                sliderValue = limitMb.toFloat(),
                onSliderValue = { AppSettings.setAudioCacheLimitBytes(it.roundToInt().toLong() * 1024 * 1024) },
                valueRange = (AppSettings.DEFAULT_CACHE_LIMIT_BYTES / (1024 * 1024)).toFloat()..
                    CACHE_UNLIMITED_STOP_MB.toFloat(),
                steps = 19,
            )
        }
        switchRow(
            key = "cache_folder",
            icon = SfIcons.Folder,
            title = stringResource(R.string.show_cache_folder),
            explanation = stringResource(R.string.show_cache_folder_subtitle),
            checked = prefs.showCacheFolder,
            onChange = AppSettings::setShowCacheFolder,
            "cache", "cached songs", "library", "folder",
        )
        openRow(
            key = "clear_songs",
            icon = SfIcons.DeleteSweep,
            title = stringResource(R.string.clear_song_cache),
            explanation = stringResource(R.string.clear_song_cache_subtitle),
            "cache", "free space",
        ) { tasks.confirm = SettingsConfirm.CLEAR_SONG_CACHE }
        openRow(
            key = "clear_images",
            icon = SfIcons.DeleteSweep,
            title = stringResource(R.string.clear_image_cache),
            explanation = stringResource(R.string.clear_image_cache_subtitle),
            "cache", "artwork", "free space",
        ) {
            val loader = SingletonImageLoader.get(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
            Toast.makeText(context, R.string.image_cache_cleared, Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun SettingsPageContext.PerformanceRows(page: String) {
    val display = LocalView.current.display
    val rates = remember(display) { display.supportedPerformanceRefreshRates() }
    val rate = remember(display, prefs.performanceRefreshRate) {
        display.resolvePerformanceRefreshRate(prefs.performanceRefreshRate)
    }
    LaunchedEffect(rate, prefs.performanceRefreshRate) {
        if (rate != prefs.performanceRefreshRate) AppSettings.setPerformanceRefreshRate(rate)
    }
    SearchableSettingsGroup(search, page, header = stringResource(R.string.performance)) {
        switchRow(
            key = "high_performance",
            icon = SfIcons.Performance,
            title = stringResource(R.string.high_performance_mode),
            explanation = explained(
                stringResource(R.string.high_performance_subtitle),
                stringResource(R.string.high_performance_active, rate).takeIf { prefs.highPerformanceMode },
            ),
            checked = prefs.highPerformanceMode,
            // Turned on only once the battery warning has been read.
            onChange = { on ->
                if (on) tasks.confirm = SettingsConfirm.PERFORMANCE_WARNING else AppSettings.setHighPerformanceMode(false)
            },
            "frame rate", "refresh rate", "hz", "battery", "smooth",
        )
        if (prefs.highPerformanceMode) {
            optionsRow(
                key = "refresh_rate",
                icon = SfIcons.FrameRate,
                title = stringResource(R.string.refresh_rate),
                explanation = stringResource(R.string.refresh_rate_subtitle),
                options = rates.map { "$it Hz" },
                selectedIndex = rates.indexOf(rate),
                onSelect = { AppSettings.setPerformanceRefreshRate(rates[it]) },
                "hz", "frame rate",
            )
        }
    }
}

/** The network, the numbers in the player, and the file that explains a fault. */
@Composable
internal fun SettingsPageContext.AdvancedPage() {
    SearchableSettingsGroup(search, stringResource(SettingsCategory.ADVANCED.title)) {
        openRow(
            key = "secure_dns",
            icon = SfIcons.Dns,
            title = stringResource(R.string.secure_dns),
            explanation = stringResource(R.string.secure_dns_subtitle),
            "dns", "doh", "dns over https", "secure dns", "cloudflare", "google", "quad9", "adguard", "privacy", "https",
            value = secureDnsSummary(prefs.secureDnsMode, prefs.secureDnsCustomUrl),
        ) { actions.onOpenChoice(SettingsChoiceKind.SECURE_DNS) }
        switchRow(
            key = "nerd_stats",
            icon = SfIcons.BarChart,
            title = stringResource(R.string.show_nerd_stats),
            explanation = stringResource(R.string.show_nerd_stats_subtitle),
            checked = prefs.nerdStats,
            onChange = AppSettings::setShowNerdStats,
            "debug", "bitrate", "codec",
        )
        openRow(
            key = "diagnostic_log",
            icon = SfIcons.FileUpload,
            title = stringResource(R.string.export_diagnostic_log),
            explanation = stringResource(R.string.export_diagnostic_log_subtitle),
            "crash", "logs", "usb", "dac", "feedback", "trace", "diagnostics",
            onClick = tasks.launchers.exportLog,
        )
    }
}

private const val REPO_URL = "https://github.com/dabestakoh/ReChord"
private const val LICENSE_URL = "$REPO_URL/blob/main/LICENSE"

/** Which version this is, who made it, and under what terms. */
@Composable
internal fun SettingsPageContext.AboutPage() {
    val uriHandler = LocalUriHandler.current
    val version = rememberAppVersion()
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }
    SearchableSettingsGroup(search, stringResource(SettingsCategory.ABOUT.title)) {
        val appName = stringResource(R.string.app_name)
        val versionText = stringResource(R.string.about_version_subtitle)
        row(appName, versionText, "version", "build", key = "version") {
            SettingsRow(icon = SfIcons.Info, title = appName, subtitle = versionText, value = version)
        }
        openRow(
            key = "credits",
            icon = SfIcons.Groups,
            title = stringResource(R.string.credits),
            explanation = stringResource(R.string.about_credits_subtitle),
            "license", "open source", "notice", "attribution", "bitchord", "mochy", "auris",
        ) { actions.onOpenSection(SettingsCategory.CREDITS) }
        openRow(
            key = "source_code",
            icon = SfIcons.Language,
            title = stringResource(R.string.about_source_code),
            explanation = stringResource(R.string.about_source_code_subtitle),
            "github", "open source",
        ) { open(REPO_URL) }
        openRow(
            key = "licence",
            icon = Icons.Rounded.Lock,
            title = stringResource(R.string.about_licence),
            explanation = stringResource(R.string.about_licence_subtitle),
            "gpl", "license", "licence",
        ) { open(LICENSE_URL) }
    }
}

/** "1.32.5", with the build number after it where there is one. */
@Composable
internal fun rememberAppVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        val name = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
        val build = com.music.bitchord.BuildConfig.BUILD_NUMBER
        if (build.isEmpty()) name else "$name (b$build)"
    }
}

@Composable
private fun KeepScreenOnMode.localizedLabel(): String = stringResource(
    when (this) {
        KeepScreenOnMode.OFF -> R.string.keep_screen_on_off
        KeepScreenOnMode.NOW_PLAYING -> R.string.keep_screen_on_now_playing
        KeepScreenOnMode.ALWAYS -> R.string.keep_screen_on_always
    },
)
