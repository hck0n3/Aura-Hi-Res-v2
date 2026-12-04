package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner 2026-12-04: «Quiero importar desde ListenBrainz» — the taste import that takes the place of the removed Last.fm
 * one. The bodies below follow the samples in listenbrainz-server's own API docstrings (`api.py` validate_token,
 * `stats_api.py` get_artist, `msid_mbid_mapping.py` track_metadata): api.listenbrainz.org was not reachable from the
 * session that wrote this, so they are not captured answers.
 */
class ListenBrainzTasteTest {

    private val topArtists = """
        {"payload": {"artists": [
            {"artist_mbid": "93e6118e-7fa8-49f6-9e02-699a1ebce105", "artist_name": "The Local train", "listen_count": 385},
            {"artist_name": "Lenka", "listen_count": 333},
            {"artist_mbid": "cc197bad-dc9c-440d-a5b5-d52ba2e14234", "artist_name": "Coldplay", "listen_count": 321},
            {"artist_name": "  ", "listen_count": 10},
            {"artist_name": "No count"},
            "not an object"
        ], "count": 6, "total_artist_count": 175, "range": "half_yearly", "user_id": "someone"}}
    """.trimIndent()

    private val loved = """
        {"count": 4, "feedback": [
            {"score": 1, "recording_mbid": "9f24c0f7-a644-4074-8fbd-a1dba03de129",
             "track_metadata": {"track_name": "Trouble Is a Friend", "artist_name": "Lenka", "release_name": "Lenka"}},
            {"score": 1, "track_metadata": {"track_name": "Yellow", "artist_name": "Coldplay"}},
            {"score": 1, "track_metadata": null},
            {"score": -1, "track_metadata": {"track_name": "Hated", "artist_name": "Someone Else"}}
        ], "offset": 0, "total_count": 4}
    """.trimIndent()

    @Test
    fun `the user name comes only from a valid token`() {
        assertEquals("rob", ListenBrainzTaste.parseUserName("""{"code": 200, "message": "Token valid.", "valid": true, "user_name": "rob"}"""))
        assertNull(ListenBrainzTaste.parseUserName("""{"code": 200, "message": "Token invalid.", "valid": false}"""))
        assertNull(ListenBrainzTaste.parseUserName("""{"valid": true, "user_name": " "}"""))
        assertNull(ListenBrainzTaste.parseUserName(""))
        assertNull(ListenBrainzTaste.parseUserName("<html>bad gateway</html>"))
    }

    @Test
    fun `top artists keep name and listen count and skip broken entries`() {
        assertEquals(
            listOf("The Local train" to 385, "Lenka" to 333, "Coldplay" to 321),
            ListenBrainzTaste.parseTopArtists(topArtists),
        )
        // HTTP 204 (statistics not calculated yet) arrives as an empty body.
        assertTrue(ListenBrainzTaste.parseTopArtists("").isEmpty())
        assertTrue(ListenBrainzTaste.parseTopArtists("""{"error": "Cannot find user: x", "code": 404}""").isEmpty())
    }

    @Test
    fun `loved recordings give one artist each and only with score 1 and metadata`() {
        assertEquals(listOf("Lenka", "Coldplay"), ListenBrainzTaste.parseLovedArtists(loved))
        assertTrue(ListenBrainzTaste.parseLovedArtists("""{"feedback": []}""").isEmpty())
        assertTrue(ListenBrainzTaste.parseLovedArtists("nope").isEmpty())
    }

    @Test
    fun `weights scale by the top artist and loved recordings stack on top`() {
        val w = ListenBrainzTaste.weights(
            ListenBrainzTaste.parseTopArtists(topArtists),
            ListenBrainzTaste.parseLovedArtists(loved),
        )
        assertEquals(setOf("the local train", "lenka", "coldplay"), w.keys)
        assertEquals(ListenBrainzTaste.ARTIST_SEED, w.getValue("the local train"), 1e-9)
        assertEquals(ListenBrainzTaste.ARTIST_SEED * 333 / 385 + ListenBrainzTaste.LOVED_SEED, w.getValue("lenka"), 1e-9)
        assertEquals(ListenBrainzTaste.ARTIST_SEED * 321 / 385 + ListenBrainzTaste.LOVED_SEED, w.getValue("coldplay"), 1e-9)
        assertTrue(ListenBrainzTaste.weights(emptyList(), emptyList()).isEmpty())
        // Loved recordings alone (statistics not calculated yet) still seed.
        assertEquals(mapOf("lenka" to ListenBrainzTaste.LOVED_SEED * 2), ListenBrainzTaste.weights(emptyList(), listOf("Lenka", " lenka ")))
    }

    @Test
    fun `a rate limit ends the run`() {
        assertTrue(ListenBrainzTaste.rateLimited(429, null))
        assertTrue(ListenBrainzTaste.rateLimited(200, "0"))
        assertFalse(ListenBrainzTaste.rateLimited(200, "29"))
        assertFalse(ListenBrainzTaste.rateLimited(204, null))
        assertFalse(ListenBrainzTaste.rateLimited(200, "n/a"))
    }

