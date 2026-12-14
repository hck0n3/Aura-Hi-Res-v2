package iad1tya.echo.music.ui.screens.welcome

import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionAlbum
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1138 (owner 2026-12-13, first-launch «A · Portada y negro»): the welcome's steps open with the covers of what is
 * most played right now, read live (never bundled), once per process, nothing logged but a content-free WARN; with no covers the
 * steps draw on the ground alone. Only with the new design on a phone/tablet: the TV, the car and the previous design keep their
 * screens. There is no Compose runtime in the unit job, so the wiring is pinned as source text.
 */
class WelcomePortadaGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private val portada by lazy { main("ui/screens/welcome/WelcomePortada.kt") }

    private fun album(artist: String, url: String?) = SuggestionAlbum(rank = 1, title = "t", artist = artist, thumbnailUrl = url)

    @Test
    fun `one cover per lead artist, https only, in the feed's order`() {
        val picked = WelcomeCovers.pick(
            listOf(
                album("Bad Bunny", "https://a/1/1400x1400bb.jpg"),
                album("Bad Bunny & Jhayco", "https://a/2/1400x1400bb.jpg"),
                album("Karol G", "http://a/3/1400x1400bb.jpg"),
                album("Karol G", null),
                album("Tyler, The Creator", "https://a/4/1400x1400bb.jpg"),
                album("Peso Pluma feat. Natanael Cano", "https://a/5/1400x1400bb.jpg"),
            ),
        )
        assertEquals(listOf("https://a/1/1400x1400bb.jpg", "https://a/4/1400x1400bb.jpg", "https://a/5/1400x1400bb.jpg"), picked)
        val many = (1..40).map { album("Artist $it", "https://a/$it/1400x1400bb.jpg") }
        assertEquals(WelcomeCovers.MAX_COVERS, WelcomeCovers.pick(many).size)
        assertTrue(WelcomeCovers.pick(emptyList()).isEmpty())
    }

    @Test
    fun `covers are asked at the size they are drawn`() {
        val apple = "https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/aa/bb/cc/075679547279.jpg/1400x1400bb.jpg"
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/aa/bb/cc/075679547279.jpg/600x600bb.jpg",
            WelcomeCovers.sized(apple, 600),
        )
        assertEquals("https://example.com/cover.jpg", WelcomeCovers.sized("https://example.com/cover.jpg", 600))
        assertEquals(100, WelcomeCovers.coverPx(1))
        assertEquals(300, WelcomeCovers.coverPx(260))
        assertEquals(1100, WelcomeCovers.coverPx(1080))
        assertEquals(WelcomeCovers.MAX_PX, WelcomeCovers.coverPx(5000))
    }

    @Test
    fun `the covers are today's, from the feed Buscar already reads, fetched once and never in a loop`() {
        assertTrue(portada.contains("AppleMusicScraper.fetchTopAlbums(DiscoveryRepository.contentCountry(app))"))
        assertTrue("once per process, one fetch at a time", portada.contains("if (state.value.isNotEmpty() || !running.compareAndSet(false, true)) return"))
        assertTrue("off the main thread", portada.contains("CoroutineScope(SupervisorJob() + Dispatchers.IO)"))
        assertTrue("offline mode asks nothing", portada.contains("if (app.dataStore.data.first()[OfflineModeKey] == true) return@launch"))
        assertTrue("a failure lets the next step retry", portada.contains("finally {\n                running.set(false)"))
        assertFalse("nothing bundled or invented", Regex("""https://[^"]*mzstatic""").containsMatchIn(portada))
        assertFalse("no drawable stands in for a cover", portada.contains("R.drawable."))
        assertFalse("no preference keeps them", portada.contains("PreferencesKey") || portada.contains("it["))
        // Nothing per frame (AGENTS rule 7): the tone eases once, read in the draw phase.
        assertFalse(Regex("""rememberInfiniteTransition|withFrameNanos|withFrameMillis|while \(""").containsMatchIn(portada))
        assertTrue(portada.contains("animateColorAsState(lead?.tone ?: WelcomePortadaTone, tween(WELCOME_TONE_FADE_MS)"))
    }

    @Test
    fun `nothing of the feed reaches the shared log`() {
        val logs = Regex("""Timber\.[^\n]*""").findAll(portada).map { it.value }.toList()
        assertEquals(
            listOf("Timber.tag(TAG).w(\"WELCOME covers unavailable\")", "Timber.tag(TAG).w(\"WELCOME covers failed: %s\", e.javaClass.simpleName)"),
            logs,
        )
        assertFalse(portada.contains("Log."))
    }

    @Test
    fun `with no covers the steps draw on the ground alone, with no placeholder`() {
        val band = portada.substringAfter("private fun WelcomePortadaArtBand(").substringBefore("\n}\n")
        assertTrue(band.contains("if (covers.isEmpty()) return"))
        assertFalse(band.contains("placeholder"))
        val screen = portada.substringAfter("internal fun WelcomePortadaScreen(").substringBefore("\n}\n")
        assertTrue("the ground is painted whatever the covers", screen.contains("drawRect(t)\n                        depth.draw(this, t)"))
    }

    @Test
    fun `a list under a header keeps its room with big fonts, short windows and the keyboard`() {
        // Fresh-eyes review of 7304fa8b: a fixed header above a weighted list left the terms and the artists ~20-50 dp.
        val fold = portada.substringAfter("private fun WelcomeCollapsingColumn(").substringBefore("\n}\n")
        assertTrue(fold.contains("val cap = maxOf(total - minBody.roundToPx(), (total * WELCOME_HEADER_MAX_SHARE).roundToInt())"))
        assertTrue(fold.contains("val start = minOf(headerHeight, cap).coerceAtLeast(floor)"))
        assertTrue("folds away as the list scrolls", fold.contains(".nestedScroll(fold)"))
        assertTrue(portada.contains("private val WELCOME_MIN_BODY = 300.dp"))
        assertTrue(portada.contains("private const val WELCOME_HEADER_MAX_SHARE = 0.4f"))
        val screen = portada.substringAfter("internal fun WelcomePortadaScreen(").substringBefore("\n}\n")
        assertTrue("the page ends above the keyboard", screen.contains(".imePadding()"))
        assertTrue("the foot steps aside while typing", screen.contains("if (!keyboard) {"))
        assertTrue(main("legal/TermsScreens.kt").contains("body = { bodyModifier ->\n            TermsDocumentBody("))
        assertTrue(main("ui/screens/OnboardingArtistsScreen.kt").contains("body = { bodyModifier -> ArtistResults(viewModel, query, results, selected, bodyModifier) },"))
        // A disabled «Cancelar» («Guardando…») dims like any disabled label.
        val ghost = portada.substringAfter("internal fun WelcomeGhostButton(").substringBefore("\n}\n")
        assertTrue(ghost.contains("it.copy(alpha = it.alpha * WELCOME_DISABLED_ALPHA)"))
    }

    @Test
    fun `only the new design on a phone or tablet takes the new look`() {
        val gate = portada.substringAfter("internal fun rememberWelcomePortada(): Boolean {").substringBefore("\n}\n")
        assertTrue(gate.contains("rememberPreference(AuraNewDesignKey, AuraNewDesignDefault)"))
        assertTrue(gate.contains("return newDesignOn && !isTvOrCar"))
        mapOf(
            "legal/TermsScreens.kt" to "WelcomePortadaArt.Terms",
            "ui/screens/welcome/WelcomePermissionsScreen.kt" to "WelcomePortadaArt.Permissions",
            "ui/screens/welcome/WelcomeConnectScreen.kt" to "WelcomePortadaArt.Connect",
            "ui/screens/OnboardingGenresScreen.kt" to "WelcomePortadaArt.Genres",
            "ui/screens/OnboardingArtistsScreen.kt" to "WelcomePortadaArt.Artists",
        ).forEach { (path, art) ->
            val src = main(path)
            assertTrue(path, src.contains("rememberWelcomePortada()"))
            assertTrue(path, src.contains(art))
        }
        assertTrue(main("ui/screens/welcome/WelcomeConnectScreen.kt").contains("WelcomePortadaArt.Done"))
        assertTrue(main("ui/screens/WelcomeDialog.kt").contains("if (premium && portada) {"))
        // The licence step is not redrawn (license/ is out of bounds), and the TV never sees the new look.
        File(root, "app/src/main/kotlin/com/music/echo/license").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            assertFalse(it.name, it.readText().contains("WelcomePortada"))
        }
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            assertFalse(it.name, it.readText().contains("WelcomePortada"))
        }
    }
}
