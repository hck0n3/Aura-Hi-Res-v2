package iad1tya.echo.music.stats

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1687 — «Resumen semanal» only works if the weekly worker is scheduled, reads the same week Estadísticas opens on
 * (local data, no network), stays silent for the guest / with the switch off / without permission (never asking for it) / with too
 * few plays, posts at most once a week and opens Estadísticas through the allow-listed route. Pinned in source.
 */
class WeeklySummaryWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val worker by lazy { main("stats/WeeklySummaryWorker.kt") }

    @Test
    fun `guest, switch, permission and the night are checked before anything is read`() {
        val work = worker.substringAfter("override suspend fun doWork(): Result {").substringBefore("\n    companion object")
        val guest = work.indexOf("if (iad1tya.echo.music.utils.GuestProfile.active) return Result.success()")
        val gate = work.indexOf("if (!canNotify(context)) return Result.success()")
        val night = work.indexOf("if (WeeklySummary.isQuietHour(LocalDateTime.now().hour)) return Result.retry()")
        val read = work.indexOf("database.statsPlaysInRange(from, to)")
        assertTrue(guest in 0 until gate)
        assertTrue(gate in 0 until night)
        assertTrue(night in 0 until read)
        // Owner 2026-12-18: always on, no switch (only Android's notification permission decides).
        assertFalse(worker.contains("WeeklySummaryKey") || worker.contains("enabled(context)"))
        assertTrue(worker.contains("NotificationManagerCompat.from(context).areNotificationsEnabled()"))
        assertFalse("never asks for the permission", worker.contains("requestPermissions"))
    }

    @Test
    fun `the week Estadisticas opens on, summarized the same way, once a week`() {
        val work = worker.substringAfter("override suspend fun doWork(): Result {").substringBefore("\n    companion object")
        assertTrue(work.contains("val from = statToPeriod(OptionStats.CONTINUOUS, 0)"))
        assertTrue(work.contains("val to = ListeningStats.ALL_TIME.endStored"))
        assertTrue(work.contains("ListeningStats.summarize("))
        val mayPost = work.indexOf("if (!WeeklySummary.mayPost(summary.plays, lastDay, today)) {")
        val post = work.indexOf("if (post(context, WeeklySummary.body(summary.playTimeMs, summary.topArtists.map { it.name }))) {")
        assertTrue(mayPost in 0 until post)
        assertTrue(post < work.indexOf("context.dataStore.edit { it[WeeklySummaryLastDayKey] = today.toEpochDay() }"))
        // Rule 4: counts only.
        assertEquals(0, Regex("""Timber[^\n]*(topArtists|\.name\b|body)""").findAll(worker).count())
        // No network: only battery.
        val schedule = worker.substringAfter("fun schedule(context: Context) {").substringBefore("\n        }\n")
        assertTrue(schedule.contains("setRequiresBatteryNotLow(true)"))
        assertFalse(schedule.contains("NetworkType"))
        assertTrue(schedule.contains("PeriodicWorkRequestBuilder<WeeklySummaryWorker>(7, TimeUnit.DAYS)\n")) // no flex (fresh review)
        assertTrue(schedule.contains(".setInitialDelay(initialDelayToSundayEvening(), TimeUnit.MILLISECONDS)"))
        assertFalse("local data only", worker.contains("YouTube") || worker.contains("innertube"))
    }

    @Test
    fun `the tap opens Estadisticas through the allow-list, and the switch is in Ajustes`() {
        assertTrue(worker.contains("route = NotificationTapIntents.ROUTE_STATS,"))
        val tap = main("utils/NotificationTapIntents.kt")
        assertTrue(tap.contains("const val ROUTE_STATS = \"stats\""))
        assertTrue(tap.contains("setOf(ROUTE_UPDATE, ROUTE_RELEASE_RADAR, ROUTE_SPOTIFY_IMPORT, ROUTE_LIBRARY, ROUTE_STATS, ROUTE_CLOUD)"))
        assertTrue(main("ui/screens/NavigationBuilder.kt").contains("composable(\"stats\") {"))
        assertTrue(main("App.kt").contains("iad1tya.echo.music.stats.WeeklySummaryWorker.schedule(this)"))
        val settings = main("ui/screens/settings/ContentSettings.kt")
        assertFalse("no switch in Ajustes (owner 2026-12-18)", settings.contains("R.string.weekly_summary_setting_title"))
        assertFalse(main("constants/PreferenceKeys.kt").contains("val WeeklySummaryKey "))
        for (dir in listOf("values", "values-es", "values-es-rUS")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (id in listOf("weekly_summary_setting_title", "weekly_summary_setting_desc", "weekly_summary_title")) {
                assertTrue("$dir $id", xml.contains("<string name=\"$id\">"))
            }
        }
    }
}
