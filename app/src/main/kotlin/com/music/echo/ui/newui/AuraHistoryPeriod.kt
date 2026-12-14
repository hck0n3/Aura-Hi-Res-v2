package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.selection.selectable
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
    /** Owner 2026-12-12 («C · Ajustes / Dial», new design on a phone): the same panel as glass groups ([AuraHistoryDialPanel]). */
    dial: Boolean = false,
) {
    if (dial) {
        AuraHistoryDialPanel(period, offset, today, summary, listEmpty, onPeriod, onOffset, onTopSong, onTopArtist, modifier)
        return
    }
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
        AuraHistoryChartLabels(period, bars.size)
        Spacer(Modifier.padding(top = 8.dp))
    }
}

/** The chart's axis: hours, weekdays, days of the month or months. */
@Composable
private fun AuraHistoryChartLabels(period: HistoryPeriod, barCount: Int) {
    val locale = Locale.getDefault()
    val labels = remember(period, locale, barCount) {
        when (period) {
            HistoryPeriod.DAY -> listOf("0", "6", "12", "18")
            HistoryPeriod.WEEK -> DayOfWeek.values().map { it.getDisplayName(TextStyle.NARROW, locale) }
            HistoryPeriod.MONTH -> listOf("1", "8", "15", "22")
            HistoryPeriod.YEAR -> Month.values().map { it.getDisplayName(TextStyle.NARROW, locale) }
        }
    }
    // Each label over the bars it names: a month's «22» starts over day 22, whatever the month's length.
    val spans = if (period == HistoryPeriod.MONTH) listOf(7, 7, 7, (barCount - 21).coerceAtLeast(1)) else List(labels.size) { 1 }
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
}

/**
 * Owner 2026-12-12 chose «C · Ajustes / Dial» for Historial (new design on a phone): Día · Semana · Mes · Año as one glass
 * segmented control with a white chosen pill, the ‹ › navigator in a glass box, «RESUMEN» and «LO MÁS ESCUCHADO» as glass
 * groups of rows (coloured square icons, the figure at the right) and the chart in a glass box with its peak lit. The same
 * data, the same taps (ActionIds) and the same empty texts as [AuraHistoryPeriodPanel]'s list of chips and tiles.
 */
