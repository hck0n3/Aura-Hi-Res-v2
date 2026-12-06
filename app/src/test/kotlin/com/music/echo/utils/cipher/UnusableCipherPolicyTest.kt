package iad1tya.echo.music.utils.cipher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 991 (Huawei, 2026-12-06): a cipher WebView that loaded fine and solves neither sig nor n for one player is
 * skipped for 10 min instead of being rebuilt (~7 s) for every song. Only that proven outcome counts.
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

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun body(src: String, start: String) = src.substringAfter(start).substringBefore("\n    }\n")

    @Test
    fun onlyALoadedButUnusableWebViewIsRecorded() {
        val src = File(repoRoot, "app/src/main/kotlin/com/music/echo/utils/cipher/CipherDeobfuscator.kt").readText()
        assertEquals("one place records", 1, Regex("unusableCipher\\.record\\(").findAll(src).count())
        val create = body(src, "private suspend fun getOrCreateWebView(")
        val createdAt = create.indexOf("CipherWebView.create(")
        val recordAt = create.indexOf("unusableCipher.record(")
        assertTrue("recorded only after create() returned (page loaded)", createdAt in 0 until recordAt)
        val neither = create.substringAfter("if (!webView.sigFunctionAvailable && !webView.nFunctionAvailable) {").substringBefore("} else {")
        assertTrue("recorded only when neither sig nor n works", neither.contains("unusableCipher.record(hash, builtEpoch,"))
        for (fn in listOf("private suspend fun onTimeout(", "private suspend fun onRendererGone(", "private suspend fun closeWebView(")) {
            assertFalse("$fn must not touch the memory", body(src, fn).contains("unusableCipher"))
        }
    }

    @Test
    fun theSkipSitsInTheWebViewPathAndTheEjsWiringStays() {
        val src = File(repoRoot, "app/src/main/kotlin/com/music/echo/utils/cipher/CipherDeobfuscator.kt").readText()
        val entry = src.substringAfter("suspend fun deobfuscateStreamUrl(").substringBefore("private suspend fun deobfuscateStreamUrlViaCipherWebView")
        assertTrue(entry.contains("return deobfuscateStreamUrlViaCipherWebView(signatureCipher, videoId)"))
        val via = src.substringAfter("private suspend fun deobfuscateStreamUrlViaCipherWebView").substringBefore("private suspend fun deobfuscateInternal(")
        assertTrue("the skip comes before the attempt", via.indexOf("skipProvenUnusableCipher()") in 0 until via.indexOf("deobfuscateInternal(signatureCipher, videoId, isRetry = false)"))
        assertTrue("no fresh-JS retry for a proven-unusable WebView", via.indexOf("unusableCipher.skipAgeMs(currentPlayerHash, builtConfigEpoch") in 0 until via.indexOf("PlayerJsFetcher.invalidateCache()"))
        assertTrue("the fresh-JS retry stays for every other failure", via.contains("deobfuscateInternal(signatureCipher, videoId, isRetry = true)"))
        val skip = body(src, "private suspend fun skipProvenUnusableCipher(")
        assertTrue("a published fix is looked for", skip.contains("RemotePlayerConfig.forceRefresh(appContext, hash)"))
        assertTrue(skip.contains("RemotePlayerConfig.configEpoch"))
        assertTrue("the log line carries the hash and the age only", skip.contains("\"CIPHER_SKIP hash=%s ageS=%d\", hash, ageMs / 1000"))
        assertTrue("rate-limited", skip.contains("unusableCipher.shouldLog("))
    }
}
