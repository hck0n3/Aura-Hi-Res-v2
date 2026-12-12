package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import iad1tya.echo.music.R
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.StatsFormat
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Owner 2026-12-12 («apartados de historial por día, semana, mes y año… no solo una simple lista»): what Historial shows. */
enum class HistoryPeriod { DAY, WEEK, MONTH, YEAR }

/**
 * The range of [period], [offset] steps back from the one holding [today] (0 = today, this week, this month, this year).
 * Weeks start on Monday, as Historial's «Esta semana» always did.
 */
fun historyPeriodRange(period: HistoryPeriod, offset: Int, today: LocalDate): ListeningStats.Range {
    val back = offset.coerceAtLeast(0).toLong()
    return when (period) {
        HistoryPeriod.DAY -> today.minusDays(back).let { ListeningStats.Range(it.atStartOfDay(), it.plusDays(1).atStartOfDay()) }
        HistoryPeriod.WEEK -> ListeningStats.week(today.minusWeeks(back), DayOfWeek.MONDAY)
        HistoryPeriod.MONTH -> ListeningStats.month(YearMonth.from(today).minusMonths(back))
        HistoryPeriod.YEAR -> ListeningStats.year(today.year - back.toInt())
    }
}

/** The chart of a period: by hour (day), by weekday (week), by day of the month (month), by month (year). */
fun historyPeriodBars(period: HistoryPeriod, summary: ListeningStats.Summary): List<Long> = when (period) {
    HistoryPeriod.DAY -> summary.playTimeByHour
    HistoryPeriod.WEEK -> summary.playTimeByDayOfWeek
    HistoryPeriod.MONTH -> {
        val first = summary.range.start.toLocalDate()
        List(YearMonth.from(first).lengthOfMonth()) { summary.playTimeByDay[first.plusDays(it.toLong())] ?: 0L }
    }
    HistoryPeriod.YEAR -> List(12) { m -> summary.playTimeByDay.entries.filter { it.key.monthValue == m + 1 }.sumOf { it.value } }
}

