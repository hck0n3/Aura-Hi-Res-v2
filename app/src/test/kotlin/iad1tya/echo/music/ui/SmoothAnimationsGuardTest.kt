package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-13: «La app no se siente fluida, sus animaciones se traban.» (registry rows 1154 onwards). No device and no
 * frame profiler in the unit job, so what is pinned here is WHERE the work happens, as source text (the model:
 * [AnimationFluidityGuardTest]). What the eye sees is judged on the phone.
 */
class SmoothAnimationsGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `row 1154 - a fold of the bar moves the same player sheet state and is not read by the shell`() {
        val sheet = main("ui/component/BottomSheet.kt")
        val remember = sheet.substringAfter("fun rememberBottomSheetState(")
        // The collapsed rest is not a key: a new rest never builds a new state.
        assertTrue(remember.contains("remember(dismissedBound, expandedBound, coroutineScope, holdRestWhileFollowing) {"))
        assertFalse(Regex("""remember\([^)]*collapsedBound""").containsMatchIn(remember))
        // It moves in place, collected outside composition.
        assertTrue(sheet.contains("var collapsedBound by mutableStateOf(collapsedBound)"))
        assertTrue(remember.contains("snapshotFlow { latestCollapsedBound + latestCollapsedBoundExtra() }"))
        assertTrue(remember.contains("if (bound != sheetState.collapsedBound) slideToAnchor(sheetState, bound)"))
        assertTrue(remember.contains("Snapshot.withoutReadObservation { collapsedBoundExtra() }"))
        // Each slide owns the mark of rows 473 / 1027 until a newer slide takes it.
        assertTrue(remember.contains("if (state.followRun === run) state.followingCollapsedBound = false"))
        // MainActivity's large scope does not read the fold: only the lambda the state reads does.
        val activity = main("MainActivity.kt")
        assertEquals(1, Regex("""AuraNavFold\.folded""").findAll(activity).count())
        val extra = activity.substringAfter("collapsedBoundExtra = if (!auraWideBottom && newDesignPhone && !tvShell && navBarShown) {")
            .substringBefore("expandedBound = maxHeight,")
        assertTrue(extra.contains("folded = iad1tya.echo.music.ui.newui.AuraNavFold.folded,"))
    }

    @Test
    fun `row 1155 - the mini's gutter animates in the layout phase, not in its composition`() {
        val shell = main("ui/newui/AuraShell.kt")
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("internal fun Modifier.unstealableClick(")
        assertTrue(mini.contains("val miniGutter by androidx.compose.animation.core.animateDpAsState("))
        // Read only inside a derived state and a layout lambda.
        assertTrue(mini.contains("val miniSkipsRoom by remember(foldedAccessory) {\n        derivedStateOf { !foldedAccessory && miniGutter <= "))
        assertTrue(mini.contains("val horizontalPx = miniGutter.roundToPx()"))
        assertFalse(mini.contains("padding(horizontal = miniGutter"))
        assertEquals(3, Regex("""\bminiGutter\b""").findAll(mini).count())
    }
}
