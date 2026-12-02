package iad1tya.echo.music.playback

import iad1tya.echo.music.playlistimport.MusicRequestEra
import iad1tya.echo.music.reco.TitleLanguage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-02: «la cola infinita no es infinita… la tercera vez no generó una nueva cola… tiene que continuar después de que no
 * encuentre nada con el mismo género, año, religión y estilo», not necessarily with the same artist.
 */
class InfiniteQueueContinuationTest {

    @Test
    fun theDecadeIsSaidTheWayPlaylistsSayIt() {
        assertEquals("años 80", continuationEraWords(MusicRequestEra.Range(1976, 1994), TitleLanguage.ES))
        assertEquals("años 2000", continuationEraWords(MusicRequestEra.Range(1997, 2013), TitleLanguage.ES))
        assertEquals("90s", continuationEraWords(MusicRequestEra.Range(1987, 2003), TitleLanguage.EN))
    }

    @Test
    fun withNoStyleTheLanguagesHitsAreAskedFor() {
        assertEquals("éxitos en español", continuationHitsQuery(TitleLanguage.ES))
        assertNull(continuationHitsQuery(null))
    }

    @Test
    fun theEngineSearchesByWhatTheQueueFollowsBeforeItEnds() {
        val engine = File("src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        val search = engine.indexOf("appended = tryContinuationSearch()")
        assertTrue("the continuation search runs", search > 0)
        assertTrue("after the relaxed levels", search > engine.indexOf("relaxLevel = 3\n"))
        assertTrue("and before the end-of-queue notice", search < engine.indexOf("R.string.smart_queue_no_new_songs"))
        // every filter first, then the language and faith only — never the artist
        assertTrue(engine.contains("for (level in intArrayOf(0, 2)) {"))
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        val query = gate.substringAfter("internal fun MusicService.continuationQuery(): String? {").substringBefore("\n}\n")
        assertTrue(query.contains("StyleContinuity.searchQuery(style, language, christian)"))
        assertTrue(query.contains("st.lockedEra"))
        // its own cursor: the style fill and the continuation search never reset each other
        assertTrue(gate.contains("styleFillPage(query, exactStyle.continuationFill)"))
    }
}
