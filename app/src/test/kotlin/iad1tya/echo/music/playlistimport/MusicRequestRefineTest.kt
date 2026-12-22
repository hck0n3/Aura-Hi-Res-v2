package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner 2026-12-22 («ve que les puedes mejorar todo lo que le pedí sin placebos y sin dañar lo que tenemos»), after the comparison with
 * Spotify, Apple Music and YouTube Music: adjust the list on screen without starting again («más movida», «quita las lentas», «sin
 * reggaetón», «más de este artista») and say why each song is there. Each follow-up must reach what the readers enforce (a mood that
 * picks the lists, an exclusion, years, a language), never only a word in the title.
 */
class MusicRequestRefineTest {

    private fun refine(previous: String, typed: String, artist: String? = "Marc Anthony") =
        MusicRequestRefine.combine(previous, typed, artist)?.prompt

    private fun intent(prompt: String) = MusicRequestIntent.parse(prompt, 2026)

    @Test
    fun `more energy or less is the request with the other mood, and the opposite mood is taken out`() {
        assertEquals("salsa movida", refine("salsa", "Más movida"))
        assertEquals("salsa movida", refine("salsa", "quita las lentas"))
        assertEquals("salsa movida", refine("salsa", "pero más movida"))
        // The request's own moment goes: the new mood replaces it («para bailar» and «tranquila» together would let either through).
        assertEquals("salsa movida", refine("salsa romántica tranquila", "más movida"))
        assertEquals("salsa tranquila", refine("salsa para bailar", "más tranquila"))
        assertEquals("salsa tranquila", refine("salsa movida", "Más tranquila"))
        assertEquals("salsa tranquila", refine("salsa", "algo más tranquilo"))
        assertEquals("rock movida", refine("rock", "More upbeat"))
        assertEquals("rock tranquila", refine("rock", "More chill"))
        // The mood really changes what is searched: the lists that prove the moment lead (searchFallbackPlaylist).
        assertTrue("bailar" in MusicRequestMoods.momentWords("salsa movida") || "fiesta" in MusicRequestMoods.momentWords("salsa movida"))
        assertTrue(MusicRequestMoods.momentWords("salsa tranquila").isNotEmpty())
        assertEquals(setOf("salsa"), intent("salsa movida").styles)
        // Never a mood that changes nothing: one artist (its catalogue plays), no style (a moment alone), a country or sub-style
        // beside the style (its lists lead): then it is a request of its own.
        assertNull(MusicRequestRefine.combine("Marc Anthony", "más movida", null, oneArtist = true))
        assertNull(refine("Para dormir", "más movida"))
        assertNull(refine("salsa colombiana", "más movida"))
        assertFalse(MusicRequestRefine.offersMood("Marc Anthony", oneArtist = true))
        assertFalse(MusicRequestRefine.offersMood("Para estudiar", oneArtist = false))
        assertTrue(MusicRequestRefine.offersMood("salsa", oneArtist = false))
    }

    @Test
    fun `exclusions, years, language and hits reach the readers`() {
        assertEquals("merengue, sin Juan Luis Guerra", refine("merengue", "nada de Juan Luis Guerra"))
        assertEquals(listOf("juan luis guerra"), intent("merengue, sin Juan Luis Guerra").excludedTerms)
        assertEquals(setOf("reggaeton"), intent(refine("bachata", "nada de reggaetón")!!).excludedStyles)
        assertEquals(MusicRequestIntent.Era.OLD, intent(refine("rock", "más viejitas")!!).era)
        assertEquals(MusicRequestIntent.Era.NEW, intent(refine("salsa viejitas", "más nuevas")!!).era)
        assertEquals("salsa nuevas", refine("salsa viejitas", "más nuevas"))
        assertTrue(intent(refine("cumbia", "Más conocidas")!!).best)
        assertEquals("es", intent(refine("salsa", "solo en español")!!).language)
        assertEquals("en", intent(refine("pop", "en inglés")!!).language)
        assertEquals(1980, intent(refine("salsa", "de los 80")!!).eraRange?.from)
        assertEquals(1990, intent(refine("salsa", "más de los 90")!!).eraRange?.from)
    }

