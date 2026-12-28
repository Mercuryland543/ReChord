package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.player.fullBleedArtworkAvailable

/**
 * The player's own options, each saved as it is touched. They used to sit in the
 * layout picker, behind its Apply button.
 */
@Composable
internal fun SettingsGroupScope.DefaultPlayerRows(
    windowWidth: Dp,
    localOnly: Boolean,
    onSpotifyCanvasAuth: () -> Unit,
) {
    val fullBleed by AppSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val nativeAspect by AppSettings.nativeAspectArtwork.collectAsStateWithLifecycle()
    val theme by AppSettings.playerTheme.collectAsStateWithLifecycle()
    val hideVolumeBar by AppSettings.hideVolumeBar.collectAsStateWithLifecycle()
    val fullBleedFits = fullBleedArtworkAvailable(windowWidth)

    val fullBleedTitle = stringResource(R.string.full_screen_cover_art)
    // Keeps the words of the row it hides, so a search still finds the way to it.
    row(fullBleedTitle, "artwork", "cover", "player", "aspect", "native", key = "player_full_bleed") {
        SettingsRow(
            icon = SfIcons.Fullscreen,
            title = fullBleedTitle,
            subtitle = stringResource(R.string.full_screen_cover_art_subtitle),
            enabled = fullBleedFits,
            trailing = {
                IosSwitch(
                    checked = fullBleed,
                    onCheckedChange = AppSettings::setFullBleedArtwork,
                    enabled = fullBleedFits,
                )
            },
            onClick = { AppSettings.setFullBleedArtwork(!fullBleed) },
        )
    }
    if (!fullBleed || !fullBleedFits) {
        val nativeAspectTitle = stringResource(R.string.native_aspect_cover_art)
        row(nativeAspectTitle, "artwork", "cover", "aspect", "ratio", "native", "scale", "square", key = "player_native_aspect") {
            SettingsRow(
                icon = SfIcons.Appearance,
                title = nativeAspectTitle,
                subtitle = stringResource(R.string.native_aspect_cover_art_subtitle),
                trailing = { IosSwitch(checked = nativeAspect, onCheckedChange = AppSettings::setNativeAspectArtwork) },
                onClick = { AppSettings.setNativeAspectArtwork(!nativeAspect) },
            )
        }
    }
    val themeTitle = stringResource(R.string.player_theme)
    row(themeTitle, "theme", "player", "background", key = "player_theme") {
        Column {
            SettingsRow(icon = SfIcons.Gradient, title = themeTitle, subtitle = theme.description())
            SegmentedControl(
                options = PlayerTheme.entries.map { it.localizedLabel() },
                selectedIndex = theme.ordinal,
                onSelect = { AppSettings.setPlayerTheme(PlayerTheme.entries[it]) },
                modifier = Modifier.padding(start = TEXT_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
    }
    val hideVolumeTitle = stringResource(R.string.hide_volume_bar)
    row(hideVolumeTitle, "volume", "slider", "player", key = "player_volume_bar") {
        SettingsRow(
            icon = SfIcons.VolumeOff,
            title = hideVolumeTitle,
            trailing = { IosSwitch(checked = hideVolumeBar, onCheckedChange = AppSettings::setHideVolumeBar) },
            onClick = { AppSettings.setHideVolumeBar(!hideVolumeBar) },
        )
    }
    if (!localOnly) PlayerCanvasRows(onSpotifyCanvasAuth)
}

/** Moving covers on the player, and what only applies while they are on. */
@Composable
private fun SettingsGroupScope.PlayerCanvasRows(onSpotifyCanvasAuth: () -> Unit) {
    val animatedCovers by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val overCellular by AppSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val autoHide by AppSettings.spotifyCanvasAutoHide.collectAsStateWithLifecycle()

    val animatedCoversTitle = stringResource(R.string.animated_cover_art)
    row(
        animatedCoversTitle,
        "canvas", "video", "spotify", "cellular", "mobile data", "auto hide", "motion",
        key = "player_animated_covers",
    ) {
        SettingsRow(
            icon = SfIcons.AutoAwesome,
            title = animatedCoversTitle,
            subtitle = stringResource(R.string.animated_cover_art_subtitle),
            trailing = { IosSwitch(checked = animatedCovers, onCheckedChange = AppSettings::setAnimatedCanvas) },
            onClick = { AppSettings.setAnimatedCanvas(!animatedCovers) },
        )
    }
    if (!animatedCovers) return
    val spotifyTitle = stringResource(R.string.integrate_spotify_canvas)
    row(spotifyTitle, "spotify", "canvas", key = "player_spotify_canvas") {
        SettingsRow(icon = SfIcons.Extension, title = spotifyTitle, titleMaxLines = 2, onClick = onSpotifyCanvasAuth)
    }
    val cellularTitle = stringResource(R.string.animated_cover_cellular)
    row(cellularTitle, "canvas", "cellular", "mobile data", divided = false, key = "player_canvas_cellular") {
        SettingsSubRow(
            title = cellularTitle,
            checked = overCellular,
            onCheckedChange = AppSettings::setCanvasOverCellular,
            icon = SfIcons.SignalCellularAlt,
        )
    }
    val autoHideTitle = stringResource(R.string.spotify_canvas_auto_hide)
    row(autoHideTitle, "spotify", "canvas", "auto hide", divided = false, key = "player_canvas_auto_hide") {
        SettingsSubRow(
            title = autoHideTitle,
            checked = autoHide,
            onCheckedChange = AppSettings::setSpotifyCanvasAutoHide,
            subtitle = stringResource(R.string.spotify_canvas_auto_hide_subtitle),
            icon = SfIcons.VisibilityOff,
        )
    }
}
