package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1042 (owner 2026-12-09: «la parte de arriba de Aura (Inicio) se ve muy vacía; la quiero como la de Levyra, pero
 * adaptada a lo que ya tenemos»): on a phone held upright the new design's Inicio opens on «Tu sonido de hoy» — the day's artist
 * from the user's own play history, the shared account pill and the same chips on the photo, the greeting, the title, the faces
 * and a ▶ that plays the quick picks with that artist first. Tablets, foldables open, landscape, TV / car and the previous design
 * keep their Inicio; nothing Inicio offered becomes unreachable and nothing moves by itself.
 */
class AuraHomeHeroGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `only the new design on an upright phone draws the hero, in the header's place`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val heroPlan = rememberAuraHomeHeroPlan(enabled = newHome, songs = heroCarouselSongs)"))
        val hero = main("ui/newui/AuraHomeHero.kt")
        assertTrue(hero.contains("if (!enabled || window.widthClass != AuraWidthClass.Compact || window.isCompactHeight) return null"))
        // The header: the hero, else BitChord's title (row 1031), else the previous design's header.
        val header = home.substringAfter("item(key = \"aura_home_header\"").substringBefore("item(key = \"aura_home_wrapped\"")
        val at = header.indexOf("if (heroPlan != null) {")
        assertTrue(at >= 0 && at < header.indexOf("AuraHomeHero(") && header.indexOf("AuraHomeHero(") < header.indexOf("} else if (newHome) {"))
        assertTrue(header.indexOf("} else if (newHome) {") < header.indexOf("AuraBitChordHomeTitle(") && header.indexOf("AuraBitChordHomeTitle(") < header.indexOf("AuraScreenHeader("))
        assertTrue("same wordmark and greeting", header.contains("wordmark = wordmark,") && header.contains("greeting = auraGreeting(),"))
        assertTrue(header.contains("name = remember(accountName) { auraFirstName(accountName)?.uppercase() },"))
        // The TV never draws it.
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            assertFalse(tv.name, tv.readText().contains("AuraHomeHero"))
        }
    }

    @Test
    fun `the day's artist comes from the user's own plays, once a day, and leads the quick picks`() {
        val hero = main("ui/newui/AuraHomeHero.kt")
        val artists = hero.substringAfter("private object AuraHomeHeroArtists {").substringBefore("\n}\n")
        assertTrue("one local read a day", artists.contains("cached(day)?.let { return it }") && artists.contains("memo = day to artists"))
        assertTrue(artists.contains("database.mostPlayedArtists(since, limit = 10).first()"))
        assertTrue("four weeks", artists.contains("System.currentTimeMillis() - 86400000L * 7 * 4"))
        val plan = hero.substringAfter("internal fun auraHomeHeroPlan(").substringBefore("\n}\n")
        assertTrue(plan.contains("topArtists.filter { it.id in inMix && !it.thumbnailUrl.isNullOrBlank() }"))
        assertTrue("another each day", plan.contains("candidates[Math.floorMod(epochDay, candidates.size.toLong()).toInt()]"))
        assertTrue("that artist's songs first", plan.contains("mix.partition { song -> song.artists.any { it.id == artist.id } }") && plan.contains("val queue = lead + rest"))
        assertTrue("no artist: the first song's cover, else no hero", plan.contains("val cover = first.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return null"))
        // The ▶ plays that queue the way the quick picks' «Reproducir todo» does.
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("onPlay = { playAllSongs(heroTitle, heroPlan.queue) },"))
        // No network: no YouTube call, no artwork lookup of its own.
        for (gone in listOf("YouTube.", "Repository", "okhttp", "HttpClient")) assertFalse(gone, hero.contains(gone))
    }

    @Test
    fun `the account pill and the chips move onto the photo, the same ones`() {
        val hero = main("ui/newui/AuraHomeHero.kt")
        val row = hero.substringAfter("private fun AuraHomeHeroTopRow(").substringBefore("\n}\n")
        assertTrue(row.contains("val actions = auraHasTopActions()"))
        assertTrue("the shared pill of every tab", row.contains("AuraBitChordTopActions(barWidth = barWidth)"))
        assertTrue(row.contains(".auraTopControlGlass(AuraShapes.Pill)"))
        assertTrue(row.contains("content = chips,"))
        assertFalse("no copy of the shared pill", hero.contains("HDR_HEADER_TOGGLE") || hero.contains("AuraHeaderActions.expanded"))
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("chips = if (showChips) moodChips else null,"))
        val chips = home.substringAfter("item(key = \"aura_home_chips\"").substringBefore("item(key =")
        assertTrue(chips.contains("content = moodChips,"))
        assertTrue("the row under the header only without the hero", home.contains("if (showChips && heroPlan == null) {\n                    item(key = \"aura_home_chips\""))
        val moodChips = home.substringAfter("val moodChips: LazyListScope.() -> Unit = {").substringBefore("\n    }\n")
        for (part in listOf("ActionLog.tap(ActionId.HOME_WRAPPED_CHIP)", "ActionLog.tap(ActionId.HOME_HYBRID_CHIP)", "ActionLog.tap(ActionId.HOME_CHIP); viewModel.toggleChip(chip)")) {
            assertTrue(part, moodChips.contains(part))
        }
        // The frosted bar (and its account pill) only once the hero's row has scrolled away: never two account buttons.
        val gate = hero.substringAfter("internal fun AuraHomeHeroBarGate(").substringBefore("\n}\n")
        assertTrue(gate.contains("!hero || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > clearPx"))
        val chrome = home.substringAfter("if (newHome) {\n            AuraTopFadeBlur(").substringBefore("\n        }\n")
        assertTrue(chrome.indexOf("AuraHomeHeroBarGate(listState = listState, hero = heroPlan != null") in 0 until chrome.indexOf("AuraBitChordHomeTopBar("))
    }

    @Test
    fun `the look, high resolution and nothing per frame`() {
        val hero = main("ui/newui/AuraHomeHero.kt")
        assertTrue("from the screen's top edge", hero.contains("val pullUp = auraTopBarContentPadding()") && hero.contains("placeable.place(0, -up)"))
        assertTrue("≈ half the screen", hero.contains("private const val AURA_HERO_SCREEN_SHARE = 0.48f"))
        assertTrue("the player cover's upsizing", hero.contains("source.resizePlayerCover(px)") && hero.contains(".coerceAtLeast(COVER_PLAYER_BUCKET)"))
        assertTrue("crossfade on load", hero.contains(".crossfade(true)"))
        assertTrue("into the page's ground", hero.contains("0f to ground.copy(alpha = 0.5f),") && hero.contains("1f to ground,"))
        assertTrue("the accent and its ink", hero.contains(".background(AuraPalette.Teal)") && hero.contains("tint = AuraPalette.OnAccent"))
        assertTrue("a plain scalloped path", hero.contains("private val AuraHeroPlayShape = GenericShape {") && hero.contains(".clip(AuraHeroPlayShape)"))
        assertFalse("no new shape library", hero.contains("import androidx.compose.material3.MaterialShapes"))
        assertTrue("first name in the accent", hero.contains("pushStyle(SpanStyle(color = accent))"))
        for (loop in listOf("rememberInfiniteTransition", "infiniteRepeatable", "basicMarquee", "withFrameNanos", "animateScrollToPage", "hazeEffect")) {
            assertFalse(loop, hero.contains(loop))
        }
        val en = File(root, "app/src/main/res/values/echo_strings.xml").readText()
        val es = File(root, "app/src/main/res/values-es/echo_strings.xml").readText()
        assertTrue(es.contains("<string name=\"home_hero_title\">Tu sonido de hoy</string>"))
        assertTrue(es.contains("<string name=\"home_hero_lead\">Empieza con %1\$s</string>"))
        assertTrue(en.contains("<string name=\"home_hero_title\">Your sound today</string>"))
        assertTrue(en.contains("<string name=\"home_hero_lead\">Starts with %1\$s</string>"))
        val notices = File(root, "THIRD-PARTY-NOTICES.md").readText()
        assertTrue(notices.contains("## Levyra-deepsound «Tu sonido de hoy» — GPL-3.0-only") && notices.contains("at commit `704cef8`"))
    }
}
