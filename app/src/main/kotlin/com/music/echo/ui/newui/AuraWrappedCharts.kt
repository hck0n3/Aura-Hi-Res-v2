package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.stats.StatsFormat
import iad1tya.echo.music.ui.theme.AuraInterDisplay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * «Tu año en Aura» — the stories' charts (owner 2026-12-06: «siento que el apartado de tu año en aura es muy repetitivo y
 * aburrido y simple en general para todos los dispositivos»; registry row 964).
 *
 * Static drawings of the user's own numbers, nothing else: no image is loaded here and nothing leaves the phone. Each chart
 * grows once when its card settles: [progress] is the card's finite entry animation (snapped with reduced motion), read only
 * in the draw phase, so a growing chart redraws its own canvas and nothing else. No loop, no clock, no blur.
 *
 * Style B (owner 2026-12-12, registry row 1104): drawn in the ink of the card's flat colour ([LocalAuraWrappedSwatch]) as
 * solid square blocks, the highlight in the colour each chart is given.
 */

/** Small labels under a chart (months, days of the week). */
private val AuraWrappedChartLabel = AuraType.Technical.copy(fontSize = 11.sp)

/** The ink of the values that are not the highlight: the card's own ink, solid (style B). */
@Composable
private fun auraWrappedChartRest(): Color = LocalAuraWrappedSwatch.current.ink

/** The empty track under a chart: the card's ink, faint. */
@Composable
private fun auraWrappedChartTrack(): Color = LocalAuraWrappedSwatch.current.ink.copy(alpha = 0.12f)

/** The labels round a chart: the card's ink, a step quieter than the highlight's (85 %, fresh review: at 70 % the 11 sp labels fell under 4.5:1 on some swatches). */
@Composable
private fun auraWrappedChartLabelInk(): Color = LocalAuraWrappedSwatch.current.ink.copy(alpha = 0.85f)

/**
 * One solid block per value, the tallest filling [height]; the block at [highlight] (the peak) in [accent], the others in
 * the card's ink, over the empty track. [labels], when given, sit one under each bar.
 */
@Composable
internal fun AuraWrappedBars(
    values: List<Long>,
    highlight: Int,
    accent: Color,
    height: Dp,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    labels: List<String> = emptyList(),
) {
    val fractions = remember(values) { StatsFormat.fractions(values) }
    val rest = auraWrappedChartRest()
    val track = auraWrappedChartTrack()
    val labelInk = auraWrappedChartLabelInk()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            if (fractions.isEmpty()) return@Canvas
            val grow = progress().coerceIn(0f, 1f)
            val slot = size.width / fractions.size
            val width = (slot * 0.8f).coerceAtLeast(1f)
            fractions.forEachIndexed { i, f ->
                val x = mirrored(i * slot + (slot - width) / 2f, width)
                drawRect(color = track, topLeft = Offset(x, 0f), size = Size(width, size.height))
                if (f > 0f) {
                    val h = (size.height * f).coerceAtLeast(2.dp.toPx()) * grow
                    drawRect(
                        color = if (i == highlight) accent else rest,
                        topLeft = Offset(x, size.height - h),
                        size = Size(width, h),
                    )
                }
            }
        }
        if (labels.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                labels.forEachIndexed { i, label ->
                    Text(
                        text = label,
                        style = AuraWrappedChartLabel,
                        color = if (i == highlight) rest else labelInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** [x] of something [width] wide, from the right in a right-to-left language (the labels' Row mirrors too). */
private fun DrawScope.mirrored(x: Float, width: Float): Float =
    if (layoutDirection == LayoutDirection.Rtl) size.width - x - width else x

/**
 * The day as a clock: 24 rays round a dial, midnight at the top and turning clockwise, each as long as that hour's
 * listening time; the [peak] hour in [accent]. [center] sits in the middle (the hour itself). The four quarters are marked
 * 0 · 6 · 12 · 18, placed the same way in any language (a clock does not mirror).
 */
@Composable
internal fun AuraWrappedClock(
    values: List<Long>,
    peak: Int,
    accent: Color,
    size: Dp,
    progress: () -> Float,
    center: @Composable BoxScope.() -> Unit,
) {
    val fractions = remember(values) { StatsFormat.fractions(values.take(24)) }
    val rest = auraWrappedChartRest()
    val track = auraWrappedChartTrack()
    val labelInk = auraWrappedChartLabelInk()
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(18.dp),
        ) {
            if (fractions.isEmpty()) return@Canvas
            val grow = progress().coerceIn(0f, 1f)
            val outer = this.size.minDimension / 2f
            val inner = outer * 0.56f
            val stroke = (outer * 0.07f).coerceAtLeast(2f)
            val room = outer - inner - stroke / 2f
            val c = this.center
            fractions.forEachIndexed { hour, f ->
                val angle = (hour / fractions.size.toFloat()) * 2f * PI.toFloat() - PI.toFloat() / 2f
                val dir = Offset(cos(angle), sin(angle))
                val start = c + dir * inner
                drawLine(track, start, c + dir * (inner + room), strokeWidth = stroke, cap = StrokeCap.Round)
                if (f > 0f) {
                    val length = (room * f).coerceAtLeast(stroke) * grow
                    drawLine(if (hour == peak) accent else rest, start, c + dir * (inner + length), strokeWidth = stroke, cap = StrokeCap.Round)
                }
            }
        }
        for ((text, place) in listOf(
            "0" to Alignment.TopCenter, "6" to AbsoluteAlignment.CenterRight,
            "12" to Alignment.BottomCenter, "18" to AbsoluteAlignment.CenterLeft,
        )) {
            Text(text = text, style = AuraWrappedChartLabel, color = labelInk, modifier = Modifier.align(place))
        }
        center()
    }
}

/**
 * A ring split into [segments] (fraction 0..1 and colour each, drawn in turn from the top, clockwise) over its empty track,
 * with [content] inside it.
 */
@Composable
internal fun AuraWrappedRing(
    segments: List<Pair<Float, Color>>,
    size: Dp,
    stroke: Dp,
    progress: () -> Float,
    content: @Composable BoxScope.() -> Unit,
) {
    val track = auraWrappedChartTrack()
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val grow = progress().coerceIn(0f, 1f)
            val width = stroke.toPx()
            val inset = width / 2f
            val arcSize = Size(this.size.width - width, this.size.height - width)
            drawArc(track, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(width))
            var start = -90f
            for ((fraction, color) in segments) {
                val sweep = 360f * fraction.coerceIn(0f, 1f) * grow
                if (sweep > 0f) {
                    drawArc(color, start, sweep, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(width, cap = StrokeCap.Butt))
                }
                start += sweep
            }
        }
        content()
    }
}