    @Test
    fun `an adjustment after an exclusion is not read as part of what is excluded`() {
        // Review 2026-12-22: «merengue, sin Juan Luis Guerra nuevas» excluded «juan luis guerra nuevas» and lost the era.
        val newer = refine(refine("merengue", "nada de Juan Luis Guerra")!!, "Más nuevas")!!
        assertEquals(listOf("juan luis guerra"), intent(newer).excludedTerms)
        assertEquals(MusicRequestIntent.Era.NEW, intent(newer).era)
        val eighties = intent(refine("salsa sin reggaetón", "de los 80")!!)
        assertEquals(setOf("reggaeton"), eighties.excludedStyles)
        assertEquals(1980, eighties.eraRange?.from)
        val hits = intent(refine("salsa, sin reggaetón", "más conocidas")!!)
        assertEquals(setOf("reggaeton"), hits.excludedStyles)
        assertTrue(hits.best)
        val upbeat = refine("salsa, sin Marc Anthony", "más movida")!!
        assertEquals(listOf("marc anthony"), intent(upbeat).excludedTerms)
        assertTrue(MusicRequestMoods.momentWords(intent(upbeat).cleanPrompt).isNotEmpty())
    }

    @Test
    fun `the artist playing, another artist, the same request again`() {
        assertEquals("Marc Anthony", refine("salsa", "más de este artista"))
        assertEquals("Marc Anthony", refine("salsa", "Más de Marc Anthony"))
        assertEquals("Marc Anthony", refine("salsa", "More by Marc Anthony"))
        assertEquals("Jesse & Joy", refine("salsa", "Más de Jesse & Joy"))
        assertEquals("Earth, Wind & Fire", refine("salsa", "More by Earth, Wind & Fire"))
        assertEquals("Ha*Ash", refine("salsa", "Más de Ha*Ash"))
        assertNull("no song playing: nothing to name", refine("salsa", "más de este artista", artist = null))
        assertEquals("parecida a Marc Anthony", refine("salsa", "parecidas a esta"))
        assertEquals("salsa", refine("salsa", "otra tanda"))
        // The same adjustment twice is not said twice, also when it ends the request.
        assertEquals("cumbia mas conocidas", refine("cumbia mas conocidas", "Más conocidas"))
        assertEquals("salsa nuevas", refine("salsa nuevas", "más nuevas"))
        // One joiner only: the names that start with one keep it.
        assertEquals("De La Ghetto", refine("salsa", "Más de De La Ghetto"))
        assertEquals("salsa, sin Los Bukis", refine("salsa", "nada de Los Bukis"))
    }

    @Test
    fun `anything else is a new request`() {
        assertNull(refine("salsa", "pon reggaetón"))
        assertNull(refine("salsa", "Marc Anthony"))
        assertNull(refine("salsa", "Algo parecido a Marc Anthony"))
        assertNull(refine("salsa", "Para estudiar"))
        assertNull("a song title is not an exclusion", refine("salsa", "No te vayas"))
        // Song titles and requests of their own, not «the same again» or an adjustment.
        for (typed in listOf("Otra Vez", "Otra", "Éxitos", "años 80", "del 2000")) assertNull(typed, refine("salsa", typed))
        assertEquals("salsa del 2000", refine("salsa", "que sean del 2000"))
        assertEquals(2000, intent("salsa del 2000").year)
        // «sin» / «without» open names: only a style is taken out with them (MusicRequestIntent's GUARDED_NEGATIONS, row 1698).
        for (name in listOf("Sin Bandera", "Sin Pijama", "Sin Ti", "Without Me", "Without You", "Sin Miedo")) assertNull(name, refine("salsa", name))
        assertEquals("bachata, sin reggaetón", refine("bachata", "sin reggaetón"))
        assertEquals("salsa, sin Marc Anthony", refine("salsa", "quita a Marc Anthony"))
        assertNull("the same request again is the filter change's, not a follow-up", refine("salsa movida", "salsa movida"))
        assertNull("nothing on screen", MusicRequestRefine.combine(null, "más movida", "Marc Anthony"))
    }

    @Test
    fun `the reason of each song is only what is known`() {
        fun song(id: String) = MediaMetadata(id = id, title = "t$id", artists = listOf(MediaMetadata.Artist(id = null, name = "A")), duration = 180)
        val songs = listOf(song("p"), song("k"), song("n"))
        val reasons = MusicRequestReason.of(songs, { it.id == "p" }, { it.id != "n" }, oneArtist = false)
        assertEquals(MusicRequestReason.PLAYED, reasons["p"])
        assertEquals(MusicRequestReason.KNOWN_ARTIST, reasons["k"])
        assertEquals(MusicRequestReason.NEW_TO_YOU, reasons["n"])
        // One artist: «an artist you play» says nothing there.
        assertEquals(MusicRequestReason.NEW_TO_YOU, MusicRequestReason.of(songs, { false }, { true }, oneArtist = true)["k"])
        // Without the taste profile only «you have played it» is known: «new to you» would be a guess.
        val blind = MusicRequestReason.of(songs, { it.id == "p" }, { false }, oneArtist = false, knowsArtists = false)
        assertEquals(mapOf("p" to MusicRequestReason.PLAYED), blind)
    }

