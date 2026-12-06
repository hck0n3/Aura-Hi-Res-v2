package iad1tya.echo.music.ui

import iad1tya.echo.music.utils.DeviceFormChoice
import iad1tya.echo.music.utils.DeviceFormFactor
import iad1tya.echo.music.utils.DeviceFormResolution
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 895 (plan, phase 6.1-6.2): «Tipo de aparato» (Automático / Móvil / Tablet / Plegable / TV) and the TV shell —
 * the side rail of UI_INVENTORY §1.7 with labels and Ajustes, no bottom bar, and a full-screen player.
 */
class DeviceFormTvShellTest {

    // ── The resolution, pure ──────────────────────────────────────────────────────────────────────────────────────────

    private val r = DeviceFormResolution

    @Test
    fun `detection reads the system first, then the fold, then the window`() {
        assertEquals(DeviceFormFactor.TV, r.detect(isTelevision = true, isCar = false, hasHinge = false, wideWindow = true))
        assertEquals(DeviceFormFactor.TV, r.detect(isTelevision = true, isCar = true, hasHinge = false, wideWindow = false))
        assertEquals(DeviceFormFactor.CAR, r.detect(isTelevision = false, isCar = true, hasHinge = false, wideWindow = true))
        assertEquals(DeviceFormFactor.FOLDABLE, r.detect(isTelevision = false, isCar = false, hasHinge = true, wideWindow = true))
        assertEquals(DeviceFormFactor.TABLET, r.detect(isTelevision = false, isCar = false, hasHinge = false, wideWindow = true))
        assertEquals(DeviceFormFactor.PHONE, r.detect(isTelevision = false, isCar = false, hasHinge = false, wideWindow = false))
    }

    @Test
    fun `Automatico uses the detected form and a manual choice wins over any detection`() {
        for (detected in DeviceFormFactor.entries) {
            assertEquals(detected, r.effective(DeviceFormChoice.AUTO, detected))
            assertEquals(DeviceFormFactor.PHONE, r.effective(DeviceFormChoice.PHONE, detected))
            assertEquals(DeviceFormFactor.TABLET, r.effective(DeviceFormChoice.TABLET, detected))
            assertEquals(DeviceFormFactor.FOLDABLE, r.effective(DeviceFormChoice.FOLDABLE, detected))
            assertEquals(DeviceFormFactor.TV, r.effective(DeviceFormChoice.TV, detected))
        }
    }

    @Test
    fun `Automatico on anything but a TV changes nothing`() {
        for (car in listOf(false, true)) for (hinge in listOf(false, true)) for (wide in listOf(false, true)) {
            val form = r.effective(DeviceFormChoice.AUTO, r.detect(isTelevision = false, isCar = car, hasHinge = hinge, wideWindow = wide))
            assertFalse("no TV shell", r.usesTvShell(form))
            assertEquals("the wide chrome keeps the window rule", wide, r.wideShell(DeviceFormChoice.AUTO, form, wide))
            for (remote in listOf(false, true)) {
                assertEquals("the D-pad affordances keep today's answer", remote, r.remoteAffordances(DeviceFormChoice.AUTO, remote))
            }
        }
    }

    @Test
    fun `a manual TV on a tablet produces the TV shell and the remote affordances`() {
        val tablet = r.detect(isTelevision = false, isCar = false, hasHinge = false, wideWindow = true)
        val form = r.effective(DeviceFormChoice.TV, tablet)
        assertTrue(r.usesTvShell(form))
        assertTrue(r.wideShell(DeviceFormChoice.TV, form, wideWindow = true))
        assertTrue(r.remoteAffordances(DeviceFormChoice.TV, detectedRemote = false))
        // A real Android TV in Automático gets it too.
        assertTrue(r.usesTvShell(r.effective(DeviceFormChoice.AUTO, r.detect(true, false, false, true))))
    }

    @Test
    fun `the manual forms pick the chrome, and no manual choice takes the remote away`() {
        assertFalse("Móvil never takes the wide chrome", r.wideShell(DeviceFormChoice.PHONE, DeviceFormFactor.PHONE, wideWindow = true))
        assertTrue("Tablet always does", r.wideShell(DeviceFormChoice.TABLET, DeviceFormFactor.TABLET, wideWindow = false))
        assertTrue("Plegable follows the fold", r.wideShell(DeviceFormChoice.FOLDABLE, DeviceFormFactor.FOLDABLE, wideWindow = true))
        assertFalse(r.wideShell(DeviceFormChoice.FOLDABLE, DeviceFormFactor.FOLDABLE, wideWindow = false))
        for (choice in DeviceFormChoice.entries) {
            assertTrue("$choice on a real TV box keeps the focus ring", r.remoteAffordances(choice, detectedRemote = true))
            assertEquals(choice == DeviceFormChoice.TV, r.usesTvShell(r.effective(choice, DeviceFormFactor.PHONE)))
        }
    }

