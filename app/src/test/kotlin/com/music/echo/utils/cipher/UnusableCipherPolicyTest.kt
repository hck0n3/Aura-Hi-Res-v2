package iad1tya.echo.music.utils.cipher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 945 (Huawei, 2026-12-06): a cipher WebView that loaded fine and solves neither sig nor n for one player is
 * skipped for 10 min instead of being rebuilt (~7 s) for every song. Only that proven outcome counts, and only
 * while iframe_api still names that player (review 2026-12-06: a rotated player is retried at once).
 */
class UnusableCipherPolicyTest {

    private val tenMin = 10 * 60_000L

    @Test
    fun emptyPolicyNeverSkips() {
        val p = UnusableCipherPolicy()
        assertFalse(p.hasEntry)
        assertNull(p.skipAgeMs("05692067", 3, 1_000L))
    }

    @Test
    fun recordedHashAndEpochAreSkippedInsideTheWindow() {
        val p = UnusableCipherPolicy()
        p.record("05692067", 3, 1_000L)
        assertEquals(0L, p.skipAgeMs("05692067", 3, 1_000L))
        assertEquals(tenMin - 1, p.skipAgeMs("05692067", 3, 1_000L + tenMin - 1))
    }

    @Test
    fun theSkipEndsAfterTenMinutes() {
        val p = UnusableCipherPolicy()
        p.record("05692067", 3, 1_000L)
        assertNull(p.skipAgeMs("05692067", 3, 1_000L + tenMin))
        assertFalse("an expired entry is dropped", p.hasEntry)
    }

    @Test
    fun aNewConfigEpochEndsTheSkip() {
        val p = UnusableCipherPolicy()
        p.record("05692067", 3, 1_000L)
        assertNull(p.skipAgeMs("05692067", 4, 2_000L))
        assertFalse(p.hasEntry)
        assertNull("it does not come back with the old epoch", p.skipAgeMs("05692067", 3, 3_000L))
    }

    @Test
    fun anotherPlayerHashEndsTheSkip() {
        val p = UnusableCipherPolicy()
        p.record("05692067", 3, 1_000L)
        assertNull(p.skipAgeMs("b485e332", 3, 2_000L))
        assertFalse(p.hasEntry)
        assertNull("an unknown current hash does not skip either", UnusableCipherPolicy().apply { record("05692067", 3, 0L) }.skipAgeMs(null, 3, 1L))
    }

    @Test
    fun aUsableWebViewClearsTheMemory() {
        val p = UnusableCipherPolicy()
        p.record("05692067", 3, 1_000L)
        p.clear()
        assertNull(p.skipAgeMs("05692067", 3, 2_000L))
    }

    @Test
    fun theSkipLineIsLoggedAtMostOncePerMinute() {
        val p = UnusableCipherPolicy()
        assertTrue(p.shouldLog(0L))
        assertFalse(p.shouldLog(59_999L))
        assertTrue(p.shouldLog(60_000L))
        assertFalse(p.shouldLog(60_001L))
    }

    @Test
    fun aRotatedLivePlayerKeepsTheFreshJsRetryAndRecordsNothing() {
        val p = UnusableCipherPolicy()
        p.record("05692067", 3, 1_000L)
        assertFalse("YouTube rotated: retry with fresh JS now", p.onLiveCheck("05692067", 3, "b485e332", 2_000L))
        assertFalse("nothing is remembered", p.hasEntry)
        assertNull(p.skipAgeMs("05692067", 3, 2_000L))
    }

    @Test
    fun noAnswerFromIframeApiKeepsTheRetryAndRecordsNothing() {
        val p = UnusableCipherPolicy()
        assertFalse("a network failure behaves as before row 945", p.onLiveCheck("05692067", 3, null, 1_000L))
        assertFalse(p.hasEntry)
    }

    @Test
    fun theSameLivePlayerIsRecordedAndEachReTestRenewsIt() {
        val p = UnusableCipherPolicy()
        assertTrue("same player: no fresh download", p.onLiveCheck("05692067", 3, "05692067", 1_000L))
        assertEquals(0L, p.skipAgeMs("05692067", 3, 1_000L))
        assertNull("the window ends after 10 min", p.skipAgeMs("05692067", 3, 1_000L + tenMin))
        val reTest = 1_000L + tenMin + 5_000L
        assertTrue("the re-test on the same player re-records", p.onLiveCheck("05692067", 3, "05692067", reTest))
        assertEquals(0L, p.skipAgeMs("05692067", 3, reTest))
    }

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun body(src: String, start: String) = src.substringAfter(start).substringBefore("\n    }\n")

    private fun cipherSource() = File(repoRoot, "app/src/main/kotlin/com/music/echo/utils/cipher/CipherDeobfuscator.kt").readText()

