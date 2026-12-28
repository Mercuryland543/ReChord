package com.music.bitchord.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.canvas.CanvasLibrary
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.SongChange
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.ui.components.isGlassSupported
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One card of the main page: the page it opens and, under its name, how that is set now. */
private class HomeCard(val page: SettingsCategory, val art: SettingsArt, val value: String)

/** A big card and the pair of small ones after it. */
private class HomeBand(val big: HomeCard?, val small: List<HomeCard>)

private val CARD_SPACING = 10.dp
private val CardShape = RoundedCornerShape(28.dp)

/** From this width on, a big card and its pair share a row. */
private val WIDE_PAGE = 600.dp

/** From this text size on, or in a card narrower than this, a big card's words go under its drawing. */
private const val STACKED_FONT_SCALE = 1.3f
private val STACKED_CARD = 308.dp

/** From this text size on, half a phone is too narrow for a word: every card gets a row of its own. */
private const val SINGLE_FONT_SCALE = 1.6f

/** The main page of Settings: the account, and a card per subject. */
@Composable
internal fun SettingsHome(prefs: SettingsPrefs, account: Account?, actions: SettingsActions, windowWidth: Dp) {
    val clock = rememberArtClock(active = !prefs.reduceAnimation)
    val songs by LocalLibraryIndex.songs.collectAsStateWithLifecycle()
    val covers by produceState(emptyList<String>(), songs) {
        value = withContext(Dispatchers.Default) {
            songs.asSequence().mapNotNull { it.thumbnailUrl }.distinct().take(WALL_COVERS).toList()
        }
    }
    val bands = homeBands(prefs, songs.size)
    val wide = windowWidth >= WIDE_PAGE
    val fontScale = LocalDensity.current.fontScale
    val pageWidth = windowWidth - GROUP_INSET * 2
    // Beside its pair, a big card takes half of the page.
    val bigWidth = if (wide) (pageWidth - CARD_SPACING * 2) / 2 else pageWidth
    val stacked = bigWidth < STACKED_CARD || fontScale >= STACKED_FONT_SCALE
    val single = !wide && (fontScale >= SINGLE_FONT_SCALE || pageWidth < STACKED_CARD && fontScale >= STACKED_FONT_SCALE)
    Column(
        modifier = Modifier.padding(horizontal = GROUP_INSET),
        verticalArrangement = Arrangement.spacedBy(CARD_SPACING),
    ) {
        AccountPill(account, actions.onAccount)
        bands.forEach { band ->
            if (wide) {
                CardRow {
                    band.big?.let { BigCard(it, clock, covers, actions, stacked, Modifier.weight(2f).fillMaxHeight()) }
                    band.small.forEach {
                        SmallCard(it, clock, actions, Modifier.weight(if (band.big == null) 2f else 1f))
                    }
                }
            } else {
                band.big?.let { BigCard(it, clock, covers, actions, stacked, Modifier.fillMaxWidth()) }
                band.small.chunked(if (single) 1 else 2).forEach { row ->
                    CardRow { row.forEach { SmallCard(it, clock, actions, Modifier.weight(1f)) } }
                }
            }
        }
    }
}

private const val WALL_COVERS = 16

@Composable
private fun homeBands(prefs: SettingsPrefs, songCount: Int): List<HomeBand> {
    val change = SongChange.of(prefs.smartFade, prefs.crossfade)
    val fullBleed by AppSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val filterAi by AppSettings.filterAiMusic.collectAsStateWithLifecycle()
    val theme = prefs.theme.localizedLabel()
    return listOf(
        HomeBand(
            HomeCard(
                SettingsCategory.TRANSITIONS,
                SettingsArt.MIX,
                when (change) {
                    SongChange.NORMAL -> stringResource(R.string.song_change_normal)
                    SongChange.CROSSFADE ->
                        "${stringResource(R.string.crossfade)} · ${stringResource(R.string.seconds_short, prefs.crossfade)}"
                    SongChange.DJ_MIX -> "${stringResource(R.string.automix)} · ${prefs.automixStyle.localizedLabel()}"
                },
            ),
            listOf(
                HomeCard(SettingsCategory.SOUND, SettingsArt.SOUND, prefs.wifiQuality.settingsLocalizedLabel()),
                HomeCard(
                    SettingsCategory.PLAYER,
                    SettingsArt.PLAYER,
                    stringResource(if (fullBleed) R.string.card_player_full else R.string.card_player_square),
                ),
            ),
        ),
        HomeBand(
            HomeCard(
                SettingsCategory.LOOK,
                SettingsArt.LOOK,
                if (prefs.liquidGlass && isGlassSupported()) {
                    "$theme · ${stringResource(R.string.liquid_glass)}"
                } else {
                    theme
                },
            ),
            listOf(
                HomeCard(
                    SettingsCategory.LYRICS,
                    SettingsArt.LYRICS,
                    stringResource(if (prefs.syncedLyrics) R.string.card_lyrics_on else R.string.off),
                ),
                HomeCard(
                    SettingsCategory.QUEUE,
                    SettingsArt.QUEUE,
                    stringResource(if (prefs.showQueueHistory) R.string.card_queue_history else R.string.card_queue_no_history),
                ),
            ),
        ),
        HomeBand(
            HomeCard(
                SettingsCategory.MY_MUSIC,
                SettingsArt.MUSIC,
                pluralStringResource(R.plurals.song_count_plural, songCount, songCount),
            ),
            listOf(
                HomeCard(
                    SettingsCategory.YOUTUBE,
                    SettingsArt.YOUTUBE,
                    stringResource(if (filterAi) R.string.card_ai_filter_on else R.string.card_ai_filter_off),
                ),
                HomeCard(SettingsCategory.STORAGE_BACKUP, SettingsArt.STORAGE, storageUsed()),
            ),
        ),
        HomeBand(
            null,
            listOf(
                HomeCard(SettingsCategory.ADVANCED, SettingsArt.ADVANCED, stringResource(R.string.card_advanced)),
                HomeCard(
                    SettingsCategory.ABOUT,
                    SettingsArt.ABOUT,
                    stringResource(R.string.card_version, rememberAppVersion()),
                ),
            ),
        ),
    )
}

