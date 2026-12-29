package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rows 2346–2348. Owner 2026-12-29, with three photos of his TV: the update card was see-through («quítale las transparencias
 * mejor»), the account menu was see-through and took the whole screen, and Ajustes had a black band on top and an empty half.
 */
class TvAccountAndSettingsGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the update card is solid on the TV and keeps its glass on the phone`() {
        val card = main("echomusic/updater/UpdateBanner.kt").substringAfter("private fun UpdateCard(")
        assertTrue(card.contains("if (tvShell && skin.darkGround) {\n                        Modifier.background(iad1tya.echo.music.ui.tv.TvGlass.Menu.copy(alpha = 1f))\n                    } else if (skin.darkGround) {"))
    }

    @Test
    fun `the account menu of the TV is a solid window in the middle, with every row of the phone's sheet`() {
        val sheet = main("ui/screens/SettingDialoge.kt")
        val gate = sheet.indexOf("if (iad1tya.echo.music.ui.utils.rememberIsTvShell()) {\n        iad1tya.echo.music.ui.tv.TvAccountMenu(")
        assertTrue("before the phone's glass sheet", gate in 0 until sheet.indexOf("newui.AuraInWindowDialog("))
        val menu = main("ui/tv/TvAccountMenu.kt")
        assertTrue(menu.contains("TvMenuPanel(visible = true, onDismiss = onDismiss, centred = true,"))
        // «Ocultar también es perder»: every code of the sheet, but its ✕ and its fold (Back closes; nothing folds here).
        val codes = Regex("""ActionId\.(SETDLG_\w+)""")
        val phone = codes.findAll(sheet).map { it.groupValues[1] }.toSet() - setOf("SETDLG_CLOSE", "SETDLG_SYNC_EXPAND", "SETDLG_SYNC_ROW")
        assertEquals(phone, codes.findAll(menu).map { it.groupValues[1] }.toSet())
        assertTrue(menu.contains("AuraNoticesSection("))
        assertTrue(menu.contains("checked = useLoginForBrowse)") && menu.contains("checked = ytmSync)"))
        assertTrue("the share window is under this one", menu.contains("onDismiss(); AuraShareApp.open()"))
    }

    @Test
    fun `Ajustes on the TV paints its ground under the top bar and has no empty half`() {
        val screen = main("ui/newui/AuraSettingsScreen.kt")
        val home = screen.substringAfter("    if (tvHome) {\n").substringBefore("\n    if (!twoPanes) {")
        assertTrue(home.contains("Box(Modifier.tvBleedUnderTopBar().fillMaxSize().auraScreenBackground(bloom, intensity = 0.32f))"))
        assertTrue("row 1150: not drawn under the page that replaces it", home.contains("Box(Modifier.fillMaxSize().hiddenOnceLeft())"))
        assertTrue("before the two panes and their placeholder", screen.indexOf("    if (tvHome) {\n") in 0 until screen.indexOf("AuraSettingsPanePlaceholder()"))
        // Everything the index had: the account, the search, the quick settings, both qualities, Suscripción Pro and every theme.
        for (piece in listOf(
            "AuraSettingsSearchField(", "accountEntry.onClick()", "onOfflineModeChange", "onDataSaverEnabledChange", "onHighPerfModeChange",
            "onWifiStreamQualityChange", "onMobileStreamQualityChange", "subscribeEntry?.let", "tvGroups.map",
        )) assertTrue(piece, home.contains(piece))
    }

    @Test
    fun `a theme's page lists its own pages on the left, the account's included`() {
        val screen = main("ui/newui/AuraSettingsScreen.kt")
        assertTrue(screen.contains("listOf(accountEntry.dial(R.drawable.person, AuraDialBlue)) + entries"))
        assertTrue(screen.contains("tvGroups.firstOrNull { group -> group.entries.any { it.route == tvSelection } }"))
        assertTrue("Estadísticas and Migrar listas too", screen.contains("statsText -> \"stats\"\n") && screen.contains("migrateText -> \"migration\"\n"))
        assertTrue(screen.contains("text = tvGroup?.title ?: settingsWordText,"))
    }
}
