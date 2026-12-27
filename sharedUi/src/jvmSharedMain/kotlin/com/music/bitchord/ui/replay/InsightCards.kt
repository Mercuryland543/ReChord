package com.music.bitchord.ui.replay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.graphics.rememberCompactArtworkRequest

/** The two colours a card is drawn in: [ink] over the page's backdrop, [accent] for what is being pointed at. */
@Immutable
data class InsightColors(val ink: Color, val accent: Color)

/** One day of the calendar's open month. [level] is how much was played, 0 to [HEAT_LEVELS]. */
@Immutable
data class CalendarDay(
    val number: Int,
    val level: Int,
    val description: String,
    val today: Boolean = false,
    val selected: Boolean = false,
)

@Immutable
data class InsightSong(
    val title: String,
    val subtitle: String,
    val artwork: String?,
    /** Its plays, as a bare number. [spokenValue] is that said in full. */
    val value: String,
    val spokenValue: String,
    val note: String? = null,
)

@Immutable
data class InsightFact(val icon: ImageVector, val value: String, val label: String)

/** A run of days, and for a song's own run the song. */
@Immutable
data class InsightStreak(val title: String, val length: String, val dates: String, val song: InsightSong? = null)

const val HEAT_LEVELS = 4

@Composable
fun ListeningCalendarCard(
    title: String,
    monthTitle: String,
    monthDetail: String,
    /** Seven, starting with whichever day the listener's week does. */
    weekdays: List<String>,
    /** Empty cells before the 1st. */
    leading: Int,
    days: List<CalendarDay>,
    /** What was played on the chosen day, or what to do while none is. */
    dayTitle: String,
    daySongs: List<InsightSong>,
    previousLabel: String,
    nextLabel: String,
    lessLabel: String,
    moreLabel: String,
    colors: InsightColors,
    /** Null at the first month there is, and at this one. */
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onDay: (Int) -> Unit,
    onSong: (Int) -> Unit,
) {
    InsightCard(Icons.Rounded.CalendarMonth, title, null, colors) {
        Column(Modifier.widthIn(max = 440.dp).align(Alignment.CenterHorizontally)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonthButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, previousLabel, colors, onPrevious)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        monthTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W700,
                        color = colors.ink,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        monthDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center,
                    )
                }
                MonthButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, nextLabel, colors, onNext)
            }
            Spacer(Modifier.height(6.dp))
            Row {
                weekdays.forEach {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink.copy(alpha = 0.55f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            val cells: List<CalendarDay?> = List(leading) { null } + days
            cells.chunked(7).forEach { week ->
                Row {
                    repeat(7) { index ->
                        Box(Modifier.weight(1f).aspectRatio(1f)) {
                            week.getOrNull(index)?.let { day -> DayCell(day, colors) { onDay(day.number) } }
                        }
                    }
                }
            }
            HeatLegend(lessLabel, moreLabel, colors)
        }
        Spacer(Modifier.height(12.dp))
        Text(dayTitle, style = MaterialTheme.typography.bodyMedium, color = colors.ink.copy(alpha = 0.7f))
        daySongs.forEachIndexed { index, song -> InsightSongRow(song, colors) { onSong(index) } }
    }
}

@Composable
private fun DayCell(day: CalendarDay, colors: InsightColors, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(2.dp)
            .clip(shape)
            .background(heat(day.level, colors))
            .then(if (day.selected) Modifier.border(2.dp, colors.ink, shape) else Modifier)
            .clearAndSetSemantics { contentDescription = day.description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.number.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (day.today) FontWeight.W900 else FontWeight.W500,
            // On the strongest shades the accent is behind the number, not the page.
            color = if (day.level >= HEAT_LEVELS - 1) Color.White else colors.ink.copy(alpha = if (day.today) 1f else 0.75f),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MonthButton(icon: ImageVector, label: String, colors: InsightColors, onClick: (() -> Unit)?) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = colors.ink.copy(alpha = if (onClick != null) 0.9f else 0.2f))
    }
}