/** A bar split into [segments] (fraction and colour each), the whole width = 100 %. */
@Composable
internal fun AuraWrappedSegments(segments: List<Pair<Float, Color>>, height: Dp, progress: () -> Float) {
    val track = auraWrappedChartTrack()
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        drawRect(track)
        val grow = progress().coerceIn(0f, 1f)
        val gap = 2.dp.toPx()
        var x = 0f
        for ((fraction, color) in segments) {
            val w = size.width * fraction.coerceIn(0f, 1f) * grow
            if (w > gap) drawRect(color, topLeft = Offset(mirrored(x, w - gap), 0f), size = Size(w - gap, size.height))
            x += w
        }
    }
}

/** A thick rule, [fraction] of the width filled with [color] (the songs' minutes), over a faint full-width one. */
@Composable
internal fun AuraWrappedMeter(fraction: Float, color: Color, progress: () -> Float, modifier: Modifier = Modifier) {
    val track = LocalAuraWrappedSwatch.current.ink.copy(alpha = 0.22f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(3.dp),
    ) {
        drawRect(track)
        val w = size.width * fraction.coerceIn(0f, 1f) * progress().coerceIn(0f, 1f)
        if (w > 0f) drawRect(color, topLeft = Offset(mirrored(0f, w), 0f), size = Size(w, size.height))
    }
}

/**
 * The period as a calendar of listening days. A year: one row per month, one cell per day (31 columns). A month: the usual
 * grid of weeks (rows) and days of the week (columns, from the locale's first day). A day with music is lit by how much
 * it had; the days of [mark] (the longest streak) in [accent]; [star] (the top day) ringed. The cells light up from the
 * start of the period to its end as the card settles.
 */
