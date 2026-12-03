package iad1tya.echo.music.echomusic.updater

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03 («Esto es en la tablet: cuando voy a actualizar se ve muy vacía la interfaz»): the update screen sat in a
 * 700 dp column against the left edge of a landscape tablet. A wide window now centres it, an expanded one with an update
 * on offer splits it (release + buttons on the left, changelog on the right), and a phone keeps exactly what it had.
 */
class UpdateScreenWideLayoutGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private val screen: String by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/echomusic/updater/echomusicupdater.kt").readText()
    }

    @Test
    fun `wide is the wide shell's rule, never a phone on its side`() {
        assertTrue(screen.contains("val wideWindow = iad1tya.echo.music.ui.utils.isWideLayoutWindow(window.widthDp, window.heightDp)"))
        assertTrue(
            "split only with an update on offer and an expanded pane",
            screen.contains(
                "val twoPane = wideWindow && status is EchoUpdateStatus.Available &&\n" +
                    "        iad1tya.echo.music.ui.newui.auraPaneWidthDp() >= iad1tya.echo.music.ui.newui.AURA_EXPANDED_MIN_WIDTH_DP",
            ),
        )
    }

    @Test
    fun `a phone keeps its column, a wide window centres it, an expanded one takes the whole width`() {
        val modifier = screen.substringAfter("containerColor = if (premium) AuraPalette.Ground else MaterialTheme.colorScheme.background,\n        modifier = Modifier")
            .substringBefore(") { padding ->")
        assertTrue("phone: as before", modifier.contains("else -> Modifier.widthIn(max = 700.dp)"))
        assertTrue("wide: centred on the screen's ground", modifier.contains(".background(ground)\n                        .wrapContentWidth(Alignment.CenterHorizontally)\n                        .widthIn(max = 700.dp)"))
        assertTrue("two panes: no cap", modifier.contains("twoPane -> Modifier\n"))
        assertTrue(modifier.contains(".fillMaxSize()\n            .nestedScroll(scrollBehavior.nestedScrollConnection)"))
    }

    @Test
    fun `the split shows the same pieces as the phone, and the buttons stay in the bottom bar`() {
        assertEquals("both layouts draw the release, the changelog and the download bar", 2, Regex("UpdateReleaseDetails\\(currentStatus, premium\\)").findAll(screen).count())
        assertEquals(2, Regex("UpdateChangelogSections\\(currentStatus.changelog, premium\\)").findAll(screen).count())
        assertEquals(2, Regex("UpdateDownloadBar\\(isDownloading, downloadProgress, premium\\)").findAll(screen).count())
        assertTrue("each pane scrolls on its own", Regex("\\.verticalScroll\\(rememberScrollState\\(\\)\\)").findAll(screen).count() >= 2)
        val bottom = screen.substringAfter("bottomBar = {").substringBefore("snackbarHost = {")
        assertTrue("«Más tarde»", bottom.contains("text = stringResource(R.string.later),"))
        assertTrue("under the left pane, as wide as its content", bottom.contains("modifier = Modifier.fillMaxWidth(if (twoPane) UPDATE_TWO_PANE_LEFT_FRACTION else 1f),"))
        assertTrue(bottom.contains("horizontalAlignment = if (twoPane) Alignment.Start else Alignment.CenterHorizontally"))
        assertTrue("the left pane has the same share of the width", screen.contains(".fillMaxWidth(UPDATE_TWO_PANE_LEFT_FRACTION)\n                                            .fillMaxHeight()"))
    }
}
