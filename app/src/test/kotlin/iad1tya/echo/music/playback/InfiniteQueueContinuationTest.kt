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
        val search = engine.lastIndexOf("appended = tryContinuationSearch()")
        assertTrue("the continuation search runs", search > 0)
        // Owner 2026-12-02 («rap cristiano y me puso salsa… primero el algoritmo de mi cola, luego YouTube»): the style-keeping
        // search and YouTube's radio come BEFORE the levels that drop the style (2) and its family (3).
        val relaxed = engine.indexOf("            relaxLevel = 2\n            appended = trySources()")
        assertTrue("the relaxed levels are still there, last", relaxed > 0)
        assertTrue("before the relaxed levels", search < relaxed)
        assertTrue("and before the end-of-queue notice", search < engine.indexOf("R.string.smart_queue_no_new_songs"))
        // every filter first, then the language and faith only — never the artist
        assertTrue(engine.contains("val levels = if (exactStyle.continuationLevel == 1) intArrayOf(1) else intArrayOf(0, 1)"))
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        val query = gate.substringAfter("internal fun MusicService.continuationQuery(): String? {").substringBefore("\n}\n")
        assertTrue(query.contains("StyleContinuity.searchQuery(style, language, christian)"))
        assertTrue(query.contains("st.lockedEra"))
        // its own cursor: the style fill and the continuation search never reset each other
        assertTrue(gate.contains("styleFillPage(query, exactStyle.continuationFill)"))
    }

    /** Owner 2026-12-02: «cuando ya la cola no encuentre nada, que siga con el algoritmo que genera YouTube». */
    @Test
    fun youtubesOwnAutoplayIsTheLastSourceBeforeTheQueueEnds() {
        val engine = File("src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        val autoplay = engine.lastIndexOf("appended = tryYouTubeAutoplay()")
        assertTrue(autoplay > engine.lastIndexOf("appended = tryContinuationSearch()"))
        assertTrue("YouTube before the levels that drop the style", autoplay < engine.indexOf("            relaxLevel = 2\n            appended = trySources()"))
        assertTrue(autoplay < engine.indexOf("R.string.smart_queue_no_new_songs"))
        val body = engine.substringAfter("suspend fun tryYouTubeAutoplay(): Boolean = runCatching {").substringBefore("radioSourceFailed(\"youtube autoplay\"")
        // the song playing NOW, YouTube's own picks (our style gate stands down), still never a repeat (appendSeed)
        assertTrue(body.contains("val seed = seedVideoId"))
        assertTrue(body.contains("contextSteerActive = !gateOff"))
        assertTrue(body.contains("appendSeed(items)"))
        assertTrue("YouTube keeps paginating it", body.contains("currentQueue = radioQueue"))
        // review: in a Christian context the faith stays a gate even here (row 503); elsewhere the gate's last level goes first
        // first through every style filter, then YouTube's picks — never without the faith in a Christian queue
        assertTrue(body.contains("val gateOff = pass == 1 && !keepFaith"))
        assertTrue(body.contains("relaxLevel = if (pass == 0) 1 else 3"))
        // Owner 2026-12-02: «obviamente lo de YouTube como último recurso no tiene que repetir ninguna de las canciones que ya han
        // pasado». The first batch goes through appendSeed (orderedByTaste strictNoRepeat = true); the pages YouTube adds later are
        // an automaticRadio queue, which MusicService's pagination also treats as strict no-repeat.
        assertTrue(body.contains("YouTubeQueue(endpoint = WatchEndpoint(videoId = seed), automaticRadio = true)"))
        val service = File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("(currentQueue as? YouTubeQueue)?.automaticRadio == true ||"))
        assertTrue(service.contains("strictNoRepeat = filterAutoNonMusic || styleGateQueue,"))
    }

    @Test
    fun theLastSourcesKeepTheUsersFiltersAndStopForANewQueue() {
        val engine = File("src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        assertTrue(engine.contains("continuationSearchPage(query).withUserFilters()"))
        assertTrue(engine.contains("next.filter { it.mediaId != seed }.withUserFilters()"))
        assertTrue(engine.contains("RequestArtistTargets.get(originContextId) == null"))
        // row 656 / rule 7: once they fed the queue they go first, not after the whole cascade every time
        assertTrue(engine.contains("if (exactStyle.fallbackLanded && !artistLockExhausted) {"))
        assertTrue(Regex("""if \(queueGeneration != seedGeneration\) return""").findAll(engine).count() >= 2)
    }
}
