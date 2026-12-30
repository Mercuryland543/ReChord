package com.music.bitchord.ui.screens

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.NerdStats
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.settings.AppFont
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.settings.AutomixPerformanceMode
import com.music.bitchord.data.settings.AutomixStylePreset
import com.music.bitchord.data.settings.BitPerfectMode
import com.music.bitchord.data.settings.DownloadQuality
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.bitperfect.BitPerfectOutput
import com.music.bitchord.ui.components.IosSwitch
import com.music.bitchord.ui.components.PillSegmentedControl
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.icons.SfIcons
import java.util.Locale

internal class SettingsPrefs(
    val wifiQuality: AudioQuality,
    val cellularQuality: AudioQuality,
    val metered: Boolean?,
    val crossfade: Int,
    val playbackFadeMs: Int,
    val smartFade: Boolean,
    val automixPerformance: AutomixPerformanceMode,
    val automixStyle: AutomixStylePreset,
    val skipSilence: Boolean,
    val sleepTimerFadeOut: Boolean,
    val dolbyAtmos: Boolean,
    val directSourceStream: Boolean,
    val seamlessQualityUpgrade: Boolean,
    val spatialAudio: Boolean,
    val nerdStats: Boolean,
    val bestPart: Boolean,
    val reduceAnimation: Boolean,
    val reduceDynamicBlur: Boolean,
    val disableBlendEffects: Boolean,
    val liquidGlass: Boolean,
    val glassPerformance: Boolean,
    val progressiveBlur: Boolean,
    val lyricsBlur: Boolean,
    val signatureApiEnabled: Boolean,
    val signatureApiUrl: String,
    val fullBleedDetailArtwork: Boolean,
    val detailMeshBackground: Boolean,
    val nowPlayingLayout: com.music.bitchord.data.settings.NowPlayingLayout,
    val lyricsStyle: com.music.bitchord.data.settings.LyricsStyle,
    val showTotalDuration: Boolean,
    val syncedLyrics: Boolean,
    val hideLyricsPreview: Boolean,
    val lyricsSources: Set<com.music.bitchord.data.lyrics.LyricsSource>,
    val translationLanguage: String,
    val autoTranslateLyrics: Boolean,
    val autoRomanizeLyrics: Boolean,
    val swapTranslatedLyrics: Boolean,
    val theme: ThemeMode,
    val appFont: AppFont,
    val sessionId: Int,
    val outputPcmMode: com.music.bitchord.data.settings.OutputPcmMode,
    val bitPerfectMode: BitPerfectMode,
    val usbBitPerfectDriver: BitPerfectMode,
    val wiredHiResDriver: com.music.bitchord.data.settings.WiredHiResDriver,
    val builtInDacMode: com.music.bitchord.data.settings.BuiltInDacMode,
    val bitPerfectStatusState: androidx.compose.runtime.State<BitPerfectOutput.Status>,
    val bitPerfectReady: Boolean,
    val softwareVolumeEnabled: Boolean,
    val softwareVolumeState: androidx.compose.runtime.State<Float?>,
    val dacVolumeState: androidx.compose.runtime.State<com.music.bitchord.playback.audio.bitperfect.HardwareVolumeSnapshot?>,
    val usbHasHardwareVolume: Boolean,
    val fixedVolumeDevice: BitPerfectOutput.FixedVolumeDevice?,
    val convertForLimitedDac: Boolean,
    val loudnessNormalization: Boolean,
    val loudnessOffOnSpeaker: Boolean,
    val playResetsShuffle: Boolean,
    val continueNextAlbum: Boolean,
    val outputStatusState: androidx.compose.runtime.State<AudioOutputStatus.Snapshot>,
    val playingFormatState: androidx.compose.runtime.State<com.music.bitchord.data.NerdStats.Snapshot?>,
    val cacheLimitBytes: Long,
    val showCacheFolder: Boolean,
    val downloadQuality: DownloadQuality,
    val wifiOnlyDownloads: Boolean,
    val downloadSaveMode: com.music.bitchord.data.settings.DownloadSaveMode,
    val downloadFolderUri: String?,
    val downloadTemplate: String,
    val downloadPlaylistTemplate: String,
    val syncDownloadedPlaylists: Boolean,
    val downloadLikedSongs: Boolean,
    val stopOnTaskRemoved: Boolean,
    val hideStatusBarInPlayer: Boolean,
    val hideSongStatus: Boolean,
    val showQueueHistory: Boolean,
    val swipeToPlayNext: Boolean,
    val dontRepeatSuggestions: Boolean,
    val preferMusicOnly: Boolean,
    val squareVideoThumbnails: Boolean,
    val hideHomeVideos: Boolean,
    val smartVersionAlignment: Boolean,
    val filterNonMusicAudio: Boolean,
    val localMusicScanMode: com.music.bitchord.data.settings.LocalMusicScanMode,
    val localMusicFolders: List<com.music.bitchord.data.settings.LocalScanFolder>,
    val localMusicExcludedFolders: List<com.music.bitchord.data.settings.LocalScanFolder>,
    val localLegacyScanMode: com.music.bitchord.data.settings.LocalLegacyScanMode,
    val libraryScrollStyle: com.music.bitchord.data.settings.LibraryScrollStyle,
    val localMusicLayout: com.music.bitchord.data.settings.LocalMusicLayout,
    val appMode: com.music.bitchord.data.settings.AppMode,
    val localMusicRespectNomedia: Boolean,
    val localMusicMinDurationSec: Int,
    val highPerformanceMode: Boolean,
    val performanceRefreshRate: Int,
    val listenBrainzEnabled: Boolean,
    val listenBrainzToken: String,
    val replayGenres: Boolean,
    val secureDnsMode: com.music.bitchord.data.SecureDnsMode,
    val secureDnsCustomUrl: String,
    val partyState: androidx.compose.runtime.State<ListenTogether.State>,
) {
    val bitPerfectStatus by bitPerfectStatusState
    val softwareVolume by softwareVolumeState
    val dacVolume by dacVolumeState
    val outputStatus by outputStatusState
    val playingFormat by playingFormatState
    val party by partyState
}

