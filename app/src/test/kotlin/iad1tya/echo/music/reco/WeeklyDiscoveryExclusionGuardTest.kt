package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * «Descubrimiento semanal» is a generated list like «Recomendado para ti (IA)»: every place that keeps the daily AI list out by
 * hand (upload to the account, the device sync, the «Revisar suscripciones» evidence, the player's «Ir a la lista») keeps the
 * weekly one out too.
 */
class WeeklyDiscoveryExclusionGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the fixed ids are the ones the SQL spells out`() {
        assertTrue(main("reco/WeeklyDiscoveryWorker.kt").contains("const val PLAYLIST_ID = \"AURA_WEEKLY\""))
        assertTrue(main("reco/AutoRecoPlaylistWorker.kt").contains("const val PLAYLIST_ID = \"AURA_AI_RECS\""))
    }

    @Test
    fun `every DAO query that excludes the daily AI list excludes the weekly one`() {
        val dao = main("db/DatabaseDao.kt")
        val queries = Regex("\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL).findAll(dao).map { it.groupValues[1] } +
            Regex("""@Query\("([^"]*)"\)""").findAll(dao).map { it.groupValues[1] }
        val excluding = queries.filter { it.contains("'AURA_AI_RECS'") }.toList()
        assertTrue("the exclusions are where they were", excluding.size >= 5)
        for (q in excluding) assertTrue("missing 'AURA_WEEKLY' in:\n$q", q.contains("'AURA_WEEKLY'"))
    }

    @Test
    fun `the player's list chip and the daily AI list leave it out too`() {
        val route = main("ui/newui/PlayerPlaylistRoute.kt").substringAfter("private val generatedIds = setOf(").substringBefore(")")
        assertTrue(route.contains("AutoRecoPlaylistWorker.PLAYLIST_ID"))
        assertTrue(route.contains("WeeklyDiscoveryWorker.PLAYLIST_ID"))
        val daily = main("reco/AutoRecoPlaylistWorker.kt")
        assertTrue(daily.contains("database.playlistSongs(WeeklyDiscoveryWorker.PLAYLIST_ID)"))
        assertTrue(daily.contains("val excludeIds = knownIds + previousIds + weeklyIds"))
    }

    @Test
    fun `the weekly run is read-only, found by id and cheap until a new week`() {
        val w = main("reco/WeeklyDiscoveryWorker.kt")
        assertTrue(w.contains("isEditable = false, bookmarkedAt = now"))
        assertTrue(w.contains("if (!WeekKey.isStale(last, now)) return@withContext Result.success()"))
        assertTrue(w.contains(".setRequiresBatteryNotLow(true)"))
        assertTrue("never a second database instance", !w.contains(".newInstance("))
        assertTrue("no Spotify read for this list (owner decision)", !w.contains("import iad1tya.echo.music.spotify") && !w.contains("SpotifyArtistInfo"))
        assertEquals("one known-set read per run", 1, Regex("""weeklyKnownSongIds\(\)""").findAll(w).count())
        val work = w.substringAfter("override suspend fun doWork()").substringBefore("private suspend fun stampAttempt()")
        assertTrue("the attempt is stamped only after the run ended", work.indexOf("stampAttempt()") > work.indexOf("refresh(database, prefs, disliked, now)"))
        assertTrue("nothing stamps before the run", !work.substringBefore("refresh(database, prefs, disliked, now)").contains("WeeklyDiscoveryAttemptKey] ="))
        assertTrue("a forced run cannot be replaced by the cold-start kick", w.contains("enqueueUniqueWork(WORK_NAME_FORCE, ExistingWorkPolicy.REPLACE, request)"))
        assertTrue("off takes it out of the Library, on brings it back", w.contains("val bookmarkedAt = if (shown) existing.bookmarkedAt ?: LocalDateTime.now() else null"))
        val settings = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/settings/ContentSettings.kt").readText()
        // Owner 2026-12-18: always on, no switch — only «Actualizar ahora» stays in Ajustes, never greyed out.
        assertFalse(settings.contains("onWeeklyToggle") || settings.contains("WeeklyDiscoveryKey") || settings.contains("R.string.weekly_discovery_setting_desc"))
        val refresh = settings.substringAfter("title = { Text(stringResource(R.string.weekly_discovery_refresh)) },").substringBefore("onClick = {")
        assertFalse(refresh.contains("enabled ="))
        assertTrue(settings.contains("WeeklyDiscoveryWorker.runNow(context, force = true)"))
        assertFalse("no switch read by the worker", w.contains("WeeklyDiscoveryKey"))
        assertTrue(work.contains("val prefs = applicationContext.dataStore.data.first()\n            val force = inputData.getBoolean(KEY_FORCE, false)"))
    }
}
