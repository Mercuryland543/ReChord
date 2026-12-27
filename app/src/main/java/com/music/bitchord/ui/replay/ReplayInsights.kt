package com.music.bitchord.ui.replay

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.data.LocalLibraryIndex
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.DayListening
import com.music.bitchord.data.stats.DayStreak
import com.music.bitchord.data.stats.ListeningInsights
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.ui.theme.AccentRed
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** How many list items [insightCards] always adds, whatever they have to show. */
internal const val INSIGHT_ITEMS = 4

/**
 * The last ones worked out, so that coming back from an artist's page finds the
 * cards at once and the list where it was left.
 */
private var lastInsights: Pair<ReplayPeriod, ListeningInsights>? = null

/** Read again with every [summary], which is rebuilt whenever the listening it was made from changes. */
@Composable
internal fun rememberListeningInsights(summary: ReplaySummary?): ListeningInsights? {
    val context = LocalContext.current
    val library by LocalLibraryIndex.songs.collectAsStateWithLifecycle()
    var insights by remember { mutableStateOf(lastInsights?.takeIf { it.first == summary?.period }?.second) }
    LaunchedEffect(Unit) { LocalLibraryIndex.get(context) }
    LaunchedEffect(summary, library) {
        if (summary != null) {
            insights = ListeningStats.insights(summary.period, library).also { lastInsights = summary.period to it }
        }
    }
    return insights
}

/** The calendar, the week by the hour, the habits and the obsession, over the charts. */
internal fun LazyListScope.insightCards(insights: ListeningInsights?, dark: Boolean, onPlaySong: (Song) -> Unit) {
    val colors = InsightColors(ink = if (dark) Color.White else Color.Black, accent = AccentRed)
    item("insights-calendar") { if (insights != null) Calendar(insights, colors, onPlaySong) }
    item("insights-hours") { if (insights != null && insights.weekHours.isNotEmpty()) WeekHours(insights, colors) }
    item("insights-habits") { if (insights != null) Habits(insights, colors, onPlaySong) }
    item("insights-obsession") {
        if (insights != null && insights.obsessions.isNotEmpty()) {
            val context = LocalContext.current
            ObsessionCard(
                title = stringResource(R.string.insights_obsession),
                subtitle = stringResource(R.string.insights_obsession_subtitle),
                songs = insights.obsessions.map {
                    it.song.asInsight(context, it.plays, mediumDate(context, it.day))
                },
                colors = colors,
                onSong = { onPlaySong(insights.obsessions[it].song) },
            )
        }
    }
}

@Composable
private fun Calendar(insights: ListeningInsights, colors: InsightColors, onPlaySong: (Song) -> Unit) {
    val context = LocalContext.current
    val locale = context.locale
    val today = LocalDate.now()
    // As text, which is what survives the page being left and come back to.
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var dayKey by rememberSaveable { mutableStateOf(today.toString()) }
    val month = YearMonth.parse(monthKey)
    val chosen = LocalDate.parse(dayKey).takeIf { YearMonth.from(it) == month }
    val firstMonth = remember(insights) { insights.days.keys.minOrNull()?.let(YearMonth::from) }
    val listened = remember(insights, month) { insights.days.filterKeys { YearMonth.from(it) == month } }
    val week = remember(locale) { weekFrom(locale) }
    val heard = chosen?.let { insights.days[it] }

    ListeningCalendarCard(
        title = stringResource(R.string.insights_calendar),
        monthTitle = month.atDay(1).format(DateTimeFormatter.ofPattern(monthPattern(locale), locale))
            .replaceFirstChar { it.titlecase(locale) },
        monthDetail = listOfNotNull(
            context.replayCount(listened.size, R.plurals.insights_days_with_music),
            listened.values.sumOf { it.ms }.takeIf { it > 0 }?.let { formatListening(context, it) },
        ).joinToString(" · "),
        weekdays = week.map { it.getDisplayName(TextStyle.NARROW_STANDALONE, locale) },
        leading = week.indexOf(month.atDay(1).dayOfWeek),
        days = (1..month.lengthOfMonth()).map { number ->
            val day = month.atDay(number)
            CalendarDay(
                number = number,
                level = calendarLevel(insights.days[day]?.ms ?: 0L),
                description = dayTitle(context, day, insights.days[day]),
                today = day == today,
                selected = day == chosen,
            )
        },
        dayTitle = if (chosen == null) stringResource(R.string.insights_tap_day) else dayTitle(context, chosen, heard),
        daySongs = heard?.topSongs.orEmpty().map { it.song.asInsight(context, it.plays) },
        previousLabel = stringResource(R.string.insights_previous_month),
        nextLabel = stringResource(R.string.insights_next_month),
        lessLabel = stringResource(R.string.insights_less),
        moreLabel = stringResource(R.string.insights_more),
        colors = colors,
        onPrevious = if (firstMonth != null && month > firstMonth) { { monthKey = month.minusMonths(1).toString() } } else null,
        onNext = if (month < YearMonth.from(today)) { { monthKey = month.plusMonths(1).toString() } } else null,
        onDay = { dayKey = month.atDay(it).toString() },
        onSong = { index -> heard?.topSongs?.getOrNull(index)?.let { onPlaySong(it.song) } },
    )
}