@Composable
internal fun rememberSettingsPrefs(): SettingsPrefs {
    val wifiQuality by AppSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by AppSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val crossfade by AppSettings.crossfadeSeconds.collectAsStateWithLifecycle()
    val playbackFadeMs by AppSettings.playbackFadeMs.collectAsStateWithLifecycle()
    val smartFade by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val automixPerformance by AppSettings.automixPerformanceMode.collectAsStateWithLifecycle()
    val automixStyle by AppSettings.automixStylePreset.collectAsStateWithLifecycle()
    val skipSilence by AppSettings.skipSilence.collectAsStateWithLifecycle()
    val sleepTimerFadeOut by AppSettings.sleepTimerFadeOut.collectAsStateWithLifecycle()
    val dolbyAtmos by AppSettings.dolbyAtmos.collectAsStateWithLifecycle()
    val directSourceStream by AppSettings.directSourceStream.collectAsStateWithLifecycle()
    val seamlessQualityUpgrade by AppSettings.seamlessQualityUpgrade.collectAsStateWithLifecycle()
    val spatialAudio by AppSettings.spatialAudio.collectAsStateWithLifecycle()
    val nerdStats by AppSettings.showNerdStats.collectAsStateWithLifecycle()
    val bestPart by AppSettings.showBestPart.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val disableBlendEffects by AppSettings.disableBlendEffects.collectAsStateWithLifecycle()
    val liquidGlass by AppSettings.liquidGlass.collectAsStateWithLifecycle()
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val progressiveBlur by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val lyricsBlur by AppSettings.lyricsBlur.collectAsStateWithLifecycle()
    val signatureApiEnabled by AppSettings.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureApiUrl by AppSettings.signatureApiUrl.collectAsStateWithLifecycle()
    val fullBleedDetailArtwork by AppSettings.fullBleedDetailArtwork.collectAsStateWithLifecycle()
    val detailMeshBackground by AppSettings.detailMeshBackground.collectAsStateWithLifecycle()
    val nowPlayingLayout by AppSettings.nowPlayingLayout.collectAsStateWithLifecycle()
    val lyricsStyle by AppSettings.lyricsStyle.collectAsStateWithLifecycle()
    val showTotalDuration by AppSettings.showTotalDuration.collectAsStateWithLifecycle()
    val syncedLyrics by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val hideLyricsPreview by AppSettings.hideLyricsPreview.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val translationLanguage by AppSettings.translationLanguage.collectAsStateWithLifecycle()
    val autoTranslateLyrics by AppSettings.autoTranslateLyrics.collectAsStateWithLifecycle()
    val autoRomanizeLyrics by AppSettings.autoRomanizeLyrics.collectAsStateWithLifecycle()
    val swapTranslatedLyrics by AppSettings.swapTranslatedLyrics.collectAsStateWithLifecycle()
    val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
    val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
    val sessionId by AppSettings.audioSessionId.collectAsStateWithLifecycle()
    val outputPcmMode by AppSettings.outputPcmMode.collectAsStateWithLifecycle()
    val bitPerfectMode by AppSettings.bitPerfectMode.collectAsStateWithLifecycle()
    val usbBitPerfectDriver by AppSettings.usbBitPerfectDriver.collectAsStateWithLifecycle()
    val wiredHiResDriver by AppSettings.wiredHiResDriver.collectAsStateWithLifecycle()
    val builtInDacMode by AppSettings.builtInDacMode.collectAsStateWithLifecycle()
    val bitPerfectStatusState = BitPerfectOutput.status.collectAsStateWithLifecycle()
    val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
    val softwareVolumeEnabled by AppSettings.usbSoftwareVolume.collectAsStateWithLifecycle()
    val softwareVolumeState = com.music.bitchord.playback.audio.bitperfect.DacVolume.softwareLevel.collectAsStateWithLifecycle()
    val dacVolumeState = BitPerfectOutput.hardwareVolume.collectAsStateWithLifecycle()
    val usbHasHardwareVolume by BitPerfectOutput.usbHasHardwareVolume.collectAsStateWithLifecycle()
    val fixedVolumeDevice by BitPerfectOutput.fixedVolumeDevice.collectAsStateWithLifecycle()
    val convertForLimitedDac by AppSettings.convertForLimitedDac.collectAsStateWithLifecycle()
    val loudnessNormalization by AppSettings.loudnessNormalization.collectAsStateWithLifecycle()
    val loudnessOffOnSpeaker by AppSettings.loudnessOffOnSpeaker.collectAsStateWithLifecycle()
    val playResetsShuffle by AppSettings.playResetsShuffle.collectAsStateWithLifecycle()
    val continueNextAlbum by AppSettings.continueNextAlbum.collectAsStateWithLifecycle()
    val outputStatusState = AudioOutputStatus.current.collectAsStateWithLifecycle()
    val playingFormatState = NerdStats.current.collectAsStateWithLifecycle()
    val cacheLimitBytes by AppSettings.audioCacheLimitBytes.collectAsStateWithLifecycle()
    val showCacheFolder by AppSettings.showCacheFolder.collectAsStateWithLifecycle()
    val downloadQuality by AppSettings.downloadQuality.collectAsStateWithLifecycle()
    val wifiOnlyDownloads by AppSettings.wifiOnlyDownloads.collectAsStateWithLifecycle()
    val downloadSaveMode by AppSettings.downloadSaveMode.collectAsStateWithLifecycle()
    val downloadFolderUri by AppSettings.downloadFolderUri.collectAsStateWithLifecycle()
    val downloadTemplate by AppSettings.downloadTemplate.collectAsStateWithLifecycle()
    val downloadPlaylistTemplate by AppSettings.downloadPlaylistTemplate.collectAsStateWithLifecycle()
    val syncDownloadedPlaylists by AppSettings.syncDownloadedPlaylists.collectAsStateWithLifecycle()
    val downloadLikedSongs by AppSettings.downloadLikedSongs.collectAsStateWithLifecycle()
    val stopOnTaskRemoved by AppSettings.stopOnTaskRemoved.collectAsStateWithLifecycle()
    val hideStatusBarInPlayer by AppSettings.hideStatusBarInPlayer.collectAsStateWithLifecycle()
    val hideSongStatus by AppSettings.hideSongStatus.collectAsStateWithLifecycle()
    val showQueueHistory by AppSettings.showQueueHistory.collectAsStateWithLifecycle()
    val swipeToPlayNext by AppSettings.swipeToPlayNext.collectAsStateWithLifecycle()
    val dontRepeatSuggestions by AppSettings.dontRepeatSuggestions.collectAsStateWithLifecycle()
    val preferMusicOnly by AppSettings.preferMusicOnly.collectAsStateWithLifecycle()
    val squareVideoThumbnails by AppSettings.squareVideoThumbnails.collectAsStateWithLifecycle()
    val hideHomeVideos by AppSettings.hideHomeVideos.collectAsStateWithLifecycle()
    val smartVersionAlignment by AppSettings.smartVersionAlignment.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val localMusicScanMode by AppSettings.localMusicScanMode.collectAsStateWithLifecycle()
    val localMusicFolders by AppSettings.localMusicFolders.collectAsStateWithLifecycle()
    val localMusicExcludedFolders by AppSettings.localMusicExcludedFolders.collectAsStateWithLifecycle()
    val localLegacyScanMode by AppSettings.localLegacyScanMode.collectAsStateWithLifecycle()
    val libraryScrollStyle by AppSettings.libraryScrollStyle.collectAsStateWithLifecycle()
    val localMusicLayout by AppSettings.localMusicLayout.collectAsStateWithLifecycle()
    val appMode by AppSettings.appMode.collectAsStateWithLifecycle()
    val localMusicRespectNomedia by AppSettings.localMusicRespectNomedia.collectAsStateWithLifecycle()
    val localMusicMinDurationSec by AppSettings.localMusicMinDurationSec.collectAsStateWithLifecycle()
    val highPerformanceMode by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
    val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
    val listenBrainzEnabled by AppSettings.listenBrainzEnabled.collectAsStateWithLifecycle()
    val listenBrainzToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    val replayGenres by AppSettings.replayGenres.collectAsStateWithLifecycle()
    val secureDnsMode by AppSettings.secureDnsMode.collectAsStateWithLifecycle()
    val secureDnsCustomUrl by AppSettings.secureDnsCustomUrl.collectAsStateWithLifecycle()
    val partyState = ListenTogether.state.collectAsStateWithLifecycle()
    return SettingsPrefs(
        wifiQuality = wifiQuality,
        cellularQuality = cellularQuality,
        metered = metered,
        crossfade = crossfade,
        playbackFadeMs = playbackFadeMs,
        smartFade = smartFade,
        automixPerformance = automixPerformance,
        automixStyle = automixStyle,
        skipSilence = skipSilence,
        sleepTimerFadeOut = sleepTimerFadeOut,
        dolbyAtmos = dolbyAtmos,
        directSourceStream = directSourceStream,
        seamlessQualityUpgrade = seamlessQualityUpgrade,
        spatialAudio = spatialAudio,
        nerdStats = nerdStats,
        bestPart = bestPart,
        reduceAnimation = reduceAnimation,
        reduceDynamicBlur = reduceDynamicBlur,
        disableBlendEffects = disableBlendEffects,
        liquidGlass = liquidGlass,
        glassPerformance = glassPerformance,
        progressiveBlur = progressiveBlur,
        lyricsBlur = lyricsBlur,
        signatureApiEnabled = signatureApiEnabled,
        signatureApiUrl = signatureApiUrl,
        fullBleedDetailArtwork = fullBleedDetailArtwork,
        detailMeshBackground = detailMeshBackground,
        nowPlayingLayout = nowPlayingLayout,
        lyricsStyle = lyricsStyle,
        showTotalDuration = showTotalDuration,
        syncedLyrics = syncedLyrics,
        hideLyricsPreview = hideLyricsPreview,
        lyricsSources = lyricsSources,
        translationLanguage = translationLanguage,
        autoTranslateLyrics = autoTranslateLyrics,
        autoRomanizeLyrics = autoRomanizeLyrics,
        swapTranslatedLyrics = swapTranslatedLyrics,
        theme = theme,
        appFont = appFont,
        sessionId = sessionId,
        outputPcmMode = outputPcmMode,
        bitPerfectMode = bitPerfectMode,
        usbBitPerfectDriver = usbBitPerfectDriver,
        wiredHiResDriver = wiredHiResDriver,
        builtInDacMode = builtInDacMode,
        bitPerfectStatusState = bitPerfectStatusState,
        bitPerfectReady = bitPerfectReady,
        softwareVolumeEnabled = softwareVolumeEnabled,
        softwareVolumeState = softwareVolumeState,
        dacVolumeState = dacVolumeState,
        usbHasHardwareVolume = usbHasHardwareVolume,
        fixedVolumeDevice = fixedVolumeDevice,
        convertForLimitedDac = convertForLimitedDac,
        loudnessNormalization = loudnessNormalization,
        loudnessOffOnSpeaker = loudnessOffOnSpeaker,
        playResetsShuffle = playResetsShuffle,
        continueNextAlbum = continueNextAlbum,
        outputStatusState = outputStatusState,
        playingFormatState = playingFormatState,
        cacheLimitBytes = cacheLimitBytes,
        showCacheFolder = showCacheFolder,
        downloadQuality = downloadQuality,
        wifiOnlyDownloads = wifiOnlyDownloads,
        downloadSaveMode = downloadSaveMode,
        downloadFolderUri = downloadFolderUri,
        downloadTemplate = downloadTemplate,
        downloadPlaylistTemplate = downloadPlaylistTemplate,
        syncDownloadedPlaylists = syncDownloadedPlaylists,
        downloadLikedSongs = downloadLikedSongs,
        stopOnTaskRemoved = stopOnTaskRemoved,
        hideStatusBarInPlayer = hideStatusBarInPlayer,
        hideSongStatus = hideSongStatus,
        showQueueHistory = showQueueHistory,
        swipeToPlayNext = swipeToPlayNext,
        dontRepeatSuggestions = dontRepeatSuggestions,
        preferMusicOnly = preferMusicOnly,
        squareVideoThumbnails = squareVideoThumbnails,
        hideHomeVideos = hideHomeVideos,
        smartVersionAlignment = smartVersionAlignment,
        filterNonMusicAudio = filterNonMusicAudio,
        localMusicScanMode = localMusicScanMode,
        localMusicFolders = localMusicFolders,
        localMusicExcludedFolders = localMusicExcludedFolders,
        localLegacyScanMode = localLegacyScanMode,
        libraryScrollStyle = libraryScrollStyle,
        localMusicLayout = localMusicLayout,
        appMode = appMode,
        localMusicRespectNomedia = localMusicRespectNomedia,
        localMusicMinDurationSec = localMusicMinDurationSec,
        highPerformanceMode = highPerformanceMode,
        performanceRefreshRate = performanceRefreshRate,
        listenBrainzEnabled = listenBrainzEnabled,
        listenBrainzToken = listenBrainzToken,
        replayGenres = replayGenres,
        secureDnsMode = secureDnsMode,
        secureDnsCustomUrl = secureDnsCustomUrl,
        partyState = partyState,
    )
}