/** What the app keeps and can let go of: songs, covers and moving covers. */
@Composable
private fun storageUsed(): String {
    val context = LocalContext.current
    val songsChanged by AudioCache.contentsChanged.collectAsStateWithLifecycle()
    val clips by CanvasLibrary.usage.collectAsStateWithLifecycle()
    val bytes by produceState<Long?>(null, songsChanged) {
        value = withContext(Dispatchers.IO) {
            AudioCache.usedBytes() + (SingletonImageLoader.get(context).diskCache?.size ?: 0L)
        }
    }
    // Nothing until it is known, rather than a wrong number first.
    return bytes?.let {
        stringResource(R.string.card_storage_used, Formatter.formatShortFileSize(context, it + clips.bytes))
    }.orEmpty()
}

@Composable
private fun CardRow(content: @Composable RowScope.() -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
    horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
    content = content,
)

@Composable
private fun Modifier.homeCard(shape: Shape, onClick: () -> Unit): Modifier = this
    .clip(shape)
    .background(settingsCardColor())
    .clickable(role = Role.Button, onClick = onClick)

@Composable
private fun AccountPill(account: Account?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .homeCard(CircleShape, onClick)
            .heightIn(min = 76.dp)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(28.dp),
            )
            account?.thumbnailUrl?.let { url ->
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.account_integrations),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                color = MaterialTheme.colorScheme.onBackground,
            )
            RowExplanation(stringResource(R.string.account_integrations_subtitle))
        }
        Spacer(Modifier.width(8.dp))
        Chevron()
        Spacer(Modifier.width(8.dp))
    }
}

/** The name of a card and its value, which never leave each other. */
@Composable
private fun CardWords(card: HomeCard, titleSize: TextUnit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = stringResource(card.page.title),
            style = MaterialTheme.typography.headlineMedium.copy(fontSize = titleSize),
            color = MaterialTheme.colorScheme.onBackground,
        )
        RowExplanation(card.value)
    }
}

@Composable
private fun BigCard(
    card: HomeCard,
    clock: () -> Float,
    covers: List<String>,
    actions: SettingsActions,
    stacked: Boolean,
    modifier: Modifier,
) {
    Box(modifier.homeCard(CardShape) { actions.onOpenSection(card.page) }.heightIn(min = 144.dp)) {
        // Sized to the card once its words have given it a height.
        Box(
            modifier = if (stacked) Modifier.fillMaxWidth().height(120.dp) else Modifier.matchParentSize(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            SettingsCardArt(card.art, clock, covers, card.art.bigModifier())
        }
        CardWords(
            card,
            titleSize = 22.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = 22.dp,
                    end = if (stacked) 22.dp else BIG_ART_WIDTH - 8.dp,
                    top = if (stacked) 128.dp else 20.dp,
                    bottom = 20.dp,
                ),
        )
    }
}

private val BIG_ART_WIDTH = 180.dp

private fun SettingsArt.bigModifier(): Modifier = Modifier
    .width(BIG_ART_WIDTH)
    .fillMaxHeight()
    .then(if (this == SettingsArt.MIX) Modifier.padding(vertical = 16.dp) else Modifier)
    .clipToBounds()

@Composable
private fun SmallCard(card: HomeCard, clock: () -> Float, actions: SettingsActions, modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .homeCard(CardShape) { actions.onOpenSection(card.page) }
            .heightIn(min = 176.dp)
            .padding(16.dp),
    ) {
        SettingsCardArt(card.art, clock, emptyList(), Modifier.fillMaxWidth().height(84.dp).clipToBounds())
        Spacer(Modifier.weight(1f).heightIn(min = 10.dp))
        CardWords(card, titleSize = 18.sp, modifier = Modifier.padding(start = 2.dp))
    }
}
