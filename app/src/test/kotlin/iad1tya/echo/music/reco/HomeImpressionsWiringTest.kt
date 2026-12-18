package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1678 — «Inicio que no se repite» only works if both Inicios (phone and TV) count a shelf when it is composed (an
 * effect, never per frame), count a touch, pass what sank to the one «already shown» set, and rotate the free shelves by the day
 * (not by a recomposition). The store is the guest's own and rides in the backup. Pinned in source.
 */
class HomeImpressionsWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the phone's Inicio counts shown shelves, touches, sinks and rotates by the day`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val feed = home.substringAfter("internal fun buildAuraHomeFeed(").substringBefore("return AuraHomeFeed(")
        assertTrue(feed.contains("val shown = iad1tya.echo.music.viewmodels.AuraHomeShown()\n    shown.sunk = sunk"))
        assertTrue(home.contains("sunk = sunkIds,"))
        assertTrue(home.contains("if (randomizeHomeOrder) sections else iad1tya.echo.music.ui.screens.HomeShelfRotation.rotate(sections, homeDay)"))
        val resume = home.substringAfter("var homeVisit by remember { mutableStateOf(0) }").substringBefore("onPauseOrDispose")
        assertTrue(resume.contains("iad1tya.echo.music.reco.HomeImpressions.newVisit()"))
        assertTrue(resume.contains("homeDay = java.time.LocalDate.now().toEpochDay()"))
        assertTrue(home.contains("sunkIds = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.HomeImpressions.sunkNow(context) }"))
        assertTrue(home.contains("LaunchedEffect(mediaMetadata?.id) { iad1tya.echo.music.reco.HomeImpressions.tapped(context, mediaMetadata?.id) }"))
        val open = home.substringAfter("val openYtItem: (YTItem) -> Unit = { item ->").substringBefore("when (item)")
        assertTrue(open.contains("HomeImpressions.tapped(context, item.id)"))
        for (key in listOf(
            "aura_quick_picks", "aura_new_from_artists", "aura_mixes", "aura_genre_mix", "aura_discover", "aura_forgotten_favorites",
            "aura_home_month_top", "aura_community",
        )) {
            val block = home.substringAfter("item(key = \"$key\"").substringAfter("{\n").substringBefore("\n")
            assertTrue(key, block.contains("AuraHomeShownEffect(homeVisit, "))
        }
        assertTrue(Regex("""AuraHomeShownEffect\(homeVisit, """).findAll(home).count() >= 14)
        val effect = home.substringAfter("internal fun AuraHomeShownEffect(").substringBefore("\n}")
        // Fresh review: a composed shelf only registers its ids; they count once really on screen (InicioFreshReviewWiringTest).
        assertTrue(effect.contains("LaunchedEffect(visit, ids, seen) { seen?.countable(ids) }"))
        assertFalse("never per frame", effect.contains("snapshotFlow") || effect.contains("withFrameNanos"))
    }

    @Test
    fun `the TV's Inicio does the same in its shelf builders`() {
        val tv = main("ui/tv/TvHomeScreen.kt")
        assertTrue(tv.contains("if (randomizeHomeOrder) sections else iad1tya.echo.music.ui.screens.HomeShelfRotation.rotate(sections, homeDay)"))
        assertTrue(tv.contains("sunk = sunkIds,"))
        assertTrue(tv.contains("iad1tya.echo.music.reco.HomeImpressions.newVisit()"))
        assertTrue(tv.contains("iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, list.map { it.id })"))
        assertTrue(tv.contains("iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, songs.map { it.id })"))
        assertTrue(tv.contains("iad1tya.echo.music.reco.HomeImpressions.tapped(context, yt.id)"))
    }

    @Test
    fun `the store is the guest's own, written late and off the main thread, never logged, and backed up`() {
        val store = main("reco/HomeImpressions.kt")
        assertTrue(store.contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)"))
        assertTrue(store.contains("delay(WRITE_DELAY_MS)"))
        assertTrue(store.contains("CoroutineScope(SupervisorJob() + Dispatchers.IO)"))
        assertFalse(store.contains("Timber") || store.contains("AppLogger"))
        assertEquals(1000, HomeImpressions.CAP)
        assertEquals(5, HomeImpressions.SINK_SHOWS)
        assertEquals(3, HomeImpressions.SINK_DAYS)
        assertTrue("home_impressions" in LearnedBackup.PREFS)
        val rules = main("viewmodels/HomeFeedRules.kt").substringAfter("internal class AuraHomeShown")
        assertTrue("the same items are claimed, only reordered", rules.contains("return iad1tya.echo.music.reco.HomeImpressions.sinkLast(out, sunk, idOf)"))
    }
}