/** "3 months of listening" — the unit a backup is actually measured in. */
internal fun Context.countOfMonths(months: Int): String = if (months == 0) {
    getString(R.string.no_listening_history)
} else {
    resources.getQuantityString(R.plurals.listening_month_count, months, months)
}

@Composable
internal fun AudioQuality.settingsLocalizedLabel(): String = stringResource(
    when (this) {
        AudioQuality.LOW -> R.string.low
        AudioQuality.MEDIUM -> R.string.medium
        AudioQuality.HIGH -> R.string.high
        AudioQuality.LOSSLESS -> R.string.lossless
    },
)

@Composable
internal fun DownloadQuality.localizedLabel(): String = stringResource(
    when (this) {
        DownloadQuality.STANDARD -> R.string.standard
        DownloadQuality.HIGH -> R.string.high
        DownloadQuality.LOSSLESS -> R.string.lossless
    },
)


@Composable
internal fun ThemeMode.localizedLabel(): String = if (this == ThemeMode.AMOLED) {
    "AMOLED"
} else stringResource(
    when (this) {
        ThemeMode.SYSTEM -> R.string.system
        ThemeMode.LIGHT -> R.string.light
        ThemeMode.DARK -> R.string.dark
        ThemeMode.AMOLED -> error("Handled above")
    },
)