    // ── The wiring, from the source (no Android SDK here) ─────────────────────────────────────────────────────────────

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the choice is resolved once at the root and reaches the three readers`() {
        val activity = main("MainActivity.kt")
        val content = activity.substringAfter("setContent {").substringBefore("iad1tya.echo.music.legal.TermsGate {")
        assertTrue(content.indexOf("ProvideAuraWindowInfo {") in 0 until content.indexOf("iad1tya.echo.music.ui.utils.ProvideDeviceForm {"))
        val ui = main("ui/utils/DeviceFormUi.kt")
        assertTrue(ui.contains("rememberEnumPreference(DeviceFormChoiceKey, DeviceFormChoice.AUTO)"))
        assertTrue(ui.contains("CompositionLocalProvider(LocalDeviceForm provides state, content = content)"))
        val tv = main("ui/utils/TvUi.kt")
        assertTrue(tv.contains("DeviceFormResolution.remoteAffordances(choice, deviceTvCar || noTouchscreen) || forceSplit"))
        assertTrue(tv.contains("val shell = if (form == null) wide else iad1tya.echo.music.utils.DeviceFormResolution.wideShell(form.choice, form.form, wide)"))
        assertTrue(tv.contains("return forceSplit || shell"))
        assertTrue(main("constants/PreferenceKeys.kt").contains("val DeviceFormChoiceKey = stringPreferencesKey(\"device_form_choice\")"))
    }

    // Owner 2026-12-03 («la que está ahorita en modo TV elimínala y reconstrúyela al estilo de Spotify de Google TV»): the
    // side rail (row 895) is gone; the TV shell is Spotify TV's top bar over the ui/tv screens. These two tests pinned the
    // rail and now pin its replacement.
    @Test
    fun `the TV shell is the top bar, never the bottom bar, the mini player or the split player`() {
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("val tvShell = iad1tya.echo.music.ui.utils.rememberIsTvShell()"))
        assertTrue("no capsule", activity.contains("val auraWideBottom = isWideLayout && !tvShell"))
        assertTrue("no split player on the TV", activity.contains("val splitActive = auraWideBottom && widePlayerSplit"))
        // One list for both bars: the Aura phone bar and the wide capsule receive `navigationItems` unfiltered.
        assertEquals(2, Regex("""items = navigationItems,""").findAll(activity).count())
        assertFalse("the classic side panel stays retired", activity.contains("NowPlayingSidePanel("))
        assertFalse("the TV rail is gone", activity.contains("AppNavigationRail("))
        assertFalse(File(root, "app/src/main/kotlin/com/music/echo/ui/component/AppNavigation.kt").exists())
        // The bottom bar slot (bar, capsule, mini player and the phone sheet) is skipped in the TV shell.
        assertTrue(activity.contains("if (!tvShell && currentRoute != \"update\" && currentRoute != \"ambient_mode\") {"))
        // The top bar hides on the screens that own the whole window, the list the rail used.
        assertTrue(activity.contains("val tvTopBar = tvShell && !inOnboarding && currentRoute != \"update\" && currentRoute != \"ambient_mode\" &&"))
        assertTrue(activity.contains("val topBarVisible = shouldShowTopBar && !auraOwnsHeader && !tvShell"))
        val chrome = activity.substringAfter("if (tvShell) {\n                                    TvShellChrome(").substringBefore("\n                                }")
        assertTrue(chrome.contains("showTopBar = tvTopBar,"))
        assertTrue(chrome.contains("onTabClick = onTvTabClick,"))
        assertTrue(chrome.contains("onSettings = onTvSettingsClick,"))
        assertTrue(chrome.contains("onAccount = { showSettingDialoge = true },"))
        assertTrue(chrome.contains("onRecognition = onMusicRecognitionClick,"))
        assertTrue(activity.contains(".then(if (tvTopBar) Modifier.tvScreensFocusGate(playerBottomSheetState) else Modifier)"))
    }

    @Test
    fun `the TV top bar has its four destinations and Ajustes stays a tab root`() {
        val activity = main("MainActivity.kt")
        val design = main("ui/tv/TvDesign.kt")
        val tabs = design.substringAfter("internal val TvTopBarTabs: List<Screens> = listOf(").substringBefore(")")
        assertEquals(
            // Owner 2026-12-03: «quiero todo menos Escuchar juntos» — Juntos moved to the avatar's menu (TvShellGuardTest).
            listOf("Screens.Home", "Screens.Search", "Screens.Novedades", "Screens.Library"),
            tabs.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        )
        val shell = main("ui/tv/TvShell.kt")
        assertTrue("same tab codes as the bar", shell.contains("auraNavTap(screen)"))
        assertTrue(shell.contains("ActionLog.tap(ActionId.TV_MENU_SETTINGS)"))
        // Ajustes is a tab root: from settings/appearance it pops back to the `settings` below, never stacks a second one.
        val settingsClick = activity.substringAfter("val onTvSettingsClick: () -> Unit =").substringBefore("val cutoutAtStart")
        assertTrue(settingsClick.contains("navController.currentDestination?.route != \"settings\" &&"))
        assertTrue(settingsClick.contains("!navController.popBackStack(\"settings\", inclusive = false)"))
        assertTrue(settingsClick.contains("navController.navigate(\"settings\") { launchSingleTop = true }"))
        // A tab: Inicio always reaches Inicio, the others land on their root, a tab pressed again scrolls to the top.
        val tabClick = activity.substringAfter("val onTvTabClick: (Screens, Boolean) -> Unit =").substringBefore("val onTvSettingsClick")
        assertTrue(tabClick.contains("navController.goHomeAlways()"))
        assertTrue(tabClick.contains("navController.navigateToTab(screen.route)"))
        assertTrue(tabClick.contains("savedStateHandle?.set(\"scrollToTop\", true)"))
    }

    @Test
    fun `the setting lives in Apariencia and is findable`() {
        val appearance = main("ui/screens/settings/AppearanceSettings.kt")
        assertTrue(appearance.contains("title = { Text(stringResource(R.string.device_form_title)) },"))
        assertTrue(appearance.contains("values = iad1tya.echo.music.utils.DeviceFormChoice.entries,"))
        assertTrue(appearance.contains("ActionLog.tap(ActionId.SETAPP_DEVICE_FORM)"))
        assertTrue(main("ui/screens/settings/SearchableSettings.kt")
            .contains("Triple(stringResource(R.string.device_form_title), \"Apariencia\", \"settings/appearance\"),"))
        val es = File(root, "app/src/main/res/values-es/strings.xml").readText()
        assertTrue(es.contains("<string name=\"device_form_title\">Tipo de aparato</string>"))
        assertFalse("decision A1 (row 815)", es.substringAfter("device_form_title").substringBefore("</resources>").contains("YouTube"))
    }

    // Row 943 (owner 2026-12-05, «en los ajustes quiero poder activar ese modo a voluntad»): «Tipo de aparato» ▸ TV IS the
    // TV mode — no second switch — and the row says so under the choice, in words the settings search finds.
    @Test
    fun `the row names the TV mode and the search finds it by that name`() {
        val appearance = main("ui/screens/settings/AppearanceSettings.kt")
        val row = appearance.substringAfter("title = { Text(stringResource(R.string.device_form_title)) },")
            .substringBefore("ActionLog.tap(ActionId.SETAPP_DEVICE_FORM)")
        assertTrue(row.contains("Text(deviceFormChoiceText(deviceFormChoice, detectedDeviceForm))"))
        assertTrue(row.contains("Text(stringResource(R.string.device_form_tv_mode_desc))"))
        assertTrue(main("ui/screens/settings/SearchableSettings.kt")
            .contains("Triple(stringResource(R.string.device_form_tv_mode_desc), \"Apariencia\", \"settings/appearance\"),"))
        val es = File(root, "app/src/main/res/values-es/strings.xml").readText()
        assertTrue(es.contains("<string name=\"device_form_tv_mode_desc\">Modo TV: elige «TV» para usarlo en cualquier aparato</string>"))
        val en = File(root, "app/src/main/res/values/strings.xml").readText()
        assertTrue(en.contains("<string name=\"device_form_tv_mode_desc\">TV mode: choose «TV» to use it on any device</string>"))
    }
}
