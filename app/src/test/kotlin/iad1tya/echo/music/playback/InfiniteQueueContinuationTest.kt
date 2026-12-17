package iad1tya.echo.music.playback

import iad1tya.echo.music.playlistimport.MusicRequestEra
import iad1tya.echo.music.reco.TitleLanguage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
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
    fun withNoStyleTheFamilyIsAskedForAndNeverABareGenericSearch() {
        assertEquals("música urbana cristiana", familyQuery(setOf("urbano"), TitleLanguage.ES, christian = true))
        assertEquals("rock en español", familyQuery(setOf("rock"), TitleLanguage.ES, christian = false))
        assertEquals("christian hip hop", familyQuery(setOf("urbano"), TitleLanguage.EN, christian = true))
        assertNull("two families: no single genre to ask for", familyQuery(setOf("urbano", "rock"), TitleLanguage.ES, christian = true))
        assertNull("English words never asked in another language", familyQuery(setOf("rock"), TitleLanguage.PT, christian = false))
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        val query = gate.substringAfter("internal fun MusicService.continuationQuery(): String? {").substringBefore("\n}\n")
        assertTrue(query.contains("?: familyQuery(st.laneFamilies, language, christian)\n        ?: return null"))
        assertTrue(!query.contains("christianQuery"))
    }

    @Test
    fun theEngineSearchesByWhatTheQueueFollowsBeforeItEnds() {
        val engine = File("src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        val search = engine.lastIndexOf("appended = tryContinuationSearch()")
        assertTrue("the continuation search runs", search > 0)
        // Owner 2026-12-02 («rap cristiano y me puso salsa… primero el algoritmo de mi cola, luego YouTube»): the style-keeping
        // search and YouTube's radio come BEFORE the levels that drop the style (2) and its family (3).
        val relaxed = engine.indexOf("            relaxLevel = 2\n            appended = trySources()")
        assertTrue("the relaxed levels are still there, after it", relaxed > 0)
        assertTrue("before the relaxed levels", search < relaxed)
        assertTrue("and before the end-of-queue notice", search < engine.indexOf("R.string.smart_queue_no_new_songs"))
        // every filter first, then the language and faith only — never the artist
        assertTrue(engine.contains("exactStyle.continuationLevel == 1 -> intArrayOf(1)"))
        assertTrue("never the levels that drop the style", !engine.substringAfter("suspend fun tryContinuationSearch()").substringBefore("}.getOrElse").contains("intArrayOf(0, 2)"))
        val gate = File("src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        val query = gate.substringAfter("internal fun MusicService.continuationQuery(): String? {").substringBefore("\n}\n")
        assertTrue(query.contains("StyleContinuity.searchQuery(style, language, christian)"))
        assertTrue(query.contains("st.lockedEra"))
        // its own cursor: the style fill and the continuation search never reset each other
        assertTrue(gate.contains("styleFillPage(query, exactStyle.continuationFill)"))
    }

    /**
     * Owner 2026-12-02: «cuando ya la cola no encuentre nada, que siga con el algoritmo que genera YouTube» and «rap cristiano… me
     * puso salsa… primero el algoritmo de mi cola, luego YouTube»: YouTube's radio is offered at each level after our own sources
     * at that level. Owner, same day: «no quiero que la cola sea cristiana en general… si la cola es secular continúa secular»:
     * level 2 is the last one and YouTube's picks always go through the gate — no family-less level, no raw picks.
     */
    @Test
    fun youtubesOwnAutoplayComesAfterOurOwnAlgorithmAtEachLevel() {
        val engine = File("src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        val search = engine.lastIndexOf("appended = tryContinuationSearch()")
        // Row 1462: the cascade's own level-1 offer (the very last try from the song playing comes after level 2, below).
        val yt1 = engine.lastIndexOf("if (!appended && !artistLockExhausted && !lastSourcesTried) appended = tryYouTubeAutoplay(level = 1)")
        val relax2 = engine.indexOf("            relaxLevel = 2\n            appended = trySources()")
        val yt2 = engine.indexOf("appended = tryYouTubeAutoplay(level = 2)")
        assertTrue(listOf(search, yt1, relax2, yt2).all { it > 0 })
        assertTrue("our search, then YouTube with every filter", search < yt1)
        assertTrue("then ours without the exact style, then YouTube at that level", yt1 < relax2 && relax2 < yt2)
        assertTrue(yt2 < engine.indexOf("R.string.smart_queue_no_new_songs"))
        // Row 1462: the queue never ends — one last try from the song playing, with every style filter, before the end notice.
        // Row 1467: only from a song the user chose or a kept seed (never a filler, never inside a collection), one batch only.
        val last = engine.indexOf("if (!appended && !artistLockExhausted && lastSourcesApply() && seedVideoId != null && seedVideoId != radioSeed &&\n            queueGeneration == seedGeneration && !inCollection() &&\n            ((seedVideoId !in queueAddedIds && seedVideoId !in exactStyle.gatedIds) || seedVideoId in exactStyle.keptSeeds)\n        ) {")
        assertTrue(yt2 < last && last < engine.indexOf("R.string.smart_queue_no_new_songs"))
        assertTrue(engine.contains("            radioPages.clear()\n            appended = tryYouTubeAutoplay(level = 1)\n            if (appended) currentQueue = EmptyQueue\n        }"))
        assertFalse("no level past 2: the family, language and faith always hold", engine.contains("relaxLevel = 3"))
        assertFalse("YouTube's picks never skip the gate", engine.contains("gateOff"))
        val body = engine.substringAfter("suspend fun tryYouTubeAutoplay(level: Int): Boolean = runCatching {")
            .substringBefore("radioSourceFailed(\"youtube autoplay\"")
        assertTrue(body.contains("contextSteerActive = true"))
        assertTrue(body.contains("relaxLevel = level"))
        assertTrue(body.contains("appendSeed(items)"))
        assertTrue("YouTube keeps paginating it", body.contains("val autoplayQueue = radioQueue") && body.contains("currentQueue = autoplayQueue"))
        // never a repeat: an automaticRadio queue, which MusicService's pagination treats as strict no-repeat
        assertTrue(engine.contains("YouTubeQueue(endpoint = WatchEndpoint(videoId = it), automaticRadio = true)"))
        val service = File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("(currentQueue as? YouTubeQueue)?.automaticRadio == true ||"))
        assertTrue(service.contains("strictNoRepeat = filterAutoNonMusic || styleGateQueue,"))
    }

    @Test
    fun theLastSourcesKeepTheUsersFiltersAndStopForANewQueue() {
        val engine = File("src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        assertTrue(engine.contains("continuationSearchPage(query).withUserFilters()"))
        assertTrue(engine.contains("next.filter { it.mediaId != radioSeed }.withUserFilters()"))
        assertTrue(engine.contains("RequestArtistTargets.get(originContextId) == null"))
        // row 656 / rule 7: once they fed the queue they go first, not after the whole cascade every time
        assertTrue(engine.contains("if (exactStyle.fallbackLanded && !artistLockExhausted) {"))
        assertTrue(Regex("""if \(queueGeneration != seedGeneration\) return""").findAll(engine).count() >= 2)
    }
}
