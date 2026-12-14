package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.AuraRichMotionValues
import iad1tya.echo.music.ui.newui.auraMiniCoverHeroOn
import iad1tya.echo.music.ui.newui.auraMiniHeroArms
import iad1tya.echo.music.ui.newui.auraMiniHeroCoverSide
import iad1tya.echo.music.ui.newui.auraMiniHeroFrame
import iad1tya.echo.music.ui.newui.auraMiniHeroQueueRests
import iad1tya.echo.music.ui.newui.auraMiniHeroReach
import iad1tya.echo.music.ui.component.BottomSheetVisuals
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1304 (owner 2026-12-14): the full player opens from the mini player's cover — the cover grows from the pill into the
 * player's artwork and shrinks back. The new design's phone portrait with a song's own cover only, under row 1298's switch;
 * everywhere else the sheet's fade, as before. Nothing runs while the sheet rests.
 */
class AuraMiniCoverHeroGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun on(
        rich: Boolean = true,
        portrait: Boolean = true,
        videoMode: Boolean = false,
        videoSong: Boolean = false,
        rotating: Boolean = false,
        canvas: Boolean = false,
        hidden: Boolean = false,
        lyrics: Boolean = false,
        error: Boolean = false,
        dataSaver: Boolean = false,
    ) = auraMiniCoverHeroOn(rich, portrait, videoMode, videoSong, rotating, canvas, hidden, lyrics, error, dataSaver)

    @Test
    fun `only the new design's phone portrait with a song's own cover, under the switch`() {
        assertTrue(on())
        assertFalse("lean / reduced motion / battery saver / TV or car", on(rich = false))
        assertFalse("wide, split pane, full-screen video or canvas, previous design", on(portrait = false))
        assertFalse("video", on(videoMode = true))
        assertFalse("a video's frame (row 1036 swaps it for its album's cover)", on(videoSong = true))
        assertFalse("«Portada giratoria»", on(rotating = true))
        assertFalse("animated canvas", on(canvas = true))
        assertFalse("«Ocultar portada»", on(hidden = true))
        assertFalse("lyrics in the artwork's place", on(lyrics = true))
        assertFalse("the error card in the artwork's place", on(error = true))
        assertFalse("Data Saver: no extra picture (rows 989/993)", on(dataSaver = true))
    }

    @Test
    fun `a picture starts the flight only at or next to an end, never half way`() {
        // Review: 0.1 let the 48 dp pill's cover swap for an ~80 dp cover already on its way (and the pill 60 % faded).
        assertEquals(0.0125f, AuraRichMotionValues.MINI_HERO_ARM_EDGE)
        assertEquals(0.14f, AuraRichMotionValues.MINI_HERO_ARM_EDGE_PLAYER)
        assertTrue(auraMiniHeroArms(0f))
        assertTrue(auraMiniHeroArms(0.0125f))
        assertFalse("the pill already fading", auraMiniHeroArms(0.05f))
        assertFalse(auraMiniHeroArms(0.1f))
        assertFalse(auraMiniHeroArms(0.5f))
        assertFalse(auraMiniHeroArms(0.85f))
        assertTrue("a close's first 60 Hz frame (or two at 120 Hz)", auraMiniHeroArms(0.863f))
        assertTrue("a close's first 120 Hz frame", auraMiniHeroArms(0.958f))
        assertTrue(auraMiniHeroArms(1f))
        // The pill is still 95 % opaque where the flight can take over from it; the player's content still opaque at its edge.
        assertEquals(0.95f, BottomSheetVisuals.miniAlpha(AuraRichMotionValues.MINI_HERO_ARM_EDGE), 0.0001f)
        assertEquals(1f, BottomSheetVisuals.contentAlpha(1f - AuraRichMotionValues.MINI_HERO_ARM_EDGE_PLAYER), 0f)
        // The flying picture is the list rendition the player's prewarm keeps in the memory cache for the playing song.
        assertEquals(iad1tya.echo.music.ui.utils.COVER_LIST_BUCKET, AuraRichMotionValues.MINI_HERO_DECODE_PX)
        assertTrue(main("ui/player/Thumbnail.kt").contains("val listUri = artworkUri.listCoverUrl()"))
    }

    @Test
    fun `the flight starts on the real cover wherever it arms, and lands on the other end`() {
        // Armed on a close's first frame: on the player's artwork then, on the mini's at the end, half way at half.
        assertEquals(1f, auraMiniHeroReach(0.958f, 0.958f), 0f)
        assertEquals(0.5f, auraMiniHeroReach(0.479f, 0.958f), 0.0001f)
        assertEquals(0f, auraMiniHeroReach(0f, 0.958f), 0f)
        assertEquals("a drag back holds it on the artwork", 1f, auraMiniHeroReach(0.99f, 0.958f), 0f)
        // Armed on an open, a little after the pill's rest: on the mini's cover then, on the player's at the end.
        assertEquals(0f, auraMiniHeroReach(0.01f, 0.01f), 0f)
        assertEquals(0.5f, auraMiniHeroReach(0.505f, 0.01f), 0.0001f)
        assertEquals(1f, auraMiniHeroReach(1f, 0.01f), 0f)
        // Armed at a rest: the sheet's own progress.
        assertEquals(0.3f, auraMiniHeroReach(0.3f, 0f), 0.0001f)
        assertEquals(0.3f, auraMiniHeroReach(0.3f, 1f), 0.0001f)
    }

    @Test
    fun `never over the queue, and a new song ends the flight at once`() {
        assertTrue(auraMiniHeroQueueRests(collapsed = true, warm = false))
        assertFalse("the queue open (Acerca del artista, Ir al álbum from it)", auraMiniHeroQueueRests(collapsed = false, warm = false))
        assertFalse("the queue opening", auraMiniHeroQueueRests(collapsed = true, warm = true))
        val hero = main("ui/newui/AuraMiniCoverHero.kt")
        val flying = hero.substringAfter("fun flying(): Boolean =").substringBefore("\n")
        assertEquals(" armed && !state.isCollapsed && !state.isExpanded && queueAtRest()", flying)
        assertFalse("hide and show read snapshot state only", flying.contains("isAttached") || flying.contains("slotWhole") || flying.contains("laidSide"))
        assertTrue(hero.contains("private fun queueAtRest(): Boolean = queue?.let { auraMiniHeroQueueRests(it.isCollapsed, it.contentWarm) } ?: false"))
        assertTrue(hero.contains("DisposableEffect(hero, seed) { onDispose { hero.newPicture() } }"))
        val newPicture = hero.substringAfter("internal fun newPicture() {").substringBefore("\n    }")
        assertTrue(newPicture.contains("armed = false"))
        assertTrue(newPicture.contains("shown = false"))
        // The non-observable checks are taken once, when it arms, in the flying cover's placement.
        assertTrue(hero.contains("layout(side, side) {\n                        hero.settle()\n                        placeable.place(0, 0)"))
        assertTrue(hero.contains("onShown = { hero.pictureShown() },"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("hero = miniHero,\n                    queue = queueSheetState,"))
        // The lyrics card waits for the same queue rest.
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("queueSheetState.isCollapsed && !queueSheetState.contentWarm"))
    }

    @Test
    fun `the cover lands on Thumbnail's TIDAL square`() {
        // 411 dp phone at 2.625 px/dp: 1080 px slot, 24 dp margins (63 px), 20 dp shadow room (52.5 px).
        assertEquals(954, auraMiniHeroCoverSide(1080, 1200, 63f, 52.5f))
        assertEquals("a short slot caps it by height", 695, auraMiniHeroCoverSide(1080, 800, 63f, 52.5f))
        assertEquals(0, auraMiniHeroCoverSide(100, 50, 63f, 52.5f))
        val parts = main("ui/newui/AuraNewDesignPlayerParts.kt")
        assertTrue(
            "the same square the cover's corner buttons sit on",
            parts.contains("maxWidth - TidalPlayerMetrics.SideMargin * 2,\n            maxHeight - iad1tya.echo.music.ui.player.TIDAL_COVER_SHADOW_ROOM * 2,"),
        )
        assertTrue(main("ui/player/Thumbnail.kt").contains("cornerRadius = cornerRadius * 2"))
    }

    @Test
    fun `from the mini's cover to the player's, in a straight line, the corner following the size`() {
        val start = auraMiniHeroFrame(0f, 30f, 2000f, 126f, 63f, 400f, 954f, 16f, 15.75f)
        assertEquals(30f, start.x, 0.001f)
        assertEquals(2000f, start.y, 0.001f)
        assertEquals(126f / 954f, start.scale, 0.0001f)
        assertEquals("16 px on screen", 16f, start.cornerInLayer * start.scale, 0.001f)
        val end = auraMiniHeroFrame(1f, 30f, 2000f, 126f, 63f, 400f, 954f, 16f, 15.75f)
        assertEquals(63f, end.x, 0.001f)
        assertEquals(400f, end.y, 0.001f)
        assertEquals(1f, end.scale, 0.0001f)
        assertEquals(15.75f, end.cornerInLayer, 0.001f)
        val half = auraMiniHeroFrame(0.5f, 30f, 2000f, 126f, 63f, 400f, 954f, 16f, 15.75f)
        assertEquals(46.5f, half.x, 0.001f)
        assertEquals(1200f, half.y, 0.001f)
        assertEquals(540f / 954f, half.scale, 0.0001f)
        // A drag past either rest (dismiss, overscroll) holds the cover at that end.
        assertEquals(start, auraMiniHeroFrame(-0.3f, 30f, 2000f, 126f, 63f, 400f, 954f, 16f, 15.75f))
        assertEquals(end, auraMiniHeroFrame(1.2f, 30f, 2000f, 126f, 63f, 400f, 954f, 16f, 15.75f))
    }

    @Test
    fun `nothing composes or draws at rest, and the sheet's other users are untouched`() {
        val sheet = main("ui/component/BottomSheet.kt")
        assertTrue(sheet.contains("overlay: (@Composable BoxScope.() -> Unit)? = null,"))
        assertTrue(
            "composed with the content, never at the expanded rest",
            sheet.contains("if (overlay != null && !state.isExpanded && (!state.isCollapsed || state.contentWarm || state.contentHeld)) {"),
        )
        assertFalse("the queue sheet passes none", main("ui/newui/AuraQueue.kt").contains("overlay ="))
        val hero = main("ui/newui/AuraMiniCoverHero.kt")
        assertFalse("no clock of its own", hero.contains("LaunchedEffect") || hero.contains("withFrameNanos") || hero.contains("Animatable"))
        assertTrue("the flight follows the sheet in the layer", hero.contains(".graphicsLayer {\n                    val frame = hero.frame(this, size.width)"))
        assertTrue("both real covers hide only while it flies", hero.split(".drawWithContent { if (!flying()) drawContent() }").size == 3)
        assertTrue(
            hero.contains("laidSide > 0 && anchor?.isAttached == true && mini?.isAttached == true && slot?.isAttached == true && slotWhole()"),
        )
        assertTrue("the shared switch's terms", hero.contains("rich = auraRichMotion(lean = lean, reducedMotion = reducedMotion, tvOrCar = tvOrCar),"))
    }

    @Test
    fun `the player wires both ends and keeps the mini's pinned lines`() {
        val player = main("ui/newui/AuraPlayer.kt")
        assertFalse("row 771: the reduced-motion gate stays out of AuraPlayer.kt", player.contains("rememberReducedMotion"))
        assertTrue(player.contains("val miniHero = rememberAuraMiniCoverHero("))
        assertTrue(player.contains("glassMoving = { miniGlassMoving },\n                coverHero = miniHero,"))
        assertTrue(player.contains("gesturesEnabled = state.isCollapsed,\n                glassLive = miniGlassLive,"))
        assertTrue(player.contains(".then(miniHero?.playerSlot() ?: Modifier),"))
        assertTrue(player.contains("overlay = if (miniHero != null) {"))
        val shell = main("ui/newui/AuraShell.kt")
        assertTrue(shell.contains("coverHero: AuraMiniCoverHero? = null,"))
        assertTrue(shell.contains("AuraArtwork(\n                modifier = coverHero?.miniCover(coverShape) ?: Modifier,"))
    }
}