@Composable
internal fun PlayerTheme.localizedLabel(): String = stringResource(
    when (this) {
        PlayerTheme.DEFAULT -> R.string.player_theme_default
        PlayerTheme.LEGACY -> R.string.player_theme_legacy
        PlayerTheme.SIMPLE -> R.string.player_theme_simple
    },
)

@Composable
internal fun PlayerTheme.description(): String = stringResource(
    when (this) {
        PlayerTheme.DEFAULT -> R.string.player_theme_default_subtitle
        PlayerTheme.LEGACY -> R.string.player_theme_legacy_subtitle
        PlayerTheme.SIMPLE -> R.string.player_theme_simple_subtitle
    },
)

@Composable
internal fun AppFont.localizedLabel(): String = stringResource(
    when (this) {
        AppFont.DEFAULT -> R.string.font_default
        AppFont.LEGACY -> R.string.font_legacy
    },
)

/** The typeface each [AppFont] sets, named under its label. */
@Composable
internal fun AppFont.description(): String = stringResource(
    when (this) {
        AppFont.DEFAULT -> R.string.font_default_subtitle
        AppFont.LEGACY -> R.string.font_legacy_subtitle
    },
)

@Composable
internal fun AutomixPerformanceMode.localizedLabel(): String = stringResource(
    when (this) {
        AutomixPerformanceMode.EFFICIENT -> R.string.automix_mode_efficient
        AutomixPerformanceMode.BALANCED -> R.string.automix_mode_balanced
        AutomixPerformanceMode.PERFORMANCE -> R.string.automix_mode_performance
    },
)

@Composable
internal fun AutomixStylePreset.localizedLabel(): String = stringResource(
    when (this) {
        AutomixStylePreset.AUTO -> R.string.automix_style_auto
        AutomixStylePreset.SMOOTH -> R.string.automix_style_smooth
        AutomixStylePreset.RISE -> R.string.automix_style_rise
        AutomixStylePreset.CLUB_BLEND -> R.string.automix_style_club_blend
        AutomixStylePreset.FADE -> R.string.automix_style_fade
    },
)


