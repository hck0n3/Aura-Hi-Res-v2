package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2305 (owner 2026-12-26: «en Tu sonido de hoy, si la portada es animada, también allí se anima, para todas las
 * plataformas»): the photo of «Tu sonido de hoy» moves on the phone and on the TV when the day's artist or their album has an
 * animated picture. Rule 7: one loop at a time, still under the top blur, let go when it is not shown.
 */
class AuraHomeHeroMotionGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val motion by lazy { main("ui/newui/AuraHomeHeroMotion.kt") }

    @Test
    fun `the day's artist's own background first, then their album's cover, and never a homonym's`() {
        val find = motion.substringAfter("private fun rememberAuraHomeHeroMotion(").substringBefore("\n}\n")
        val artist = find.indexOf("settled.motion?.let { return it }")
        assertTrue(artist >= 0 && artist < find.indexOf("val song = plan.coverSong ?: return null"))
        assertTrue(find.contains("rememberAlbumCanvas("))
        val source = main("ui/newui/AuraTopPicksSource.kt").substringAfter("suspend fun dayArtistMotion(").substringBefore("\n    }\n")
        assertTrue("the featured card's own check", source.contains("return featuredMotion(artist, storefront)"))
        assertTrue("their page is read once", source.contains("dayArtist?.takeIf { it.id == id }"))
        assertFalse("nothing in the shared log", (motion + source).contains("AppLogger") || Regex("""\bLog\.|Timber""").containsMatchIn(motion + source))
    }

    @Test
    fun `it moves only while Inicio is seen at rest, and its player goes away otherwise`() {
        val loop = motion.substringAfter("internal fun AuraHomeHeroLoop(").substringBefore("\n}\n")
        assertTrue("the switch first: no lookup without it", loop.indexOf("if (!allowed) return") in 0 until loop.indexOf("rememberAuraHomeHeroMotion(plan)"))
        assertTrue(loop.contains("val shown = inView && lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&\n        !AuraCoverFocus.playerCoversPage\n"))
        assertTrue(loop.contains("mounted = shown"))
        assertTrue("never looked up offline", loop.indexOf("NetworkState.online.first { it }") in 0 until loop.indexOf("looked = true"))
        assertTrue(loop.indexOf("if (!mounted) return") in 0 until loop.indexOf("CanvasArtworkPlayer("))
        assertTrue(loop.contains("isPlaying = shown && atRest,"))
        assertTrue("another loop, another player with its own surface", loop.indexOf("key(loop.preferredAnimationUrl) {") in 0 until loop.indexOf("CanvasArtworkPlayer("))
        assertTrue("asked again when the network is back", motion.contains("NetworkState.epoch.collectAsState()"))
        assertEquals("one player", 1, Regex("""CanvasArtworkPlayer\(""").findAll(motion).count())
        val picture = main("ui/newui/AuraHomeHero.kt").substringAfter("private fun AuraHomeHeroPicture(").substringBefore("\n}\n")
        assertTrue("still from the first pixel of a scroll", picture.contains("listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0"))
        assertTrue("switch, data saver, battery saver and heat", picture.contains("allowed = rememberCanvasAnimationEnabled(),"))
        assertTrue("the photo stays under it", picture.indexOf("AuraHomeHeroPhoto(") in 0 until picture.indexOf("AuraHomeHeroLoop("))
    }

    @Test
    fun `one video player at a time on Inicio`() {
        assertTrue(main("ui/newui/AuraHomeHero.kt").contains("onLoop = { chrome.photoMoves = it },"))
        assertTrue("held from its first frame on, so a loop that never comes holds nobody", motion.contains("onFirstFrame = { drawn = true },"))
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("videoHeld = { heroChrome.photoMoves },"))
        val picks = main("ui/newui/AuraTopPicks.kt")
        assertTrue(picks.contains("shown && !videoHeld()"))
        assertTrue(picks.substringAfter("private fun AuraTopPickCanvas(").substringBefore("\n}\n").contains("val slot = cardSlot.forVideo()"))
    }

    @Test
    fun `the TV moves it over the day's picture only, behind the player's own gates`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        assertTrue(home.contains("TvHomeBackdrop(focus, spareTiles, dayPlan = heroPlan)"))
        assertTrue(home.contains("if (dayPlan != null && painted?.url == dayPlan.photo) TvDayLoop(dayPlan, onFirstPage = focus.value?.key == TV_HOME_TOP)"))
        assertTrue("not behind the player", home.contains("inView = onFirstPage && !AuraCoverFocus.playerExpanded,"))
        val loop = home.substringAfter("private fun TvDayLoop(").substringBefore("\n}\n")
        assertTrue(loop.contains("allowed = canvasSwitch && !rememberDeviceThrottle() && !rememberPowerSaveMode() && !dataSaver && !videoMode,"))
        assertTrue(main("ui/tv/TvComponents.kt").contains("if (over != null && shown == url) over()"))
    }
}