@Composable
private fun AuraHistoryDialPanel(
    period: HistoryPeriod,
    offset: Int,
    today: LocalDate,
    summary: ListeningStats.Summary?,
    listEmpty: Boolean,
    onPeriod: (HistoryPeriod) -> Unit,
    onOffset: (Int) -> Unit,
    onTopSong: ((ListeningStats.Entry) -> Unit)?,
    onTopArtist: ((ListeningStats.Entry) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = AURA_BITCHORD_GUTTER)) {
        AuraHistoryPeriodDial(
            selected = period,
            onSelect = { ActionLog.tap(ActionId.HISTORY_PERIOD); onPeriod(it) },
            modifier = Modifier.padding(top = 12.dp),
        )
        AuraHistoryPeriodNavigator(period, offset, today, onOffset, Modifier.padding(top = 10.dp))
        if (summary == null) {
            if (listEmpty) AuraHistoryDialEmpty()
            return@Column
        }
        AuraHistoryGroupLabel(stringResource(R.string.history_summary), Modifier.padding(horizontal = 6.dp))
        AuraGlassSlab {
            AuraHistoryFigureRow(R.drawable.timer, HistoryIconListened, stringResource(R.string.history_listened), StatsFormat.hoursMinutes(summary.playTimeMs))
            AuraGlassDivider(inset = HistoryFigureDividerInset)
            AuraHistoryFigureRow(R.drawable.repeat, HistoryIconPlays, stringResource(R.string.history_plays), summary.plays.toString())
            AuraGlassDivider(inset = HistoryFigureDividerInset)
            AuraHistoryFigureRow(R.drawable.music_note, HistoryIconSongs, stringResource(R.string.songs), summary.songs.toString())
            AuraGlassDivider(inset = HistoryFigureDividerInset)
            AuraHistoryFigureRow(R.drawable.mic, HistoryIconArtists, stringResource(R.string.artists), summary.artists.toString())
            AuraGlassDivider(inset = HistoryFigureDividerInset)
            AuraHistoryFigureRow(R.drawable.album, HistoryIconAlbums, stringResource(R.string.albums), summary.albums.toString())
        }
        if (summary.plays == 0) {
            AuraHistoryDialEmpty()
            return@Column
        }
        val song = summary.topSongs.firstOrNull()
        val artist = summary.topArtists.firstOrNull()
        val album = summary.topAlbums.firstOrNull()
        if (song != null || artist != null || album != null) {
            AuraHistoryGroupLabel(stringResource(R.string.history_top), Modifier.padding(horizontal = 6.dp))
            AuraGlassSlab(animateSize = true) {
                val songKind = stringResource(R.string.history_top_kind_song)
                val artistKind = stringResource(R.string.artist).trim()
                val albumKind = stringResource(R.string.history_top_kind_album)
                song?.let {
                    AuraHistoryDialTopRow(
                        cover = it.thumbnailUrl,
                        seed = it.id,
                        round = false,
                        title = it.name,
                        subtitle = historyKindLine(songKind, it.subtitle),
                        playTimeMs = it.playTimeMs,
                        trailing = HistoryTopTrailing.Play,
                        onClick = onTopSong?.let { open -> { ActionLog.tap(ActionId.HISTORY_TOP_SONG); open(it) } },
                    )
                }
                artist?.let {
                    if (song != null) AuraGlassDivider(inset = HistoryTopDividerInset)
                    AuraHistoryDialTopRow(
                        cover = summary.artistCovers[it.key] ?: it.thumbnailUrl,
                        seed = it.key,
                        round = true,
                        title = it.name,
                        subtitle = artistKind,
                        playTimeMs = it.playTimeMs,
                        trailing = HistoryTopTrailing.Chevron,
                        onClick = onTopArtist?.let { open -> { ActionLog.tap(ActionId.HISTORY_TOP_ARTIST); open(it) } },
                    )
                }
                album?.let {
                    if (song != null || artist != null) AuraGlassDivider(inset = HistoryTopDividerInset)
                    AuraHistoryDialTopRow(
                        cover = it.thumbnailUrl,
                        seed = it.key,
                        round = false,
                        title = it.name,
                        subtitle = historyKindLine(albumKind, it.subtitle),
                        playTimeMs = it.playTimeMs,
                        trailing = HistoryTopTrailing.None,
                        onClick = null,
                    )
                }
            }
        }
        AuraHistoryGroupLabel(
            stringResource(
                when (period) {
                    HistoryPeriod.DAY -> R.string.stats_habits_by_hour
                    HistoryPeriod.WEEK -> R.string.stats_habits_by_weekday
                    HistoryPeriod.MONTH -> R.string.history_by_day
                    HistoryPeriod.YEAR -> R.string.history_by_month
                },
            ),
            Modifier.padding(horizontal = 6.dp),
        )
        AuraGlassSlab {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp)) {
                val bars = remember(period, summary) { historyPeriodBars(period, summary) }
                AuraStatsBars(values = bars, height = 84.dp, highlightPeak = true)
                AuraHistoryChartLabels(period, bars.size)
            }
        }
        Spacer(Modifier.padding(top = 4.dp))
    }
}

/** «Canción · artista», or the kind alone when the subtitle is unknown. */
private fun historyKindLine(kind: String, subtitle: String?): String =
    listOfNotNull(kind, subtitle?.takeIf { it.isNotBlank() }).joinToString(" · ")

@Composable
private fun AuraHistoryDialEmpty() {
    Text(
        text = stringResource(R.string.stats_habits_empty),
        style = AuraType.RowSubtitle,
        color = AuraPalette.OnGroundMuted,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 16.dp),
    )
}

private val HistoryPeriodLabels = listOf(
    HistoryPeriod.DAY to R.string.history_period_day,
    HistoryPeriod.WEEK to R.string.history_period_week,
    HistoryPeriod.MONTH to R.string.history_period_month,
    HistoryPeriod.YEAR to R.string.history_period_year,
)

/** Día · Semana · Mes · Año as one glass segmented control (Radio's «C · Dial»), the chosen one a white pill. */
@Composable
private fun AuraHistoryPeriodDial(selected: HistoryPeriod, onSelect: (HistoryPeriod) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val cellShape = RoundedCornerShape(11.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, shape)
            .padding(3.dp),
    ) {
        HistoryPeriodLabels.forEach { (p, labelRes) ->
            val on = p == selected
            val label = stringResource(labelRes)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(cellShape)
                    .then(if (on) Modifier.background(HistoryDialOnFill) else Modifier)
                    // Fresh review: `selectable` carries Role.Tab itself (an outer clickable's Role.Button overrode it), 48 dp.
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(p) })
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            ) {
                Text(
                    text = label,
                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = if (on) HistoryDialOnInk else AuraPalette.OnGround.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    // Fresh review: «Semana» shrinks instead of «Sem…» with a large font.
                    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = AuraType.RowSubtitle.fontSize),
                )
            }
        }
    }
}