/** Day / Semana / Mes / Año, the ‹ › steps, the totals, what you heard most and the chart, above the period's songs. */
@Composable
internal fun AuraHistoryPeriodPanel(
    period: HistoryPeriod,
    offset: Int,
    today: LocalDate,
    summary: ListeningStats.Summary?,
    /** No listen to show below: with no figures (still loading, or they failed), the panel says the period is empty. */
    listEmpty: Boolean,
    onPeriod: (HistoryPeriod) -> Unit,
    onOffset: (Int) -> Unit,
    onTopSong: ((ListeningStats.Entry) -> Unit)?,
    onTopArtist: ((ListeningStats.Entry) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = AuraSpacing.Gutter)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            listOf(
                HistoryPeriod.DAY to R.string.history_period_day,
                HistoryPeriod.WEEK to R.string.history_period_week,
                HistoryPeriod.MONTH to R.string.history_period_month,
                HistoryPeriod.YEAR to R.string.history_period_year,
            ).forEach { (p, label) ->
                AuraChip(text = stringResource(label), selected = p == period, glass = true, onClick = { ActionLog.tap(ActionId.HISTORY_PERIOD); onPeriod(p) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            AuraIconButton(
                icon = AuraIcons.ChevronLeft,
                contentDescription = stringResource(R.string.history_period_previous),
                onClick = { ActionLog.tap(ActionId.HISTORY_PERIOD_PREVIOUS); onOffset(offset + 1) },
            )
            Text(
                text = historyPeriodTitle(period, offset, today),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.weight(1f),
            )
            AuraIconButton(
                icon = AuraIcons.ChevronRight,
                contentDescription = stringResource(R.string.history_period_next),
                onClick = { ActionLog.tap(ActionId.HISTORY_PERIOD_NEXT); onOffset(offset - 1) },
                enabled = offset > 0,
            )
        }
        if (summary == null) {
            if (listEmpty) {
                Text(
                    text = stringResource(R.string.stats_habits_empty),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            AuraHistoryFigure(StatsFormat.hoursMinutes(summary.playTimeMs), stringResource(R.string.history_listened), Modifier.weight(1f))
            AuraHistoryFigure(summary.plays.toString(), stringResource(R.string.history_plays), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            AuraHistoryFigure(summary.songs.toString(), stringResource(R.string.songs), Modifier.weight(1f))
            AuraHistoryFigure(summary.artists.toString(), stringResource(R.string.artists), Modifier.weight(1f))
            AuraHistoryFigure(summary.albums.toString(), stringResource(R.string.albums), Modifier.weight(1f))
        }
        if (summary.plays == 0) {
            Text(
                text = stringResource(R.string.stats_habits_empty),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                modifier = Modifier.padding(top = 16.dp),
            )
            return@Column
        }
        Text(
            text = stringResource(R.string.history_top),
            style = AuraType.SectionLabel,
            color = AuraPalette.OnGroundMuted,
            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
        )
        summary.topSongs.firstOrNull()?.let { song ->
            AuraHistoryTopRow(song.thumbnailUrl, song.id, song.name, song.subtitle, song.playTimeMs, onTopSong?.let { { ActionLog.tap(ActionId.HISTORY_TOP_SONG); it(song) } })
        }
        summary.topArtists.firstOrNull()?.let { artist ->
            AuraHistoryTopRow(
                summary.artistCovers[artist.key] ?: artist.thumbnailUrl,
                artist.key,
                artist.name,
                stringResource(R.string.artist).trim(),
                artist.playTimeMs,
                onTopArtist?.let { { ActionLog.tap(ActionId.HISTORY_TOP_ARTIST); it(artist) } },
            )
        }
        summary.topAlbums.firstOrNull()?.let { album ->
            AuraHistoryTopRow(album.thumbnailUrl, album.key, album.name, album.subtitle, album.playTimeMs, null)
        }
        Text(
            text = stringResource(
                when (period) {
                    HistoryPeriod.DAY -> R.string.stats_habits_by_hour
                    HistoryPeriod.WEEK -> R.string.stats_habits_by_weekday
                    HistoryPeriod.MONTH -> R.string.history_by_day
                    HistoryPeriod.YEAR -> R.string.history_by_month
                },
            ),
            style = AuraType.SectionLabel,
            color = AuraPalette.OnGroundMuted,
            modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
        )
        val bars = remember(period, summary) { historyPeriodBars(period, summary) }
        AuraStatsBars(values = bars, height = 64.dp)
        val locale = Locale.getDefault()
        val labels = remember(period, locale, bars.size) {
            when (period) {
                HistoryPeriod.DAY -> listOf("0", "6", "12", "18")
                HistoryPeriod.WEEK -> DayOfWeek.values().map { it.getDisplayName(TextStyle.NARROW, locale) }
                HistoryPeriod.MONTH -> listOf("1", "8", "15", "22")
                HistoryPeriod.YEAR -> Month.values().map { it.getDisplayName(TextStyle.NARROW, locale) }
            }
        }
        // Each label over the bars it names: a month's «22» starts over day 22, whatever the month's length.
        val spans = if (period == HistoryPeriod.MONTH) listOf(7, 7, 7, (bars.size - 21).coerceAtLeast(1)) else List(labels.size) { 1 }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            labels.forEachIndexed { index, label ->
                Text(
                    text = label,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundFaint,
                    textAlign = if (labels.size > 4) TextAlign.Center else TextAlign.Start,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.weight(spans[index].toFloat()),
                )
            }
        }
        Spacer(Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun AuraHistoryFigure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AuraPalette.SurfaceFill)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // A figure is never cut to «12…»: it shrinks to fit its tile instead.
        Text(
            text = value,
            style = AuraType.ScreenTitle.copy(fontSize = AuraType.RowTitle.fontSize * 1.35f),
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = AuraType.RowTitle.fontSize * 1.35f),
        )
        Text(text = label, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 2, overflow = AuraDefaultOverflow)
    }
}

@Composable
private fun AuraHistoryTopRow(
    cover: String?,
    seed: String,
    title: String,
    subtitle: String?,
    playTimeMs: Long,
    onClick: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
    ) {
        AuraCover(thumbnailUrl = cover, size = 52.dp, seed = seed)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 1, overflow = AuraDefaultOverflow)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
            }
        }
        Text(
            text = StatsFormat.hoursMinutes(playTimeMs),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** «Hoy», «Ayer», «Esta semana», «Este mes», «Este año», else the date, the week's days, the month or the year. */
@Composable
private fun historyPeriodTitle(period: HistoryPeriod, offset: Int, today: LocalDate): String {
    val range = historyPeriodRange(period, offset, today)
    val start = range.start.toLocalDate()
    val locale = Locale.getDefault()
    return when {
        offset == 0 && period == HistoryPeriod.DAY -> stringResource(R.string.today)
        offset == 1 && period == HistoryPeriod.DAY -> stringResource(R.string.yesterday)
        offset == 0 && period == HistoryPeriod.WEEK -> stringResource(R.string.this_week)
        offset == 1 && period == HistoryPeriod.WEEK -> stringResource(R.string.last_week)
        offset == 0 && period == HistoryPeriod.MONTH -> stringResource(R.string.history_this_month)
        offset == 0 && period == HistoryPeriod.YEAR -> stringResource(R.string.history_this_year)
        else -> historyDateLabel(period, start, locale)
    }
}

/** A day («sábado, 5 dic.»), a week («30 nov. – 6 dic.»), a month («noviembre 2026») or a year («2025»). */
fun historyDateLabel(period: HistoryPeriod, start: LocalDate, locale: Locale): String = when (period) {
    HistoryPeriod.DAY -> start.format(DateTimeFormatter.ofPattern("EEEE, d MMM", locale)).replaceFirstChar { it.titlecase(locale) }
    HistoryPeriod.WEEK -> {
        val f = DateTimeFormatter.ofPattern("d MMM", locale)
        "${start.format(f)} – ${start.plusDays(6).format(f)}"
    }
    HistoryPeriod.MONTH -> start.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
    HistoryPeriod.YEAR -> start.year.toString()
}
