package iad1tya.echo.music.recognition

import iad1tya.echo.music.recognition.RecognitionSongMatcher.TitleMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-13 (row 1125): «cuando reconoce algunas canciones dice que no las encontró para reproducir; sí reconoce el
 * título pero cuando yo las busco manualmente sí existen». The recognised title/artist must meet the YouTube Music result
 * through accents, punctuation and decorations, and must still never meet another song (rows 312/434).
 */
class RecognitionSongMatcherTest {

    @Test
    fun `accents and inverted punctuation do not block an exact match`() {
        assertEquals(TitleMatch.EXACT, RecognitionSongMatcher.titleMatch("Sumergeme", "Sumérgeme"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Jesus Adrian Romero"), "Jesús Adrián Romero"))
        assertEquals(TitleMatch.EXACT, RecognitionSongMatcher.titleMatch("Que Sera", "¿Qué Será?"))
        assertEquals(TitleMatch.EXACT, RecognitionSongMatcher.titleMatch("Don’t Stop Me Now", "Don't Stop Me Now"))
    }

    @Test
    fun `decorations differing on each side meet at the loose level`() {
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Renuévame (Live)", "Renuévame (En Vivo)"))
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Renuevame", "Renuévame (En Vivo)"))
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Renuevame En Vivo", "Renuévame"))
        assertEquals(
            TitleMatch.LOOSE,
            RecognitionSongMatcher.titleMatch("Bohemian Rhapsody", "Bohemian Rhapsody (Remastered 2011)"),
        )
        assertEquals(
            TitleMatch.LOOSE,
            RecognitionSongMatcher.titleMatch(
                "Jesús Adrián Romero - Sumérgeme (Video Oficial)",
                "Sumérgeme",
                listOf("Jesús Adrián Romero"),
            ),
        )
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Hello (Official Music Video)", "Hello"))
    }

    @Test
    fun `the same decorations on both sides are an exact match, and feat credits are ignored`() {
        assertEquals(TitleMatch.EXACT, RecognitionSongMatcher.titleMatch("Renuevame (En Vivo)", "Renuévame (En Vivo)"))
        assertEquals(TitleMatch.EXACT, RecognitionSongMatcher.titleMatch("Pepas", "Pepas (feat. Someone)"))
        // «- Remastered 2011» and «(Remastered 2011)» are the same words once the punctuation is gone.
        assertEquals(
            TitleMatch.EXACT,
            RecognitionSongMatcher.titleMatch("Bohemian Rhapsody - Remastered 2011", "Bohemian Rhapsody (Remastered 2011)"),
        )
    }

    @Test
    fun `an artist - title video and a decorated dash tail still meet the title`() {
        assertEquals(
            TitleMatch.LOOSE,
            RecognitionSongMatcher.titleMatch("Queen - Bohemian Rhapsody (Official Video)", "Bohemian Rhapsody", listOf("Queen")),
        )
        assertTrue(RecognitionSongMatcher.titleMatch("Renuévame - En Vivo", "Renuévame (En Vivo)") != TitleMatch.NONE)
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Renuévame - En Vivo", "Renuévame"))
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Song A - Live at Wembley", "Song A"))
    }

    @Test
    fun `a title that is a year or a decoration word still meets its decorated version (review 2)`() {
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("1979 (Remastered 2012)", "1979"))
        assertEquals(
            TitleMatch.LOOSE,
            RecognitionSongMatcher.titleMatch("Prince - 1999 (Official Video)", "1999", listOf("Prince")),
        )
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Video (Official Video)", "Video"))
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Live (Remastered)", "Live"))
    }

    @Test
    fun `any dash tail after the title is dropped, not only known decorations (review 2)`() {
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Shallow - From A Star Is Born Soundtrack", "Shallow"))
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Animals - Original Mix", "Animals"))
        assertEquals(TitleMatch.LOOSE, RecognitionSongMatcher.titleMatch("Die For You - Sped Up", "Die For You"))
    }

    @Test
    fun `a decoration on its own is never the title (review 2026-12-13)`() {
        assertEquals(
            TitleMatch.NONE,
            RecognitionSongMatcher.titleMatch("Killer Queen - Remastered 2011", "Bohemian Rhapsody - Remastered 2011", listOf("Queen")),
        )
        assertEquals(
            TitleMatch.NONE,
            RecognitionSongMatcher.titleMatch("El Tóxico - En Vivo", "Siempre Te Voy A Querer - En Vivo"),
        )
        assertEquals(TitleMatch.NONE, RecognitionSongMatcher.titleMatch("Hola - Acústico", "Adiós - Acústico"))
        assertEquals(
            TitleMatch.NONE,
            RecognitionSongMatcher.titleMatch("Song A - Live at Wembley", "Song B - Live at Wembley"),
        )
        assertEquals(TitleMatch.NONE, RecognitionSongMatcher.titleMatch("Video Games - Radio Edit", "Radio"))
        assertEquals(
            TitleMatch.NONE,
            RecognitionSongMatcher.titleMatch("Black Sabbath - Paranoid (Official Video)", "Black Sabbath", listOf("Black Sabbath")),
        )
    }

    @Test
    fun `a different song by the same artist never matches`() {
        // «Ella Baila Sola» CONTAINS «Sola»: containment alone would play the wrong song.
        assertEquals(TitleMatch.NONE, RecognitionSongMatcher.titleMatch("Ella Baila Sola", "Sola"))
        assertEquals(TitleMatch.NONE, RecognitionSongMatcher.titleMatch("Sola", "Ella Baila Sola"))
        assertEquals(TitleMatch.NONE, RecognitionSongMatcher.titleMatch("Sumergeme en tu rio", "Sumérgeme"))
        assertEquals(TitleMatch.NONE, RecognitionSongMatcher.titleMatch("Renuevame", "Sumérgeme"))
    }

    @Test
    fun `the same title by a different artist never agrees on the artist`() {
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Marcos Witt"), "Jesús Adrián Romero"))
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Mariana"), "Ana"))
        assertFalse(RecognitionSongMatcher.artistsAgree(emptyList(), "Queen"))
    }

    @Test
    fun `a piece of a group name never matches another artist (review 2026-12-13)`() {
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Jesse McCartney"), "Jesse & Joy"))
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Joy Huerta"), "Jesse & Joy"))
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Rage Against The Machine"), "Florence + The Machine"))
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Paul Simon"), "Simon & Garfunkel"))
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Rare Earth"), "Earth, Wind & Fire"))
        assertFalse(RecognitionSongMatcher.artistsAgree(listOf("Sons of the East"), "Mumford & Sons"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Earth, Wind & Fire"), "Earth, Wind & Fire"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Florence + The Machine"), "Florence & The Machine"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Simon & Garfunkel"), "Simon and Garfunkel"))
    }

    @Test
    fun `credits with several artists agree on the main one`() {
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("J Balvin"), "Bad Bunny & J Balvin"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Bad Bunny", "J Balvin"), "Bad Bunny"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Wisin & Yandel"), "Wisin y Yandel"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("MTZ Manuel Turizo"), "Manuel Turizo"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Manuel Turizo"), "MTZ Manuel Turizo"))
        assertTrue(RecognitionSongMatcher.artistsAgree(listOf("Queen"), "Queen"))
    }

    @Test
    fun `the plainer search query drops decorations and credits but keeps the text`() {
        assertEquals("Renuévame", RecognitionSongMatcher.cleanTitleForSearch("Renuévame (En Vivo)"))
        assertEquals("Pepas", RecognitionSongMatcher.cleanTitleForSearch("Pepas feat. Someone"))
        assertEquals("¿Qué Será?", RecognitionSongMatcher.cleanTitleForSearch("¿Qué Será?"))
    }
}