/** Above this, the cache limit slider's subtitle warns rather than reassures. */
internal const val CACHE_WARNING_MB = 2048

/**
 * Where the cache limit slider's "Unlimited" stop sits: one 512MB step past
 * [AppSettings.MAX_CACHE_LIMIT_BYTES], so the fixed sizes keep their positions.
 */
internal const val CACHE_UNLIMITED_STOP_MB = 10 * 1024 + 512

/** "512 MB", "2 GB", "2.5 GB" — whichever reads more naturally at that size. */
internal fun formatCacheSize(mb: Int): String {
    if (mb < 1024) return "$mb MB"
    val gb = mb / 1024f
    return if (gb == gb.toInt().toFloat()) "${gb.toInt()} GB" else "%.1f GB".format(Locale.ROOT, gb)
}

/** Who you're signed in as, straight from YouTube Music's account menu. */
@Composable
internal fun AccountCard(
    signedIn: Boolean,
    account: Account?,
    onSignIn: () -> Unit,
    onClick: (() -> Unit)? = null,
    /** Sits inside a [SettingsGroup] that already supplies the card, so draws none of its own. */
    grouped: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (grouped) {
                    Modifier
                } else {
                    Modifier
                        .padding(horizontal = GROUP_INSET)
                        .clip(GroupShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                },
            )
            .then(
                when {
                    signedIn && onClick != null -> Modifier.clickable(onClick = onClick)
                    !signedIn -> Modifier.clickable(onClick = onSignIn)
                    else -> Modifier
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (account?.thumbnailUrl != null) {
            AsyncImage(
                model = account.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(CircleShape).thumbnailBorder(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    SfIcons.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = account?.name
                    ?: stringResource(if (signedIn) R.string.signed_in else R.string.not_signed_in),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = account?.email?.takeIf { it.isNotBlank() }
                    ?: stringResource(
                        if (signedIn) R.string.youtube_music_account else R.string.tap_to_sign_in_google,
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!signedIn) {
            Spacer(Modifier.width(8.dp))
            Chevron()
        }
    }
}


@Composable
internal fun BitPerfectMode.localizedLabel(): String = stringResource(
    when (this) {
        BitPerfectMode.OFF -> R.string.off
        BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android
        BitPerfectMode.DAP_EXCLUSIVE -> R.string.bit_perfect_mode_dap_exclusive
        BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct
    },
)

/** Whether this phone can use [this] at all, independent of what is plugged in. */
internal val BitPerfectMode.isSupported: Boolean
    get() = when (this) {
        BitPerfectMode.OFF -> true
        BitPerfectMode.USB_ANDROID -> Build.VERSION.SDK_INT >= 34
        BitPerfectMode.DAP_EXCLUSIVE -> Build.VERSION.SDK_INT >= 27
        BitPerfectMode.USB_DIRECT -> true
    }

@Composable
internal fun BitPerfectMode.description(): String = stringResource(
    when {
        this == BitPerfectMode.USB_ANDROID && !isSupported -> R.string.bit_perfect_requires_android_14
        this == BitPerfectMode.DAP_EXCLUSIVE && !isSupported -> R.string.bit_perfect_requires_android_8_1
        this == BitPerfectMode.OFF -> R.string.bit_perfect_mode_off_subtitle
        this == BitPerfectMode.USB_ANDROID -> R.string.bit_perfect_mode_usb_android_request
        this == BitPerfectMode.USB_DIRECT -> R.string.bit_perfect_mode_usb_direct_subtitle
        else -> R.string.bit_perfect_mode_dap_exclusive_subtitle
    },
)


// ---- Building blocks --------------------------------------------------------

internal val GroupShape = RoundedCornerShape(20.dp)
internal val GROUP_INSET = 16.dp
internal val ROW_INSET = 16.dp
internal val ICON_SIZE = 24.dp
internal val ICON_GAP = 14.dp

/** Where a row's text starts — dividers are inset to match, as on iOS. */
internal val TEXT_INSET = ROW_INSET + ICON_SIZE + ICON_GAP

/**
 * What is typed into the field under the Settings title, and whether anything
 * on the screen has answered to it.
 *
 * A blank query matches everything, so the screen with the field untouched is
 * the screen as it was before there was a field. Rows ask [matches] as they
 * are composed; the empty state at the foot of the list reads [anyMatch] after
 * every group has had its turn, which is why this is made fresh on each pass
 * rather than remembered.
 */
internal class SettingsSearch(
    query: String,
    /** Drawing one category's page rather than the main one: its top bar names it. */
    val inPage: Boolean = false,
) {
    // Trimmed, because a trailing space is a typo rather than a search for
    // something ending in one — and on a phone keyboard it is one keystroke
    // away from every word typed.
    private val needle = query.trim()

    var anyMatch = false
        private set

    fun matches(vararg keywords: String?): Boolean {
        val hit = needle.isEmpty() ||
            keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }

    /** Matches only when the user actually typed a non-blank query hitting [keywords]. */
    fun matchesKeywordsOnly(vararg keywords: String?): Boolean {
        if (needle.isEmpty()) return false
        val hit = keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }
}

/** Collects the rows of one group that survived the search. */
internal class SettingsGroupScope(
    private val search: SettingsSearch,
    private val header: String?,
    private val page: String? = null,
) {
    class Entry(
        val key: Any,
        val divided: Boolean,
        /** Which card of the group it is drawn in: the same one as the row it belongs to. */
        val card: Int,
        val content: @Composable () -> Unit,
    )

    val entries = mutableListOf<Entry>()

    /** [entries], one list per card. */
    val cards: List<List<Entry>> get() = entries.groupBy(Entry::card).values.toList()

    private var card = 0
    private val usedKeys = HashMap<Any, Int>()

    /**
     * One searchable setting. [keywords] is everything somebody might type
     * looking for it: its title at least, plus whatever its subtitle or the
     * controls under it say that the title doesn't — "Spotify", say, for the
     * canvas link that lives under Animated cover art.
     *
     * [divided] is false for the rows drawn as part of the row above them
     * rather than as settings in their own right, so they keep hugging their
     * parent when both survive the filter.
     *
     * [key] provides a stable Compose slot identity across search query changes
     * so filtered rows never inherit another row's slot table. When omitted, a
     * deterministic key is derived from [keywords] (which may include localized
     * titles) and deduplicated per group; pass an explicit [key] for rows whose
     * keywords depend on runtime state or that hold animated/remembered state.
     */
    fun row(
        vararg keywords: String?,
        divided: Boolean = true,
        key: Any? = null,
        searchOnly: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        // Counted for the rows the search leaves out too, or one that belongs to
        // a row left out would join the card before it.
        if (divided) card++
        val baseKey: Any = key ?: keywords.filterNotNull().joinToString("\u0000")
        val seen = usedKeys[baseKey] ?: 0
        usedKeys[baseKey] = seen + 1
        val uniqueKey: Any = if (seen == 0) baseKey else baseKey to seen
        // Search-only rows stay hidden when browsing normally or matching only the group header.
        val matched = if (searchOnly) {
            search.matchesKeywordsOnly(*keywords)
        } else {
            // The page and the header count for every row beneath them:
            // searching "lyrics" should turn up everything about lyrics.
            search.matches(header, page, *keywords)
        }
        if (matched) entries += Entry(uniqueKey, divided, card, content)
    }
}

/**
 * Settings filtered by the search field, each in a card of its own under the
 * group's [header]. It takes itself off the screen when no row is left.
 *
 * On its own page a group is headed by [header] alone, or by nothing: the top
 * bar already names the [page]. In a search, where rows of every page are
 * together, both are named.
 *
 * Inline so [content] is not a restartable lambda of its own. It only collects
 * rows into [SettingsGroupScope.entries], and drawing them happens here: as its
 * own recompose scope, a setting it reads — the DJ mix hiding the crossfade
 * slider, say — re-ran it alone, filling a list nothing redrew, and the row
 * only came or went whenever something else recomposed the screen.
 */
@Composable
internal inline fun SearchableSettingsGroup(
    search: SettingsSearch,
    page: String,
    header: String? = null,
    footer: String? = null,
    content: @Composable SettingsGroupScope.() -> Unit,
) {
    val scope = SettingsGroupScope(search, header, page)
    scope.content()
    if (scope.entries.isEmpty()) return
    SettingsHeader(if (search.inPage) header else listOfNotNull(page, header).distinct().joinToString(" · "))
    scope.cards.forEachIndexed { index, card ->
        key(card.first().key) {
            if (index > 0) Spacer(Modifier.height(CARD_GAP))
            SettingsCard {
                card.forEachIndexed { row, entry ->
                    key(entry.key) {
                        // Drawn tight to the row it belongs to. Filtered down to
                        // itself it has none, so it is given that room back.
                        if (row == 0 && !entry.divided) Spacer(Modifier.height(10.dp))
                        CompositionLocalProvider(LocalSubRowStandalone provides entry.divided) {
                            entry.content()
                        }
                    }
                }
            }
        }
    }
    SettingsFooter(footer)
}

/** Between two cards of the same group. */
internal val CARD_GAP = 8.dp

/** The words over a group of cards, or the room between groups without any. */
@Composable
internal fun SettingsHeader(text: String?, topPadding: Dp = 22.dp, spacing: Dp = CARD_GAP) {
    if (text == null) {
        Spacer(Modifier.height(spacing))
        return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = GROUP_INSET + 12.dp, end = GROUP_INSET, top = topPadding, bottom = 8.dp)
            .semantics { heading() },
    )
}

/** The small print under a group of cards. */
@Composable
internal fun SettingsFooter(text: String?) {
    if (text == null) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = GROUP_INSET + 12.dp, end = GROUP_INSET + 12.dp, top = 8.dp),
    )
}

/**
 * What a card is filled with. Not surfaceVariant: that is black in the AMOLED
 * theme, and so is the page, which would leave the cards without an edge.
 */
@Composable
internal fun settingsCardColor(): Color = MaterialTheme.colorScheme.tertiaryContainer

/** One inset card. */
@Composable
internal fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .clip(GroupShape)
            .background(settingsCardColor()),
        content = content,
    )
}