@Composable
internal fun AuraWrappedCalendar(
    year: Int,
    month: YearMonth?,
    days: Map<LocalDate, Long>,
    mark: ClosedRange<LocalDate>?,
    star: LocalDate?,
    accent: Color,
    progress: () -> Float,
) {
    val locale = Locale.getDefault()
    val firstDay = remember(locale) { auraWrappedWeek(locale).first() }
    val max = remember(days) { days.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L }
    val lit = auraWrappedChartRest()
    val track = auraWrappedChartTrack()
    val ring = auraWrappedChartRest()
    val labelInk = auraWrappedChartLabelInk()
    if (month == null) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(31f / 12f),
        ) {
            val grow = progress().coerceIn(0f, 1f)
            val cell = size.width / 31f
            val gap = cell * 0.18f
            val side = cell - gap
            for (m in 1..12) {
                val ym = YearMonth.of(year, m)
                // The months light up one after another as the card settles.
                val shown = (grow * 12f - (m - 1)).coerceIn(0f, 1f)
                for (d in 1..ym.lengthOfMonth()) {
                    val day = ym.atDay(d)
                    val x = mirrored((d - 1) * cell, side)
                    val y = (m - 1) * (size.height / 12f)
                    calendarCell(day, x, y, side, days, max, mark, star, accent, lit, track, ring, shown)
                }
            }
        }
    } else {
        val start = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDay))
        val weeks = ((month.atEndOfMonth().toEpochDay() - start.toEpochDay()) / 7 + 1).toInt()
        val names = remember(firstDay, locale) {
            (0 until 7).map { firstDay.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth()) {
                names.forEach { name ->
                    Text(
                        text = name,
                        style = AuraWrappedChartLabel,
                        color = labelInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(7f / weeks),
            ) {
                val grow = progress().coerceIn(0f, 1f)
                val cell = size.width / 7f
                val gap = cell * 0.14f
                val side = cell - gap
                for (i in 0 until weeks * 7) {
                    val day = start.plusDays(i.toLong())
                    if (YearMonth.from(day) != month) continue
                    val week = i / 7
                    val shown = (grow * weeks - week).coerceIn(0f, 1f)
                    calendarCell(day, mirrored((i % 7) * cell + gap / 2f, side), week * cell + gap / 2f, side, days, max, mark, star, accent, lit, track, ring, shown)
                }
            }
        }
    }
}

private fun DrawScope.calendarCell(
    day: LocalDate,
    x: Float,
    y: Float,
    side: Float,
    days: Map<LocalDate, Long>,
    max: Long,
    mark: ClosedRange<LocalDate>?,
    star: LocalDate?,
    accent: Color,
    lit: Color,
    track: Color,
    ring: Color,
    shown: Float,
) {
    val corner = CornerRadius.Zero
    drawRoundRect(track, topLeft = Offset(x, y), size = Size(side, side), cornerRadius = corner)
    if (shown <= 0f) return
    val ms = days[day] ?: 0L
    val inMark = mark != null && day in mark
    if (inMark) {
        drawRoundRect(accent.copy(alpha = shown), topLeft = Offset(x, y), size = Size(side, side), cornerRadius = corner)
    } else if (ms > 0L) {
        val strength = 0.25f + 0.6f * (ms.toFloat() / max)
        drawRoundRect(lit.copy(alpha = strength * shown), topLeft = Offset(x, y), size = Size(side, side), cornerRadius = corner)
    }
    if (day == star) {
        val width = (side * 0.16f).coerceAtLeast(1.5f)
        drawRoundRect(
            ring.copy(alpha = shown),
            topLeft = Offset(x - width, y - width),
            size = Size(side + 2 * width, side + 2 * width),
            cornerRadius = CornerRadius.Zero,
            style = Stroke(width),
        )
    }
}

/**
 * A calendar sheet for one day, style B: framed in the card's ink, the month on an ink band in the card's colour, the
 * day's number large in [accent], the day of the week under it.
 */
@Composable
internal fun AuraWrappedDaySheet(day: LocalDate, accent: Color, width: Dp) {
    val locale = Locale.getDefault()
    val swatch = LocalAuraWrappedSwatch.current
    val monthName = remember(day, locale) { day.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).uppercase(locale) }
    val weekday = remember(day, locale) { day.dayOfWeek.getDisplayName(TextStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) } }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(width)
            .border(3.dp, swatch.ink),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(swatch.ink)
                .padding(vertical = 8.dp),
        ) {
            Text(
                text = monthName,
                style = AuraType.CalloutTitle.copy(fontWeight = FontWeight.W800, letterSpacing = 0.12.em),
                color = swatch.ground,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
        Text(
            text = day.dayOfMonth.toString(),
            style = AuraType.ScreenTitle.copy(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W900, fontSize = 72.sp, lineHeight = 80.sp),
            color = accent,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text = weekday,
            style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.W700),
            color = swatch.ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(bottom = 12.dp),
        )
    }
}

/** The days of the week in the order the locale writes a week, from its first day. */
internal fun auraWrappedWeek(locale: Locale): List<DayOfWeek> {
    val first = java.time.temporal.WeekFields.of(locale).firstDayOfWeek
    return (0 until 7).map { first.plus(it.toLong()) }
}
