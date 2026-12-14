package iad1tya.echo.music.ui.component

import iad1tya.echo.music.lyrics.WordTimestamp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1195 (owner 2026-12-13): «que actúe como actúa SimpMusic cuando pone las letras llenándose letra por letra… así
 * tal cual como lo hace SimpMusic». The «SimpMusic» lyrics style: SimpMusic's letter rule, real word timings only (row 7), and
 * the position read in draw from the one lyrics clock (rule 7).
 */
class SimpMusicLyricsStyleTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    private fun res(path: String) = File(root, "app/src/main/res/$path").readText()

    @Test
    fun `a word ends at its own end, else at the next word, else half a second later`() {
        val words = simpMusicWords(
            listOf(
                WordTimestamp("Never", 10.0, 10.5),
                WordTimestamp("gonna", 10.5, 10.5),
                WordTimestamp("give", 11.2, 11.2),
            ),
        )
        assertEquals(SimpMusicWord("Never", 10_000, 10_500), words[0])
        assertEquals("no own end: up to the next word", SimpMusicWord("gonna", 10_500, 11_200), words[1])
        assertEquals("last word, no end", 11_200L + SIMPMUSIC_FALLBACK_WORD_MS, words[2].endMs)
    }

    @Test
    fun `the progress is linear in time and clamped`() {
        val word = SimpMusicWord("hola", 1_000, 2_000)
        assertEquals(0f, simpMusicWordProgress(500, word), 0f)
        assertEquals(0f, simpMusicWordProgress(1_000, word), 0f)
        assertEquals(0.25f, simpMusicWordProgress(1_250, word), 1e-6f)
        assertEquals(1f, simpMusicWordProgress(2_000, word), 0f)
        assertEquals(1f, simpMusicWordProgress(9_000, word), 0f)
    }

    @Test
    fun `letters fill one by one, SimpMusic's even split`() {
        // 4 letters at 60 %: two lit, the third 40 % of the way from pending to lit.
        assertEquals(2.4f, simpMusicLitLetters(0.6f, 4), 1e-5f)
        assertEquals(0f, simpMusicLitLetters(-1f, 4), 0f)
        assertEquals(4f, simpMusicLitLetters(1f, 4), 0f)
        assertEquals(0f, simpMusicLitLetters(0.5f, 0), 0f)
    }

    @Test
    fun `a letter is what the eye counts - an emoji or an accented letter is one`() {
        assertEquals(listOf(0, 1, 2, 3, 4), simpMusicLetterBounds("hola").toList())
        // "😀" is two chars (a surrogate pair) but one letter.
        assertEquals(listOf(0, 2, 3), simpMusicLetterBounds("\uD83D\uDE00a").toList())
        // "é" written as e + combining acute: one letter.
        assertEquals(listOf(0, 2), simpMusicLetterBounds("e\u0301").toList())
        assertEquals(listOf(0), simpMusicLetterBounds("").toList())
    }

    @Test
    fun `a right-to-left line is recognised from its first strong letter`() {
        assertTrue(simpMusicLineIsRtl("\u0633\u0644\u0627\u0645 world")) // Arabic first
        assertTrue(simpMusicLineIsRtl("\u05E9\u05DC\u05D5\u05DD")) // Hebrew
        assertFalse(simpMusicLineIsRtl("hello \u0633\u0644\u0627\u0645"))
        assertFalse(simpMusicLineIsRtl(""))
        val style = main("ui/component/SimpMusicLyrics.kt")
        assertTrue(style.contains("CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {"))
    }

    @Test
    fun `a word that wraps fills in the letters' order, line by line`() {
        val style = main("ui/component/SimpMusicLyrics.kt")
        assertTrue(style.contains("line < reachingLine -> drawText(layout, color = lit)"))
        assertTrue(style.contains("line > reachingLine -> drawText(layout, color = pending)"))
        assertTrue(style.contains("val letters = bounds.size - 1"))
    }

    @Test
    fun `the style is offered in Ajustes and in the search, in English and Spanish`() {
        assertTrue(main("constants/PreferenceKeys.kt").contains("    METRO_LYRICS,\n    // Owner 2026-12-13 (registry row 1195)"))
        val settings = main("ui/screens/settings/AppearanceSettings.kt")
        assertEquals("the dialog and the row", 2, Regex("""LyricsAnimationStyle\.SIMPMUSIC -> stringResource\(R\.string\.lyrics_animation_simpmusic\)""").findAll(settings).count())
        assertTrue(main("ui/screens/settings/SearchableSettings.kt").contains("R.string.lyrics_animation_simpmusic"))
        assertTrue(res("values/echo_strings.xml").contains("name=\"lyrics_animation_simpmusic\""))
        assertTrue(res("values-es/echo_strings.xml").contains("<string name=\"lyrics_animation_simpmusic\">SimpMusic (letra por letra)</string>"))
    }

    @Test
    fun `the branch comes before the per-frame read and hands the clock over as a lambda`() {
        val lyrics = main("ui/component/Lyrics.kt")
        val branch = lyrics.indexOf("if (effectiveAnimationStyle == LyricsAnimationStyle.SIMPMUSIC) {")
        assertTrue(branch > 0)
        assertTrue("decided before the live position is read", branch < lyrics.indexOf("currentPlaybackPosition + lyricsOffset\n"))
        val body = lyrics.substring(branch).substringBefore("return@itemsIndexed")
        assertTrue(body.contains("playheadMs = { currentPlaybackPosition + lyricsOffset },"))
        assertFalse("no per-frame value in composition", body.contains("effectivePlaybackPosition"))
        // Performance mode and a hot device still fall back to the lightest style, this one included.
        assertTrue(lyrics.contains("val effectiveAnimationStyle = if (perfOn || deviceThrottle) LyricsAnimationStyle.NONE else lyricsAnimationStyle"))
    }

    @Test
    fun `no second clock, the position is read while drawing, and no timing is made up`() {
        val style = main("ui/component/SimpMusicLyrics.kt")
        assertFalse(style.contains("withFrame"))
        assertFalse(style.contains("LaunchedEffect"))
        assertFalse(style.contains("delay("))
        assertEquals("one read of the clock", 1, Regex("""playheadMs\(\)""").findAll(style).count())
        val sung = style.substringAfter("if (timedWords != null && isActive && isSynced) {").substringBefore("} else {")
        assertTrue("read inside the word's draw lambda", sung.contains("SimpMusicWordText(word.text, style, measurer) { layout ->\n                            val progress = simpMusicWordProgress(playheadMs(), word)"))
        assertTrue(style.contains("Modifier.drawBehind { measured[0]?.let { draw(it) } }"))
        // Row 7: word timings come from the source only; a line without them lights up whole.
        assertTrue(style.contains("entry.words?.takeIf { it.isNotEmpty() && !iad1tya.echo.music.lyrics.LyricsUtils.isHindi(entry.text) }"))
        assertTrue(style.contains("drawText(layout, color = lerp(dimColor, litColor, lineFill.value))"))
    }

    @Test
    fun `the source is credited`() {
        assertTrue(main("ui/component/SimpMusicLyrics.kt").contains("Adapted from maxrave-dev/SimpMusic@0659635 (GPL-3.0)"))
        assertTrue(File(root, "THIRD-PARTY-NOTICES.md").readText().contains("app/src/main/kotlin/com/music/echo/ui/component/SimpMusicLyrics.kt"))
    }
}