    @Test
    fun `a follow-up adjusts the list on screen, the song playing goes on, and every screen offers it`() {
        val vm = File("src/main/kotlin/com/music/echo/viewmodels/MusicRequestViewModel.kt").readText()
        assertTrue(vm.contains("previous?.typed, said, playingArtist, oneArtist = previous?.oneArtist == true,"))
        assertTrue(vm.contains("val replaces = previous?.takeIf { refined != null || (it.typed == asked && it.chip != focus) }?.contextId"))
        assertTrue(vm.contains("val prompt = iad1tya.echo.music.playlistimport.MusicRequestWords.normalize(asked)"))
        assertTrue(vm.contains("MusicRequestHistory.record(asked)"))
        assertTrue(vm.contains("typed = asked, said = said,"))
        // A reason only from what could be read: a failed read of what was played says none.
        assertTrue(vm.contains("reasons = if (reasonsKnown) iad1tya.echo.music.playlistimport.MusicRequestReason.of(firstSongs, isPlayed, isFamiliar, oneArtist, knowsArtists = taste != null) else emptyMap(),"))
        assertTrue(vm.contains("val reasonsKnown = playedRead != null && keysRead != null"))
        assertTrue(vm.contains("reasonsKnown = reasonsKnown,"))
        assertTrue(vm.contains("reasons = if (!current.reasonsKnown) current.reasons else current.reasons +"))
        assertTrue(vm.contains("reasons = if (!l.reasonsKnown) l.reasons else l.reasons + iad1tya.echo.music.playlistimport.MusicRequestReason.of("))
        // The two reads run beside the taste profile's, before the network starts.
        assertTrue(vm.indexOf("val playedIdsJob = async {") in 0 until vm.indexOf("val taste = tasteJob.await()"))
        val sheet = File("src/main/kotlin/com/music/echo/ui/newui/AuraMusicRequest.kt").readText()
        assertTrue(sheet.contains("LaunchedEffect(playing) { viewModel.playingArtist = playing?.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() } }"))
        assertTrue(sheet.contains("field.trim() == it.said"))
        // A follow-up tapped while the second option plays keeps its song too.
        assertTrue(iad1tya.echo.music.ui.newui.musicRequestPlaysList("MR:1", "MR:1:alt"))
        assertFalse(iad1tya.echo.music.ui.newui.musicRequestPlaysList("MR:1", "AL:x"))
        assertTrue(sheet.contains("MusicRequestRefine.offersMood(last.typed, last.oneArtist)"))
        val portada = File("src/main/kotlin/com/music/echo/ui/newui/AuraMusicRequestPortada.kt").readText()
        val tv = File("src/main/kotlin/com/music/echo/ui/tv/TvMusicRequest.kt").readText()
        for (s in listOf(sheet, portada, tv)) {
            assertTrue(s.contains("musicRequestRefinements(currentArtist, last).forEach { refinement ->"))
            assertTrue(s.contains("reason = last.reasons[song.id]"))
        }
        assertTrue(sheet.contains("text = musicRequestArtistLine(song, reason),"))
        assertTrue(tv.contains("text = iad1tya.echo.music.ui.newui.musicRequestArtistLine(song, reason),"))
        assertFalse(vm.contains("val playedIds: Set<String> = if (focus == MusicRequestFocus.All) emptySet()"))
    }

    @Test
    fun `every offered follow-up is one the reader takes, in both languages`() {
        val es = File("src/main/res/values-es/echo_strings.xml").readText()
        val en = File("src/main/res/values/echo_strings.xml").readText()
        fun text(xml: String, name: String) = Regex("<string name=\"$name\">([^<]*)</string>").find(xml)!!.groupValues[1]
        for (xml in listOf(es, en)) {
            for (name in listOf("music_request_refine_upbeat", "music_request_refine_calm", "music_request_refine_hits", "music_request_refine_newer")) {
                assertTrue(name, MusicRequestRefine.combine("salsa", text(xml, name), null) != null)
            }
            val artist = text(xml, "music_request_refine_artist").replace("%1\$s", "Marc Anthony")
            assertEquals("Marc Anthony", MusicRequestRefine.combine("salsa", artist, null)?.prompt)
        }
    }
}
