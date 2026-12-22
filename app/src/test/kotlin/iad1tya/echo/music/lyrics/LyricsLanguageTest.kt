package iad1tya.echo.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner (2026-12-22): lyrics in any language are translated to Spanish, not only the English ones. The automatic translation
 * skips a lyric that is already in Spanish; the old check counted «de», «que», «me», «no»… and took Portuguese, French or
 * Catalan songs for Spanish. The verses below are written for this test.
 */
class LyricsLanguageTest {
    private fun spanish(text: String) = lyricsLookSpanish(text.lines())

    @Test
    fun `songs in the languages closest to Spanish are translated`() {
        val foreign = mapOf(
            "Portuguese" to "Eu te espero na janela\nE a noite não me diz nada\nVocê é a minha vida\nMas o amor foi embora de mim",
            "Galician" to "A noite chega de vagar\nE eu non sei que facer\nO teu amor é o mar\nQue non me deixa durmir",
            "Catalan" to "La nit és llarga i no hi ets\nEl teu amor em fa por\nNo sé què dir de la vida\nQuan tot el que vull ets tu",
            "French" to "Je ne sais pas que faire de la nuit\nTu me parles et je me tais\nLa vie est un long chemin\nOn se perd et on revient",
            "Italian" to "La notte non mi parla di te\nE la vita se ne va con me\nTu sei un amore che non so dire\nMa io ti aspetto qui",
            "Romanian" to "Noaptea nu mai vine la mine\nȘi inima mea te cheamă\nTot ce am este un vis\nCând tu ești departe de mine",
        )
        foreign.forEach { (language, text) -> assertFalse(language, spanish(text)) }
    }

    @Test
    fun `songs in other languages and alphabets are translated, also with a hook of shared words`() {
        assertFalse(spanish("I don't know what to say to you\nAll the night is in my heart\nNo no no, come to me"))
        assertFalse(spanish("Ich weiß nicht was ich sagen soll\nDie Nacht ist lang und kalt\nKomm zu mir zurück"))
        assertFalse(spanish("오늘 밤 너를 기다려\nno no no me me\n별이 지는 하늘 아래"))
        assertFalse(spanish("今夜もあなたを待っている\nno no me no me no no\n星が落ちる空の下"))
        assertFalse(spanish("Я жду тебя у окна\nИ ночь ничего не говорит\nno me no me"))
        assertFalse(spanish("أنتظرك عند النافذة\nوالليل لا يقول شيئا\nيا حبيبي يا نور عيني"))
    }

    @Test
    fun `a song already in Spanish is still left alone`() {
        listOf(
            "Te espero en la ventana\nY la noche no me dice nada\nTú eres toda mi vida\nPero el amor se fue de aquí",
            "Baby, yo voy pa' la calle\nTo' el mundo sabe que eres mía\nNa' de na', to' la noche\nOh, oh, oh, dale mami",
            "La la la la la la\nNa na na na na na\nMi corazón te llama\nNa na na na na na\nVuelve ya conmigo",
            "Grande es tu nombre, Señor\nDigno de gloria y honor\nTe cantamos con el corazón",
            "Yo quiero estar contigo toda la noche\nBaby I want you tonight\nNo me digas que no\nCome with me my love\nVamos a bailar",
        ).forEach { assertTrue(it, spanish(it)) }
    }

    @Test
    fun `too few words to tell is translated, as before`() {
        assertFalse(spanish("Te quiero\nmi amor"))
        assertFalse(lyricsLookSpanish(emptyList()))
    }

    @Test
    fun `the automatic translation asks this check and no other word list`() {
        val source = File("src/main/kotlin/com/music/echo/ui/component/Lyrics.kt").readText()
        assertEquals(1, Regex("""\blyricsLookSpanish\(""").findAll(source).count())
        assertTrue(source.contains("            lyricsLookSpanish(lines.map { it.text })\n"))
    }
}