    @Test
    fun onlyALoadedButUnusableWebViewOnTheLivePlayerIsRecorded() {
        val src = cipherSource()
        assertFalse("nothing records without the live check", src.contains("unusableCipher.record("))
        assertEquals("one place records", 1, Regex("unusableCipher\\.onLiveCheck\\(").findAll(src).count())
        val proven = body(src, "private suspend fun provenUnusableForLivePlayer(")
        val loaded = proven.indexOf("if (webView.isDead || webView.sigFunctionAvailable || webView.nFunctionAvailable) return false")
        val epoch = proven.indexOf("if (builtConfigEpoch != RemotePlayerConfig.configEpoch) return false")
        val live = proven.indexOf("val liveHash = PlayerJsFetcher.fetchLivePlayerHash()")
        val check = proven.indexOf("unusableCipher.onLiveCheck(hash, builtConfigEpoch, liveHash,")
        assertTrue("only a live WebView that solves neither sig nor n, under the current epoch", loaded in 0 until epoch && epoch < live)
        assertTrue("recorded only after asking iframe_api", live < check)
        for (forbidden in listOf("getPlayerJs(", "invalidateCache(", "CipherWebView.create(", "getOrCreateWebView(", "closeWebView(")) {
            assertFalse("the same live player is neither re-downloaded nor rebuilt: $forbidden", proven.contains(forbidden))
        }
        val create = body(src, "private suspend fun getOrCreateWebView(")
        val neitherAndElse = create.substringAfter("if (!webView.sigFunctionAvailable && !webView.nFunctionAvailable) {")
        assertFalse("building a WebView (prewarm, n-transform) records nothing", neitherAndElse.substringBefore("} else {").contains("unusableCipher"))
        assertTrue("a usable WebView clears the memory", neitherAndElse.substringAfter("} else {").contains("unusableCipher.clear()"))
        for (fn in listOf("private suspend fun onTimeout(", "private suspend fun onRendererGone(", "private suspend fun closeWebView(")) {
            assertFalse("$fn must not touch the memory", body(src, fn).contains("unusableCipher"))
        }
    }

    @Test
    fun theLiveCheckIsOneSmallGetWithoutTheDownload() {
        val src = File(repoRoot, "app/src/main/kotlin/com/music/echo/utils/cipher/PlayerJsFetcher.kt").readText()
        val live = body(src, "suspend fun fetchLivePlayerHash(")
        assertTrue(live.contains("fetchPlayerHash()"))
        for (forbidden in listOf("downloadPlayerJs(", "writeToCache(", "invalidateCache(", "getPlayerJs(")) {
            assertFalse("no player download or cache change: $forbidden", live.contains(forbidden))
        }
        assertTrue("a network failure answers null (retry kept, nothing recorded)", live.contains("} catch (e: Exception) {") && live.trimEnd().endsWith("null\n        }"))
    }

    @Test
    fun theLiveCheckClosesTheIframeApiResponseOnEveryPath() {
        val src = File(repoRoot, "app/src/main/kotlin/com/music/echo/utils/cipher/PlayerJsFetcher.kt").readText()
        val fetch = body(src, "private fun fetchPlayerHash(")
        assertTrue("the response lives inside use", fetch.contains("httpClient.newCall(request).execute().use { response ->"))
        assertFalse("no response held outside use", fetch.contains("val response = httpClient.newCall(request).execute()"))
        assertFalse("no return before the response is in use", fetch.substringBefore(".execute().use {").contains("return "))
        assertTrue("a non-2xx answer returns from inside use", fetch.substringAfter(".execute().use {").contains("if (!response.isSuccessful) {"))
    }

    @Test
    fun theSkipSitsInTheWebViewPathAndTheEjsWiringStays() {
        val src = cipherSource()
        val entry = src.substringAfter("suspend fun deobfuscateStreamUrl(").substringBefore("private suspend fun deobfuscateStreamUrlViaCipherWebView")
        assertTrue(entry.contains("return deobfuscateStreamUrlViaCipherWebView(signatureCipher, videoId)"))
        val via = src.substringAfter("private suspend fun deobfuscateStreamUrlViaCipherWebView").substringBefore("private suspend fun deobfuscateInternal(")
        assertTrue("the skip comes before the attempt", via.indexOf("skipProvenUnusableCipher()") in 0 until via.indexOf("deobfuscateInternal(signatureCipher, videoId, isRetry = false)"))
        val freshRetry = via.indexOf("PlayerJsFetcher.invalidateCache()")
        assertTrue("the live check comes before the fresh-JS retry", via.indexOf("if (provenUnusableForLivePlayer()) return@withLock null") in 0 until freshRetry)
        assertFalse("the retry decision no longer trusts the memory alone", via.contains("unusableCipher."))
        assertTrue("the fresh-JS retry stays for every other failure", via.contains("deobfuscateInternal(signatureCipher, videoId, isRetry = true)"))
        val skip = body(src, "private suspend fun skipProvenUnusableCipher(")
        assertTrue(
            "a corrected publish is refetched even when the hash was already cached",
            skip.contains("RemotePlayerConfig.forceRefresh(appContext, hash, replaceExisting = true)"),
        )
        assertTrue(skip.contains("RemotePlayerConfig.configEpoch"))
        assertTrue("the log line carries the hash and the age only", skip.contains("\"CIPHER_SKIP hash=%s ageS=%d\", hash, ageMs / 1000"))
        assertTrue("rate-limited", skip.contains("unusableCipher.shouldLog("))
    }
}