@Composable
private fun HeatLegend(less: String, more: String, colors: InsightColors) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.labelSmall
        val faint = colors.ink.copy(alpha = 0.55f)
        Text(less, style = style, color = faint)
        for (level in 0..HEAT_LEVELS) {
            Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(heat(level, colors)))
        }
        Text(more, style = style, color = faint)
    }
}

/** Listening by weekday and hour, one row a day. */
@Composable
fun WeekHoursCard(
    title: String,
    subtitle: String,
    weekdays: List<String>,
    /** A row for each of [weekdays], of 24 levels. */
    levels: List<List<Int>>,
    /** Under the first of every six hours: midnight, six, noon, six. */
    hourLabels: List<String>,
    /** What the map says, for whoever cannot see it. */
    description: String,
    colors: InsightColors,
) {
    InsightCard(Icons.Rounded.Schedule, title, subtitle, colors) {
        // Grows with the text size, which is what has to fit in it.
        val weekdayWidth = with(LocalDensity.current) { 34.sp.toDp() }
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
            levels.forEachIndexed { index, hours ->
                Row(Modifier.padding(vertical = 1.5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        weekdays[index],
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink.copy(alpha = 0.65f),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(weekdayWidth).clearAndSetSemantics { },
                    )
                    hours.forEach { level ->
                        Box(
                            Modifier
                                .weight(1f)
                                .padding(horizontal = 1.dp)
                                .height(15.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(heat(level, colors)),
                        )
                    }
                }
            }
            Row(Modifier.padding(start = weekdayWidth, top = 3.dp).clearAndSetSemantics { }) {
                hourLabels.forEach {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitsCard(
    title: String,
    facts: List<InsightFact>,
    streaks: List<InsightStreak>,
    colors: InsightColors,
    onStreakSong: () -> Unit,
) {
    InsightCard(Icons.Rounded.Insights, title, null, colors) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            facts.forEach { FactChip(it, colors) }
        }
        streaks.forEach { streak ->
            Spacer(Modifier.height(14.dp))
            Text(
                "${streak.title} · ${streak.length}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.W700,
                color = colors.ink,
            )
            Text(streak.dates, style = MaterialTheme.typography.bodySmall, color = colors.ink.copy(alpha = 0.6f))
            streak.song?.let { InsightSongRow(it, colors, onStreakSong) }
        }
    }
}

@Composable
private fun FactChip(fact: InsightFact, colors: InsightColors) {
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.ink.copy(alpha = 0.07f))
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(fact.icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(9.dp))
        Text(
            fact.value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.W800,
            color = colors.ink,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(7.dp))
        Text(
            fact.label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink.copy(alpha = 0.7f),
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
fun ObsessionCard(title: String, subtitle: String, songs: List<InsightSong>, colors: InsightColors, onSong: (Int) -> Unit) {
    InsightCard(Icons.Rounded.Repeat, title, subtitle, colors) {
        songs.forEachIndexed { index, song -> InsightSongRow(song, colors) { onSong(index) } }
    }
}

@Composable
private fun InsightCard(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    colors: InsightColors,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 7.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.ink.copy(alpha = 0.08f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.W800,
                    color = colors.ink,
                    modifier = Modifier.semantics { heading() },
                )
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.ink.copy(alpha = 0.6f))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun InsightSongRow(song: InsightSong, colors: InsightColors, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(colors.ink.copy(alpha = 0.10f))) {
            val art = rememberCompactArtworkRequest(song.artwork.artworkAt(ROW_ART_PX), ROW_ART_PX)
            if (art != null) {
                AsyncImage(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.W600,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        // Held back, so that at a large text size the song's name still has room.
        Column(Modifier.widthIn(max = 130.dp), horizontalAlignment = Alignment.End) {
            Text(
                song.value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.W700,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics { contentDescription = song.spokenValue },
            )
            song.note?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun heat(level: Int, colors: InsightColors): Color = when (level) {
    0 -> colors.ink.copy(alpha = 0.06f)
    1 -> colors.accent.copy(alpha = 0.28f)
    2 -> colors.accent.copy(alpha = 0.50f)
    3 -> colors.accent.copy(alpha = 0.75f)
    else -> colors.accent
}