/**
 * One card holding several rows, separated by [RowDivider], with a header above
 * and an optional plain-language [footer] below. For lists whose rows belong
 * together; settings that stand alone use [SearchableSettingsGroup].
 */
@Composable
internal fun SettingsGroup(
    header: String? = null,
    footer: String? = null,
    /** Room above the card, where there is no [header] to provide it. */
    topSpacing: Dp = 22.dp,
    headerTopPadding: Dp = 22.dp,
    content: @Composable () -> Unit,
) {
    SettingsHeader(header, headerTopPadding, topSpacing)
    SettingsCard { content() }
    SettingsFooter(footer)
}

@Composable
internal fun RowDivider(startInset: Dp = TEXT_INSET) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline,
    )
}

/** The name of a setting. */
@Composable
internal fun rowTitleStyle(): TextStyle =
    MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)

/** From this text size on, a row's value goes under its explanation: beside it, neither would fit. */
private const val LARGE_FONT_SCALE = 1.3f

/**
 * The standard row: glyph, title, the explanation under it, always whole, and
 * on the right either [trailing] (a switch, say) or the current [value]
 * followed by a chevron.
 *
 * [iconPainter] is for the handful of rows whose glyph is a drawable rather
 * than a Material icon — the Dolby double-D, which is a mark and not something
 * to approximate with the nearest speaker outline. Exactly one of it and [icon]
 * is expected; the painter wins where both are given.
 */
