package iad1tya.echo.music.lyrics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1210 (owner 2026-12-14): «QUIERO QUE LA PRIORIDAD SEA EL NUEVO PROVEEDOR DE SIMPMUSIC Y LOS DEMÁS DE RESPALDO, PERO LOS
 * DE RESPALDO QUE SEAN PRIMERO LOS DE LETRA POR LETRA Y DE ALLÍ LOS DEMÁS». Row 1790 (2026-12-21: «de primero a SimpMusic y
 * luego los demás de mejor a inferior»): SimpMusic, lrc.red, then the other providers whose code can return word timings, then
 * the rest — in the default order, once on an order he saved, and in what LyricsHelper picks.
 */
class LyricsWordFirstPriorityTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }
    private fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    // Owner 2026-12-21 changed these pins: «de primero a SimpMusic y luego los demás de mejor a inferior».
    @Test
    fun `the default order is SimpMusic, lrc red, the word-synced providers, then the rest with the lazy tail last`() {
        assertEquals(
            listOf(
                "SimpMusic", "LrcRed",
                "BetterLyrics", "YouLyPlus", "Limusic",
                "LrcLib", "Kugou", "Spotify", "YouTubeSubtitle", "YouTubeMusic",
                "Netease", "QQMusic", "Paxsenix", "Unison",
            ),
            LyricsProviderRegistry.getDefaultProviderOrder(),
        )
        assertEquals(setOf("LrcRed", "BetterLyrics", "YouLyPlus", "Limusic"), LyricsProviderRegistry.WORD_SYNCED_PROVIDERS)
        assertTrue(LyricsProviderRegistry.WORD_SYNCED_PROVIDERS.all { LyricsProviderRegistry.getProviderByName(it) != null })
        // Still the lazy last-resort tail (battery and network, rule 7): asked only when everything ahead was empty.
        val trailing = LyricsProviderRegistry.getDefaultProviderOrder().asReversed()
            .takeWhile { it in LyricsHelper.LAST_RESORT_PROVIDERS }
        assertEquals(listOf("Unison", "Paxsenix", "QQMusic", "Netease"), trailing)
    }

    @Test
    fun `the priority keeps the user's own order inside each group`() {
        val previousDefault = listOf(
            "LrcLib", "BetterLyrics", "YouLyPlus", "SimpMusic", "LrcRed", "Kugou", "Spotify", "YouTubeSubtitle",
            "YouTubeMusic", "Limusic", "Netease", "QQMusic", "Paxsenix", "Unison",
        )
        assertEquals(LyricsProviderRegistry.getDefaultProviderOrder(), LyricsProviderRegistry.applyWordFirstPriority(previousDefault))
        assertEquals(
            LyricsProviderRegistry.getDefaultProviderOrder(),
            LyricsProviderRegistry.applyWordFirstPriority(LyricsProviderRegistry.getDefaultProviderOrder()),
        )
    }

    @Test
    fun `a saved order is migrated once to the priority, nothing dropped`() {
        // What «Prioridad de proveedores» writes: the enabled ones in the user's order, then the rest.
        val saved = "Kugou,SimpMusic,LrcLib,BetterLyrics,YouLyPlus,LrcRed,Limusic,Netease,QQMusic,Paxsenix,Unison," +
            "Spotify,YouTubeSubtitle,YouTubeMusic"
        assertEquals(
            "SimpMusic,LrcRed,BetterLyrics,YouLyPlus,Limusic,Kugou,LrcLib,Netease,QQMusic,Paxsenix,Unison," +
                "Spotify,YouTubeSubtitle,YouTubeMusic",
            LyricsProviderRegistry.wordFirstOrder(saved),
        )
        // An order saved before lrc.red gets SimpMusic first and lrc.red right after it.
        val beforeLrcRed = "LrcLib,BetterLyrics,YouLyPlus,SimpMusic,Kugou,Spotify,YouTubeSubtitle,YouTubeMusic,Paxsenix,Unison"
        val migrated = LyricsProviderRegistry.wordFirstOrder(beforeLrcRed).split(",")
        assertEquals(listOf("SimpMusic", "LrcRed"), migrated.take(2))
        // The order the owner has saved since row 1210 becomes today's default.
        assertEquals(
            LyricsProviderRegistry.getDefaultProviderOrder(),
            LyricsProviderRegistry.wordFirstOrder(
                "LrcRed,BetterLyrics,YouLyPlus,SimpMusic,Limusic,LrcLib,Kugou,Spotify,YouTubeSubtitle,YouTubeMusic," +
                    "Netease,QQMusic,Paxsenix,Unison",
            ).split(","),
        )
        assertEquals(LyricsProviderRegistry.providerNames.toSet(), migrated.toSet())
        // Which providers are on lives in their own switches: the migration only writes the order and its flag.
        val app = src("App.kt")
        val migration = app.substringAfter("if (settings[iad1tya.echo.music.constants.LyricsProviderOrderWordFirstV1AppliedKey] != true) {")
            .substringBefore("}.onFailure { reportException(it) }")
        assertTrue(migration.contains("iad1tya.echo.music.lyrics.LyricsProviderRegistry.wordFirstOrder(saved)"))
        assertTrue(migration.contains("if (saved.isNotBlank()) {"))
        assertTrue(migration.contains("p[iad1tya.echo.music.constants.LyricsProviderOrderWordFirstV1AppliedKey] = true"))
        assertEquals("only the order (read, written) and its flag", 3, Regex("""p\[""").findAll(migration).count())
        assertTrue(
            src("constants/PreferenceKeys.kt")
                .contains("val LyricsProviderOrderWordFirstV1AppliedKey = booleanPreferencesKey(\"lyrics_provider_order_word_first_v1_applied\")"),
        )
        // Owner 2026-12-21: a second one-time pass puts SimpMusic first on orders the first pass already migrated.
        val simpMusicFirst = app.substringAfter("if (settings[iad1tya.echo.music.constants.LyricsProviderOrderSimpMusicFirstV1AppliedKey] != true) {")
            .substringBefore("}.onFailure { reportException(it) }")
        assertTrue(simpMusicFirst.contains("iad1tya.echo.music.lyrics.LyricsProviderRegistry.wordFirstOrder(saved)"))
        assertTrue(simpMusicFirst.contains("if (saved.isNotBlank()) {"))
        assertTrue(simpMusicFirst.contains("p[iad1tya.echo.music.constants.LyricsProviderOrderSimpMusicFirstV1AppliedKey] = true"))
        assertEquals("only the order (read, written) and its flag", 3, Regex("""p\[""").findAll(simpMusicFirst).count())
        assertTrue(
            src("constants/PreferenceKeys.kt").contains(
                "val LyricsProviderOrderSimpMusicFirstV1AppliedKey = booleanPreferencesKey(\"lyrics_provider_order_simpmusic_first_v1_applied\")",
            ),
        )
    }

    @Test
    fun `with no saved order the legacy preferred provider no longer goes ahead of lrc red`() {
        assertTrue(
            src("lyrics/LyricsHelper.kt").contains(
                "val migratedOrder = LyricsProviderRegistry.applyWordFirstPriority(listOf(preferredName) + defaultOrder.filter { it != preferredName })",
            ),
        )
    }

    @Test
    fun `word timings are told apart from line timings with the player's own parser`() {
        val wordTtml = requireNotNull(javaClass.getResource("/lrc_red/GBUM71029604_first_two_lines.ttml")).readText()
        assertTrue(LyricsHelper.isWordSynced(LrcRedLyricsProvider.ttmlToLrc(wordTtml)!!))
        val lineTtml =
            """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="0.500" end="3.000">First line</p><p begin="1:02.250" end="1:05.000">Second line</p></div></body></tt>"""
        assertFalse(LyricsHelper.isWordSynced(LrcRedLyricsProvider.ttmlToLrc(lineTtml)!!))
        // YouLyPlus' rich sync: syllable tags inside the line.
        assertTrue(LyricsHelper.isWordSynced("[00:01.000]<00:01.000>Hello <00:01.500>world\n[00:03.000]<00:03.000>again"))
        assertFalse(LyricsHelper.isWordSynced("[00:01.00]Hello world\n[00:03.00]Again"))
        assertFalse(LyricsHelper.isWordSynced("Hello world\nAgain"))
    }

    @Test
    fun `the helper hands the choice to the race with SimpMusic as priority and the word-capable providers`() {
        val helper = src("lyrics/LyricsHelper.kt")
        val search = helper.substringAfter("private suspend fun searchProviders(").substringBefore("suspend fun getAllLyrics(")
        assertTrue(search.contains("priority = LyricsProviderRegistry.leadsWithPriority(providers, index),\n                    wordCapable = provider in wordCapable,\n                    lazy = index >= lazyFromIndex,"))
        assertTrue(search.contains("val picked = LyricsProviderRace.pick(entries, SYNCED_HUNT_MS) { index, providerResult ->"))
        assertEquals(LyricsProviderRegistry.getProviderByName("SimpMusic"), LyricsProviderRegistry.priorityProvider)
        assertEquals(
            listOf("LrcRed", "BetterLyrics", "YouLyPlus", "SimpMusic", "Limusic", "Paxsenix")
                .map { LyricsProviderRegistry.getProviderByName(it) }.toSet(),
            LyricsProviderRegistry.wordCapableProviders,
        )
    }

    @Test
    fun `SimpMusic has priority only while it heads the order`() {
        val simpMusic = requireNotNull(LyricsProviderRegistry.getProviderByName("SimpMusic"))
        val youLyPlus = requireNotNull(LyricsProviderRegistry.getProviderByName("YouLyPlus"))
        // The default order (and any saved order that keeps it first).
        val default = listOf(simpMusic, youLyPlus)
        assertTrue(LyricsProviderRegistry.leadsWithPriority(default, 0))
        assertFalse(LyricsProviderRegistry.leadsWithPriority(default, 1))
        // The user dragged YouLyPlus first: SimpMusic is a normal word-capable backup ranked by position.
        val dragged = listOf(youLyPlus, simpMusic)
        assertFalse(LyricsProviderRegistry.leadsWithPriority(dragged, 0))
        assertFalse(LyricsProviderRegistry.leadsWithPriority(dragged, 1))
        assertTrue(simpMusic in LyricsProviderRegistry.wordCapableProviders)
        // Row 1790: lrc.red right behind a leading SimpMusic keeps priority (awaited); with SimpMusic off it leads alone.
        val lrcRed = requireNotNull(LyricsProviderRegistry.getProviderByName("LrcRed"))
        val chain = listOf(simpMusic, lrcRed, youLyPlus)
        assertTrue(LyricsProviderRegistry.leadsWithPriority(chain, 0))
        assertTrue(LyricsProviderRegistry.leadsWithPriority(chain, 1))
        assertFalse(LyricsProviderRegistry.leadsWithPriority(chain, 2))
        assertTrue(LyricsProviderRegistry.leadsWithPriority(listOf(lrcRed, youLyPlus), 0))
        assertFalse(LyricsProviderRegistry.leadsWithPriority(listOf(youLyPlus, simpMusic, lrcRed), 2))
        assertFalse(LyricsProviderRegistry.leadsWithPriority(listOf(simpMusic, youLyPlus, lrcRed), 2))
        assertFalse(LyricsProviderRegistry.leadsWithPriority(chain, 3))
    }
}