@Composable
private fun WeekHours(insights: ListeningInsights, colors: InsightColors) {
    val context = LocalContext.current
    val locale = context.locale
    val week = remember(locale) { weekFrom(locale) }
    val most = remember(insights) { insights.weekHours.maxOf { it.max() } }
    val (busiestDay, busiestHour) = remember(insights) {
        DayOfWeek.entries.flatMap { day -> (0..23).map { day to it } }
            .maxBy { (day, hour) -> insights.weekHours[day.value - 1][hour] }
    }
    WeekHoursCard(
        title = stringResource(R.string.insights_hours),
        subtitle = stringResource(R.string.insights_hours_subtitle),
        weekdays = week.map { it.getDisplayName(TextStyle.SHORT_STANDALONE, locale) },
        levels = week.map { day -> insights.weekHours[day.value - 1].map { shareLevel(it, most) } },
        hourLabels = listOf(0, 6, 12, 18).map { clock(context, it * 60, minutes = false) },
        description = busiestDay.getDisplayName(TextStyle.FULL_STANDALONE, locale) + ", " +
            stringResource(R.string.listen_most_around, formatHour(context, busiestHour)),
        colors = colors,
    )
}

@Composable
private fun Habits(insights: ListeningInsights, colors: InsightColors, onPlaySong: (Song) -> Unit) {
    val context = LocalContext.current
    val percent = remember(context.locale) { NumberFormat.getPercentInstance(context.locale) }
    fun count(value: Int) = grouped(value.toLong())
    val facts = buildList {
        insights.repeatPercent?.let {
            add(InsightFact(Icons.Rounded.Repeat, percent.format(it / 100.0), stringResource(R.string.insights_repeat_rate)))
        }
        add(InsightFact(Icons.Rounded.MusicNote, count(insights.playedOnce), stringResource(R.string.insights_played_once)))
        add(InsightFact(Icons.Rounded.Bolt, count(insights.playedOften), stringResource(R.string.insights_played_often)))
        if (insights.librarySize > 0) {
            val heard = insights.libraryHeard * 100L / insights.librarySize
            add(InsightFact(Icons.Rounded.LibraryMusic, percent.format(heard / 100.0), stringResource(R.string.insights_library_reach)))
            add(
                InsightFact(
                    Icons.Rounded.VisibilityOff,
                    count(insights.librarySize - insights.libraryHeard),
                    stringResource(R.string.insights_never_played),
                ),
            )
        }
        insights.usualEdges?.let {
            add(InsightFact(Icons.Rounded.WbSunny, clock(context, it.first), stringResource(R.string.insights_first_listen)))
            add(InsightFact(Icons.Rounded.Bedtime, clock(context, it.last), stringResource(R.string.insights_last_listen)))
        }
    }
    val current = insights.currentStreak
    val streaks = listOfNotNull(
        current?.asInsight(context, stringResource(R.string.insights_streak_now)),
        insights.bestStreak?.takeIf { it != current }?.asInsight(context, stringResource(R.string.insights_streak_best)),
        insights.songStreak?.let {
            it.streak.asInsight(
                context,
                stringResource(R.string.insights_song_streak),
                it.song.asInsight(context, it.plays),
            )
        },
    )
    HabitsCard(stringResource(R.string.insights_habits), facts, streaks, colors) {
        insights.songStreak?.let { onPlaySong(it.song) }
    }
}

/** A day's shade by how long was listened, so the same shade means the same in every month. */
internal fun calendarLevel(ms: Long): Int = when {
    ms <= 0L -> 0
    ms < 20 * MINUTE_MS -> 1
    ms < 60 * MINUTE_MS -> 2
    ms < 120 * MINUTE_MS -> 3
    else -> HEAT_LEVELS
}

/** An hour's shade against the busiest one. Anything at all shows. */
internal fun shareLevel(ms: Long, most: Long): Int =
    if (ms <= 0L || most <= 0L) 0 else ((ms * HEAT_LEVELS + most - 1) / most).toInt().coerceIn(1, HEAT_LEVELS)

private fun weekFrom(locale: Locale): List<DayOfWeek> {
    val first = WeekFields.of(locale).firstDayOfWeek
    return List(7) { first.plus(it.toLong()) }
}

private fun dayTitle(context: Context, day: LocalDate, heard: DayListening?): String = listOfNotNull(
    formatDay(context, day.toString()),
    if (heard == null) context.getString(R.string.insights_nothing_that_day) else formatListening(context, heard.ms),
    heard?.plays?.takeIf { it > 0 }?.let { context.replayCount(it, R.plurals.replay_play_count) },
).joinToString(" · ")

private fun DayStreak.asInsight(context: Context, title: String, song: InsightSong? = null) = InsightStreak(
    title = title,
    length = context.replayCount(days, R.plurals.insights_day_count),
    dates = if (from == to) mediumDate(context, from) else "${mediumDate(context, from)} – ${mediumDate(context, to)}",
    song = song,
)

private fun Song.asInsight(context: Context, plays: Int, note: String? = null) = InsightSong(
    title = title,
    subtitle = artist,
    artwork = thumbnailUrl,
    value = grouped(plays.toLong()),
    spokenValue = context.replayCount(plays, R.plurals.replay_play_count),
    note = note,
)

private fun mediumDate(context: Context, day: LocalDate): String =
    day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(context.locale))

private fun monthPattern(locale: Locale): String = DateFormat.getBestDateTimePattern(locale, "LLLLyyyy")

/** Minutes after midnight, which may run into the next day, as the phone's clock would show them. */
private fun clock(context: Context, at: Int, minutes: Boolean = true): String {
    val hour = if (DateFormat.is24HourFormat(context)) "H" else "h"
    val pattern = DateFormat.getBestDateTimePattern(context.locale, if (minutes) hour + "mm" else hour)
    val time = LocalTime.MIDNIGHT.plusMinutes(at.toLong())
    return time.format(DateTimeFormatter.ofPattern(pattern, context.locale))
}

private val Context.locale: Locale get() = resources.configuration.locales[0]

private const val MINUTE_MS = 60_000L
