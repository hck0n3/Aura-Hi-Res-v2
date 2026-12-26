package iad1tya.echo.music.license

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1921 (owner 2026-12-21): «Suscribirme» goes straight to the Gumroad checkout, once per tap, and the key
 * screen stays under it to catch the license key on return.
 */
class DirectCheckoutGuardTest {

    private val screens = File("src/main/kotlin/com/music/echo/license/LicenseScreens.kt").readText()
    private val gate = File("src/main/kotlin/com/music/echo/license/LicenseGate.kt").readText()
    private val settings = File("src/main/kotlin/com/music/echo/ui/newui/AuraSettingsScreen.kt").readText()

    @Test fun theKeyScreenOpensTheCheckoutOnlyOnce() {
        assertTrue(screens.contains("openCheckoutOnStart: Boolean = false,"))
        assertTrue(screens.contains("var checkoutOpened by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }"))
        assertTrue(screens.contains("if (openCheckoutOnStart && !checkoutOpened) {\n            checkoutOpened = true\n            openGumroad(context)"))
    }

    @Test fun theWelcomeScreenGoesStraightToThePaymentAndSurvivesProcessDeath() {
        // The welcome, the ended trial and, since row 2296, the shared license.
        assertEquals(3, Regex("onSubscribe = \\{ openCheckout = true; showEntry = true \\}").findAll(gate).count())
        assertTrue(gate.contains("openCheckoutOnStart = openCheckout,"))
        assertTrue(gate.contains("var showEntry by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }"))
        assertTrue("the opening check keeps a restored key screen", gate.contains("LaunchedEffect(Unit) { refresh(closeEntry = false) }"))
        assertTrue(gate.contains("onBack = { showEntry = false; openCheckout = false },"))
    }

    @Test fun settingsOpensThePaymentOncePerTap() {
        assertTrue(settings.contains("{ checkoutPending = true; subscribeTap++; showSubscribe = true }"))
        assertEquals("both subscription screens", 2, Regex("openCheckoutOnStart = checkoutPending,").findAll(settings).count())
        assertEquals("the request is spent by the first screen", 2, Regex("SideEffect \\{ checkoutPending = false \\}").findAll(settings).count())
        assertTrue("a second tap in the right pane opens it again", settings.contains("androidx.compose.runtime.key(subscribeTap) {"))
    }
}
