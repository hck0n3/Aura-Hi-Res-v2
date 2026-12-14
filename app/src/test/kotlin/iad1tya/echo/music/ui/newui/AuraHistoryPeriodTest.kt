package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.stats.ListeningStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** Owner 2026-12-12: Historial «por día, semana, mes y año… estadístico, no solo una simple lista». */
class AuraHistoryPeriodTest {
    private val today = LocalDate.of(2026, 12, 12) // a Saturday

    @Test fun `a day is midnight to midnight, steps back by days`() {
        val r = historyPeriodRange(HistoryPeriod.DAY, 1, today)
        assertEquals(LocalDateTime.of(2026, 12, 11, 0, 0), r.start)
        assertEquals(LocalDateTime.of(2026, 12, 12, 0, 0), r.endExclusive)
    }

    @Test fun `a week starts on Monday, as Esta semana always did`() {
        val r = historyPeriodRange(HistoryPeriod.WEEK, 0, today)
        assertEquals(LocalDate.of(2026, 12, 7), r.start.toLocalDate())
        assertEquals(LocalDate.of(2026, 12, 14), r.endExclusive.toLocalDate())
        assertEquals(LocalDate.of(2026, 11, 30), historyPeriodRange(HistoryPeriod.WEEK, 1, today).start.toLocalDate())
    }

    @Test fun `a month and a year step back across the year`() {
        assertEquals(LocalDate.of(2025, 12, 1), historyPeriodRange(HistoryPeriod.MONTH, 12, today).start.toLocalDate())
        val y = historyPeriodRange(HistoryPeriod.YEAR, 1, today)
        assertEquals(LocalDate.of(2025, 1, 1), y.start.toLocalDate())
        assertEquals(LocalDate.of(2026, 1, 1), y.endExclusive.toLocalDate())
    }

    @Test fun `a negative step is today`() =
        assertEquals(historyPeriodRange(HistoryPeriod.DAY, 0, today), historyPeriodRange(HistoryPeriod.DAY, -3, today))

    @Test fun `the month chart has one bar per day and the year chart one per month`() {
        val month = historyPeriodRange(HistoryPeriod.MONTH, 1, today) // November: 30 days
        val song = ListeningStats.SongInfo("s", "t", listOf(ListeningStats.ArtistInfo("a", "A")), null, null, 200, null)
        val plays = listOf(
            ListeningStats.Play("s", LocalDateTime.of(2026, 11, 3, 10, 0), 60_000),
            ListeningStats.Play("s", LocalDateTime.of(2026, 11, 30, 22, 0), 120_000),
        )
        val summary = ListeningStats.summarize(month, plays, mapOf("s" to song))
        val bars = historyPeriodBars(HistoryPeriod.MONTH, summary)
        assertEquals(30, bars.size)
        assertEquals(60_000L, bars[2])
        assertEquals(120_000L, bars[29])
        val year = ListeningStats.summarize(historyPeriodRange(HistoryPeriod.YEAR, 0, today), plays, mapOf("s" to song))
        val months = historyPeriodBars(HistoryPeriod.YEAR, year)
        assertEquals(12, months.size)
        assertEquals(180_000L, months[10])
    }

    @Test fun `labels read as dates`() {
        val es = Locale.forLanguageTag("es")
        assertEquals("2025", historyDateLabel(HistoryPeriod.YEAR, LocalDate.of(2025, 1, 1), es))
        assertTrue(historyDateLabel(HistoryPeriod.MONTH, LocalDate.of(2026, 11, 1), es).startsWith("Noviembre"))
        assertTrue(historyDateLabel(HistoryPeriod.WEEK, LocalDate.of(2026, 11, 30), es).contains("–"))
    }

    @Test fun `Historial wires the period panel in the new design only, and clears its top bar`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val src = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/HistoryScreen.kt").readText()
        assertTrue(src.contains("val periodView = auraBitChordChrome() && !(historySource == HistorySource.REMOTE && isLoggedIn)"))
        assertTrue(src.contains("if (periodList) {\n                item(key = \"history_period\") {\n                    AuraHistoryPeriodPanel("))
        assertTrue("a search looks through the whole history", src.contains("val periodList = periodView && query.text.isEmpty()"))
        assertTrue("nothing computed outside the new design", src.contains("LaunchedEffect(periodView) { viewModel.periodActive.value = periodView }"))
        assertTrue(src.contains("shownGroups.forEach { (groupKey, groupTitle, dateEvents) ->"))
        assertTrue(src.contains(".add(WindowInsets(top = AppBarHeight))"))
        val vm = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/HistoryViewModel.kt").readText()
        assertTrue("figures from the stats engine, counting what the list shows", vm.contains("ListeningStats.summarize(range = range, plays = plays.filter { it.songId in shownIds }, songs = songs, today = today)"))
        assertTrue("never on a timer", vm.contains("database.statsEventCount(),") && !vm.contains("delay("))
    }
}