@Composable
internal fun SettingsRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    value: String? = null,
    badge: String? = null,
    enabled: Boolean = true,
    iconPainter: Painter? = null,
    onClick: (() -> Unit)? = null,
    /** Whether this is on, for a row that is a switch: it is then read out, and pressed, as one. */
    checked: Boolean? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val glyph = iconPainter ?: icon?.let { rememberVectorPainter(it) }
    val valueBelow = value != null && trailing == null && LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                when {
                    onClick == null -> Modifier
                    checked != null ->
                        Modifier.toggleable(checked, enabled = enabled, role = Role.Switch) { onClick() }
                    enabled -> Modifier.clickable(onClick = onClick)
                    else -> Modifier
                },
            )
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 56.dp)
            .padding(horizontal = ROW_INSET, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            Icon(
                painter = glyph,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
            Spacer(Modifier.width(ICON_GAP))
        }
        Column(Modifier.weight(1f)) {
            RowTitle(title, badge)
            if (subtitleContent != null) subtitleContent() else if (subtitle != null) RowExplanation(subtitle)
            if (valueBelow) {
                Text(
                    text = value.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(14.dp))
            if (checked != null) Box(Modifier.clearAndSetSemantics {}) { trailing() } else trailing()
        } else if (value != null || onClick != null) {
            Spacer(Modifier.width(12.dp))
            if (value != null && !valueBelow) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            if (onClick != null) Chevron()
        }
    }
}

/** A row's name, never cut: it takes as many lines as it needs. */
@Composable
internal fun RowTitle(text: String, badge: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text,
            style = rowTitleStyle(),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            Badge(badge)
        }
    }
}

/** What a setting does, in plain words under its name. */
@Composable
internal fun RowExplanation(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/**
 * Whether the [SettingsSubRow] being drawn is a row of its own, under a
 * divider or at the top of its card, rather than hanging off the row above.
 * Set per row by [SearchableSettingsGroup], which knows which rows are divided.
 */
internal val LocalSubRowStandalone = staticCompositionLocalOf { false }

/**
 * A toggle that reads as part of the option above it rather than a setting
 * of its own: no icon, no divider, and pulled up close against its parent
 * instead of getting the same breathing room a full [SettingsRow] gets.
 *
 * Also drawn as a plain toggle row of its own, under a divider. There it gets
 * the same gap above its title as below it, or the title sits on the line.
 */
@Composable
internal fun SettingsSubRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badge: String? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    startInset: Dp = TEXT_INSET,
    indent: Dp = 0.dp,
    icon: ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 48.dp)
            .padding(
                start = (if (icon != null) ROW_INSET else startInset) + indent,
                end = ROW_INSET,
                top = if (LocalSubRowStandalone.current) 14.dp else 6.dp,
                bottom = 14.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
            Spacer(Modifier.width(ICON_GAP))
        }
        Column(modifier = Modifier.weight(1f)) {
            RowTitle(title, badge)
            if (subtitle != null) RowExplanation(subtitle)
        }
        Spacer(Modifier.width(14.dp))
        IosSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Marks the connection whose ceiling is actually in force right now. */