/** ‹ «Hoy» / «Sábado, 12 dic.» › in a glass box; › is off in the current period. */
@Composable
private fun AuraHistoryPeriodNavigator(
    period: HistoryPeriod,
    offset: Int,
    today: LocalDate,
    onOffset: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = historyPeriodTitle(period, offset, today)
    val locale = Locale.getDefault()
    val date = remember(period, offset, today, locale) {
        historyDateLabel(period, historyPeriodRange(period, offset, today).start.toLocalDate(), locale)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .auraGlassSegment(first = true, last = true)
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        AuraIconButton(
            icon = AuraIcons.ChevronLeft,
            contentDescription = stringResource(R.string.history_period_previous),
            onClick = { ActionLog.tap(ActionId.HISTORY_PERIOD_PREVIOUS); onOffset(offset + 1) },
            tint = AuraPalette.Teal,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                color = AuraPalette.OnGround,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            // «Hoy», «Esta semana»…: the dates under it; an older period's title already is its dates.
            if (date != title) {
                Text(
                    text = date,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        AuraIconButton(
            icon = AuraIcons.ChevronRight,
            contentDescription = stringResource(R.string.history_period_next),
            onClick = { ActionLog.tap(ActionId.HISTORY_PERIOD_NEXT); onOffset(offset - 1) },
            enabled = offset > 0,
            tint = AuraPalette.Teal,
        )
    }
}

/** A group's heading in «C · Dial» (Radio's AuraLiveRadioGroupLabel): small capitals in grey; [trailing] at its end, as written. */
@Composable
internal fun AuraHistoryGroupLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    val style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 7.dp),
    ) {
        Text(
            text = text.uppercase(),
            style = style,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailing,
                style = style.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** One figure of «RESUMEN»: a coloured square icon, its name and the figure at the right (read as one by TalkBack). */
@Composable
private fun AuraHistoryFigureRow(@DrawableRes icon: Int, iconFill: Color, label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 50.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(iconFill),
        ) {
            Icon(painter = painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = AuraType.RowTitle,
            color = AuraPalette.OnGround,
            // Fresh review: two lines with a large font («Reproducciones»), as the old tiles allowed.
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(text = value, style = AuraType.RowTitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
    }
}

private enum class HistoryTopTrailing { Play, Chevron, None }

/** «LO MÁS ESCUCHADO»: cover (round for the artist), name over «Canción · …», the time at the right, ▶ or ›. */
@Composable
private fun AuraHistoryDialTopRow(
    cover: String?,
    seed: String,
    round: Boolean,
    title: String,
    subtitle: String?,
    playTimeMs: Long,
    trailing: HistoryTopTrailing,
    onClick: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        AuraCover(thumbnailUrl = cover, size = 40.dp, seed = seed, shape = if (round) CircleShape else RoundedCornerShape(6.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 1, overflow = AuraDefaultOverflow)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(text = StatsFormat.hoursMinutes(playTimeMs), style = AuraType.RowTitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
        when (trailing) {
            HistoryTopTrailing.Play -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(start = 10.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Icon(imageVector = AuraIcons.Play, contentDescription = null, tint = AuraPalette.OnGround, modifier = Modifier.size(13.dp))
            }
            HistoryTopTrailing.Chevron -> Icon(
                imageVector = AuraIcons.ChevronRight,
                contentDescription = null,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.padding(start = 10.dp).size(18.dp),
            )
            HistoryTopTrailing.None -> Unit
        }
    }
}

/** The mock's chosen period: a white pill with dark ink. */
private val HistoryDialOnFill = Color.White.copy(alpha = 0.92f)
private val HistoryDialOnInk = Color(0xFF111111)

/** «RESUMEN»'s icon squares, the mock's colours (fixed: they name a kind of figure, never the cover). */
private val HistoryIconListened = Color(0xFF14B8A6)
private val HistoryIconPlays = Color(0xFFE0245E)
private val HistoryIconSongs = Color(0xFFFF9F1C)
private val HistoryIconArtists = Color(0xFF7C3AED)
private val HistoryIconAlbums = Color(0xFF2563EB)

/** Where the hairline starts: after the icon square (12 + 30 + 12) / after the cover (12 + 40 + 12). */
private val HistoryFigureDividerInset = 54.dp
private val HistoryTopDividerInset = 64.dp

@Composable
private fun AuraHistoryFigure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AuraPalette.CardFill)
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
