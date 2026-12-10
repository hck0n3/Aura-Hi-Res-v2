package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1068 — owner (beta8, phone, new design): «A veces, de la nada, cuando deslizo hacia arriba se abre el reproductor en
 * pantalla completa».
 *
 * Every fold / unfold of the glass bar on a page scroll (row 1027) gives the player sheet a new collapsed rest, so a NEW
 * BottomSheetState that slides to the saved anchor, and slides the pill over the page for ~0.6 s. Pinned as source text:
 * (1) a drag that starts on the pill while it slides neither moves nor flings the sheet, and a tap then does not open it;
 * (2) a cancelled drag of the new design's phone sheet saves the collapsed anchor it snaps to, so the next fold cannot slide
 * the sheet open; (3) only the new design's phone sheet has the guard (TV, wide and the previous design as before); (4) the
 * pages' scroll reaches the fold only, never the sheet.
 */
class PlayerSheetScrollOpenGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val sheet by lazy { main("ui/component/BottomSheet.kt") }

    @Test
    fun `the guard is the new design's phone sheet sliding to its fold rest only`() {
        assertTrue(
            "sliding only while more than 1 dp from its rest: the spring's tail, with the pill still to the eye, does not count",
            sheet.contains(
                "internal val slidingToFoldRest: Boolean\n        get() = holdRestWhileFollowing && followingCollapsedBound && " +
                    "abs((value - collapsedBound).value) > 1f",
            ),
        )
        assertTrue("off by default: every other sheet as before", sheet.contains("holdRestWhileFollowing: Boolean = false,"))
        assertTrue(main("MainActivity.kt").contains("holdRestWhileFollowing = newDesignPhone && !auraWideBottom && !tvShell,"))
    }

    @Test
    fun `a drag that starts on the sliding pill neither moves nor flings the sheet`() {
        val drag = sheet.substringAfter("detectVerticalDragGestures(").substringBefore("\n                )")
        assertTrue(drag.substringAfter("onDragStart = {").substringBefore("},").contains("ignoreDrag = state.holdRestWhileFollowing && downOnSlidingPill"))
        val move = drag.substringAfter("onVerticalDrag = { change, dragAmount ->").substringBefore("},")
        assertTrue(move.indexOf("if (ignoreDrag) return@detectVerticalDragGestures") in 0 until move.indexOf("state.dispatchRawDelta(dragAmount)"))
        val end = drag.substringAfter("onDragEnd = {")
        assertTrue(end.indexOf("if (ignoreDrag) return@detectVerticalDragGestures") in 0 until end.indexOf("state.performFling(velocity, onDismiss)"))
        val cancel = drag.substringAfter("onDragCancel = {").substringBefore("onDragEnd = {")
        assertTrue(cancel.indexOf("if (ignoreDrag) return@detectVerticalDragGestures") in 0 until cancel.indexOf("snapTo"))
    }

    @Test
    fun `a tap on the sliding pill does not open the player`() {
        val tap = sheet.substringAfter("enabled = !state.isExpanded,").substringBefore("collapsedContentHeight")
        assertTrue(tap.indexOf("if (state.holdRestWhileFollowing && downOnSlidingPill) return@clickable") in 0 until tap.indexOf("state.expandSoft()"))
    }

    @Test
    fun `the tap and the drag are judged when the finger goes down, on the new design's phone sheet only`() {
        assertTrue(sheet.contains("var downOnSlidingPill by remember { mutableStateOf(false) }"))
        val box = sheet.substringAfter("translationY = y").substringBefore("detectVerticalDragGestures(")
        val recorder = box.substringAfter("if (state.holdRestWhileFollowing) {").substringBefore("} else {")
        assertTrue("TV, wide and the previous design add no recorder", box.contains("if (state.holdRestWhileFollowing) {"))
        assertTrue(
            "seen before any detector, consuming nothing",
            recorder.contains("awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)"),
        )
        assertFalse(recorder.contains("consume()"))
        assertTrue(recorder.contains("downOnSlidingPill = state.slidingToFoldRest"))
        assertTrue("the recorder sits before the drag detector", box.indexOf("downOnSlidingPill = state.slidingToFoldRest") in 0 until box.indexOf(".pointerInput(state, isExpandable,"))
        assertEquals("written at down only", 1, Regex("""downOnSlidingPill = """).findAll(sheet).count())
        // Read only where the recorder exists: a stale true from the phone must not deaden the mini in a wide window or the old design.
        assertEquals("never read without its gate", 2, Regex("""state\.holdRestWhileFollowing && downOnSlidingPill""").findAll(sheet).count())
        assertEquals("no ungated read", 0, Regex("""(?<!&& )downOnSlidingPill(?! =)(?! by)""").findAll(sheet).count())
    }

    @Test
    fun `a cancelled drag of the new design's phone sheet goes back to the anchor it started from`() {
        val drag = sheet.substringAfter("detectVerticalDragGestures(").substringBefore("\n                )")
        val start = drag.substringAfter("onDragStart = {").substringBefore("},")
        assertTrue("decided before the first delta moves the sheet", start.contains("startedExpanded = state.isExpanded"))
        val cancel = drag.substringAfter("onDragCancel = {").substringBefore("onDragEnd = {").replace(Regex("\\s+"), " ")
        assertTrue(
            "TV, wide and the previous design as before; the open player stays open (the queue swipe may take the touch over)",
            cancel.contains(
                "if (!state.holdRestWhileFollowing) { state.snapTo(state.collapsedBound) } else if (startedExpanded) { " +
                    "state.expandSoft() } else { state.snapToCollapsed() }",
            ),
        )
        val snap = sheet.substringAfter("internal fun snapToCollapsed() {").substringBefore("\n    }")
        assertTrue(snap.indexOf("onAnchorChanged(collapsedAnchor)") in 0 until snap.indexOf("snapTo(collapsedBound)"))
        // The new state made by a fold slides to the saved anchor: that is why the anchor must follow the snap.
        val remember = sheet.substringAfter("fun rememberBottomSheetState(")
        assertTrue(remember.contains("val initialValue = when (previousAnchor) {"))
    }

    @Test
    fun `the pages' scroll reaches the fold, never the player sheet`() {
        val main = main("MainActivity.kt")
        assertTrue(main.contains(".then(if (newDesignPhone) Modifier.nestedScroll(navFoldScroll) else Modifier)"))
        assertFalse(main.contains("preUpPostDownNestedScrollConnection"))
        val conn = main("ui/newui/AuraNavFold.kt").substringAfter("class AuraNavFoldScrollConnection(").substringBefore("\n}\n")
        assertFalse("the fold never moves the sheet", conn.contains("dispatchRawDelta") || conn.contains("expandSoft") || conn.contains("BottomSheetState"))
    }
}
