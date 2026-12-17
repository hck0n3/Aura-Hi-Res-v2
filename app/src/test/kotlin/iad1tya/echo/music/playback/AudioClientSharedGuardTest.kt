package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 938 (owner 2026-12-05): «El streaming lo quiero lo más optimizado posible sin sacrificar la calidad de audio».
 * Every player (main, crossfade secondary, instant-video pre-player) fetches its audio bytes through ONE shared
 * OkHttpClient, so connections and TLS sessions are reused between songs. Building it back inside
 * createCacheDataSource() would give each player its own pool again.
 */
class AudioClientSharedGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun service(): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        assertTrue("MusicService.kt se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `the audio chain uses the shared client, never one built per player`() {
        val source = service()
        val chain = source.substringAfter("internal fun createCacheDataSource(): CacheDataSource.Factory =")
            .substringBefore(".setFlags(FLAG_IGNORE_CACHE_ON_ERROR)")
        assertTrue(
            "chunker (row 91) still wraps the network fetch, now on the shared client",
            Regex("""ChunkingDataSourceFactory\(\s*OkHttpDataSource\.Factory\(audioOkHttpClient\)\s*\)""").containsMatchIn(chain),
        )
        assertFalse("no client built per player", Regex("""\bOkHttpClient\b""").containsMatchIn(chain))
        assertFalse(chain.contains(".Builder()"))
        assertEquals(1, Regex("""val audioOkHttpClient: OkHttpClient by lazy \{""").findAll(source).count())
    }

    @Test
    fun `the shared client keeps everything the per-player client had, with the proxy read live`() {
        val client = service().substringAfter("private val audioOkHttpClient: OkHttpClient by lazy {").substringBefore("\n    }\n")
        // Per-client User-Agent replay (googlevideo 403s on OkHttp's default UA) and its log without the query.
        // Row 1491: the per-client table moved to StreamFetchUserAgent.forAudio (shared with the link check); its fallback is
        // still ANDROID_VR's agent, and a null agent (unknown `c=VISIONOS` version) leaves the request without Aura's UA.
        assertTrue(client.contains("com.music.innertube.pages.StreamFetchUserAgent.forAudio(c, req.url.queryParameter(\"cver\"))"))
        assertTrue(client.contains("if (agent != null) req.newBuilder().header(\"User-Agent\", agent).build() else req"))
        assertTrue(
            File(repoRoot, "innertube/src/main/kotlin/com/music/innertube/pages/StreamFetchUserAgent.kt").readText()
                .contains("else -> YouTubeClient.ANDROID_VR_NO_AUTH.userAgent"),
        )
        assertTrue(client.contains("Timber.tag(\"AudioFetch\").w("))
        assertFalse("never the URL or its query in the log", client.contains("req.url}") || client.contains("\${req.url"))
        // IPv4/IPv6 preference read on every lookup.
        assertTrue(client.contains("return when (this@MusicService.ipVersion)"))
        // A lazy client must not freeze the proxy: no `.proxy(...)`, a selector that reads YouTube.proxy per connection
        // and falls back to the system selector exactly as `.proxy(null)` did.
        assertFalse(Regex("""^\s*\.proxy\(""", RegexOption.MULTILINE).containsMatchIn(client))
        assertTrue(client.contains("YouTube.proxy?.let { listOf(it) }"))
        assertTrue(client.contains("?: java.net.ProxySelector.getDefault()?.select(uri)"))
        assertTrue(client.contains("if (YouTube.proxy == null) java.net.ProxySelector.getDefault()?.connectFailed(uri, sa, ioe)"))
        assertTrue(client.contains("YouTube.proxyAuth?.let { auth ->"))
        // HALLAZGO-019: per-phase timeouts and NO callTimeout (the call lives for the whole song).
        assertTrue(client.contains(".connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)"))
        assertTrue(client.contains(".readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)"))
        assertFalse(client.contains("callTimeout("))
    }
}