@Composable
internal fun Badge(text: String) {
    Text(
        text = text.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun Chevron() {
    Icon(
        SfIcons.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.size(20.dp),
    )
}

/** A continuous setting: label and current value on one line, track beneath. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SliderRow(
    icon: ImageVector,
    title: String,
    value: String,
    sliderValue: Float,
    onSliderValue: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    subtitle: String? = null,
) {
    val colors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.outline,
    )
    Column(Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 14.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(ICON_SIZE),
            )
            Spacer(Modifier.width(ICON_GAP))
            Column(Modifier.weight(1f)) {
                RowTitle(title)
                if (subtitle != null) RowExplanation(subtitle)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Slider(
            value = sliderValue,
            onValueChange = onSliderValue,
            valueRange = valueRange,
            steps = steps,
            colors = colors,
            // Bare track: the step ticks and the end-stop dot are noise when the
            // value is already spelled out on the line above.
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    colors = colors,
                    drawStopIndicator = null,
                    drawTick = { _, _ -> },
                )
            },
            modifier = Modifier.padding(start = ICON_SIZE + ICON_GAP),
        )
    }
}

/** Sign out: centered, accent-coloured, no glyph — the shape of a real one. */
@Composable
internal fun DestructiveRow(
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = ROW_INSET, vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Sliding pill selector, for the handful of settings with two or three states —
 * and the Search tab's source switcher. See [PillSegmentedControl].
 */
@Composable
internal fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabled: Set<Int> = emptySet(),
    onReselect: ((Int) -> Unit)? = null,
    scrollState: ScrollState = rememberScrollState(),
    trackColor: Color? = null,
    pillColor: Color? = null,
    trackModifier: Modifier = Modifier,
) {
    PillSegmentedControl(
        options = options,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        modifier = modifier,
        enabled = enabled,
        disabled = disabled,
        onReselect = onReselect,
        scrollState = scrollState,
        trackColor = trackColor,
        pillColor = pillColor,
        trackModifier = trackModifier,
    )
}

// ---- Pages ------------------------------------------------------------------

/** The pages of Settings: the cards of the main page, in its order, and the pages those open. */
enum class SettingsCategory(@param:StringRes val title: Int) {
    TRANSITIONS(R.string.settings_transitions),
    SOUND(R.string.settings_sound),
    PLAYER(R.string.settings_player),
    LOOK(R.string.appearance),
    LYRICS(R.string.settings_lyrics),
    QUEUE(R.string.queue),
    MY_MUSIC(R.string.settings_my_music),
    YOUTUBE(R.string.settings_youtube),
    STORAGE_BACKUP(R.string.settings_storage_backup),
    ADVANCED(R.string.settings_advanced),
    ABOUT(R.string.settings_about),

    // Opened from one of the pages above rather than from a card.
    USB_DAC_AUDIO(R.string.usb_dac_audio),
    DOWNLOADS(R.string.downloads),
    GENRES(R.string.local_tab_genres),
    ANIMATED_COVERS(R.string.animated_covers),
    CREDITS(R.string.credits),
}

/** The settings whose options are a page of their own — see [SettingsChoicePage]. */
enum class SettingsChoiceKind(@param:StringRes val title: Int) {
    AUDIO_QUALITY_WIFI(R.string.on_wifi),
    AUDIO_QUALITY_CELLULAR(R.string.on_mobile_data),
    DOWNLOAD_QUALITY(R.string.download_quality),
    DOWNLOAD_SAVE_TO(R.string.download_save_to),
    DOWNLOAD_TEMPLATE(R.string.download_template_title),
    DOWNLOAD_PLAYLIST_TEMPLATE(R.string.download_playlist_template_title),
    AUTOMIX_PERFORMANCE(R.string.automix_performance),
    AUTOMIX_STYLE(R.string.automix_style),
    USB_DRIVER(R.string.usb_dac_driver),
    WIRED_HIRES(R.string.wired_hires_output),
    BUILT_IN_DAC(R.string.built_in_dac_mode_title),
    OUTPUT_PRECISION(R.string.output_precision),
    LEAD_IN(R.string.lead_in_silence),
    USB_TUNING(R.string.usb_more_settings),
    REPLAY_GAIN(R.string.replaygain_title),
    PLAYER_THEME(R.string.player_theme),
    APP_ICON(R.string.app_icon),
    LOCAL_LAYOUT(R.string.local_music_layout),
    SCROLL_STYLE(R.string.library_scroll_style_title),
    IGNORE_ARTICLES(R.string.local_ignore_articles_title),
    LEGACY_SCAN(R.string.local_legacy_scan_title),
    MIN_DURATION(R.string.local_min_duration_title),
    FONT(R.string.font),
    HOME(R.string.home_sections_title),
    NOW_PLAYING_LAYOUT(R.string.now_playing_layout),
    DEFAULT_LAYOUT_SETTINGS(R.string.now_playing_layout),
    VINYL_LAYOUT_SETTINGS(R.string.now_playing_layout),
    POSTER_LAYOUT_SETTINGS(R.string.now_playing_layout),
    TAPE_DECK_LAYOUT_SETTINGS(R.string.now_playing_layout),
    SPEAKER_LAYOUT_SETTINGS(R.string.now_playing_layout),
    VINYL_APPEARANCE(R.string.vinyl_appearance),
    TAPE_DECK_APPEARANCE(R.string.tape_deck_appearance),
    SPEAKER_APPEARANCE(R.string.speaker_appearance),
    LYRICS_STYLE(R.string.lyrics_style),
    SECURE_DNS(R.string.secure_dns),
}

@Composable
internal fun com.music.bitchord.data.SecureDnsMode.localizedLabel(): String = stringResource(
    when (this) {
        com.music.bitchord.data.SecureDnsMode.OFF -> R.string.secure_dns_off_label
        com.music.bitchord.data.SecureDnsMode.CLOUDFLARE -> R.string.secure_dns_cloudflare
        com.music.bitchord.data.SecureDnsMode.GOOGLE -> R.string.secure_dns_google
        com.music.bitchord.data.SecureDnsMode.QUAD9 -> R.string.secure_dns_quad9
        com.music.bitchord.data.SecureDnsMode.ADGUARD -> R.string.secure_dns_adguard
        com.music.bitchord.data.SecureDnsMode.CUSTOM -> R.string.secure_dns_custom
    },
)

@Composable
internal fun secureDnsSummary(
    mode: com.music.bitchord.data.SecureDnsMode,
    customUrl: String,
): String = when (mode) {
    com.music.bitchord.data.SecureDnsMode.OFF -> stringResource(R.string.secure_dns_off_label)
    com.music.bitchord.data.SecureDnsMode.CUSTOM -> customUrl.removePrefix("https://")
        .ifBlank { stringResource(R.string.secure_dns_custom) }
    else -> mode.localizedLabel()
}


/**
 * A card of options, one of them ticked: the body of every choice page. A
 * label and a dimmer line under it per option; [enabled] greys out the ones
 * this device can't take.
 */
@Composable
internal fun <T> ChoiceGroup(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    footer: String?,
    detail: (@Composable (T) -> String)? = null,
    preview: (@Composable (T) -> Unit)? = null,
    enabled: (T) -> Boolean = { true },
    /** Set where the card is one of several on its page rather than the whole of it. */
    header: String? = null,
    onSelect: (T) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    SettingsGroup(header = header, footer = footer, topSpacing = CARD_GAP) {
        options.forEachIndexed { index, option ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = ROW_INSET),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            val available = enabled(option)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = available) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(option)
                    }
                    .alpha(if (available) 1f else 0.45f)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = ROW_INSET, vertical = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = label(option),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        detail?.let {
                            Text(
                                text = it(option),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (option == selected) {
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            SfIcons.Check,
                            contentDescription = stringResource(R.string.selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                preview?.invoke(option)
            }
        }
    }
}