    private fun main(path: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        return File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    }

    @Test
    fun `both profile builders read the cache only behind the switch and the token`() {
        val service = main("playback/MusicService.kt")
        val taste = service.substringAfter("internal suspend fun tasteProfile()").substringBefore("cachedTaste = it")
        val home = main("viewmodels/HomeViewModel.kt")
        val refresh = home.substringAfter("private suspend fun refreshTasteProfile()").substringBefore("private fun List<Song>.rankedByTaste()")
        for (block in listOf(taste, refresh)) {
            assertTrue(block.contains("UseListenBrainzTasteKey, false"))
            assertTrue(block.contains("ListenBrainzTokenKey, \"\").isNotBlank()"))
            assertTrue(block.contains("ListenBrainzTasteSource.cached("))
            assertTrue(block.contains("externalArtistWeights = listenBrainz"))
            assertFalse("no network on the recommendation path", block.contains("fetchAndCache"))
        }
    }

    @Test
    fun `turning the switch off cancels the job and clears the cache`() {
        val screen = main("ui/screens/settings/LastFMSettingsScreen.kt")
        val toggle = screen.substringAfter("onUseListenBrainzTasteChange(checked)").substringBefore("thumbContent")
        assertTrue(toggle.contains("ListenBrainzTasteSource.requestSwitch(context, checked)"))
        assertTrue("switchable OFF with the token gone", toggle.contains("enabled = listenBrainzToken.isNotBlank() || useListenBrainzTaste"))
        val source = main("reco/ListenBrainzTasteSource.kt")
        // ON/OFF applied one at a time with the LAST value asked for; OFF = clear in the edit that stores it, then cancel.
        val request = source.substringAfter("fun requestSwitch(").substringBefore("fun tokenChanged(")
        assertTrue(request.contains("mutex.withLock"))
        assertTrue(request.contains("if (wanted == true)"))
        val off = request.substringAfter("} else {")
        assertTrue(off.indexOf("disableAndClear(app)") in 0 until off.indexOf("ListenBrainzTasteWorker.cancel(app)"))
        assertTrue(
            "a run still on the network never writes after OFF or a token change",
            source.contains("if (prefs[UseListenBrainzTasteKey] == true && prefs[ListenBrainzTokenKey] == token)"),
        )
        val worker = main("reco/ListenBrainzTasteWorker.kt")
        assertTrue(worker.contains("PeriodicWorkRequestBuilder<ListenBrainzTasteWorker>(1, TimeUnit.DAYS)"))
        assertTrue(worker.contains("setRequiredNetworkType(NetworkType.CONNECTED)"))
        assertTrue(worker.contains("setRequiresBatteryNotLow(true)"))
    }

    @Test
    fun `a new token drops the old account's taste and a missing token stops the job`() {
        val screen = main("ui/screens/settings/LastFMSettingsScreen.kt")
        assertTrue(screen.contains("if (newToken != listenBrainzToken) ListenBrainzTasteSource.tokenChanged(context, newToken)"))
        val source = main("reco/ListenBrainzTasteSource.kt")
        val token = source.substringAfter("fun tokenChanged(").substringBefore("suspend fun stopIfIdle(")
        assertTrue(token.contains("prefs.remove(ListenBrainzTasteCacheKey)"))
        assertTrue("a blank token stops the runs", token.contains("} else if (token.isBlank()) {\n                        ListenBrainzTasteWorker.cancel(app)"))
        val worker = main("reco/ListenBrainzTasteWorker.kt")
        assertTrue("a new token replaces a run in flight", worker.contains("ExistingWorkPolicy.REPLACE, request)"))
        val idle = worker.substringAfter("ListenBrainzTasteSource.fetchAndCache(applicationContext, token)").substringBefore("Result.success()")
        assertTrue(idle.contains("ListenBrainzTasteSource.stopIfIdle(applicationContext)"))
        assertFalse("the worker never cancels outside the lock", idle.contains("cancel(applicationContext)"))
        // Re-checked under the switch/token lock: a token saved meanwhile keeps the runs it queued.
        val stop = source.substringAfter("suspend fun stopIfIdle(")
        assertTrue(stop.contains("mutex.withLock"))
        assertTrue(stop.contains("if (prefs[UseListenBrainzTasteKey] == true && token.isNotBlank()) return"))
        assertTrue(stop.indexOf("p.remove(ListenBrainzTasteCacheKey)") < stop.indexOf("ListenBrainzTasteWorker.cancel(context)"))
        // A cancel or a REPLACE is not logged as a failed refresh.
        assertTrue(worker.indexOf("catch (e: CancellationException) {") in 0 until worker.indexOf("catch (e: Exception) {"))
    }
}
