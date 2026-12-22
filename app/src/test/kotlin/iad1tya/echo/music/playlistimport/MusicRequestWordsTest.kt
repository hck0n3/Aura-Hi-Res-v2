package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-18 («quiero la mejor experiencia en esa sección»): the request is read the way people write it. */
class MusicRequestWordsTest {

    private fun n(s: String) = MusicRequestWords.normalize(s, currentYear = 2026)

    @Test
    fun `chat abbreviations become words`() {
        assertEquals("salsa que no sea en vivo", n("salsa q no sea en vivo"))
        assertEquals("algo para bailar", n("algo pa bailar"))
        assertEquals("salsa porque estoy feliz", n("salsa xq estoy feliz"))
        assertEquals("k-pop", n("k-pop"))
        // Names and «k pop» stay as written.
        assertEquals("pon k pop", n("pon k pop"))
        assertEquals("Pa Salieu", n("Pa Salieu"))
        assertEquals("K. Michelle", n("K. Michelle"))
        assertEquals(setOf("kpop"), MusicRequestIntent.parse(n("pon k pop")).styles)
    }

    @Test
    fun `a quantity in words is a number only before a length or a count`() {
        assertEquals("1 hora de salsa", n("una hora de salsa"))
        assertEquals("30 minutos de bachata", n("media hora de bachata"))
        assertEquals("90 minutos de rock", n("hora y media de rock"))
        assertEquals("20 canciones de merengue", n("veinte canciones de merengue"))
        assertEquals("35 canciones de salsa", n("treinta y cinco canciones de salsa"))
        assertEquals("pon una canción de Maná", n("pon una canción de Maná"))
        assertEquals("Dos Oruguitas", n("Dos Oruguitas"))
        assertEquals("Una Lady Como Tú", n("Una Lady Como Tú"))
    }

    @Test
    fun `this year and last year are years`() {
        assertEquals("lo nuevo de 2026", n("lo nuevo de este año"))
        assertEquals("reggaeton de 2025", n("reggaeton del año pasado"))
    }

    @Test
    fun `the intent reads them, old after a style, and nothing loose is left in the search`() {
        assertEquals(20, MusicRequestIntent.parse(n("una hora de salsa romántica")).count)
        assertEquals(MusicRequestIntent.Era.OLD, MusicRequestIntent.parse("bachata vieja").era)
        assertEquals("corridos tumbados", MusicRequestIntent.parse("corridos tumbados pero nada de Peso Pluma").cleanPrompt)
        assertEquals("pon salsa", MusicRequestIntent.parse("quítale el reggaeton y pon salsa").cleanPrompt)
        assertEquals(MusicRequestLive.Pref.NO_LIVE, MusicRequestLive.preference("regueton sin vivos"))
        assertEquals(null, MusicRequestIntent.parse("salsa sin bachata vieja").era)
        // A title that opens or ends with a small word is searched whole when nothing was taken out.
        for (t in listOf("Con Calma", "With or Without You", "De Música Ligera", "Y Cómo Es Él", "Ni Tú Ni Nadie", "Dime Por Qué")) {
            assertEquals(t, MusicRequestIntent.parse(t).cleanPrompt)
        }
    }

    @Test
    fun `the request screen normalizes what was typed and says what it understood`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        val vm = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/MusicRequestViewModel.kt").readText()
        // Row 2056: what is sent is what was typed, or — only for a follow-up under a result («más movida») — that follow-up read
        // with the request on screen; it is normalized and kept in the history the same way.
        assertTrue(vm.contains("val said = typed.trim()") && vm.contains("val asked = refined?.prompt ?: said"))
        assertTrue(vm.contains("val prompt = iad1tya.echo.music.playlistimport.MusicRequestWords.normalize(asked)"))
        assertTrue(vm.contains("MusicRequestHistory.record(asked)"))
        assertTrue(vm.contains("understood = iad1tya.echo.music.playlistimport.MusicRequestUnderstood.of("))
        for (ui in listOf("ui/newui/AuraMusicRequest.kt", "ui/newui/AuraMusicRequestPortada.kt", "ui/tv/TvMusicRequest.kt")) {
            assertTrue(ui, File(root, "app/src/main/kotlin/com/music/echo/$ui").readText().contains("musicRequestUnderstoodLine(last.understood)"))
        }
    }

    @Test
    fun `understood keeps only what a reader took`() {
        val asked = "salsa de los 80 sin Marc Anthony"
        val u = MusicRequestUnderstood.of(MusicRequestIntent.parse(asked), MusicRequestLive.Pref.NO_LIVE, prompt = asked)
        assertEquals(listOf("Salsa"), u.styles)
        assertEquals(listOf("Marc Anthony"), u.excluded)
        assertEquals(1980..1989, u.years)
        assertTrue(MusicRequestUnderstood.of(MusicRequestIntent.parse("algo para el carro"), null).isEmpty)
        assertEquals("1980–1989", MusicRequestUnderstood.years(1980..1989))
    }
}
