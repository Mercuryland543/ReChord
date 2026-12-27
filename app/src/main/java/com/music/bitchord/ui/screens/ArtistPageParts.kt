package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.R
import com.music.bitchord.data.model.SubscriptionState
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.theme.ArtworkPalette

/**
 * The action row of a YouTube artist, as YouTube Music lays it out: Subscribe
 * and how many already have on one side, the artist's radio and Play on the other.
 */
@Composable
internal fun ArtistActionRow(
    subscriberCountText: String?,
    /** Null for a guest, whose Subscribe is shown greyed out. */
    subscription: SubscriptionState?,
    onToggleSubscription: (() -> Unit)?,
    /** Null where the page offers no radio. */
    onRadio: (() -> Unit)?,
    onPlay: () -> Unit,
    palette: ArtworkPalette,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HEADER_GUTTER, end = HEADER_GUTTER, bottom = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            SubscribePill(subscriberCountText, subscription, onToggleSubscription, palette)
        }
        if (onRadio != null) {
            CircleIconButton(
                icon = Icons.Rounded.Radio,
                contentDescription = stringResource(R.string.radio),
                onClick = onRadio,
                haptic = Haptic.Resume,
                size = 48.dp,
            )
        }
        PlayCircle(onClick = onPlay, size = 64.dp, iconScale = 0.5f, containerColor = palette.onBackground)
    }
}

/**
 * A local artist's counterpart to [ArtistActionRow]: what the library holds of
 * them and the favourite star, over the way to their YouTube Music page, Shuffle
 * and Play. With no way there ([onFindOnYouTube] null) Shuffle takes the pill.
 */
@Composable
internal fun LocalArtistActions(
    songCount: Int,
    albumCount: Int,
    favorited: Boolean,
    onToggleFavorite: (() -> Unit)?,
    onFindOnYouTube: (() -> Unit)?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    palette: ArtworkPalette,
) {
    Column(Modifier.fillMaxWidth().padding(start = HEADER_GUTTER, end = HEADER_GUTTER, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = listOfNotNull(
                    pluralStringResource(R.plurals.song_count_plural, songCount, songCount),
                    albumCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.album_count, it, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onToggleFavorite != null) {
                CircleIconButton(
                    icon = if (favorited) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = stringResource(if (favorited) R.string.unsubscribe else R.string.subscribe),
                    onClick = onToggleFavorite,
                    haptic = if (favorited) Haptic.ToggleOff else Haptic.ToggleOn,
                    size = 48.dp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (onFindOnYouTube != null) {
                    LabelPill(stringResource(R.string.find_on_youtube_music), Haptic.Tap, onFindOnYouTube, palette)
                } else {
                    LabelPill(stringResource(R.string.shuffle), Haptic.Resume, onShuffle, palette)
                }
            }
            if (onFindOnYouTube != null) {
                CircleIconButton(
                    icon = BitChordIcons.Shuffle,
                    contentDescription = stringResource(R.string.shuffle),
                    onClick = onShuffle,
                    haptic = Haptic.Resume,
                    size = 48.dp,
                )
            }
            PlayCircle(onClick = onPlay, size = 64.dp, iconScale = 0.5f, containerColor = palette.onBackground)
        }
    }
}

/** Subscribe's filled pill with any label, which takes a second line on a narrow phone. */
@Composable
private fun LabelPill(label: String, haptic: Haptic, onClick: () -> Unit, palette: ArtworkPalette) {
    val haptics = rememberHaptics()
    val style = MaterialTheme.typography.titleSmall
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(palette.onBackground)
            .clickable(role = Role.Button) {
                haptics.play(haptic)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = style.copy(
                color = if (palette.onBackground.luminance() > 0.5f) Color.Black else Color.White,
                textAlign = TextAlign.Center,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
        )
    }
}

@Composable
private fun SubscribePill(
    subscriberCountText: String?,
    subscription: SubscriptionState?,
    onToggle: (() -> Unit)?,
    palette: ArtworkPalette,
) {
    val haptics = rememberHaptics()
    val subscribed = subscription?.subscribed == true
    val content = when {
        subscribed -> palette.onBackground
        palette.onBackground.luminance() > 0.5f -> Color.Black
        else -> Color.White
    }
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .alpha(if (subscription != null) 1f else 0.5f)
            .clip(CircleShape)
            .then(
                if (subscribed) {
                    Modifier
                        .background(palette.onBackground.copy(alpha = 0.12f))
                        .border(1.dp, palette.onBackground.copy(alpha = 0.2f), CircleShape)
                } else {
                    Modifier.background(palette.onBackground)
                },
            )
            .clickable(enabled = subscription != null && onToggle != null, role = Role.Button) {
                haptics.play(if (subscribed) Haptic.ToggleOff else Haptic.ToggleOn)
                onToggle?.invoke()
            }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(if (subscribed) R.string.subscribed else R.string.subscribe),
            style = MaterialTheme.typography.titleSmall,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        countFigure(subscriberCountText)?.let { figure ->
            Spacer(Modifier.width(8.dp))
            Text(
                text = figure,
                style = MaterialTheme.typography.titleSmall,
                color = content.copy(alpha = 0.6f),
                maxLines = 1,
            )
        }
    }
}

/** A heading of the artist page: the title itself opens the full list, as its chevron says. */
@Composable
internal fun ArtistHeading(
    title: String,
    palette: ArtworkPalette,
    onOpen: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Starts the whole list from its first song; null leaves the button out. */
    onPlayAll: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = ARTIST_CONTENT_GUTTER, end = ARTIST_CONTENT_GUTTER, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .then(
                    if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = palette.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
            if (onOpen != null) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.onBackgroundVariant,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
        if (onPlayAll != null) {
            val haptics = rememberHaptics()
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        haptics.play(Haptic.Resume)
                        onPlayAll()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.play_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.onBackground,
                    maxLines = 1,
                    modifier = Modifier
                        .border(1.dp, palette.onBackground.copy(alpha = 0.3f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/**
 * The number at the head of one of YouTube's counts, with its scale: "4.99 M"
 * out of "4.99 M de suscriptores", "1.2M" out of "1.2M subscribers".
 *
 * Null when what follows the number might be a scale this doesn't know: "4,99"
 * on its own would be a different number from "4,99 million".
 */
internal fun countFigure(text: String?): String? {
    val match = text?.trim()?.let(COUNT::find) ?: return null
    val (number, scale) = match.destructured
    if (scale.isNotEmpty()) return match.value.trim()
    val whole = match.value.length == text.trim().length
    return number.takeIf { whole || number.none { it == '.' || it == ',' } }
}

private val COUNT = Regex(
    "^(\\d[\\d.,]*)(?:[\\s\\u00A0\\u202F]?(" +
        "[KMBN](?!\\p{L})|mill?\\.?(?!\\p{L})|mln\\.?(?!\\p{L})|Mio\\.?(?!\\p{L})|Mrd\\.?(?!\\p{L})|Tsd\\.?(?!\\p{L})|mi(?!\\p{L})|" +
        "Tr(?!\\p{L})|jt(?!\\p{L})|rb(?!\\p{L})|Mn(?!\\p{L})|тыс\\.?|млн\\.?|млрд\\.?|万|萬|億|亿|만|천|억|ล้าน|แสน|หมื่น|พัน|लाख|करोड़|हज़ार))?",
)
