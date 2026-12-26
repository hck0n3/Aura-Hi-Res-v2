package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1042 (owner 2026-12-09) + owner 2026-12-11: the new design's Inicio opens on «Tu sonido de hoy» — the day's artist
 * from the user's own play history, the shared account pill and the same chips on the photo, the greeting, the title, the faces
 * and a ▶ that plays the quick picks with that artist first — on phone and on unfolded foldable / tablet (capped height).
 * The TV since 2026-12-26 (row 2288). Landscape (compact height), car and the previous design keep their Inicio; only the photo's own loop moves by itself (row 2305, `AuraHomeHeroMotionGuardTest`).
 */
class AuraHomeHeroGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the new design draws the hero on phone and wide, in the header's place`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val heroPlan = rememberAuraHomeHeroPlan(enabled = newHome, songs = heroCarouselSongs)"))
        val hero = main("ui/newui/AuraHomeHero.kt")
        // Owner 2026-12-11: foldable / tablet too; landscape phone (compact height) still off.
        assertTrue(hero.contains("if (!enabled || window.isCompactHeight) return null"))
        assertFalse(
            "wide Inicio also gets the hero",
            hero.contains("if (!enabled || window.widthClass != AuraWidthClass.Compact || window.isCompactHeight) return null"),
        )
        assertTrue(hero.contains("private val AURA_HERO_WIDE_MAX = 380.dp"))
        assertTrue(hero.contains("if (wide) it.coerceAtMost(AURA_HERO_WIDE_MAX) else it"))
        // The header: the hero, else BitChord's title (row 1031), else the previous design's header.
        val header = home.substringAfter("item(key = \"aura_home_header\"").substringBefore("item(key = \"aura_home_wrapped\"")
        val at = header.indexOf("if (heroPlan != null) {")
        assertTrue(at >= 0 && at < header.indexOf("AuraHomeHero(") && header.indexOf("AuraHomeHero(") < header.indexOf("} else if (newHome) {"))
        assertTrue(header.indexOf("} else if (newHome) {") < header.indexOf("AuraBitChordHomeTitle(") && header.indexOf("AuraBitChordHomeTitle(") < header.indexOf("AuraScreenHeader("))
        assertTrue("same wordmark and greeting", header.contains("wordmark = wordmark,") && header.contains("greeting = auraGreeting(),"))
        assertTrue(header.contains("name = remember(accountName) { auraFirstName(accountName)?.uppercase() },"))
        // Owner 2026-12-26 (row 2288, «Como en la PC»): the TV opens on it too, in a layout of its own and never the phone's.
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            assertFalse(tv.name, tv.readText().contains("AuraHomeHero("))
        }
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("val heroPlan = rememberAuraHomeHeroPlan(enabled = !offlineState.offline, songs = quickPicks)"))
    }

    @Test
    fun `the day's artist comes from the user's own plays, once a day, kept all day, and leads the queue`() {
        val hero = main("ui/newui/AuraHomeHero.kt")
        // Review of row 1042: picked from the day's most played artists only (never from the quick picks, which reload during
        // the day), saved with its day so a restart draws it at once; the pure rules are tested in AuraHomeHeroPlanTest.
        val pick = hero.substringAfter("internal fun auraHomeHeroPick(").substringBefore("\n}\n")
        assertTrue(pick.contains("topArtists.filter { !it.thumbnailUrl.isNullOrBlank() }"))
        assertTrue("another each day", pick.contains("candidates[Math.floorMod(epochDay, candidates.size.toLong()).toInt()]"))
        assertFalse("nothing but the day's artists", pick.contains("Song"))
        val load = hero.substringAfter("private suspend fun auraHomeHeroLoadPick(").substringBefore("\n}\n")
        assertTrue(load.contains("database.mostPlayedArtists(since, limit = 10).first()"))
        assertTrue("four weeks", hero.contains("private const val AURA_HERO_WINDOW_MS = 86400000L * 7 * 4"))
        val remember = hero.substringAfter("internal fun rememberAuraHomeHeroPlan(").substringBefore("\n}\n")
        assertTrue("saved, read at once", remember.contains("var saved by rememberPreference(AuraHomeHeroDayKey, \"\")"))
        assertTrue("one read a day", remember.contains("if (pick?.day == day) return@LaunchedEffect"))
        // Third review: the same artist on a new day keeps the saved photo and faces (no faces popping in on the next start).
        assertTrue(remember.contains("saved = auraHomeHeroEncode(auraHomeHeroCarry(it, pick))"))
        assertTrue("the faces saved for the next start", remember.contains("saved = auraHomeHeroEncode(current.copy(faces = plan.faces))"))
        // Re-review: saved whenever they differ from the saved pick's (also when today's artist is yesterday's again).
        assertTrue(remember.contains("LaunchedEffect(plan?.faces, pick, day) {"))
        // Re-review: the day turns at midnight on an open Inicio (one wait, no polling loop) and on every resume.
        assertTrue(remember.contains("var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }"))
        assertTrue(remember.contains("LaunchedEffect(day) {") && remember.contains("now.toLocalDate().plusDays(1).atStartOfDay()"))
        assertTrue(remember.contains("LifecycleResumeEffect(Unit) {\n        day = LocalDate.now().toEpochDay()"))
        // Fourth review: a wait that ends on the same date (clock or time zone moved back) waits again until the next midnight;
        // every turn of the loop is one wait until midnight, never a short poll.
        val turn = remember.substringAfter("LaunchedEffect(day) {").substringBefore("\n    }\n")
        assertTrue(turn.contains("while (today == day) {"))
        assertTrue(turn.contains("delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis().coerceAtLeast(1L))"))
        assertEquals("one delay only", 1, Regex("""\bdelay\(""").findAll(turn).count())
        assertTrue(turn.contains("day = today"))
        assertFalse("no poll", remember.contains("isActive"))
        val plan = hero.substringAfter("internal fun auraHomeHeroPlan(").substringBefore("\n}\n")
        assertTrue("that artist's songs first", plan.contains("val queue = lead + mix.filter { it.id !in leadIds }"))
        assertTrue("else their most played", plan.contains("mix.filter(byArtist).ifEmpty { artistSongs.filter(byArtist)"))
        assertTrue(hero.contains("database.mostPlayedSongsByArtist(artistId, since, Long.MAX_VALUE).first()"))
        assertTrue("no artist: the first song's cover, else no hero", plan.contains("val cover = first.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return null"))
        // The ▶ plays that queue the way the quick picks' «Reproducir todo» does, and logs its tap (row 823).
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("onPlay = { playAllSongs(heroTitle, heroPlan.queue) },"))
        val button = hero.substringAfter("private fun AuraHomeHeroPlayButton(").substringBefore("\n}\n")
        assertTrue(button.contains("ActionLog.tap(ActionId.HOME_HERO_PLAY)\n                onClick()"))
        // Re-review: never a dead button — with nothing to play yet it is dimmed and neither plays nor logs.
        assertTrue(button.contains(".clickable(enabled = ready, role = Role.Button, onClickLabel = label) {"))
        assertTrue(button.contains(".alpha(if (ready) 1f else AURA_HERO_PLAY_WAITING_ALPHA)"))
        assertTrue(hero.contains("ready = plan.queue.isNotEmpty(),"))
        // No network: no YouTube call, no artwork lookup of its own; nothing about the artist in the shared log.
        for (gone in listOf("YouTube.", "Repository", "okhttp", "HttpClient", "AppLogger")) assertFalse(gone, hero.contains(gone))
        assertFalse("android Log", Regex("""\bLog\.""").containsMatchIn(hero))
    }

    @Test
    fun `the account pill and the chips move onto the photo, the same ones`() {
        val hero = main("ui/newui/AuraHomeHero.kt")
        val row = hero.substringAfter("private fun AuraHomeHeroTopRow(").substringBefore("\n}\n")
        assertTrue(row.contains("val actions = auraHasTopActions()"))
        assertTrue("the shared pill of every tab", row.contains("AuraBitChordTopActions(barWidth = barWidth)"))
        assertTrue(row.contains(".auraTopControlGlass(AuraShapes.Pill)"))
        assertTrue(row.contains("content = chips,"))
        // Review of row 1042: the unfolded pill never squeezes the chips to nothing — they go under it.
        assertTrue(row.contains("val below = pill != null && width - beside < AURA_HERO_CHIPS_MIN.roundToPx()"))
        assertTrue(row.contains("val height = if (below && row != null) line * 2 else line"))
        assertFalse("no weight that can reach 0", row.contains("Modifier.weight(1f)"))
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
        assertTrue(gate.contains("!hero || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > chrome.clearPx(barPx)"))
        assertTrue("the row's real bottom", hero.contains("onHeight = { chrome.rowBottomPx = statusBarPx + it }"))
        val chrome = home.substringAfter("if (newHome) {\n            AuraTopFadeBlur(").substringBefore("\n        }\n")
        assertTrue(chrome.indexOf("AuraHomeHeroBarGate(\n                listState = listState,\n                hero = heroPlan != null,\n                chrome = heroChrome,") in 0 until chrome.indexOf("AuraBitChordHomeTopBar("))
        // Review of row 1042: the top blur is full once the hero's row has gone (when the bar comes in), not over the whole photo.
        assertTrue(chrome.contains("topFadeAlpha = rememberAuraHomeHeroTopFade(listState, heroPlan != null, heroChrome, homeChrome.topFadeAlpha),"))
        val fade = hero.substringAfter("internal fun rememberAuraHomeHeroTopFade(").substringBefore("\n}\n")
        assertTrue(fade.contains("(listState.firstVisibleItemScrollOffset / chrome.clearPx(barPx)).coerceIn(0f, 1f)"))
        assertTrue("without a hero, as before", fade.contains("return if (hero) heroFade else fallback"))
    }

    @Test
    fun `the look, high resolution and nothing per frame`() {
        val hero = main("ui/newui/AuraHomeHero.kt")
        assertTrue("from the screen's top edge", hero.contains("val pullUp = auraTopBarContentPadding()") && hero.contains("placeable.place(0, -up)"))
        assertTrue("≈ half the screen", hero.contains("private const val AURA_HERO_SCREEN_SHARE = 0.48f"))
        // Review of row 1042: the player cover's own rule, so Data Saver and Lean mode ask for the smaller files.
        // Re-review: otherwise the hero's own pixel size (capped), not the player's 2048 px whenever the hero passes 1200.
        assertTrue(
            "the player cover's sizes",
            hero.contains("if (dataSaver || lean) playerCoverUrl(source, dataSaver, lean, px.toFloat()) else source.resizePlayerCover(px)"),
        )
        assertTrue(hero.contains("maxOf(window.widthDp.dp, heroHeight).roundToPx() }.coerceAtMost(AURA_HERO_PHOTO_MAX_PX)"))
        assertFalse(hero.contains("coerceAtLeast(COVER_PLAYER_BUCKET)"))
        assertTrue(hero.contains("val dataSaver by rememberPreference(DataSaverEnabledKey, false)"))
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
        // Review of row 1042: Levyra's translations, in every language both apps have.
        for ((folder, title) in listOf("de" to "Dein Sound für heute", "fr" to "Votre son du jour", "pt-rBR" to "Seu som de hoje", "ja" to "今日のあなたのサウンド")) {
            val text = File(root, "app/src/main/res/values-$folder/echo_strings.xml").readText()
            assertTrue(folder, text.contains("<string name=\"home_hero_title\">$title</string>") && text.contains("name=\"home_hero_lead\""))
        }
        val notices = File(root, "THIRD-PARTY-NOTICES.md").readText()
        assertTrue(notices.contains("## Levyra-deepsound «Tu sonido de hoy» — GPL-3.0-only") && notices.contains("at commit `704cef8`"))
        assertTrue(notices.contains("Copyright 2026 LUC4N3X and Levyra contributors"))
        assertTrue(notices.contains("`app/src/main/java/com/luc4n3x/levyra/ui/HomeSoundtrackHero.kt`"))
    }
}
