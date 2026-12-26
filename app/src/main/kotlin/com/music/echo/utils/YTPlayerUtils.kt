

package iad1tya.echo.music.utils

import android.net.ConnectivityManager
import android.util.Log
import com.music.innertube.NewPipeExtractor
import com.music.innertube.YouTube
import com.music.innertube.models.YouTubeClient
import com.music.innertube.models.YouTubeClient.Companion.ANDROID_CREATOR
import iad1tya.echo.music.utils.BotDetectionMitigator
import com.music.innertube.models.YouTubeClient.Companion.ANDROID_VR_1_65_10
import com.music.innertube.models.YouTubeClient.Companion.ANDROID_VR_NO_AUTH
import com.music.innertube.models.YouTubeClient.Companion.IOS
import com.music.innertube.models.YouTubeClient.Companion.IPADOS
import com.music.innertube.models.YouTubeClient.Companion.MOBILE
import com.music.innertube.models.YouTubeClient.Companion.TVHTML5
import com.music.innertube.models.YouTubeClient.Companion.TVHTML5_SIMPLY_EMBEDDED_PLAYER
import com.music.innertube.models.YouTubeClient.Companion.WEB
import com.music.innertube.models.YouTubeClient.Companion.WEB_CREATOR
import com.music.innertube.models.YouTubeClient.Companion.WEB_EMBEDDED_PLAYER
import com.music.innertube.models.YouTubeClient.Companion.TVHTML5_SAMSUNG
import com.music.innertube.models.YouTubeClient.Companion.WEB_REMIX
import com.music.innertube.models.YouTubeClient.Companion.VISIONOS_0_1
import com.music.innertube.models.response.PlayerResponse
import iad1tya.echo.music.constants.AudioQuality
import iad1tya.echo.music.utils.cipher.CipherDeobfuscator
import iad1tya.echo.music.utils.cipher.PlayerJsFetcher
import iad1tya.echo.music.utils.webplayer.CapturedStream
import iad1tya.echo.music.utils.webplayer.EmbeddedPlayerUrlResolver
import iad1tya.echo.music.utils.YTPlayerUtils.MAIN_CLIENT
import iad1tya.echo.music.utils.YTPlayerUtils.STREAM_FALLBACK_CLIENTS
import iad1tya.echo.music.utils.YTPlayerUtils.validateStatus
import iad1tya.echo.music.utils.potoken.PoTokenGenerator
import iad1tya.echo.music.utils.potoken.PoTokenResult
import iad1tya.echo.music.utils.sabr.EjsNTransformSolver
import iad1tya.echo.music.utils.PlaybackLogLevel
import iad1tya.echo.music.utils.PlaybackLogManager
import com.music.innertube.models.IpVersion
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.io.IOException
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * HALLAZGO-056: a resolution cancelled because its owner went away (user left the screen, skipped
 * the track, closed the sheet) is teardown, not a playback failure. The BETA-012 log persisted
 * these at WARNING/ERROR ("Parent job is Cancelling", "The coroutine scope left the composition",
 * bare InterruptedExceptions from cancelled blocking calls), burying the real failures in the
 * shared log. Callers log these at debug only — AppLogger persists INFO and above, so they no
 * longer reach filesDir/logs/app.log.
 */
fun isBenignResolveCancellation(e: Throwable?): Boolean =
    e is CancellationException || e is InterruptedException

/**
 * Registry row 761: what a resolve failure may put in the shared app.log — the exception's simple name
 * and, for a ktor [io.ktor.client.plugins.ResponseException], its HTTP status. Never the message: a
 * ktor ClientRequestException message is `POST <url> ... Text: "<body>"`, i.e. the /player URL with its
 * query and the start of the response body.
 */
internal fun resolveFailureSummary(error: Throwable): String = resolveFailureSummary(
    error.javaClass.simpleName,
    runCatching { (error as? io.ktor.client.plugins.ResponseException)?.response?.status?.value }.getOrNull(),
)

internal fun resolveFailureSummary(exceptionName: String, httpStatus: Int?): String =
    if (httpStatus != null) "$exceptionName http=$httpStatus" else exceptionName

/**
 * HALLAZGO-035: video-export URL preference. "Export as video" resolved ONLY through the burned
 * InnerTube TVHTML5 path (videoStreamUrlDiag) while in-app video mode plays fine through NewPipe's
 * ANDROID_VR extraction — so the export row stayed dead. NewPipe wins; a blank/missing NewPipe URL
 * falls back to whatever InnerTube delivered.
 */
fun pickVideoExportUrl(newPipeUrl: String?, innerTubeUrl: String?): String? =
    newPipeUrl?.takeIf { it.isNotBlank() } ?: innerTubeUrl?.takeIf { it.isNotBlank() }

/**
 * Row 514: the audio-only itags NewPipe's extractor may hand over, in the order the app prefers them (the Opus family
 * first, then AAC), or the lowest-bitrate first for [smallest].
 *
 * Row 516 (owner's log after 2.0.67-beta1: `NEWPIPE_AUDIO_RESCUE … none (streams=1)` on 17 of 17 songs): when YouTube
 * refuses the audio renditions, the extractor hands over ONE stream — the MUXED progressive (picture and sound in one file,
 * itag 18/22) that video mode plays. A song with a picture it will not show still plays; silence does not. So the muxed
 * itags are the LAST rung, 18 (360p, the lightest) before 22. Null when the extractor returned nothing usable at all.
 */
internal fun pickNewPipeAudio(streams: List<Pair<Int, String>>, smallest: Boolean): Pair<Int, String>? {
    val order = (if (smallest) listOf(249, 139, 250, 140, 171, 251, 141, 774) else listOf(774, 251, 250, 249, 141, 140, 139, 171)) +
        listOf(18, 22)
    return order.firstNotNullOfOrNull { wanted ->
        streams.firstOrNull { it.first == wanted && it.second.isNotBlank() }
    }
}

/** The mime type the rest of the app expects in a [PlayerResponse.StreamingData.Format] for an [itag]. */
internal fun mimeTypeForAudioItag(itag: Int): String = when (itag) {
    774, 251, 250, 249 -> "audio/webm; codecs=\"opus\""
    171 -> "audio/webm; codecs=\"vorbis\""
    139 -> "audio/mp4; codecs=\"mp4a.40.5\""
    18, 22 -> "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\""
    else -> "audio/mp4; codecs=\"mp4a.40.2\""
}

object YTPlayerUtils {
    private const val logTag = "YTPlayerUtils"

    /**
     * Records WHICH client failed and WHY, at a level [AppLogger] persists.
     *
     * "No reproduce" was undiagnosable because every client failure went through `.getOrNull()` and
     * the reason was thrown away — the log showed a song that did not play and nothing else. With one
     * line per attempted client, the shared log now spells the cascade out ("ANDROID_MUSIC 403, then
     * TVHTML5 parse error, then IOS ok"), which is the difference between "YouTube changed something,
     * ship a fix" and "one song is region-locked, ignore it".
     *
     * WARNING, not ERROR: a single client failing is normal and expected — that is exactly what the
     * fallback cascade is for. Only the final give-up is an error. Video id + exception class +
     * message only; no URL, which would carry the credentialed query string.
     */
    /** See resolvePlaybackData: one per resolve call, written from its client coroutines. */
    private class ClientFailureTally {
        private val failures = java.util.concurrent.atomic.AtomicInteger(0)
        private val connectivity = java.util.concurrent.atomic.AtomicInteger(0)
        private val lastConnectivity = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)

        @Volatile private var anyAnswered = false

        /** A client call got a response from YouTube (whatever its playability): the device HAS internet. */
        fun answered() { anyAnswered = true }

        fun record(error: Throwable) {
            if (isBenignResolveCancellation(error)) return
            failures.incrementAndGet()
            if (iad1tya.echo.music.playback.PlaybackErrorClassifier.isConnectivityCause(error)) {
                connectivity.incrementAndGet()
                lastConnectivity.set(error)
            }
        }

        /**
         * The connectivity error when no client got any response, at least one attempt failed and EVERY failed attempt
         * was a connectivity one; otherwise null (a single answered call proves the internet works — no false positive).
         */
        fun allConnectivity(): Throwable? {
            val failed = failures.get()
            return if (!anyAnswered && failed > 0 && connectivity.get() == failed) lastConnectivity.get() else null
        }
    }

    private fun logClientFailure(clientName: String, videoId: String, error: Throwable) {
        // HALLAZGO-056: a client attempt cut short by teardown (scope left, track skipped) is not a
        // client failure — persisting it as WARNING flooded the shared log with noise. Debug only.
        if (isBenignResolveCancellation(error)) {
            Timber.tag("RESOLVE_FAIL").d(
                "client=$clientName videoId=$videoId cancelled (${error.javaClass.simpleName})"
            )
            return
        }
        Timber.tag("RESOLVE_FAIL").w(
            "client=$clientName videoId=$videoId ${resolveFailureSummary(error)}"
        )
    }
    private const val TAG = "YTPlayerUtils"


    // OPUS-ONLY STREAMING (owner directive 2026-09-05, Echo-Music reference — EchoMusicApp/
    // Echo-Music plays YouTube as Opus-only): the whole Opus family leads — 774 (Opus 256k
    // premium), 251 (160k), 250 (70k), 249 (50k), 139 (mobile Opus) — and NO AAC/other codec
    // sits between them. The old order interleaved 141 (AAC 256k) between 774 and 251, so a
    // track without the premium itag silently played AAC; with this order it degrades inside
    // the Opus family first. AAC (141/140) stays AFTER every Opus option as the cross-family
    // fallback for videos that simply ship no Opus rendition, vorbis (171) after it, and the
    // muxed MP4 progressives (22, 18) keep their emergency-tail role (bot-limited extractions
    // sometimes hand over ONLY itag 18 — a playing low-quality stream beats a perfect silent
    // one). This changes selection only; resolution, cache keys (itag-keyed) and quality
    // mapping are untouched.
    // CORRECTION (2026-09-13 audit, verified against YouTube's format table): itag 139 is NOT Opus — it is
    // AAC-HE 48 kbps in audio/mp4. Placed before 141/140 it made a track whose Opus URL was missing fall to
    // 48 kbps AAC instead of 128 kbps AAC (140). The Opus family (774/251/250/249) still leads; the AAC
    // fallback now degrades from highest to lowest bitrate.
    private val AUDIO_ITAG_PREFERENCE = listOf(774, 251, 250, 249, 141, 140, 139, 171, 22, 18)

    // The signature timestamp (sts) is a per-PLAYER-VERSION constant — identical for every video until
    // YouTube rotates player.js (rare, ~weekly). Recomputing it for every song runs NewPipe's JS engine
    // over the ~2.8 MB player.js each time, which is multi-second on weak (TV) CPUs and needlessly
    // repeats work on the critical path of every song change. Memoize the successful value for a bounded
    // window (same 6 h horizon the player.js disk cache already tolerates) so only the first song pays
    // it. Only SUCCESSES are cached — a failure (which also carries the early age-restriction hint)
    // always re-runs, so nothing is lost.
    @Volatile private var cachedSignatureTimestamp: Int? = null
    @Volatile private var cachedSignatureTimestampAtMs: Long = 0L
    // The player hash the memoized sts was read from (null when it came from the NewPipe fallback).
    @Volatile private var cachedSignatureTimestampHash: String? = null
    /** Row 1709: a slot of the slot loop that runs the next age-chain step after a generic refusal. */
    private const val LATE_GATE_SLOT = -3

    private const val SIGNATURE_TIMESTAMP_TTL_MS = 6 * 60 * 60 * 1000L

    // ASYNC sts (slow-start fix): ONE in-flight computation shared by every concurrent resolve (playback,
    // crossfade prefetch and preload overlap routinely) and by the startup prewarm. Deliberately DETACHED
    // from any single resolve's scope: when a resolve finishes without ever needing the sts (the main
    // client, ANDROID_VR, discards it), the parse keeps running here and lands in the memo cache for the
    // next resolve instead of holding the finished resolve hostage until the ~2.8 MB player.js parse ends.
    // The underlying NewPipe call is blocking and non-cancellable anyway, so structured cancellation could
    // not stop it either. A COMPLETED deferred is never reused: a success is served by the memo cache
    // above, and a failure must re-run (failures are deliberately not cached — see the comment there).
    private val stsScope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @Volatile private var stsInFlight: Deferred<SignatureTimestampResult>? = null

    private fun signatureTimestampAsync(videoId: String): Deferred<SignatureTimestampResult> {
        // Fresh memoized value → complete instantly, no coroutine machinery at all.
        val cached = cachedSignatureTimestamp
        if (cached != null &&
            SystemClock.elapsedRealtime() - cachedSignatureTimestampAtMs < SIGNATURE_TIMESTAMP_TTL_MS &&
            stsMemoMatchesPlayer()
        ) {
            return CompletableDeferred(SignatureTimestampResult(cached, isAgeRestricted = false))
        }
        stsInFlight?.takeIf { it.isActive }?.let { return it }
        synchronized(this) {
            stsInFlight?.takeIf { it.isActive }?.let { return it }
            val started = stsScope.async { getSignatureTimestampOrNull(videoId) }
            stsInFlight = started
            return started
        }
    }

    // T21 (registry row 983, part 1 — owner 2026-12-06 «cuando pongo otra canción cuesta que empiece»): a playback
    // resolve's NewPipe extraction (~1.7 s on a phone, more on a TV) started only after the /player answer; it now starts
    // together with it. Only WHEN changes: the FIRST consumer — [findUrlOrNull] of whichever client gets there, or
    // [newPipeAudioRescue] when none does — gets this very extraction, the one it would have started itself, and every
    // later consumer of the same resolve extracts afresh as before (a URL that failed validation is never handed out
    // again). Detached like [stsScope]: the extraction is blocking and cannot be cancelled.
    private val newPipeScope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    /** One running early extraction; once dropped, a later resolve of the same id adopts it ([startEarlyNewPipe]). */
    internal class EarlyExtraction(val videoId: String) {
        @Volatile var wanted = true
        // It answered «not wanted» at least once, so an empty outcome may have skipped the BraveNewPipe fallback.
        @Volatile var sawUnwanted = false
        val job = YTPlayerUtils.newPipeScope.async {
            YTPlayerUtils.extractNewPipe(videoId) { wanted.also { if (!it) sawUnwanted = true } }
        }
    }

    class EarlyNewPipe internal constructor(private val extraction: EarlyExtraction) {
        private val taken = java.util.concurrent.atomic.AtomicBoolean(false)

        /**
         * This extraction for the first consumer; null for every later one, and once dropped. Also null for an adopted one
         * that came back empty after it was unwanted: the consumer then extracts afresh, with the fallback, as before.
         */
        internal suspend fun take(): List<Pair<Int, String>>? {
            if (!taken.compareAndSet(false, true)) return null
            val streams = extraction.job.await()
            return if (streams.isEmpty() && extraction.sawUnwanted) null else streams
        }

        /**
         * Nobody will use it: /player answered age-restricted (NewPipe is skipped for those) or the resolve ended without
         * it. Its outcome then stays out of the extractor's breaker, the failure log and the BraveNewPipe fallback.
         */
        internal fun drop() {
            if (!taken.compareAndSet(false, true)) return
            synchronized(YTPlayerUtils.newPipeScope) {
                extraction.wanted = false
                if (extraction.job.isActive) YTPlayerUtils.droppedNewPipeStillRunning = extraction
            }
        }
    }

    /**
     * The last dropped early extraction while it still runs. No new one starts meanwhile, so quick skips (each drops the
     * resolve it leaves) never pile extractions up: the song the user lands on then extracts after /player, as before —
     * unless it is that very song (a cancelled preload of it), which adopts the running extraction instead of a second one.
     */
    @Volatile private var droppedNewPipeStillRunning: EarlyExtraction? = null

    private fun startEarlyNewPipe(videoId: String): EarlyNewPipe? = synchronized(newPipeScope) {
        val dropped = droppedNewPipeStillRunning
        when {
            NewPipeRefusals.demoted() -> null // row 1584 (battery): its link would not be taken
            dropped == null || !dropped.job.isActive -> EarlyNewPipe(EarlyExtraction(videoId))
            dropped.videoId == videoId -> {
                droppedNewPipeStillRunning = null
                dropped.wanted = true
                EarlyNewPipe(dropped)
            }
            else -> null
        }
    }

    // T21 (row 983, part 1): the streams of a successful extraction, read by the VIDEO path only
    // ([adaptiveVideoStreamNewPipe] and its broad-format rung), so the video prefetch and the first «Vídeo» take the audio's
    // extraction instead of a second one. 60 s, at most 4 ids, in memory. Forgotten when an audio URL of it fails
    // validation and when a video format of that id fails (VideoModeCoordinator.retryVideoWithAnotherFormat), so every
    // retry still extracts afresh.
    private const val NEWPIPE_MEMO_MS = 60_000L
    private const val NEWPIPE_MEMO_MAX = 4
    private val newPipeMemo = LinkedHashMap<String, Pair<Long, List<Pair<Int, String>>>>()

    private fun extractNewPipe(videoId: String, stillWanted: () -> Boolean = { true }): List<Pair<Int, String>> {
        val streams = runCatching { NewPipeExtractor.newPipePlayer(videoId, stillWanted) }.getOrDefault(emptyList())
        if (streams.isNotEmpty() && stillWanted()) {
            synchronized(newPipeMemo) {
                newPipeMemo.remove(videoId)
                newPipeMemo[videoId] = SystemClock.elapsedRealtime() to streams
                while (newPipeMemo.size > NEWPIPE_MEMO_MAX) newPipeMemo.remove(newPipeMemo.keys.first())
            }
        }
        return streams
    }

    private fun newPipeStreamsForVideo(videoId: String): List<Pair<Int, String>> {
        synchronized(newPipeMemo) {
            val kept = newPipeMemo[videoId]
            if (kept != null) {
                if (SystemClock.elapsedRealtime() - kept.first < NEWPIPE_MEMO_MS) return kept.second
                newPipeMemo.remove(videoId)
            }
        }
        return extractNewPipe(videoId)
    }

    /**
     * Owner 2026-12-08: the heights of [videoId]'s H.264 video-only streams — the ones the phone picks — tallest first: the rows
     * of «Calidad de vídeo». Reuses the extraction kept above, else extracts. Blocks: IO only.
     */
    fun availableVideoHeights(videoId: String): List<Int> =
        runCatching { newPipeStreamsForVideo(videoId) }.getOrDefault(emptyList())
            .mapNotNull { iad1tya.echo.music.playback.VideoModePlanning.AVC_VIDEO_ITAG_HEIGHTS[it.first] }
            .distinct()
            .sortedDescending()

    /** Row 2301: a new link of the [itag] stream of [videoId], never one from the extraction kept above. Blocks: a load's thread. */
    fun freshVideoLink(videoId: String, itag: Int): String? =
        runCatching { extractNewPipe(videoId) }.getOrDefault(emptyList()).firstOrNull { it.first == itag }?.second

    fun forgetNewPipeStreams(videoId: String) {
        synchronized(newPipeMemo) { newPipeMemo.remove(videoId) }
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val addresses = Dns.SYSTEM.lookup(hostname)
                return when (YouTube.ipVersion) {
                    IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                    IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                    IpVersion.AUTO -> addresses
                }
            }
        })
        .proxySelector(object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> = listOfNotNull(YouTube.proxy ?: Proxy.NO_PROXY)
            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
                // HOST ONLY, never the URI. This selector serves the client that fetches googlevideo
                // stream URLs, whose query string carries `pot=` and `sig=`. OkHttp happens to pass a
                // query-stripped Address.url today, so this did not leak — but it is one library
                // behaviour change away from writing credentials into the file the user shares, and
                // the attached throwable's own message was going in unbounded. Do not restore `$uri`.
                Timber.tag(TAG).e("Proxy connection failed for host=${uri?.host}: ${ioe?.let { resolveFailureSummary(it) }}")
            }
        })
        .proxyAuthenticator { _, response ->
            YouTube.proxyAuth?.let { auth ->
                response.request.newBuilder()
                    .header("Proxy-Authorization", auth)
                    .build()
            } ?: response.request
        }
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    // FIX B2 (#28.1): the validateStatus() HEAD probe gets its OWN short-timeout client so a slow/blocked
    // candidate URL fails FAST (≈4-5s) instead of stalling start-up all the way to RESOLVE_TIMEOUT_MS (30s).
    // Shares the connection pool / dns / proxy config of httpClient (newBuilder), only the timeouts differ —
    // the MAIN streaming client's 15s timeouts (used by the real byte fetch) are left untouched.
    private val validateHttpClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    // T21 (registry row 983, part 4): the same validation client built from the player's audio client (row 938), so
    // the HEAD opens the TLS connection to googlevideo that the player's first byte fetch then reuses instead of a second
    // handshake. Same short timeouts; its interceptors are dropped, so the HEAD keeps its own User-Agent and stays out of
    // the player's fetch log. Null (no playback service) = [validateHttpClient], as before.
    @Volatile private var playerValidateClient: OkHttpClient? = null

    /** MusicService: its audio client while it lives, null on destroy (that client's DNS reads the service). */
    fun shareStreamConnections(audioClient: OkHttpClient?) {
        playerValidateClient = audioClient?.newBuilder()
            ?.apply { interceptors().clear() }
            ?.connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            ?.readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            ?.callTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            ?.build()
    }

    private val poTokenGenerator = PoTokenGenerator()

    /**
     * Speculative video-URL prefetch must not contend with a live audio resolve for cipher/PoToken
     * WebViews — that contention starves the ExoPlayer loader thread and cuts mid-song on video tracks.
     */
    val isStreamResolveBusy: Boolean
        get() = CipherDeobfuscator.isBusy || poTokenGenerator.isBusy

    /**
     * Warm up the poToken WebView ahead of the first playback so the first song starts faster. Safe to
     * call any time (no-ops if the session isn't ready yet); never throws.
     *
     * GATE FIX (slow-start): this used to bail when MAIN_CLIENT alone didn't use web PoTokens — but
     * MAIN_CLIENT is ANDROID_VR (useWebPoTokens = false), so the "prewarm" was a silent NO-OP for
     * everyone, and the first song that fell back to a web client (WEB_REMIX, TVHTML5) paid the cold
     * WebView + botguard init (~2-5s, 8s cap) on the loader thread. Prewarm whenever ANY client in the
     * resolve chain needs web PoTokens. Callers decide the tier policy (MusicService gates it to
     * MID/HIGH so low-RAM devices don't pay a startup WebView).
     */
    fun prewarmPoToken() {
        runCatching {
            if (!MAIN_CLIENT.useWebPoTokens && STREAM_FALLBACK_CLIENTS.none { it.useWebPoTokens }) return@runCatching
            val isLoggedIn = YouTube.cookie != null
            // Fallback to visitorData when a logged-in user has a null dataSyncId (e.g. the 0.6.104 migration
            // wrongly cleared it, and it is only re-derived at login) so playback still resolves instead of
            // failing with a null session id. Recovers already-broken 0.6.104 users without a re-login.
            val sessionId = (if (isLoggedIn) YouTube.dataSyncId else YouTube.visitorData) ?: YouTube.visitorData
            if (!sessionId.isNullOrBlank()) poTokenGenerator.prewarm(sessionId)
        }
    }

    /**
     * Warm the cipher player.js + WebView ahead of the first play so the first song's URL resolution
     * doesn't pay the ~2.8 MB player.js fetch + WebView-create + JS discovery on the critical path.
     * This fills [iad1tya.echo.music.utils.cipher.PlayerJsFetcher]'s cache (shared by the sig-deobf and
     * EJS n-transform paths) and pre-creates the reused cipher WebView; both stay warm and are reused
     * for every subsequent song. Best-effort — never throws, never blocks. Call off the main thread.
     */
    suspend fun prewarmCipher() {
        runCatching { CipherDeobfuscator.prewarm() }
            .onFailure { Timber.tag(TAG).d("Cipher prewarm skipped: ${it.message}") }
    }

    /**
     * Startup prewarm for the signature timestamp: kicks the shared, memoized async sts computation so
     * the first song's sts-using clients (WEB_REMIX & co.) find it already cached instead of paying
     * NewPipe's ~2.8 MB player.js fetch/parse on the critical path. Fire-and-forget — returns
     * immediately, never throws. The video id is arbitrary (the sts is a per-player-version constant).
     */
    fun prewarmSignatureTimestamp() {
        runCatching { signatureTimestampAsync(PLACEHOLDER_VIDEO_ID) }
    }

    /** The id [prewarmSignatureTimestamp] asks with; also the playback rescue's test song when no song of the user's is at hand. */
    internal const val PLACEHOLDER_VIDEO_ID = "dQw4w9WgXcQ"

    // ==================== PLAYBACK RESCUE (owner 2026-12-17, «botón de pánico») ====================
    // Only on the user's tap (PlaybackRescueRunner). Nothing here touches the account, a cookie, the unavailable-songs list,
    // the song cache or a download.

    /** What this process learnt about refused links is forgotten: the next resolve of every song asks every source again. */
    fun forgetRefusalsForRescue() {
        ClientRefusals.clearAll()
        NewPipeRefusals.forgetAll()
        synchronized(newPipeMemo) { newPipeMemo.clear() }
    }

    /** Row 2210: he starts again a song Aura had given up on: every source is asked for it again. */
    fun forgetRefusalsOf(videoId: String) {
        ClientRefusals.forget(videoId)
        NewPipeRefusals.forget(videoId)
        forgetNewPipeStreams(videoId)
    }

    /** The system WebView was found broken ([PoTokenGenerator]): web tokens stay off until the app is closed and opened again. */
    val webViewBrokenForProcess: Boolean get() = poTokenGenerator.webViewBroken

    /**
     * The link of a resolve, asked for the way the player asks ([validateStatus]). True only when the media bytes came:
     * a resolve also succeeds on a check the network left in doubt (row 1540) and on the extractor rescue, which is not checked.
     * Blocking: off the main thread.
     */
    fun linkPlays(data: PlaybackData): Boolean = validateStatus(data.streamUrl, MAIN_CLIENT.userAgent) == LinkCheck.OK

    
    // 2026-08-23: rebuilt on the working SimpMusic fingerprint (see YouTubeClient.kt). The old
    // ANDROID_VR_1_43_32 persona was part of the burned Echo Music inheritance — every resolve
    // with it ended in LOGIN_REQUIRED "confirm you're not a bot" in the owner's device logs.
    private val MAIN_CLIENT: YouTubeClient = ANDROID_VR_1_65_10

    // For VIDEO mode we need a client that returns muxed (video+audio) progressive formats — the music/VR
    // clients only return adaptive (separate) streams, so the video URL came back null and only audio
    // played. TVHTML5 reliably exposes itag 18 (360p) / 22 (720p) muxed without web PoTokens.
    private val VIDEO_CLIENT: YouTubeClient = TVHTML5


    private val METADATA_CLIENT: YouTubeClient = WEB

    // 2026-08-23, owner directive: ONLY the providers SimpMusic uses — nothing else may ask YouTube
    // for audio. SimpMusic plays fine on the owner's device/network; every other persona here was
    // either inherited from Echo Music (YouTube-banned) or dependent on broken machinery:
    //   TVHTML5  — UNPLAYABLE "Se debe volver a cargar la página" in every owner log (bot-check)
    //   WEB_REMIX — signatureCipher deobfuscation fails (ParsingException) → its URLs 403 on fetch
    //   MOBILE   — Echo Music-era ANDROID persona, never observed winning
    //   WEB      — same web lineage, useSignatureTimestamp + no direct URLs
    //   ANDROID_VR_NO_AUTH — exact duplicate of MAIN_CLIENT
    // ANDROID_VR_1_65_10 (MAIN_CLIENT) and IOS (19.45.4 until 2026-12-02, now 21.03.3) are SimpMusic's own fingerprints, copied
    // verbatim from its APK dex; both return direct stream URLs (no cipher, no web poToken), which
    // removes the whole cipher/poToken attack surface from the audio path.
    // 2026-12-16, owner exceptions to the rule above, each asked and answered «Sí, como último recurso»:
    //   (a) «¿Me dejas añadir esas dos [TVHTML5_SAMSUNG y VISIONOS] como último recurso, solo cuando las de SimpMusic fallen?»
    //   (b) «¿Añado como último recurso la vía de la web de YouTube Music con el permiso que genera la propia página de YouTube,
    //       solo cuando fallen todas las demás vías?»
    // So [LAST_RESORT_AUDIO_CLIENTS] (VISIONOS 0.1, then WEB_REMIX with a video-bound GVS PO token) is asked for audio only
    // after both SimpMusic clients failed or were refused for the song (row 1543). TVHTML5_SAMSUNG stays out although (a)
    // allowed it: its media is forbidden until the pre-roll ads would end, 6–30 s after /player (InnerTubeX marks it
    // manual-only), which this resolve cannot wait for. The SimpMusic clients keep going first, unchanged.
    private val STREAM_FALLBACK_CLIENTS: Array<YouTubeClient> = arrayOf(
        IOS
    )

    /**
     * Row 1543 (owner 2026-12-16, exceptions (a) and (b) above): audio-only last resorts, asked in this order after every
     * client of [MAIN_CLIENT] and [STREAM_FALLBACK_CLIENTS] failed or was refused for the song. Read in InnerTubeX v0.11.7
     * (e4fb000) and played by Kreate/BitChord through it: VISIONOS 0.1 with visitorData (PlayerClientDirector.kt:278-283,
     * PlaybackClientCatalog.kt:118-134), and WEB_REMIX whose media URL carries a video-bound GVS PO token and a `cpn`, with no
     * PO token on the /player request (PlaybackClientCatalog.kt:31-43,271-284; InnerTubeExtractor.kt:1393-1397). Not part of
     * the startup PO token prewarm ([prewarmPoToken] reads [STREAM_FALLBACK_CLIENTS] only): a normal song never mints for them.
     */
    private val LAST_RESORT_AUDIO_CLIENTS: Array<YouTubeClient> = arrayOf(
        VISIONOS_0_1,
        WEB_REMIX,
    )
    data class PlaybackData(
        val audioConfig: PlayerResponse.PlayerConfig.AudioConfig?,
        val videoDetails: PlayerResponse.VideoDetails?,
        val playbackTracking: PlayerResponse.PlaybackTracking?,
        val format: PlayerResponse.StreamingData.Format,
        val streamUrl: String,
        val streamExpiresInSeconds: Int,
        val isSaavnStream: Boolean = false,
        // Set ONLY when streamUrl came from EmbeddedPlayerUrlResolver's last-resort fallback: the
        // exact request headers YouTube's own embedded player sent for this URL. googlevideo URLs
        // can 403 without the right per-client User-Agent (see MusicService.videoOkHttpClient), and
        // since we don't control which client YouTube's web player used internally, replaying its
        // real headers is the defensive choice. Read once at the resolving call site in
        // MusicService.createDataSourceFactory() — NOT persisted to songUrlCache/Room, so a later
        // re-open that serves the cached URL without re-resolving loses the header replay.
        val fallbackRequestHeaders: Map<String, String>? = null,
        // Registry 811 (owner H6b): this resolve took the per-network saver pick (NetworkStreamQuality). Stamped into
        // songUrlCache so a URL resolved on one network is not reused for a new play on the other.
        val networkSaver: Boolean = false,
        // Row 1452: streamUrl is the extractor's (NewPipe) link, not the /player answer's. Stamped into songUrlCache so a refused
        // link counts against the extractor only when it was the extractor's (NewPipeRefusals).
        val fromNewPipe: Boolean = false,
        // Row 1541: the default network ([NetworkState.epoch]) the link was asked on. googlevideo links name the asking IP
        // (`ip=`), so a refusal of this link on a later network says nothing about its client. null = unknown.
        val networkEpoch: Long? = null,
    )

    /**
     * Thrown when a song genuinely CANNOT be served by any client — region-locked, premium/members-only,
     * deleted-but-listed, age-restricted-for-guests, some music-video-only / podcast ids, no playable
     * format / no stream URL, or the whole resolution timed out. This is a DEAD-END, NOT a network
     * problem: the loader maps it to [MusicService.ERROR_CODE_NO_STREAM] (never a network code), so the
     * song fails FAST, ONCE, with a clear message + auto-skip instead of blocking the loader for minutes
     * or looping in a fake "no internet" state. [reason] carries the real playability reason for the UI.
     */
    class StreamResolutionException(
        val reason: String,
        cause: Throwable? = null,
        /**
         * True only when YouTube itself gave a playability verdict on the SONG (region, Premium/members,
         * removed…). Timeouts and a missing format/URL stay false: those can be the session or the cipher.
         * Read by PlaybackErrorClassifier.isContentLevelNoStream (owner 2026-10-06, unavailable songs).
         */
        val contentLevel: Boolean = false,
    ) : Exception(reason, cause)

    // Hard cap on the WALL-CLOCK time the YouTube resolve (the 12-client fallback loop) may spend before
    // we give up and surface a NO_STREAM dead-end. Only the YouTube resolve is bounded by this — the
    // Qobuz/Saavn budgets in playerResponseForPlayback are independent and unchanged.
    private const val RESOLVE_TIMEOUT_MS = 30_000L

    /**
     * playabilityStatus values meaning "YouTube refused because our SESSION is bad", as opposed to "this
     * video does not exist / is region-blocked / is age-gated". Matched on the STRUCTURED status, never on
     * `reason`: YouTube localises the reason text server-side (the owner's log shows Spanish — "Inicia
     * sesión", "Es necesario volver a cargar la página"), so string matching would work in one language
     * and silently fail in every other.
     *
     * AGE_CHECK_REQUIRED / CONTENT_CHECK_REQUIRED are deliberately NOT here. Age gating is a property of
     * the CONTENT, not of a dead cookie, and retrying it anonymously is guaranteed to fail: isLoggedIn is
     * derived from YouTube.cookie (still set), so the retry re-takes the login-gated WEB_CREATOR branch and
     * never reaches the guest TVHTML5_SIMPLY_EMBEDDED_PLAYER path that exists for exactly this case. Net
     * effect would be 60s instead of 30s before the skip — strictly worse than not retrying.
     */
    private val AUTH_SHAPED_STATUSES = setOf("LOGIN_REQUIRED")

    /**
     * Rechazos con forma de IDENTIDAD, que [AUTH_SHAPED_STATUSES] no puede describir.
     *
     * El registro del dueño (2026-09-16, estable 2.0.42, sesión iniciada) trae 36 vídeos distintos con
     * cero éxitos, todos `UNPLAYABLE` en ANDROID_VR y HTTP 400 en IOS, sin una sola línea de cifrado: las
     * dos identidades del camino de audio mueren antes de firmar. En el mismo teléfono y la misma red, sin
     * sesión, la reproducción iba bien. `UNPLAYABLE` no entra en AUTH_SHAPED_STATUSES porque casi siempre
     * describe al CONTENIDO — y meterlo ahí haría que cada vídeo retirado o bloqueado por región gastase
     * un reintento anónimo inútil. Lo que distingue una cosa de la otra es la racha sobre vídeos
     * DISTINTOS, y eso es lo único que mide [IdentityRejectionTracker].
     *
     * A nivel de proceso a propósito: la señal es "esta sesión está siendo rechazada", no "esta canción
     * falló", así que la tercera canción distinta ya dispara la recuperación que hoy no llega nunca.
     */
    internal val identityRejections = iad1tya.echo.music.utils.IdentityRejectionTracker()

    /**
     * Row 1691 (fresh review): a resolve run in this context (the sound analysis, while charging) records no client/extractor
     * refusal (`ClientRefusals`, `NewPipeRefusals`), neither grows nor resets the identity streak ([identityRejections]), and does
     * no guest-session rotation, anonymous retry or web-player fallback. It still reads what the player learnt (a refused client is
     * skipped). It still TOUCHES what any resolve touches: the extractor's memo ([newPipeMemo]) and its leftover early extraction
     * (`droppedNewPipeStillRunning`), `YouTube.visitorData` when there is none yet (`awaitVisitorDataBriefly`), the cipher decoders'
     * own state, and the logs (`RESOLVE_TIMING`, `LINK_REFUSED`, the playback log). That is why the sound analysis stops while
     * any music plays (`AudioManager.isMusicActive`, second fresh review). Row 2210: the check of a song YouTube calls blocked, ahead in
     * the queue, also runs in it; it does while music plays, like the preload, which touches the same. Every other caller runs without it and resolves exactly
     * as before.
     */
    class BackgroundResolve : kotlin.coroutines.AbstractCoroutineContextElement(Key) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<BackgroundResolve>
    }

    private suspend fun isBackgroundResolve(): Boolean = kotlinx.coroutines.currentCoroutineContext()[BackgroundResolve] != null

    /**
     * Per-resolve stage timing (slow-start telemetry). ONE instance per playerResponseForPlayback call,
     * threaded down the pipeline; exactly ONE summary line is emitted per completed resolve (success,
     * failure or cancellation) via Timber + PlaybackLogManager, so the shareable playback log turns every
     * slow start into attributable per-stage data. PRIVACY: only the video id and timings/counters/client
     * names are logged — never titles, artists or any other user-identifying data (registry lesson).
     * Overhead is trivial: SystemClock.elapsedRealtime deltas into plain Long fields — no allocations in
     * the client loop; the summary string is built once, at emit time.
     */
    class ResolveTiming(private val videoId: String) {
        private val startedAtMs = SystemClock.elapsedRealtime()
        var dbMs: Long = -1        // caller's pre-resolve Room reads (MusicService runBlocking blocks)
        var qobuzMs: Long = -1     // LOSSLESS-only Qobuz block wall time (-1 = block not entered)
        var saavnMs: Long = -1     // SAAVN/lossless-fallback Saavn block wall time (-1 = not entered)
        var stsMs: Long = -1       // time BLOCKED awaiting the async signature timestamp (-1 = never awaited)
        var potMs: Long = 0        // PoToken generation (initial + lazy) wall time
        var playerMs: Long = 0     // cumulative /player call wall time
        var playerCalls: Int = 0   // /player calls attempted (main + fallbacks, across retries)
        var urlMs: Long = 0        // findUrlOrNull (cipher/NewPipe URL extraction) wall time
        var headMs: Long = 0       // cumulative validateStatus HEAD wall time
        var headCount: Int = 0
        var ntrMs: Long = 0        // n-transform wall time (EJS solver + cipher retry)
        var attempts: Int = 0      // resolvePlaybackData attempts (1 + guest/anonymous retries)
        var winner: String? = null // source that served: "qobuz" / "saavn" / a YouTube client name
        // Row 1450: who gave the winning link — "newpipe" (the extractor, whose link names ITS client in `c=`, e.g. VISIONOS)
        // or "player" (the /player answer of [winner]). Without it «winner=ANDROID_VR» read as if the link were ANDROID_VR's.
        var urlSource: String? = null
        var success: Boolean = false
        // T21 (row 983, part 1): not telemetry — this resolve's early NewPipe extraction, riding the per-resolve object
        // that already reaches every step (findUrlOrNull via resolvePlaybackData, and the rescue). See [EarlyNewPipe].
        var earlyNewPipe: EarlyNewPipe? = null

        fun addStsWait(deltaMs: Long) {
            stsMs = (if (stsMs < 0) 0L else stsMs) + deltaMs
        }

        fun emit() {
            val total = SystemClock.elapsedRealtime() - startedAtMs
            fun ms(v: Long) = if (v < 0) "-" else "${v}ms"
            val line = "id=$videoId total=${total}ms ok=$success db=${ms(dbMs)} sts=${ms(stsMs)} " +
                "pot=${potMs}ms qobuz=${ms(qobuzMs)} saavn=${ms(saavnMs)} " +
                "clients=$playerCalls player=${playerMs}ms url=${urlMs}ms " +
                "head=${headCount}x/${headMs}ms ntr=${ntrMs}ms attempts=$attempts winner=${winner ?: "-"} src=${urlSource ?: "-"}"
            Timber.tag(TAG).i("RESOLVE_TIMING %s", line)
            PlaybackLogManager.log(PlaybackLogLevel.INFO, "RESOLVE_TIMING", line)
        }
    }

    // NOTE: deliberately NOT an object-level field. Resolves overlap — the media3 loader, the queue
    // PRELOAD loop, downloads, export and preview all resolve concurrently, and a preload's reset would
    // routinely erase the playing track's result (or vice versa) across a window up to RESOLVE_TIMEOUT_MS.
    // The flag is created per call and threaded down instead.

    suspend fun playerResponseForPlayback(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        context: android.content.Context? = null,
        knownArtist: String? = null,
        knownTitle: String? = null,
        knownDurationMs: Long? = null,
        isDownload: Boolean = false,
        // RINGTONE-ONLY opt-in: pick the SMALLEST audio format instead of the Hi-Res one (the ringtone
        // trimmer keeps a few seconds anyway, so transfer size matters more than bitrate). Every other
        // caller keeps the default (false) and its selection is byte-identical to before.
        preferSmallestAudio: Boolean = false,
        // TELEMETRY ONLY: wall time the caller already spent on its own pre-resolve DB reads (the
        // MusicService resolver's runBlocking Room blocks), folded into the RESOLVE_TIMING line. -1 = n/a.
        preResolveDbMs: Long = -1,
        // Registry 811 (owner H6b): opt-in for the LISTENING resolves only (playback, preload, refresh-ahead) — the
        // per-network quality (NetworkStreamQuality) decides, now, whether this stream takes the saver pick. Downloads,
        // export, Cast, preview and probes keep the default (false) and resolve exactly as before.
        networkAwareQuality: Boolean = false,
    ): Result<PlaybackData> {
        // Slow-start telemetry: exactly ONE summary line per resolve, emitted in `finally` so a caller's
        // timeout-cancellation still leaves an attributable line (those ARE the slow starts). The line
        // carries the video id + stage timings only — never titles/artists.
        val timing = ResolveTiming(videoId)
        timing.dbMs = preResolveDbMs
        val networkEpoch = NetworkState.epoch.value // row 1541
        try {
            // T21 (row 983, part 1): the extraction starts now, alongside /player (and the visitor wait).
            // Row 1453 (battery): an id whose extractor links are being refused does not start an extraction nobody takes.
            timing.earlyNewPipe = if (NewPipeRefusals.refusedTwice(videoId)) null else startEarlyNewPipe(videoId)
            awaitVisitorDataBriefly()
            val saverAudio = networkAwareQuality &&
                iad1tya.echo.music.playback.NetworkStreamQuality.saverForCurrentNetwork(connectivityManager)
            // Row 1490 (battery): every audio client's links of this id were refused just now, so asking /player again would only
            // hand out more refused links (≈7 resolves per tap in the owner's log). Fails at once; the extractor rescue keeps its try.
            val inner = if (ClientRefusals.allAudioClientsRefused(videoId)) {
                Timber.tag(TAG).i("CLIENT_SKIP id=%s all refused", videoId)
                Result.failure(StreamResolutionException("No hay ninguna fuente disponible para esta canción"))
            } else playerResponseForPlaybackImpl(
                videoId, playlistId, audioQuality, connectivityManager, context,
                knownArtist, knownTitle, knownDurationMs, isDownload, preferSmallestAudio, timing, saverAudio,
            )
            val result = if (inner.isFailure) newPipeAudioRescue(videoId, inner, preferSmallestAudio, timing) ?: inner else inner
            timing.success = result.isSuccess
            return result.map { it.copy(networkSaver = saverAudio, networkEpoch = networkEpoch) }
        } finally {
            timing.earlyNewPipe?.drop()
            timing.emit()
        }
    }

    /**
     * Owner 2026-12-02: «en el primer inicio, recién instalado o después de restaurar una copia, pongo una canción y nunca empieza
     * o le cuesta, y a veces pasa a la segunda y empieza». On a fresh install there is no visitorData yet (a
     * restore used to clear it through a post-restore re-seed; since row 1175 a restore keeps it); App's collector is
     * fetching one, but the first resolve went out without it (no poToken
     * session, a guest request YouTube often refuses) and only the next song had it. Waits for it, at most
     * [VISITOR_DATA_WAIT_MS], polling a field (no network of its own); returns at once in every other case.
     */
    private suspend fun awaitVisitorDataBriefly() {
        if (YouTube.visitorData != null) return
        val deadline = SystemClock.elapsedRealtime() + VISITOR_DATA_WAIT_MS
        while (YouTube.visitorData == null && SystemClock.elapsedRealtime() < deadline) kotlinx.coroutines.delay(100)
        if (YouTube.visitorData == null) {
            YouTube.visitorData().getOrNull()?.let { YouTube.visitorData = it }
        }
        Timber.tag(logTag).i("VISITOR_WAIT ready=%b", YouTube.visitorData != null)
    }

    private const val VISITOR_DATA_WAIT_MS = 3_000L

    private suspend fun playerResponseForPlaybackImpl(
        videoId: String,
        playlistId: String?,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        context: android.content.Context?,
        knownArtist: String?,
        knownTitle: String?,
        knownDurationMs: Long?,
        isDownload: Boolean,
        preferSmallestAudio: Boolean,
        timing: ResolveTiming,
        saverAudio: Boolean,
    ): Result<PlaybackData> {
        // 2026-08-23 owner directive: LOSSLESS (Qobuz) and SAAVN (JioSaavn) are non-SimpMusic providers
        // and are removed — resolve them through the YouTube cascade instead of failing.
        @Suppress("NAME_SHADOWING")
        val audioQuality = when (audioQuality) {
            AudioQuality.LOSSLESS, AudioQuality.SAAVN -> AudioQuality.OPUS
            else -> audioQuality
        }

        // Qobuz (LOSSLESS) and JioSaavn (SAAVN) resolution removed (owner directive 2026-09-14): every
        // quality resolves through the YouTube Opus cascade below.

        // BOUND the YouTube resolve (fix #4). The 12-client fallback loop can, for an unserveable song,
        // spend a long time hopping clients + HEAD-validating dead URLs — which the user saw as an endless
        // "loading" / fake "no internet". Cap the wall-clock: on timeout, surface a NO_STREAM dead-end so
        // the loader SKIPS the song instead of hanging. NOTE: resolvePlaybackData's internal runCatching
        // swallows the timeout's CancellationException into a Result.failure, so withTimeoutOrNull returns
        // that failed Result (not null); we detect the swallowed cancellation and remap it to a typed
        // StreamResolutionException so the loader routes it to NO_STREAM (never a network error).
        // Per-call, not shared: see the note next to AUTH_SHAPED_STATUSES.
        val authShaped = java.util.concurrent.atomic.AtomicBoolean(false)
        val ageGated = java.util.concurrent.atomic.AtomicBoolean(false)
        suspend fun boundedResolve(noLogin: Boolean = false): Result<PlaybackData> {
            val timeoutReason = "La canción tardó demasiado en resolverse"
            authShaped.set(false)
            ageGated.set(false)
            val r = kotlinx.coroutines.withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
                resolvePlaybackData(videoId, playlistId, audioQuality, connectivityManager, preferSmallestAudio = preferSmallestAudio, noLogin = noLogin, authShaped = authShaped, ageGated = ageGated, timing = timing, saverAudio = saverAudio)
            } ?: return Result.failure(StreamResolutionException(timeoutReason))
            return if (r.exceptionOrNull() is java.util.concurrent.CancellationException) {
                Result.failure(StreamResolutionException(timeoutReason))
            } else r
        }

        val firstAttempt = boundedResolve()
        // Row 1691: a background resolve stops here (see [BackgroundResolve]).
        if (isBackgroundResolve()) return firstAttempt
        // Cualquier acierto limpia la racha: unas pocas canciones legítimamente no disponibles a lo
        // largo de una tarde normal no deben sumarse hasta parecer un rechazo de identidad.
        firstAttempt.onSuccess { identityRejections.recordSuccess() }

        if (firstAttempt.isFailure && YouTube.cookie == null) {
            Timber.tag(TAG).w("Playback failed for guest. Rotating session and retrying...")
            PlaybackLogManager.log(PlaybackLogLevel.BOT, "Playback failed for guest", "Triggering bot detection mitigation (rotating guest session)")
            BotDetectionMitigator.rotateGuestSession()
            val retryResult = boundedResolve()
            retryResult.onSuccess { BotDetectionMitigator.notifyPlaybackSuccess() }
            return finishWithEmbeddedFallback(videoId, retryResult, ageGated.get())
        }

        // SIGNED IN and the failure is auth-shaped: retry this ONE song anonymously.
        //
        // Recovery used to be gated on `cookie == null` — guests only — so a logged-in user whose cookie had
        // gone stale had no way back: every track burned the whole 12-client loop up to RESOLVE_TIMEOUT_MS
        // and surfaced as "song unavailable". Nothing detects a dead cookie on its own (forgetAccount is
        // manual), so the only escape was signing out and back in by hand.
        //
        // The account is NOT touched: `noLogin` is threaded per request (same shape as browse(noLogin)),
        // never a temporary write to the shared YouTube.cookie — playback and the crossfade prefetch resolve
        // concurrently, so interleaved save/restore could strand the cookie at null and sign the user out.
        //
        // Independent of the cipher/player-rotation path: playabilityStatus is decided server-side before
        // any signature work, so this survives a correct cipher config.
        //
        // An age gate arrives as LOGIN_REQUIRED too, which this retry cannot tell from a dead session. So it runs FIRST only when
        // the age gate was not met (it would drop the very account that can confirm the age), and as the LAST step for an age
        // gate that neither the client chain nor the signed-in WebView opened — a stale session still gets its recovery.
        val firstAgeGated = ageGated.get()
        val staleSessionShaped = firstAttempt.isFailure && YouTube.cookie != null &&
            (authShaped.get() || identityRejections.isIdentityShaped)
        suspend fun anonymousRetry(): Result<PlaybackData>? {
            Timber.tag(TAG).w("Auth-shaped failure while signed in — rotating the guest session and retrying anonymously")
            PlaybackLogManager.log(
                PlaybackLogLevel.BOT,
                "Auth-shaped playback failure while signed in",
                "Your saved YouTube session looks expired — refreshing an anonymous session and retrying this song",
            )
            // Rotate the guest session BEFORE the anonymous retry, exactly as the guest branch above does.
            // The failing signed-in request already fell through login-free clients (MAIN_CLIENT = ANDROID_VR
            // carries no cookie/poToken), so a plain LOGIN_REQUIRED here usually means YouTube has soft-flagged
            // the IP / device / visitorData, NOT just the stored cookie — and a plain anonymous retry would
            // reuse that same flagged visitorData and fail identically. refreshVisitorData() gets a clean
            // anonymous identity. It touches ONLY visitorData (anonymous device id); the account cookie and
            // dataSyncId are never written, so the user stays signed in for library-aware calls.
            runCatching { BotDetectionMitigator.rotateGuestSession() }
            val anonResult = boundedResolve(noLogin = true)
            if (anonResult.isSuccess) {
                Timber.tag(TAG).w("Anonymous retry succeeded — the stored cookie or the old guest session was stale")
                BotDetectionMitigator.notifyPlaybackSuccess()
                PlaybackLogManager.log(
                    PlaybackLogLevel.BOT,
                    "Anonymous retry succeeded",
                    "Playback recovered without the login cookie; signing in again would restore library-aware results",
                )
                return anonResult
            }
            return null
        }
        if (staleSessionShaped && !ageGated.get()) {
            anonymousRetry()?.let { return it }
        }

        firstAttempt.onSuccess { BotDetectionMitigator.notifyPlaybackSuccess() }
        val finished = finishWithEmbeddedFallback(videoId, firstAttempt, firstAgeGated)
        if (finished.isFailure && staleSessionShaped && firstAgeGated) {
            anonymousRetry()?.let { return it }
        }
        return finished
    }

    /**
     * Row 514 (owner 2026-10-29, log share_all_diagnostics_2: «en modo audio no me reproduce nada y entra en un bucle… lo cambio
     * a vídeo y sí reproduce»). The audio path asks InnerTube /player through exactly two identities (ANDROID_VR, IOS) and, when
     * BOTH are refused, gives up WITHOUT ever asking the extractor — 60 of 60 attempts in that log ended `UNPLAYABLE` /
     * HTTP 400 with `url=0ms`, every song of the queue was skipped as «no disponible», and the queue ran dry. Video mode plays
     * the very same ids because it takes its URL from NewPipe's extractor, not from /player. So when the cascade fails the
     * extractor gets ONE try at the same song, audio-only, before the song is declared unplayable.
     *
     * Only a typed dead-end ([StreamResolutionException]) is rescued — never a cancellation or the user leaving. Bounded by
     * [NEWPIPE_RESCUE_TIMEOUT_MS] so a blocked extractor cannot stretch the skip. The URL comes out of NewPipe with its `n`
     * already deobfuscated, exactly as in [findUrlOrNull]. Logs the video id and the itag only (AGENTS.md rule 4).
     */
    private suspend fun newPipeAudioRescue(
        videoId: String,
        failed: Result<PlaybackData>,
        preferSmallestAudio: Boolean,
        timing: ResolveTiming,
    ): Result<PlaybackData>? {
        val error = failed.exceptionOrNull() as? StreamResolutionException ?: return null
        // Row 1453: the extractor's links of this id are being refused right now (NewPipeRefusals), so its rescue link would be too.
        // Row 1457: only after two refusals — one transient refusal keeps the rescue, which often is the only working link.
        if (NewPipeRefusals.refusedTwice(videoId)) return null
        val startedMs = SystemClock.elapsedRealtime()
        val streams = kotlinx.coroutines.withTimeoutOrNull(NEWPIPE_RESCUE_TIMEOUT_MS) {
            // T21 (row 983, part 1): no client took the early extraction — it is the one this rescue would start.
            timing.earlyNewPipe?.take() ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                extractNewPipe(videoId)
            }
        }.orEmpty()
        val pick = pickNewPipeAudio(streams, preferSmallestAudio)
        val tookMs = SystemClock.elapsedRealtime() - startedMs
        if (pick == null) {
            // The itags (numbers, never the URLs) say WHAT the extractor did hand over when it is not audio.
            val itags = streams.map { it.first }
            Timber.tag(TAG).i("NEWPIPE_AUDIO_RESCUE id=%s none (itags=%s, %dms)", videoId, itags, tookMs)
            PlaybackLogManager.log(PlaybackLogLevel.INFO, "NEWPIPE_AUDIO_RESCUE", "id=$videoId none itags=$itags ${tookMs}ms")
            return null
        }
        val (itag, url) = pick
        Timber.tag(TAG).i("NEWPIPE_AUDIO_RESCUE id=%s itag=%d after '%s' (%dms)", videoId, itag, error.javaClass.simpleName, tookMs)
        PlaybackLogManager.log(PlaybackLogLevel.INFO, "NEWPIPE_AUDIO_RESCUE", "id=$videoId itag=$itag ${tookMs}ms")
        timing.winner = "newpipe"
        timing.urlSource = "newpipe" // row 1453
        // A success also ends the «this session is being refused» streak that [identityRejections] was counting.
        if (!isBackgroundResolve()) identityRejections.recordSuccess() // row 1691
        val format = PlayerResponse.StreamingData.Format(
            itag = itag,
            url = url,
            mimeType = mimeTypeForAudioItag(itag),
            bitrate = 0,
            width = null,
            height = null,
            contentLength = CapturedStream.contentLengthOf(url),
            quality = "tiny",
            fps = null,
            qualityLabel = null,
            averageBitrate = null,
            audioQuality = null,
            approxDurationMs = CapturedStream.durationMsOf(url),
            audioSampleRate = null,
            audioChannels = null,
            loudnessDb = null,
            lastModified = null,
            signatureCipher = null,
            cipher = null,
            audioTrack = null,
        )
        return Result.success(
            PlaybackData(
                audioConfig = null,
                videoDetails = null,
                playbackTracking = null,
                format = format,
                streamUrl = url,
                streamExpiresInSeconds = CapturedStream.expiresInSeconds(url, System.currentTimeMillis() / 1000),
                fromNewPipe = true, // row 1452
            ),
        )
    }

    private const val NEWPIPE_RESCUE_TIMEOUT_MS = 12_000L

    /**
     * Called exactly ONCE per [playerResponseForPlaybackImpl] call, only at its true last-resort
     * exit point (never inside [resolvePlaybackData]/[boundedResolve], which can run up to 3 times
     * per song — hooking there would fire the fallback up to 3x, stacking ~10s each). A success
     * here is behaviorally identical to a normal cascade success from the caller's point of view;
     * a null (fallback also failed/timed out/backed off) preserves today's exact failure, just
     * ~10s later.
     */
    private suspend fun finishWithEmbeddedFallback(videoId: String, result: Result<PlaybackData>, ageGated: Boolean): Result<PlaybackData> {
        // 2026-08-23, owner directive: audio is asked only through the SimpMusic providers; the WebView scrape stayed OFF for
        // generic failures (it cost ~10 s per failing song and every log showed it blocked anyway).
        // 2026-10-19, owner order: an age-restricted song must play with the signed-in account "a toda costa" and YouTube's
        // own web player does exactly that. So the WebView comes back for ONE case and no other: the whole client chain
        // ended in an age gate AND the account is signed in. Guests, region locks, deleted songs and every other failure
        // keep returning `result` untouched.
        if (result.isSuccess || !ageGated || YouTube.cookie.isNullOrBlank()) return result
        val resolved = EmbeddedPlayerUrlResolver.tryResolve(videoId) ?: return result
        val url = resolved.streamUrl
        val itag = CapturedStream.itagOf(url)
        val format = PlayerResponse.StreamingData.Format(
            itag = itag,
            url = url,
            mimeType = CapturedStream.mimeTypeOf(url),
            bitrate = 0,
            width = null,
            height = null,
            contentLength = CapturedStream.contentLengthOf(url),
            quality = "tiny",
            fps = null,
            qualityLabel = null,
            averageBitrate = null,
            audioQuality = null,
            approxDurationMs = CapturedStream.durationMsOf(url),
            audioSampleRate = null,
            audioChannels = null,
            loudnessDb = null,
            lastModified = null,
            signatureCipher = null,
            cipher = null,
            audioTrack = null,
        )
        return Result.success(
            PlaybackData(
                audioConfig = null,
                videoDetails = null,
                playbackTracking = null,
                format = format,
                streamUrl = url,
                streamExpiresInSeconds = CapturedStream.expiresInSeconds(url, System.currentTimeMillis() / 1000),
                fallbackRequestHeaders = resolved.requestHeaders,
            ),
        )
    }

    private suspend fun resolvePlaybackData(
        videoId: String,
        playlistId: String? = null,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferVideo: Boolean = false,
        videoMaxHeight: Int? = null,
        preferSmallestAudio: Boolean = false,
        // Only a MUXED progressive stream (picture AND sound in one file: itag 22 / 18). The Cast receiver cannot merge
        // two streams, so Cast asks for this; every other caller leaves it false and resolves exactly as before.
        muxedOnly: Boolean = false,
        // Resolve this ONE song without the login cookie (stale-session recovery). Threaded down to every
        // YouTube.player call below rather than mutating the shared YouTube.cookie, which is not safe:
        // playback and the crossfade prefetch resolve concurrently.
        noLogin: Boolean = false,
        // Reports back whether any client refused for session reasons. Caller-owned so concurrent
        // resolves cannot clobber each other.
        authShaped: java.util.concurrent.atomic.AtomicBoolean? = null,
        // Set when an age gate was met and the whole recovery chain failed: the caller then skips the anonymous retry.
        ageGated: java.util.concurrent.atomic.AtomicBoolean? = null,
        // Slow-start telemetry sink, owned by playerResponseForPlayback. Null for the video-mode paths
        // (videoStreamUrl/videoStreamUrlDiag), which then simply record nothing.
        timing: ResolveTiming? = null,
        // Registry 811 (owner H6b): this network wants the saver pick (NetworkStreamQuality). Default false = as before.
        saverAudio: Boolean = false,
    ): Result<PlaybackData> = runCatching {
        if (timing != null) timing.attempts++
        // Per call, never shared (playback and the crossfade prefetch resolve concurrently): did every client attempt that
        // failed fail for lack of internet? Read only at the "all clients failed" dead end below.
        val clientFailures = ClientFailureTally()
        Timber.tag(logTag).d("Fetching player response for videoId: $videoId, playlistId: $playlistId")
        PlaybackLogManager.log(PlaybackLogLevel.INFO, "Resolving playback data", "Video: $videoId")

        val isUploadedTrack = playlistId == "MLPT" || playlistId?.contains("MLPT") == true

        // `&& !noLogin` is what makes the anonymous retry ACTUALLY anonymous. Without it this recompute
        // stayed true on the retry, so the poToken below was minted with the account's dataSyncId (:599)
        // and the request went out WITHOUT the cookie — a session bound to an account, sent with no auth,
        // which YouTube rejects as LOGIN_REQUIRED. That is precisely what the owner's Redmi log shows:
        // "Auth-shaped failure ... retrying anonymously" immediately followed by another LOGIN_REQUIRED.
        // With this, the whole resolve behaves as a guest on the retry — visitorData poToken, guest client
        // selection, no logged-in metadata fetch — which is how logged-out playback normally works.
        val isLoggedIn = YouTube.cookie != null && !noLogin
        Timber.tag(logTag).d("Session authentication status: ${if (isLoggedIn) "Logged in" else "Not logged in"}${if (noLogin) " (anonymous retry)" else ""}")


        // ASYNC sts (slow-start fix): started NOW so it computes in parallel with the network calls, and
        // awaited ONLY at clients that actually send it (client.useSignatureTimestamp — InnerTube discards
        // it otherwise, so the request bytes per client are identical to before). The old eager call
        // serialized a potentially multi-second cold NewPipe player.js parse ahead of EVERY first resolve
        // for a value the main client (ANDROID_VR) throws away. Only WHEN the work happens changed.
        val stsDeferred = signatureTimestampAsync(videoId)
        suspend fun awaitSts(): SignatureTimestampResult {
            val stsWaitStartMs = SystemClock.elapsedRealtime()
            val sts = stsDeferred.await()
            timing?.addStsWait(SystemClock.elapsedRealtime() - stsWaitStartMs)
            return sts
        }

        
        var poToken: PoTokenResult? = null
        // `?: visitorData` is NOT redundant — it is the recovery path for registry #29. dataSyncId is only
        // ever derived AT LOGIN (unlike visitorData, which is re-fetched), so a logged-in account left with a
        // null dataSyncId produces sessionId == null, no poToken is generated for any poToken-requiring
        // client, those clients fail, and the resolve burns its 30s budget hopping between them — surfacing
        // to the user as "this song is unavailable". prewarmPoToken already had this fallback; the REAL
        // resolve path did not, which is why the recovery never actually reached anyone.
        val sessionId = (if (isLoggedIn) YouTube.dataSyncId else YouTube.visitorData) ?: YouTube.visitorData
        if (MAIN_CLIENT.useWebPoTokens && sessionId != null) {
            Timber.tag(logTag).d("Generating PoToken for MAIN_CLIENT with sessionId")
            val potStartMs = SystemClock.elapsedRealtime()
            try {
                poToken = poTokenGenerator.getWebClientPoToken(videoId, sessionId)
                if (poToken != null) {
                    Timber.tag(logTag).d("PoToken generated successfully")
                }
            } catch (e: Exception) {
                Timber.tag(logTag).e(e, "PoToken generation failed: ${e.message}")
            }
            timing?.let { it.potMs += SystemClock.elapsedRealtime() - potStartMs }
        }

        
        Timber.tag(logTag).d("Attempting to get player response using MAIN_CLIENT: ${MAIN_CLIENT.clientName}")
        PlaybackLogManager.log(PlaybackLogLevel.DEBUG, "Trying ${MAIN_CLIENT.clientName} (Main)")

        // Run the main stream request and the optional metadata request IN PARALLEL — they are independent
        // network calls, so overlapping them (instead of back-to-back) cuts the start time. The metadata
        // (watch-history + loudness audioConfig) needs no stream poToken; it is time-capped so it can never
        // delay playback, and audioConfig/videoDetails fall back to the main response when it is null.
        // T21 (registry row 983, part 3): nothing that picks or validates the stream URL reads the metadata, so it is
        // awaited only once the URL is validated (end of this resolve), not before the URL step. Its job is a child of this
        // resolve (cancelled with it), not of the block below, which therefore no longer waits for it.
        val resolveScope = kotlinx.coroutines.CoroutineScope(kotlin.coroutines.coroutineContext)
        val resolved = kotlinx.coroutines.coroutineScope {
            val metadataDeferred = if (isLoggedIn) {
                resolveScope.async(kotlinx.coroutines.Dispatchers.IO) {
                    // The sts wait gets its OWN bounded budget so a cold player.js parse can't consume
                    // the metadata fetch's 3s window (that starved the side-fetch on first-resolve cold
                    // starts → watch-history/audioConfig silently fell back to the main response). If the
                    // sts isn't ready in time the request goes WITHOUT it — InnerTube simply omits
                    // playbackContext, and the metadata fields we consume don't need signed formats.
                    // (Raw await, not awaitSts: this parallel wait must not pollute the sts= metric.)
                    val stsForMeta = if (METADATA_CLIENT.useSignatureTimestamp) {
                        kotlinx.coroutines.withTimeoutOrNull(2500L) {
                            runCatching { stsDeferred.await().timestamp }.getOrNull()
                        }
                    } else null
                    kotlinx.coroutines.withTimeoutOrNull(3000L) {
                        runCatching {
                            YouTube.player(
                                videoId, playlistId, METADATA_CLIENT,
                                stsForMeta,
                                null, noLogin = noLogin,
                            ).getOrNull()
                        }.getOrNull()
                    }
                }
            } else null
            // Video mode needs a client that actually returns VIDEO adaptive formats. MAIN_CLIENT
            // (ANDROID_VR) is audio-focused and returns no usable video, so for video we query
            // VIDEO_CLIENT (TVHTML5), which reliably returns adaptive video. The player then merges this
            // video-only track with the (separately resolved, MAIN_CLIENT) audio track. Audio is untouched.
            // getOrNull (NOT getOrThrow): a MAIN_CLIENT failure / non-OK response must NOT abort the whole
            // resolution (fix #5). A null (or non-OK) main response now falls through to the
            // STREAM_FALLBACK_CLIENTS loop (startIndex is forced to 0 below when main is null), so
            // region-locked / members-only / deleted-but-listed songs still get EVERY fallback client
            // instead of dead-ending on the very first client.
            val main = run {
                // 2026-08-23: the logged-in skip that used to live here was a workaround for the OLD
                // burned ANDROID_VR_1_43_32 persona (hard LOGIN_REQUIRED 100% of the time). With the
                // SimpMusic 1.65.10 fingerprint the evidence flipped — owner's device log 14:15 shows
                // MAIN_CLIENT winning for logged-in resolves — while the skip kept routing logged-in
                // songs into the burned TVHTML5/WEB_REMIX fallbacks. MAIN_CLIENT now always gets its
                // shot; ANDROID_VR is loginSupported=false so it carries no cookie even when signed in.
                // Await the async sts only when this client sends it (VIDEO_CLIENT/TVHTML5 does;
                // MAIN_CLIENT/ANDROID_VR never) — the wait (if any) lands in sts=, the call in player=.
                val mainClient = if (preferVideo) VIDEO_CLIENT else MAIN_CLIENT
                val mainSts = if (mainClient.useSignatureTimestamp) awaitSts().timestamp else null
                val mainCallStartMs = SystemClock.elapsedRealtime()
                // .onFailure BEFORE .getOrNull(): the main client's real error (403, a parse break, a
                // rejected poToken) used to be destroyed here, so a fleet-wide main-client outage and a
                // single region-locked song produced the SAME log line — "no response". Naming the
                // client and the exception is what makes those two distinguishable without guessing.
                val response = if (preferVideo) {
                    YouTube.player(
                        videoId, playlistId, VIDEO_CLIENT,
                        mainSts, null, noLogin = noLogin,
                    ).onFailure { logClientFailure(VIDEO_CLIENT.clientName, videoId, it); clientFailures.record(it) }.onSuccess { clientFailures.answered() }.getOrNull()
                } else {
                    YouTube.player(
                        videoId, playlistId, MAIN_CLIENT,
                        mainSts, poToken?.playerRequestPoToken, noLogin = noLogin,
                    ).onFailure { logClientFailure(MAIN_CLIENT.clientName, videoId, it); clientFailures.record(it) }.onSuccess { clientFailures.answered() }.getOrNull()
                }
                timing?.let {
                    it.playerMs += SystemClock.elapsedRealtime() - mainCallStartMs
                    it.playerCalls++
                }
                response
            }
            main to metadataDeferred
        }
        var mainPlayerResponse = resolved.first
        val metadataDeferred = resolved.second

        
        if (isUploadedTrack || playlistId?.contains("MLPT") == true) {
            // Debug level: formatted only in debug builds. No title or id (AGENTS.md rule 4).
            Timber.tag(logTag).d(
                "Uploaded track main response: status=%s streamingData=%b adaptiveFormats=%d",
                mainPlayerResponse?.playabilityStatus?.status,
                mainPlayerResponse?.streamingData != null,
                mainPlayerResponse?.streamingData?.adaptiveFormats?.size ?: 0,
            )
        }

        var usedAgeRestrictedClient: YouTubeClient? = null
        var wasOriginallyAgeRestricted: Boolean

        
        
        
        
        
        val mainStatus = mainPlayerResponse?.playabilityStatus?.status
        val isAgeRestrictedFromResponse = mainStatus != null && mainStatus in listOf(
            "AGE_CHECK_REQUIRED",
            "AGE_VERIFICATION_REQUIRED",
            "CONTENT_CHECK_REQUIRED"
        )
        wasOriginallyAgeRestricted = isAgeRestrictedFromResponse
        // T21 (row 983, part 1): NewPipe is skipped for age-restricted songs (skipNewPipe below), so the early extraction
        // is not wanted once /player answers like one. A LOGIN_REQUIRED keeps it: the fallback pass or the rescue takes it.
        if (isAgeRestrictedFromResponse) {
            timing?.earlyNewPipe?.drop()
        }

        // AGE GATE (owner 2026-10-19: «necesito que Aura utilice mi cuenta para reproducir y evitar esto sí o sí»).
        // YouTube answers an age-gated video to the ANDROID_VR main client with LOGIN_REQUIRED (reason «Sign in to confirm
        // your age», localised), NOT with an AGE_* status, and ANDROID_VR never sends the account. The status — never the
        // reason text — triggers a recovery through the clients that serve age-gated videos with the account's cookies
        // (see [AgeGateChain] for the order and the sources): web_embedded, tv_samsung, web_creator, the legacy TV embed.
        // Each gets the real signatureTimestamp (a response without it carries ciphers the player.js cannot undo). A
        // bot-check LOGIN_REQUIRED costs a few extra requests here and falls through exactly as before.
        // True once the main client answered with an age-gate-shaped status, whatever happens next (recovered or not).
        var ageGateMet = false
        // Row 1709: the chain now runs as late slots after a generic refusal (its log says so).
        var lateGateRun = false
        // What a chain step that answered OK brings: the client, its response and the PO token minted for it (if any).
        class GateHit(val client: YouTubeClient, val response: PlayerResponse, val poToken: PoTokenResult?)
        // The steps of the chain not tried yet. A step that answers OK is NOT final: its stream URL can still fail the
        // validation below (a 403 from a client whose URLs want a token), and then the next step must get its turn instead
        // of the chain ending on the first client that merely answered.
        val gateSteps = ArrayDeque<AgeGateChain.Step>()
        suspend fun tryNextGateStep(currentPoToken: PoTokenResult?): GateHit? {
            while (gateSteps.isNotEmpty()) {
                val step = gateSteps.removeFirst()
                val gateClient = when (step) {
                    AgeGateChain.Step.WEB_EMBEDDED -> WEB_EMBEDDED_PLAYER
                    AgeGateChain.Step.TV_SAMSUNG -> TVHTML5_SAMSUNG
                    AgeGateChain.Step.WEB_CREATOR -> WEB_CREATOR
                    AgeGateChain.Step.ACCOUNT_WEB_REMIX -> WEB_REMIX
                    AgeGateChain.Step.LEGACY_TV_EMBEDDED -> TVHTML5_SIMPLY_EMBEDDED_PLAYER
                }
                // web_creator and web_music (WEB_REMIX) refuse to stream without a GVS PO token (yt-dlp: required). Mint one
                // like the main web path does; without one the step is skipped, not sent blind, so a response whose URLs would
                // 403 never beats the clients that need no token.
                var gatePoToken: PoTokenResult? = null
                if (AgeGateChain.needsStreamPoToken(step)) {
                    gatePoToken = currentPoToken ?: sessionId?.let {
                        try {
                            poTokenGenerator.getWebClientPoToken(videoId, it)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    if (gatePoToken == null) {
                        Timber.tag(TAG).i("AGE_GATE client=${gateClient.clientName} step=$step loggedIn=$isLoggedIn potoken=unavailable")
                        continue
                    }
                }
                val gateSts = if (gateClient.useSignatureTimestamp) awaitSts().timestamp else null
                val gateResponse = YouTube.player(videoId, playlistId, gateClient, gateSts, gatePoToken?.playerRequestPoToken, noLogin = noLogin)
                    .onFailure { logClientFailure(gateClient.clientName, videoId, it); clientFailures.record(it) }.onSuccess { clientFailures.answered() }
                    .getOrNull()
                val gateStatus = gateResponse?.playabilityStatus?.status
                // Client name and status only — never the reason, the body or the cookie (log privacy, AGENTS.md rule 4).
                Timber.tag(TAG).i(
                    "AGE_GATE client=${gateClient.clientName} step=$step loggedIn=$isLoggedIn status=$gateStatus" +
                        (if (gatePoToken != null) " potoken=ok" else "") + (if (lateGateRun) " cause=generic" else ""),
                )
                if (gateStatus == "OK" && gateResponse != null && gateResponse.streamingData != null) return GateHit(gateClient, gateResponse, gatePoToken)
            }
            return null
        }
        val ageShaped = AgeGateChain.isAgeGateShaped(mainStatus, mainPlayerResponse?.playabilityStatus?.desktopLegacyAgeGateReason)
        // Row 1709: a generic refusal gets the chain's clients too, but only after every other client (the late slots below).
        val lateGate = !ageShaped && !preferVideo && AgeGateChain.isRetryShaped(mainStatus)
        if (ageShaped) {
            ageGateMet = true
            gateSteps.addAll(AgeGateChain.order(isLoggedIn))
            val hit = tryNextGateStep(poToken)
            if (hit != null) {
                mainPlayerResponse = hit.response
                usedAgeRestrictedClient = hit.client
                // The stream URL of a token-bound client carries the matching `pot=` (see the URL step below).
                if (hit.poToken != null) poToken = hit.poToken
                // NewPipe cannot extract age-gated videos: findUrlOrNull skips it for these.
                wasOriginallyAgeRestricted = true
            } else {
                // The anonymous retry cannot help an age gate (it drops the very account that could confirm the age).
                ageGated?.set(true)
            }
        }

        // NOTE (fix #5): a null mainPlayerResponse is NO LONGER a hard failure/abort. We fall through to
        // the STREAM_FALLBACK_CLIENTS loop (startIndex forced to 0 below when main is null) so every
        // fallback client still gets a chance instead of dead-ending here.
        if (mainPlayerResponse == null) {
            Timber.tag(logTag).w("MAIN_CLIENT returned no response; continuing into fallback clients from index 0")
        }



        // T21 (row 983, part 3): the main response's fallbacks, taken here as before; the metadata's values win at the end.
        val mainAudioConfig = mainPlayerResponse?.playerConfig?.audioConfig
        val mainVideoDetails = mainPlayerResponse?.videoDetails
        val mainPlaybackTracking = mainPlayerResponse?.playbackTracking
        var format: PlayerResponse.StreamingData.Format? = null
        var streamUrl: String? = null
        var streamFromNewPipe = false // row 1452: who gave [streamUrl]
        var streamExpiresInSeconds: Int? = null
        var streamPlayerResponse: PlayerResponse? = null
        // Carries the most recent real playability reason seen while iterating clients, so an
        // all-clients-exhausted dead-end can surface WHY (region-locked, members-only, …) to the user.
        var lastPlayabilityReason: String? = null
        // Owner 2026-10-06 (unavailable songs): true while EVERY client that refused this song refused it
        // with a CONTENT verdict (UNPLAYABLE / ERROR). One session-shaped refusal (LOGIN_REQUIRED, a bot
        // check…) and the dead end can no longer be blamed on the song.
        var onlyContentRefusals: Boolean? = null
        var retryMainPlayerResponse: PlayerResponse? = if (usedAgeRestrictedClient != null) mainPlayerResponse else null


        val currentStatus = mainPlayerResponse?.playabilityStatus?.status
        var isAgeRestricted = currentStatus != null && currentStatus in listOf(
            "AGE_CHECK_REQUIRED",
            "AGE_VERIFICATION_REQUIRED",
            "CONTENT_CHECK_REQUIRED"
        )

        if (isAgeRestricted) {
            Timber.tag(logTag).d("Content is still age-restricted (status: $currentStatus), will try fallback clients")
            Timber.tag(TAG).i("Age-restricted content detected: videoId=$videoId, status=$currentStatus")
        }


        val isPrivateTrack = mainPlayerResponse?.videoDetails?.musicVideoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"




        val startIndex = when {
            mainPlayerResponse == null -> 0   // no main response to reuse → straight into the fallback clients
            isPrivateTrack -> 1
            isAgeRestricted -> 0
            else -> -1
        }

        // The slot of the main/recovered response may repeat: when the client that unlocked an age gate answered OK but its
        // URL could not be used (no URL, no expiry, failed validation), the SAME slot comes again with the next chain step,
        // so the chain is not over at the first client that merely answered. Everything else runs exactly once, as before.
        val gateRetrySlots = if (startIndex == -1 && usedAgeRestrictedClient != null && !preferVideo) gateSteps.size else 0
        // Row 1543: audio walks on into the owner's last resorts after the SimpMusic clients; video keeps its list.
        // Row 1544: a private upload keeps its old slots (none past the SimpMusic list): no last resort, whose link the private
        // branch below would return unchecked.
        val fallbackClients = if (preferVideo || isPrivateTrack) STREAM_FALLBACK_CLIENTS else STREAM_FALLBACK_CLIENTS + LAST_RESORT_AUDIO_CLIENTS
        // Row 1544: the SimpMusic clients' last /player answer — the only one the dead end may judge the song by — and whether the
        // loop ended on a last resort.
        var simpMusicPlayerResponse: PlayerResponse? = null
        var lastSlotWasLastResort = false
        // Row 1544: a refusal is learnt only on the network this resolve started on (googlevideo links name the asking IP).
        val resolveNetworkEpoch = NetworkState.epoch.value
        val backgroundResolve = isBackgroundResolve() // row 1691
        fun noteRefusal(clientName: String) {
            if (preferVideo) return
            if (backgroundResolve) return
            if (NetworkState.epoch.value != resolveNetworkEpoch) {
                Timber.tag(TAG).i("CLIENT_REFUSAL_SKIPPED id=%s c=%s (network changed)", videoId, clientName)
                return
            }
            ClientRefusals.note(videoId, clientName)
        }
        // Row 1543: the WEB_REMIX last resort's playback nonce, one per resolve (InnerTubeX PlaybackNonce.kt).
        val lastResortCpn = LastResortAudio.newCpn()
        // Row 1543: the WEB_REMIX link before its `pot=`/`cpn=`, kept for the one re-mint after a refusal.
        var lastResortBareUrl: String? = null
        val clientSlots = buildList<Int> {
            repeat(1 + gateRetrySlots) { if (startIndex == -1) add(-1) }
            for (i in maxOf(startIndex, 0) until fallbackClients.size) add(i)
        }
        // Row 1585: a main client refused on several songs just now goes after the other SimpMusic client (never removed).
        val baseOrderedSlots = if (!preferVideo && gateRetrySlots == 0 && usedAgeRestrictedClient == null && clientSlots.firstOrNull() == -1 && ClientRefusals.demoted(MAIN_CLIENT.clientName)) {
            val healthy = clientSlots.drop(1).filter { it < STREAM_FALLBACK_CLIENTS.size && !ClientRefusals.demoted(fallbackClients[it].clientName) }
            val firstResort = STREAM_FALLBACK_CLIENTS.size
            when {
                healthy.isNotEmpty() -> {
                    Timber.tag(TAG).i("CLIENT_ORDER id=%s c=%s last (demoted)", videoId, MAIN_CLIENT.clientName)
                    healthy + -1 + (clientSlots.drop(1) - healthy.toSet())
                }
                // Row 1596 (owner, beta 5: songs taking up to 9 s to start): every SimpMusic client is failing on several songs
                // just now, so the owner's first last resort (VISIONOS, «solo cuando las de SimpMusic fallen») is asked first;
                // the SimpMusic clients still follow it, then the rest.
                firstResort in clientSlots && !ClientRefusals.demoted(fallbackClients[firstResort].clientName) -> {
                    Timber.tag(TAG).i("CLIENT_ORDER id=%s c=%s first (simpmusic demoted)", videoId, fallbackClients[firstResort].clientName)
                    listOf(firstResort) + (clientSlots - firstResort)
                }
                else -> clientSlots
            }
        } else clientSlots
        val mainMovedLast = baseOrderedSlots !== clientSlots
        // Row 1709: after a generic refusal, the age chain's clients as extra last resorts, one slot per step, after all the others.
        // Second fresh review: never for a private upload, whose link is returned unchecked (row 1544).
        val lateGateSteps = if (lateGate && !isPrivateTrack) AgeGateChain.retryOrder(isLoggedIn) else emptyList()
        val orderedSlots = baseOrderedSlots + List(lateGateSteps.size) { LATE_GATE_SLOT }
        gateSteps.addAll(lateGateSteps)

        for ((slot, clientIndex) in orderedSlots.withIndex()) {
            // Row 1709: a late slot runs the next chain step and is then read like the main slot with that client's answer (the main
            // response itself is kept for the song's verdict).
            val lateSlot = clientIndex == LATE_GATE_SLOT
            if (lateSlot) {
                lateGateRun = true
                val next = tryNextGateStep(poToken) ?: continue
                retryMainPlayerResponse = next.response
                usedAgeRestrictedClient = next.client
                if (next.poToken != null) poToken = next.poToken
            }
            
            format = null
            streamUrl = null
            streamExpiresInSeconds = null
            // Row 1544: this slot is one of the owner's last resorts (VISIONOS 0.1, WEB_REMIX).
            val lastResortSlot = clientIndex >= STREAM_FALLBACK_CLIENTS.size
            lastSlotWasLastResort = lastResortSlot || lateSlot // Row 1709: a late chain step never gives the song's verdict either

            
            val client: YouTubeClient
            if (clientIndex == -1 || lateSlot) {
                if (slot > 0 && gateRetrySlots > 0) {
                    val next = tryNextGateStep(poToken) ?: continue
                    mainPlayerResponse = next.response
                    retryMainPlayerResponse = next.response
                    usedAgeRestrictedClient = next.client
                    if (next.poToken != null) poToken = next.poToken
                }
                client = if (preferVideo) VIDEO_CLIENT else (usedAgeRestrictedClient ?: MAIN_CLIENT)
                // Row 1490: this client's links for this id were refused (403) just now; the next client gets the turn.
                if (!preferVideo && ClientRefusals.isRefused(videoId, client.clientName)) {
                    Timber.tag(TAG).i("CLIENT_SKIP id=%s c=%s (refused)", videoId, client.clientName)
                    continue
                }
                streamPlayerResponse = retryMainPlayerResponse ?: mainPlayerResponse
                Timber.tag(logTag).d("Trying stream from ${if (preferVideo) "VIDEO_CLIENT" else "MAIN_CLIENT"}: ${client.clientName}")
            } else {
                
                client = fallbackClients[clientIndex]
                Timber.tag(logTag).d("Trying fallback client ${clientIndex + 1}/${fallbackClients.size}: ${client.clientName}")
                PlaybackLogManager.log(PlaybackLogLevel.DEBUG, "Trying fallback [${clientIndex + 1}/${fallbackClients.size}]", client.clientName)

                // `&& YouTube.cookie == null` dropped: it was redundant — before noLogin, isLoggedIn WAS
                // (cookie != null), so `!isLoggedIn && cookie == null` reduced to `cookie == null`, i.e.
                // just `!isLoggedIn`. Now that isLoggedIn also encodes noLogin, keeping the raw cookie check
                // would WRONGLY try login-required clients on the anonymous retry (global cookie still set),
                // sending them with no auth → LOGIN_REQUIRED again. `!isLoggedIn` alone is correct in both.
                if (client.loginRequired && !isLoggedIn) {

                    Timber.tag(logTag).d("Skipping client ${client.clientName} - requires login but user is not logged in")
                    continue
                }
                // Row 1490: asked only while its links for this id are not being refused.
                if (!preferVideo && ClientRefusals.isRefused(videoId, client.clientName)) {
                    Timber.tag(TAG).i("CLIENT_SKIP id=%s c=%s (refused)", videoId, client.clientName)
                    continue
                }
                // Row 1543: only reached once every SimpMusic client failed or was refused for this song.
                if (clientIndex >= STREAM_FALLBACK_CLIENTS.size) {
                    val skipWhy = when {
                        // InnerTubeX asks VISIONOS 0.1 only with visitorData (PlayerClientDirector.kt:278-283: without it, UNPLAYABLE).
                        !client.useWebPoTokens && YouTube.visitorData.isNullOrBlank() -> "no_visitor"
                        // Row 1543: YouTube refused a freshly minted web token within the last 30 min (Metrolist WebPoTokenHealth).
                        client.useWebPoTokens && ClientRefusals.webTokensRejected() -> "web_tokens_rejected"
                        client.useWebPoTokens && sessionId == null -> "no_session"
                        else -> null
                    }
                    Timber.tag(TAG).i("LAST_RESORT id=%s c=%s %s", videoId, client.clientName, skipWhy ?: "asked")
                    // Row 1545: a missing visitorData or session is often transient (cold start), so it is NOT noted as a 30-min refusal
                    // of this song; the skip itself costs no request, and allAudioClientsRefused reads the missing visitorData live.
                    if (skipWhy != null) continue
                }

                
                if (client.useWebPoTokens && poToken == null && sessionId != null) {
                    Timber.tag(logTag).d("Lazily generating PoToken for fallback web client: ${client.clientName}")
                    val lazyPotStartMs = SystemClock.elapsedRealtime()
                    try {
                        poToken = poTokenGenerator.getWebClientPoToken(videoId, sessionId)
                    } catch (e: Exception) {
                        Timber.tag(logTag).e(e, "Lazy PoToken generation failed")
                    }
                    timing?.let { it.potMs += SystemClock.elapsedRealtime() - lazyPotStartMs }
                }

                Timber.tag(logTag).d("Fetching player response for fallback client: ${client.clientName}")

                // Row 1543: the WEB_REMIX last resort sends no PO token with /player; its video-bound token goes on the media URL
                // (InnerTubeX: webPlayerNotRequired + webGvsRequired; «a video-bound GVS token must not be reused by the player request»).
                val lastResortWeb = clientIndex >= STREAM_FALLBACK_CLIENTS.size && client.useWebPoTokens
                if (lastResortWeb && poToken == null) {
                    Timber.tag(TAG).i("LAST_RESORT id=%s c=%s potoken=unavailable", videoId, client.clientName)
                    noteRefusal(client.clientName) // row 1544
                    continue
                }
                val clientPoToken = if (client.useWebPoTokens && !lastResortWeb) poToken?.playerRequestPoToken else null
                if (client.useWebPoTokens && !lastResortWeb && clientPoToken == null) {
                    // This client type REQUIRES a poToken to avoid the bot check — sending it without
                    // one is a predictable LOGIN_REQUIRED, indistinguishable in the shared log from "we
                    // sent a token and YouTube rejected it anyway" (a much more serious, server-side
                    // signal). Without this line both looked like the same bare "Client failed".
                    Timber.tag(logTag).w("Sending ${client.clientName} WITHOUT a poToken (generation unavailable/failed)")
                    PlaybackLogManager.log(
                        PlaybackLogLevel.WARNING,
                        "No poToken",
                        "${client.clientName} request sent with no poToken"
                    )
                }

                // Await the async sts only for clients that send it (null otherwise — identical request,
                // since InnerTube already discarded it for !useSignatureTimestamp clients).
                val clientSigTimestamp =
                    if (wasOriginallyAgeRestricted || !client.useSignatureTimestamp) null
                    else awaitSts().timestamp
                val clientCallStartMs = SystemClock.elapsedRealtime()
                streamPlayerResponse =
                    YouTube.player(videoId, playlistId, client, clientSigTimestamp, clientPoToken, noLogin = noLogin)
                        .onFailure { logClientFailure(client.clientName, videoId, it); clientFailures.record(it) }.onSuccess { clientFailures.answered() }
                        .getOrNull()
                timing?.let {
                    it.playerMs += SystemClock.elapsedRealtime() - clientCallStartMs
                    it.playerCalls++
                }
            }

            // Row 1544: what the SimpMusic clients answered; a last resort's answer never becomes the song's verdict.
            // Row 1585: a main slot moved last keeps the verdict the other SimpMusic client gave, as when it ran first.
            val verdictBeforeMain = simpMusicPlayerResponse
            if (!lastResortSlot) simpMusicPlayerResponse = streamPlayerResponse
            if (lateSlot) simpMusicPlayerResponse = verdictBeforeMain // Row 1709: a late chain step never becomes the verdict
            if (mainMovedLast && clientIndex == -1 && verdictBeforeMain != null) simpMusicPlayerResponse = verdictBeforeMain
            
            if (streamPlayerResponse?.playabilityStatus?.status == "OK") {
                val resolvedClientName = if (clientIndex < 0) (if (preferVideo) VIDEO_CLIENT else (usedAgeRestrictedClient ?: MAIN_CLIENT)).clientName else fallbackClients[clientIndex].clientName
                Timber.tag(logTag).d("Player response status OK for client: $resolvedClientName")
                PlaybackLogManager.log(PlaybackLogLevel.INFO, "Player response OK", resolvedClientName)

                
                val hasDirectUrls = streamPlayerResponse.streamingData?.adaptiveFormats
                    ?.any { !it.url.isNullOrEmpty() } == true
                val hasSignatureCipher = streamPlayerResponse.streamingData?.adaptiveFormats
                    ?.any { !it.signatureCipher.isNullOrEmpty() || !it.cipher.isNullOrEmpty() } == true

                Timber.tag(logTag).d("URL check: hasDirectUrls=$hasDirectUrls, hasSignatureCipher=$hasSignatureCipher")

                
                val responseToUse = streamPlayerResponse

                format =
                    findFormat(
                        responseToUse,
                        audioQuality,
                        connectivityManager,
                        preferVideo,
                        videoMaxHeight,
                        preferSmallestAudio,
                        muxedOnly,
                        saverAudio = saverAudio,
                    )

                if (format == null) {
                    // playabilityStatus OK does not guarantee a usable format: guest/restricted
                    // sessions can return OK with an adaptiveFormats list that has nothing audio
                    // playable in it. Without this, that case looked identical in the shared log to
                    // "this client was never tried" — undistinguishable from a real bot-block.
                    val fmtCount = responseToUse.streamingData?.adaptiveFormats?.size ?: 0
                    Timber.tag(logTag).w("No suitable format found for client: $resolvedClientName despite OK status (adaptiveFormats=$fmtCount)")
                    PlaybackLogManager.log(
                        PlaybackLogLevel.WARNING,
                        "No usable format",
                        "$resolvedClientName OK but adaptiveFormats=$fmtCount had none usable"
                    )
                    if (lastResortSlot) noteRefusal(resolvedClientName) // row 1544
                    continue
                }

                Timber.tag(logTag).d("Format found: ${format.mimeType}, bitrate: ${format.bitrate}")

                val urlStartMs = SystemClock.elapsedRealtime()
                // Row 1543: a last resort plays ITS OWN link (the extractor's VISIONOS links were already offered before it).
                val lastResort = clientIndex >= STREAM_FALLBACK_CLIENTS.size
                val urlResult = findUrlOrNull(format, videoId, responseToUse, skipNewPipe = wasOriginallyAgeRestricted || lastResort, earlyNewPipe = timing?.earlyNewPipe)
                streamUrl = urlResult?.url
                streamFromNewPipe = urlResult?.nAlreadyDeobfuscated == true
                timing?.let { it.urlMs += SystemClock.elapsedRealtime() - urlStartMs }
                if (streamUrl == null) {
                    // Distinguishes, without logging the URL/cipher itself: "format had nothing to
                    // work with" (hasUrl=false hasCipher=false — an OK response that omitted stream
                    // data) from "we had a cipher and deobfuscation genuinely failed" (hasCipher=true).
                    // These look identical as a bare "Stream URL not found" and were the open question
                    // this whole resolve chain could not previously answer from the shared log alone.
                    val hasUrl = !format.url.isNullOrEmpty()
                    val hasCipher = !format.signatureCipher.isNullOrEmpty() || !format.cipher.isNullOrEmpty()
                    Timber.tag(logTag).w(
                        "Stream URL not found: client=$resolvedClientName itag=${format.itag} hasUrl=$hasUrl hasCipher=$hasCipher"
                    )
                    PlaybackLogManager.log(
                        PlaybackLogLevel.WARNING,
                        "No stream URL",
                        "$resolvedClientName itag=${format.itag} hasUrl=$hasUrl hasCipher=$hasCipher"
                    )
                    if (lastResortSlot) noteRefusal(resolvedClientName) // row 1544
                    continue
                }

                
                val currentClient = if (clientIndex < 0) {
                    if (preferVideo) VIDEO_CLIENT else (usedAgeRestrictedClient ?: MAIN_CLIENT)
                } else {
                    fallbackClients[clientIndex]
                }

                
                val isPrivatelyOwnedTrack = streamPlayerResponse.videoDetails?.musicVideoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"

                
                // NewPipe-sourced URLs carry an ALREADY-deobfuscated "n" — re-running the transform
                // on them scrambles a good value and the fetch 403s. Only transform InnerTube-sourced URLs.
                val nAlreadyDecoded = urlResult?.nAlreadyDeobfuscated == true
                timing?.urlSource = if (nAlreadyDecoded) "newpipe" else "player" // row 1450
                val needsNTransform = !nAlreadyDecoded && (currentClient.useWebPoTokens || streamUrl?.let { Regex("[?&]n=").containsMatchIn(it) } == true)
                val beforeNTransform = streamUrl
                if (needsNTransform) {
                    try {
                        Timber.tag(logTag).d("Applying n-transform to stream URL for ${currentClient.clientName}")
                        val ntrStartMs = SystemClock.elapsedRealtime()
                        val transformed = EjsNTransformSolver.transformNParamInUrl(streamUrl!!)
                        timing?.let { it.ntrMs += SystemClock.elapsedRealtime() - ntrStartMs }
                        if (transformed != streamUrl) {
                            streamUrl = transformed
                            Timber.tag(logTag).d("N-transform applied successfully")
                        }
                    } catch (e: Exception) {
                        Timber.tag(logTag).e(e, "N-transform failed: ${e.message}")
                    }
                }

                
                
                // Row 1543: a last resort's `n` the solver could not answer would be throttled or refused: that link is not returned.
                if (lastResort && LastResortAudio.nUnsolved(beforeNTransform!!, streamUrl!!)) {
                    Timber.tag(TAG).i("LAST_RESORT id=%s c=%s n=unsolved", videoId, currentClient.clientName)
                    streamUrl = null
                    noteRefusal(currentClient.clientName) // row 1544
                    continue
                }

                if (lastResort) {
                    // Row 1543: the media URL carries the video-bound token (minted from the video id: playerRequestPoToken, see
                    // PoTokenGenerator) as `pot=` for WEB_REMIX, and a `cpn` for both last resorts (InnerTubeX appends it to every
                    // media URL). yt-dlp PO Token Guide: «most PO Tokens (such as for web GVS/Player) are bound to the video ID».
                    lastResortBareUrl = streamUrl
                    streamUrl = LastResortAudio.mediaUrl(streamUrl!!, if (currentClient.useWebPoTokens) poToken?.playerRequestPoToken else null, lastResortCpn)
                } else if (currentClient.useWebPoTokens && poToken?.streamingDataPoToken != null) {
                    Timber.tag(logTag).d("Appending pot= parameter to stream URL")
                    val separator = if ("?" in streamUrl!!) "&" else "?"
                    streamUrl = "${streamUrl}${separator}pot=${poToken.streamingDataPoToken}"
                }

                streamExpiresInSeconds = streamPlayerResponse.streamingData?.expiresInSeconds
                if (streamExpiresInSeconds == null) {
                    Timber.tag(logTag).d("Stream expiration time not found")
                    if (lastResortSlot) {
                        streamUrl = null
                        noteRefusal(currentClient.clientName) // row 1544
                    }
                    continue
                }

                Timber.tag(logTag).d("Stream expires in: $streamExpiresInSeconds seconds")

                
                val urlHost = try { java.net.URL(streamUrl).host } catch (e: Exception) { "unknown" }
                Timber.tag(logTag).d("Stream URL host: $urlHost, pot length: ${poToken?.streamingDataPoToken?.length ?: 0}")

                
                val isPrivatelyOwned = streamPlayerResponse.videoDetails?.musicVideoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"

                // Row 1491: the last client (IOS) is checked too — the owner's M0JFu58_G4I got an unchecked last link that 403d.
                // Only YouTube's refusal drops it; a check the network left inconclusive still plays it, as before (row 1540: every client).
                if (isPrivatelyOwned) {
                    Timber.tag(logTag).d("Skipping validation for privately owned track: ${currentClient.clientName}")
                    // WHICH CLIENT ACTUALLY SERVED THE STREAM — the single most useful playback
                    // diagnostic in the app, and it used to go through android.util.Log, which reaches
                    // logcat and NOTHING else. A customer cannot send logcat. Timber routes it into
                    // app.log, so "no reproduce" reports now say which of the twelve clients worked (or
                    // that none did) instead of leaving the owner to guess the cascade.
                    Timber.tag(TAG).i("Playback: client=${currentClient.clientName}, videoId=$videoId, private=$isPrivatelyOwned")
                    timing?.winner = currentClient.clientName
                    break
                }

                val headStartMs = SystemClock.elapsedRealtime()
                var linkCheck = validateStatus(streamUrl!!, currentClient.userAgent)
                timing?.let {
                    it.headMs += SystemClock.elapsedRealtime() - headStartMs
                    it.headCount++
                }
                // Row 1543 (Metrolist DefaultStreamResolver/PlaybackRecoveryPolicy, pear-desktop): a refused WEB_REMIX last-resort
                // link gets ONE fresh video-bound token and ONE more check; a second refusal marks the client for the song and
                // the web tokens for 30 min. Never more than one extra mint and one extra probe per resolve.
                if (linkCheck == LinkCheck.REFUSED && lastResort && currentClient.useWebPoTokens && sessionId != null) {
                    val remintStartMs = SystemClock.elapsedRealtime()
                    val fresh = try {
                        poTokenGenerator.getWebClientPoToken(videoId, sessionId)
                    } catch (e: Exception) {
                        null
                    }
                    timing?.let { it.potMs += SystemClock.elapsedRealtime() - remintStartMs }
                    val bare = lastResortBareUrl
                    if (fresh != null && bare != null) {
                        poToken = fresh
                        streamUrl = LastResortAudio.mediaUrl(bare, fresh.playerRequestPoToken, lastResortCpn)
                        val retryStartMs = SystemClock.elapsedRealtime()
                        linkCheck = validateStatus(streamUrl!!, currentClient.userAgent)
                        timing?.let {
                            it.headMs += SystemClock.elapsedRealtime() - retryStartMs
                            it.headCount++
                        }
                    }
                    Timber.tag(TAG).i("LAST_RESORT id=%s c=%s reminted=%b check=%s", videoId, currentClient.clientName, fresh != null, linkCheck)
                    // Row 1544: on this resolve's network only; the route rests app-wide only once two songs were refused (ClientRefusals).
                    if (linkCheck == LinkCheck.REFUSED && fresh != null && NetworkState.epoch.value == resolveNetworkEpoch) {
                        if (!backgroundResolve) ClientRefusals.noteWebTokensRejected(videoId)
                    }
                }
                // Row 1540: only YouTube's refusal drops a link; a check the network left in doubt (slow link, timeout) plays it.
                if (linkCheck != LinkCheck.REFUSED) {
                    // FIX B3 (#28.1): SHORT-CIRCUIT — the moment ANY client (including the MAIN client at
                    // clientIndex == -1, tried FIRST) yields a validated, directly-usable URL we break out of
                    // the loop and return it immediately, WITHOUT probing the remaining fallback clients. The
                    // full fallback chain still runs only when the main client fails to validate.
                    Timber.tag(logTag).d("Stream validated successfully with client: ${currentClient.clientName}")
                    PlaybackLogManager.log(PlaybackLogLevel.INFO, "Stream validated", currentClient.clientName)

                    Timber.tag(TAG).i("Playback: client=${currentClient.clientName}, videoId=$videoId")
                    timing?.winner = currentClient.clientName
                    break
                } else {
                    Timber.tag(logTag).d("Stream validation failed for client: ${currentClient.clientName}")
                    // T21 (row 983, part 1): an extraction whose URL failed validation is not handed to the video path.
                    if (nAlreadyDecoded) forgetNewPipeStreams(videoId)

                    // Same guard as the first pass: never re-transform an already-deobfuscated NewPipe URL.
                    // Row 1543: not for a last resort: its `n` was solved already (or the link was dropped), and its retry is the re-mint above.
                    val needsNTransformFallback = !nAlreadyDecoded && !lastResort && (currentClient.useWebPoTokens || streamUrl?.let { Regex("[?&]n=").containsMatchIn(it) } == true)
                    if (needsNTransformFallback) {
                        var nTransformWorked = false

                        
                        try {
                            val ntrRetryStartMs = SystemClock.elapsedRealtime()
                            val nTransformed = CipherDeobfuscator.transformNParamInUrl(streamUrl!!)
                            timing?.let { it.ntrMs += SystemClock.elapsedRealtime() - ntrRetryStartMs }
                            if (nTransformed != streamUrl) {
                                Timber.tag(logTag).d("CipherDeobfuscator n-transform applied, re-validating...")
                                val retryHeadStartMs = SystemClock.elapsedRealtime()
                                val retryHeadOk = validateStatus(nTransformed, currentClient.userAgent) == LinkCheck.OK
                                timing?.let {
                                    it.headMs += SystemClock.elapsedRealtime() - retryHeadStartMs
                                    it.headCount++
                                }
                                if (retryHeadOk) {
                                    Timber.tag(logTag).d("N-transformed URL VALIDATED OK!")
                                    streamUrl = nTransformed
                                    nTransformWorked = true
                                    Timber.tag(TAG).i("Playback: client=${currentClient.clientName}, videoId=$videoId (cipher n-transform)")
                                }
                            }
                        } catch (e: Exception) {
                            Timber.tag(logTag).e(e, "CipherDeobfuscator n-transform error")
                        }

                        if (nTransformWorked) {
                            timing?.winner = currentClient.clientName
                            break
                        }
                    }
                    // Row 1491: YouTube refused this link — the next resolves skip its source for this id (the extractor's
                    // link for 60 s, then 30 min on a second refusal; the client for 30 min), and it is never returned.
                    if (linkCheck == LinkCheck.REFUSED) {
                        Timber.tag(TAG).i("LINK_REFUSED id=%s c=%s src=%s", videoId, currentClient.clientName, if (nAlreadyDecoded) "newpipe" else "player")
                        if (backgroundResolve) Unit // row 1691: a background resolve learns nothing app-wide
                        else if (nAlreadyDecoded) NewPipeRefusals.refusedInPlace(videoId)
                        else noteRefusal(currentClient.clientName) // row 1544: not for video, and only on this resolve's network
                    }
                    streamUrl = null
                }
            } else {
                val status = streamPlayerResponse?.playabilityStatus?.status ?: "Unknown"
                val reason = streamPlayerResponse?.playabilityStatus?.reason ?: "No reason"
                // Remember the real reason (e.g. region/premium/members) so an all-clients-exhausted
                // dead-end can tell the user WHY instead of a generic failure.
                // Row 1544: a last resort's answer says nothing about the song or the session (VISIONOS 0.1 is UNPLAYABLE for
                // age-gated and account-restricted songs that ANDROID_VR or IOS may still serve later): it is only noted as a refusal
                // of that client for this song, and the verdict, the reason and the session counters stay the SimpMusic clients'.
                if (lastResortSlot) {
                    if (streamPlayerResponse != null) noteRefusal(client.clientName)
                } else {
                    streamPlayerResponse?.playabilityStatus?.reason?.let { lastPlayabilityReason = it }
                    if (streamPlayerResponse != null) {
                        val contentVerdict = status == "UNPLAYABLE" || status == "ERROR"
                        onlyContentRefusals = (onlyContentRefusals ?: true) && contentVerdict
                    }
                    if (status in AUTH_SHAPED_STATUSES) authShaped?.set(true)
                    // Solo con sesión iniciada: sin cookie no hay identidad que YouTube pueda rechazar,
                    // y la rama de invitado ya tiene su propia rotación unas líneas más arriba.
                    if (status == "UNPLAYABLE" && YouTube.cookie != null && !backgroundResolve) {
                        identityRejections.recordRejection(videoId)
                    }
                }
                Timber.tag(logTag).d("Player response status not OK: $status, reason: $reason")
                PlaybackLogManager.log(PlaybackLogLevel.WARNING, "Client failed: ${client.clientName}", "$status: $reason")
                
                
                Timber.tag(logTag).d("Player response status not OK: ${streamPlayerResponse?.playabilityStatus?.status}, reason: ${streamPlayerResponse?.playabilityStatus?.reason}")
            }
        }

        // Row 1544: the loop ended on a last resort without a playable link: the dead end below judges the song by what the
        // SimpMusic clients answered, never by the last resort's answer (a content verdict there hides the song for good:
        // SongModeAvailability.markBlocked, UnavailableSongs.recordFailure).
        if (lastSlotWasLastResort &&
            !(streamPlayerResponse?.playabilityStatus?.status == "OK" && streamUrl != null && format != null && streamExpiresInSeconds != null)
        ) {
            streamPlayerResponse = simpMusicPlayerResponse
            streamUrl = null
        }

        // The age gate was met and nothing playable came out of it (not even a recovered client whose URL was unusable): the
        // caller skips the anonymous retry and may hand the song to the signed-in WebView.
        if (ageGateMet && (streamPlayerResponse?.playabilityStatus?.status != "OK" || streamUrl == null || format == null || streamExpiresInSeconds == null)) {
            ageGated?.set(true)
        }

        if (streamPlayerResponse == null) {
            // Owner 2026-11-22 («sin internet por cualquier motivo»): when EVERY failed client attempt failed for lack of
            // internet (no DNS / could not connect / no route / ENETUNREACH), that cause rides along, so the player can
            // tell "the device has no internet" from "the song cannot be served". Which clients run is unchanged.
            val noInternet = clientFailures.allConnectivity()
            Timber.tag(logTag).e(
                "Bad stream player response - all clients failed (uploadedTrack=%b connectivity=%b)",
                isUploadedTrack, noInternet != null,
            )
            // DEAD-END (fix #1): no client could serve this song. Typed so the loader maps it to NO_STREAM
            // (skip + message), NEVER a network code — carry the real reason when we captured one.
            throw StreamResolutionException(
                (if (ageGateMet) AgeGateChain.failureMessage(isLoggedIn) else null)
                    ?: lastPlayabilityReason ?: "No hay ninguna fuente disponible para esta canción",
                cause = noInternet,
                contentLevel = lastPlayabilityReason != null && onlyContentRefusals == true,
            )
        }

        if (streamPlayerResponse.playabilityStatus.status != "OK") {
            val errorReason = streamPlayerResponse.playabilityStatus.reason
            Timber.tag(logTag).e(
                "Playability status not OK: status=%s reason=%s uploadedTrack=%b",
                streamPlayerResponse.playabilityStatus.status, errorReason, isUploadedTrack,
            )
            // DEAD-END (fix #1): carry the real playability reason (region/premium/members/…) so the loader
            // maps it to NO_STREAM with that reason instead of a generic REMOTE_ERROR silent pause.
            val finalStatus = streamPlayerResponse.playabilityStatus.status
            throw StreamResolutionException(
                (if (ageGateMet) AgeGateChain.failureMessage(isLoggedIn) else null)
                    ?: errorReason ?: lastPlayabilityReason ?: "Esta canción no está disponible",
                // Only YouTube's verdict on the SONG; LOGIN_REQUIRED & co. are about the session.
                contentLevel = finalStatus == "UNPLAYABLE" || finalStatus == "ERROR",
            )
        }

        if (streamExpiresInSeconds == null) {
            Timber.tag(logTag).e("Missing stream expire time")
            throw StreamResolutionException(lastPlayabilityReason ?: "No se pudo obtener el stream de esta canción")
        }

        if (format == null) {
            Timber.tag(logTag).e("Could not find format")
            throw StreamResolutionException(lastPlayabilityReason ?: "No hay un formato reproducible para esta canción")
        }

        if (streamUrl == null) {
            Timber.tag(logTag).e("Could not find stream url")
            throw StreamResolutionException(lastPlayabilityReason ?: "No se pudo obtener el enlace de esta canción")
        }

        Timber.tag(logTag).d("Successfully obtained playback data with format: ${format.mimeType}, bitrate: ${format.bitrate}")
        // T21 (row 983, part 3): the metadata call ran alongside the URL step and its validation; awaited only now.
        val metadataResponse = metadataDeferred?.await()
        PlaybackData(
            metadataResponse?.playerConfig?.audioConfig ?: mainAudioConfig,
            metadataResponse?.videoDetails ?: mainVideoDetails,
            metadataResponse?.playbackTracking ?: mainPlaybackTracking,
            format,
            streamUrl,
            streamExpiresInSeconds,
            fromNewPipe = streamFromNewPipe,
        )
    }.onFailure { e ->
        // HALLAZGO-056: teardown cancellations (scope left the composition, track skipped, preview
        // dismissed) used to be persisted here as ERROR "Playback failed" — pure noise that buried
        // the real failures in the shared log. They drop to debug; only genuine failures stay ERROR.
        if (isBenignResolveCancellation(e)) {
            Timber.tag(logTag).d("Playback resolution cancelled for videoId=$videoId: ${e.message}")
            return@onFailure
        }
        Timber.tag(logTag).e(e, "Playback resolution failed")
        PlaybackLogManager.log(PlaybackLogLevel.ERROR, "Playback failed", "${e::class.simpleName}: ${e.message}")
    }
    
    suspend fun playerResponseForMetadata(
        videoId: String,
        playlistId: String? = null,
    ): Result<PlayerResponse> {
        Timber.tag(logTag).d("Fetching metadata-only player response for videoId: $videoId using MAIN_CLIENT: ${MAIN_CLIENT.clientName}")
        return YouTube.player(videoId, playlistId, client = WEB_REMIX) 
            .onSuccess { Timber.tag(logTag).d("Successfully fetched metadata") }
            .onFailure { Timber.tag(logTag).e("Failed to fetch metadata for videoId=$videoId: ${resolveFailureSummary(it)}") }
    }

    /**
     * Resolves a muxed (video+audio) progressive stream URL for [videoId], reusing the same
     * multi-client + cipher pipeline as audio. Returns null if no muxed format is available.
     */
    suspend fun videoStreamUrl(
        videoId: String,
        connectivityManager: ConnectivityManager,
        videoMaxHeight: Int? = null,
    ): String? = resolvePlaybackData(
        videoId = videoId,
        audioQuality = AudioQuality.OPUS,
        connectivityManager = connectivityManager,
        preferVideo = true,
        videoMaxHeight = videoMaxHeight,
    ).getOrNull()?.streamUrl

    /**
     * A MUXED progressive video URL (picture + sound in ONE file: itag 22 / 18) from the regular InnerTube clients.
     * For the Cast receiver, which cannot merge a video-only stream with a separate audio track. NewPipe's extraction
     * (the first source Cast tries) usually returns only adaptive streams, so this is the second source. null = none.
     */
    suspend fun muxedVideoStreamUrl(
        videoId: String,
        connectivityManager: ConnectivityManager,
        videoMaxHeight: Int? = null,
    ): String? = resolvePlaybackData(
        videoId = videoId,
        audioQuality = AudioQuality.OPUS,
        connectivityManager = connectivityManager,
        preferVideo = true,
        videoMaxHeight = videoMaxHeight,
        muxedOnly = true,
    ).getOrNull()?.streamUrl

    /**
     * Diagnostic variant of [videoStreamUrl]: returns the failure REASON instead of swallowing it, plus
     * a count of how many video adaptive formats the chosen client actually exposed — so the UI can show
     * exactly why video mode failed (no format vs network vs playability vs decipher).
     */
    suspend fun videoStreamUrlDiag(
        videoId: String,
        connectivityManager: ConnectivityManager,
        videoMaxHeight: Int? = null,
    ): Result<String> = resolvePlaybackData(
        videoId = videoId,
        audioQuality = AudioQuality.OPUS,
        connectivityManager = connectivityManager,
        preferVideo = true,
        videoMaxHeight = videoMaxHeight,
    ).mapCatching { it.streamUrl }

    /**
     * HALLAZGO-035: the SHARED video resolution for every export/download-as-video path (format
     * chooser probe, AudioExportService mux, DownloadUtil video downloads). NewPipe's ANDROID_VR
     * extraction first — the SAME live source in-app video mode uses — with the old InnerTube
     * [videoStreamUrlDiag] (TVHTML5, burned) only as fallback. The mux maps `0:v:0 + 1:a:0`, so a
     * muxed NewPipe result (itag 22/18) still works: the separate higher-quality audio track wins.
     * The blocking NewPipe call hops to [Dispatchers.IO] — callers may invoke this from Main.
     */
    suspend fun videoStreamUrlForExport(
        videoId: String,
        connectivityManager: ConnectivityManager,
        videoMaxHeight: Int? = null,
    ): Result<String> {
        val pipe = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            adaptiveVideoStreamNewPipe(videoId, connectivityManager, videoMaxHeight)
        }
        val pipeUrl = pipe.getOrNull()?.url
        if (!pipeUrl.isNullOrBlank()) return Result.success(pipeUrl)
        Timber.tag(logTag).w(
            "NewPipe video resolve failed for export (videoId=$videoId): " +
                "${pipe.exceptionOrNull()?.javaClass?.simpleName}; falling back to InnerTube diag",
        )
        val diagUrl = videoStreamUrlDiag(videoId, connectivityManager, videoMaxHeight).getOrNull()
        return pickVideoExportUrl(pipeUrl, diagUrl)?.let { Result.success(it) }
            ?: Result.failure(StreamResolutionException("No video stream available for this song"))
    }

    /**
     * SimpMusic-provider fallback for video mode, now ADAPTIVE like YouTube itself. With the
     * PipePipeExtractor fork (extraction client ANDROID_VR, not burned by the bot-check) the full
     * video-only set arrives (itag 137/136/135/134...) instead of ONLY muxed itag 18 (fixed 360p).
     * Picks the best H.264 video-only stream at/below the connection-dependent cap — the SAME rule
     * InnerTube's findFormat uses (WiFi up to 720p, mobile data up to 360p, TV passes its own cap) —
     * and the caller MERGES it with the track's normal audio (real HD video + full audio). Only when
     * a video has no video-only format at all (extremely rare) it falls back to muxed itag 22 ?: 18,
     * which carries audio. Returns (streamUrl, isMuxed); callers register muxed results so the
     * MediaSource factory skips the audio merge.
     */
    /**
     * Lo que [adaptiveVideoStreamNewPipe] elegió. El **itag** viaja con la URL porque sin él no se puede
     * DESCARTAR un formato que ya reventó: el modo video reintentaba el mismo itag 136 tres veces
     * (registro del dueño 2026-09-16) y los tres intentos eran el mismo intento. Ver [iad1tya.echo.music.playback.VideoFormatFallback].
     */
    data class PickedVideo(val url: String, val isMuxed: Boolean, val itag: Int)

    /**
     * @param excludeItags itags que NO se pueden volver a elegir para este video (ya fallaron el sniff
     *        del contenedor en esta sesión). Si los excluidos se comen todos los video-only, cae solo
     *        al muxed — que es exactamente el siguiente peldaño de la escalera.
     * @param forceMuxed salta directamente al progresivo 22/18, el peldaño final: lleva el audio dentro
     *        y es el que más veces sobrevive cuando los adaptativos no se dejan leer.
     */
    fun adaptiveVideoStreamNewPipe(
        videoId: String,
        connectivityManager: ConnectivityManager,
        maxHeight: Int? = null,
        excludeItags: Set<Int> = emptySet(),
        forceMuxed: Boolean = false,
    ): Result<PickedVideo> = runCatching {
        val streams = newPipeStreamsForVideo(videoId)
        val itags = streams.map { it.first }
        Timber.tag(logTag).d("PipePipe video fallback lookup returned itags=$itags")
        // Video-only H.264 (avc1) itags → real pixel height, per YouTube's format table.
        val avcHeights = mapOf(138 to 2160, 137 to 1080, 136 to 720, 135 to 480, 134 to 360, 133 to 240, 160 to 144)
        val candidates = streams
            .filterNot { it.first in excludeItags }
            .mapNotNull { s -> avcHeights[s.first]?.let { h -> Triple(s.first, h, s.second) } }
            .sortedByDescending { it.second }
        val cap = maxHeight ?: if (connectivityManager.isActiveNetworkMetered) 360 else 720
        // Best stream that fits the cap; if the network cap is below every available format, take the
        // smallest one instead of failing (video always plays, never above the bandwidth budget).
        val pick = if (forceMuxed) null else (candidates.firstOrNull { it.second <= cap } ?: candidates.lastOrNull())
        if (pick != null) {
            val excludedNote = if (excludeItags.isEmpty()) "" else ", excluding=$excludeItags"
            Timber.tag(logTag).i(
                "PipePipe adaptive video picked itag=${pick.first} (${pick.second}p, cap=${cap}p$excludedNote)",
            )
            PickedVideo(pick.third, isMuxed = false, itag = pick.first)
        } else {
            val muxed = iad1tya.echo.music.playback.VideoFormatFallback.MUXED_ITAGS
                .filterNot { it in excludeItags }
                .firstNotNullOfOrNull { want -> streams.firstOrNull { it.first == want }?.let { want to it.second } }
                ?: throw IllegalStateException("PipePipe returned no usable video stream (itags=$itags)")
            val why = if (forceMuxed) "last rung of the fallback ladder" else "no video-only formats left"
            Timber.tag(logTag).i("PipePipe adaptive video fell back to muxed itag=${muxed.first} ($why)")
            PickedVideo(muxed.second, isMuxed = true, itag = muxed.first)
        }
    }

    /**
     * Último peldaño de la escalera ([iad1tya.echo.music.playback.VideoFormatFallback.Source.PIPEPIPE_VP9_AV1]):
     * como [adaptiveVideoStreamNewPipe], pero reconociendo también itags VP9/AV1 — el extractor
     * (`NewPipeExtractor.newPipePlayer`) ya los trae sin filtrar, [adaptiveVideoStreamNewPipe] es el
     * único que los descarta por no estar en su mapa `avcHeights`. Solo se llama cuando
     * [HardwareVideoDecoders.supportsHardwareDecode] ya confirmó que ESTE dispositivo los decodifica
     * por hardware — si no, el llamante ni intenta este peldaño y la escalera termina en muxed, igual
     * que siempre.
     */
    fun adaptiveVideoStreamNewPipeBroadFormat(
        videoId: String,
        connectivityManager: ConnectivityManager,
        maxHeight: Int? = null,
        excludeItags: Set<Int> = emptySet(),
    ): Result<PickedVideo> = runCatching {
        val streams = newPipeStreamsForVideo(videoId)
        val vp9Heights = mapOf(278 to 144, 242 to 240, 243 to 360, 244 to 480, 247 to 720, 248 to 1080, 271 to 1440, 313 to 2160)
        val av1Heights = mapOf(394 to 144, 395 to 240, 396 to 360, 397 to 480, 398 to 720, 399 to 1080, 400 to 1440, 401 to 2160)
        val allowed = buildMap {
            if (HardwareVideoDecoders.supportsHardwareDecode(HardwareVideoDecoders.MIME_VP9)) putAll(vp9Heights)
            if (HardwareVideoDecoders.supportsHardwareDecode(HardwareVideoDecoders.MIME_AV1)) putAll(av1Heights)
        }
        val candidates = streams
            .filterNot { it.first in excludeItags }
            .mapNotNull { s -> allowed[s.first]?.let { h -> Triple(s.first, h, s.second) } }
            .sortedByDescending { it.second }
        val cap = maxHeight ?: if (connectivityManager.isActiveNetworkMetered) 360 else 720
        val pick = candidates.firstOrNull { it.second <= cap } ?: candidates.lastOrNull()
            ?: throw IllegalStateException("No hardware-decodable VP9/AV1 stream for $videoId")
        Timber.tag(logTag).i("PipePipe VP9/AV1 fallback picked itag=${pick.first} (${pick.second}p, cap=${cap}p)")
        PickedVideo(pick.third, isMuxed = false, itag = pick.first)
    }

    private fun findFormat(
        playerResponse: PlayerResponse,
        audioQuality: AudioQuality,
        connectivityManager: ConnectivityManager,
        preferVideo: Boolean = false,
        videoMaxHeight: Int? = null,
        preferSmallestAudio: Boolean = false,
        muxedOnly: Boolean = false,
        saverAudio: Boolean = false,
    ): PlayerResponse.StreamingData.Format? {
        if (preferVideo && muxedOnly) {
            // The progressive list only (`formats`, never `adaptiveFormats`): itag 22 (720p) before 18 (360p), the
            // best one that fits the cap, else the smallest. A progressive entry with no audio track would play as a
            // silent picture, so it must carry one. null → the resolver tries the next client.
            val cap = videoMaxHeight ?: if (connectivityManager.isActiveNetworkMetered) 360 else 720
            val muxed = playerResponse.streamingData?.formats.orEmpty()
                .filter { !it.url.isNullOrEmpty() || !it.signatureCipher.isNullOrEmpty() || !it.cipher.isNullOrEmpty() }
                .filter { it.mimeType.startsWith("video/") }
                .filter { it.itag in iad1tya.echo.music.playback.VideoFormatFallback.MUXED_ITAGS || it.audioChannels != null }
            return muxed.filter { (it.height ?: 0) <= cap }.maxByOrNull { it.height ?: 0 }
                ?: muxed.minByOrNull { it.height ?: Int.MAX_VALUE }
        }
        if (preferVideo) {
            // Video mode resolves an ADAPTIVE VIDEO-ONLY stream (no audio) — MusicService MERGES it with the
            // track's normal audio source, giving real HD. Muxed (streamingData.formats) only reliably offers
            // 360p (itag 18); the 720p muxed (itag 22) is gone for most videos. Video-only adaptive, by
            // contrast, exposes 360/480/720/1080 for virtually every video. Pick by REAL pixel height and the
            // connection: WiFi up to 720p, mobile data up to 360p (lighter, fewer stalls). Prefer H.264/mp4
            // (widest ExoPlayer compatibility, smooth on low-end), else any video-only. null only if a video
            // has no video-only format at all (extremely rare) → caller keeps audio + "no disponible".
            val metered = connectivityManager.isActiveNetworkMetered
            // On TV (big screen) the caller passes an explicit cap (1080p Full HD) so video mode reaches true FHD
            // via a VIDEO-ONLY adaptive stream (merged with a separate audio track in MusicService). Phones/tablets
            // pass null → keep the existing metered-aware cap (720p WiFi / 360p data) EXACTLY as before.
            val targetHeight = videoMaxHeight ?: if (metered) 360 else 720
            
            // Search BOTH adaptiveFormats (video-only) and formats (muxed) to ensure we always find a video stream if one exists.
            val allFormats = (playerResponse.streamingData?.adaptiveFormats ?: emptyList()) + 
                             (playerResponse.streamingData?.formats ?: emptyList())
                             
            val videoOnly = allFormats
                .filter { !it.url.isNullOrEmpty() || !it.signatureCipher.isNullOrEmpty() || !it.cipher.isNullOrEmpty() }
                .filter { !it.isAudio && it.mimeType.startsWith("video/") }
                
            if (videoOnly.isNullOrEmpty()) return null
            // H.264 ONLY = widest hardware-decode compatibility on low-end. Match the codec token (avc1/avc3),
            // NOT the "mp4" container — AV1 is ALSO delivered as video/mp4 (codecs="av01...") and many low-end
            // devices can't hardware-decode it (→ decode error or stuttering software decode). VP9 excluded too.
            val avc = videoOnly.filter {
                val mt = it.mimeType.lowercase()
                (mt.contains("avc1") || mt.contains("avc3")) && !mt.contains("av01") && !mt.contains("vp9") && !mt.contains("vp09")
            }
            val pool = if (avc.isNotEmpty()) avc else videoOnly
            // Highest quality at or below the target height; if none qualifies, the lowest available.
            return pool.filter { (it.height ?: 0) <= targetHeight }.maxByOrNull { it.height ?: 0 }
                ?: pool.minByOrNull { it.height ?: Int.MAX_VALUE }
        }

        Timber.tag(logTag).d("Finding format with audioQuality: $audioQuality, network metered: ${connectivityManager.isActiveNetworkMetered}")

        // NOTE (audit L10): we deliberately do NOT cap audio bitrate on mobile data — this is a Hi-Res player,
        // so audio always streams at full quality (only VIDEO downgrades on metered, above). The `when` below
        // is intentionally uniform; audio quality is honoured via the original-stream preference.
        //
        // REGION-SAFE fallback: prefer the ORIGINAL (untagged) audio track, BUT on auto-dub regions/accounts
        // YouTube tags EVERY adaptive audio format with an audioTrack, so `isOriginal` matches nothing and the
        // old code returned null → the song failed to play ("works on my device, not on others"). Fall back to
        // a non-auto-dubbed track, then to ANY audio, so playback always resolves. The dev-device path is
        // unchanged (original still wins when it exists).
        val audioFormats = playerResponse.streamingData?.adaptiveFormats?.filter { it.isAudio }

        // EVERY VIDEO MUST BE PLAYABLE AS AUDIO — owner report 2026-09-16: "algunos videos solo
        // reproducían video". When a response carries no audio-only track, the progressive (muxed) list
        // still does: itag 18/22 hold picture and sound in one file. `isAudio` is `width == null`, so a
        // progressive stream reads as "not audio" and this resolver never looked at it — while the video
        // branch above deliberately searches BOTH lists. That asymmetry is the whole bug: the video path
        // found a stream, the audio path found nothing, and the song ended up playable only as video.
        //
        // Runs ONLY when there is no adaptive audio at all, so every normal track resolves exactly as
        // before. The choice of WHICH progressive stream lives in ProgressiveAudioFallback so it can be
        // tested without a device.
        if (audioFormats.isNullOrEmpty()) {
            val progressive = playerResponse.streamingData?.formats.orEmpty()
            val metered = connectivityManager.isActiveNetworkMetered
            val saverOn = PrefsBridge.peek(iad1tya.echo.music.constants.DataSaverEnabledKey) == true
            val index =
                iad1tya.echo.music.playback.ProgressiveAudioFallback.pickIndex(
                    streams =
                        progressive.map {
                            iad1tya.echo.music.playback.ProgressiveAudioFallback.Stream(
                                itag = it.itag,
                                bitrate = it.bitrate,
                                // A progressive entry without an audio track would play as silence, which
                                // is worse than the failure it replaces.
                                hasAudioTrack = it.audioSampleRate != null ||
                                    it.audioChannels != null ||
                                    it.audioQuality != null,
                                hasUrl = !it.url.isNullOrEmpty() ||
                                    !it.signatureCipher.isNullOrEmpty() ||
                                    !it.cipher.isNullOrEmpty(),
                            )
                        },
                    // Progressive means fetching a picture nobody watches, so stay small when bytes cost
                    // money or when the caller only keeps a few seconds anyway (ringtone trimmer).
                    preferSmallest = preferSmallestAudio || saverOn || metered,
                )
            if (index == null) {
                Timber.tag(logTag).d("No audio-only format and no progressive stream carrying audio")
                return null
            }
            val picked = progressive[index]
            Timber.tag(logTag).i(
                "No audio-only format for this video — playing progressive itag ${picked.itag} " +
                    "(${picked.bitrate} bps); its video track is simply not rendered",
            )
            return picked
        }

        val audioPool = audioFormats?.filter { it.isOriginal }?.takeIf { it.isNotEmpty() }
            ?: audioFormats?.filter { it.audioTrack?.isAutoDubbed == false }?.takeIf { it.isNotEmpty() }
            ?: audioFormats
        if (audioPool != null && audioPool.none { it.isOriginal }) {
            Timber.tag(logTag).w("No original audio track (auto-dub region) — using non-dubbed/any fallback")
        }

        // RINGTONE-ONLY (preferSmallestAudio): the trimmer keeps a few seconds, so fetch the smallest
        // transferable audio stream (e.g. ~50kbps Opus itag 249) instead of the Hi-Res pick. Applied
        // after the same original/non-dubbed pool selection so region behaviour is identical.
        if (preferSmallestAudio) {
            val smallest = audioPool?.minByOrNull { it.bitrate }
            if (smallest != null) {
                Timber.tag(logTag).d("Selected SMALLEST format (ringtone): ${smallest.mimeType}, bitrate: ${smallest.bitrate}")
            } else {
                Timber.tag(logTag).d("No suitable audio format found (ringtone/smallest)")
            }
            return smallest
        }

        // DATA SAVER (audit 2026-09-13): the switch forced the OPUS tier but the selection below still took
        // the highest-bitrate Opus (itag 251, ~160 kbps), so audio saved nothing at all. With Data Saver ON,
        // take the ~70 kbps Opus rendition (itag 250) when the track ships it, else the lowest-bitrate Opus
        // at or above ~48 kbps. OFF → the full-quality pick below, unchanged.
        // Registry 811 (owner H6b): the same saver pick when the network this stream uses is set to «Ahorro».
        val dataSaverOn = PrefsBridge.peek(iad1tya.echo.music.constants.DataSaverEnabledKey) == true || saverAudio
        if (dataSaverOn) {
            val opus = audioPool?.filter { it.mimeType.startsWith("audio/webm") }.orEmpty()
            val saver = opus.firstOrNull { it.itag == 250 }
                ?: opus.filter { it.bitrate >= 48_000 }.minByOrNull { it.bitrate }
            if (saver != null) {
                Timber.tag(logTag).d("Data Saver: selected ${saver.mimeType}, bitrate: ${saver.bitrate}")
                return saver
            }
        }

        val format = audioPool
            ?.maxByOrNull {
                var score = it.bitrate.toFloat()
                // If Opus is requested, Opus (audio/webm) is vastly superior in codec efficiency.
                // We multiply its bitrate by 2.0 to ensure 160kbps Opus (itag 251) definitively
                // beats 256kbps AAC (itag 141), preserving the true Hi-Res Opus stream.
                if (audioQuality == AudioQuality.OPUS && it.mimeType.startsWith("audio/webm")) {
                    score *= 2.0f
                }
                score
            }

        if (format != null) {
            Timber.tag(logTag).d("Selected format: ${format.mimeType}, bitrate: ${format.bitrate}")
        } else {
            Timber.tag(logTag).d("No suitable audio format found")
        }

        return format
    }
    
    /** Row 1491: what the link check learnt. Only [REFUSED] is YouTube's answer; [UNKNOWN] is the network's. */
    internal enum class LinkCheck { OK, REFUSED, UNKNOWN }

    /** Row 1491: the range and the reply the link check ([validateStatus]) asks for. */
    internal object LinkProbe {
        /** Past the first MiB, where InnerTubeX saw ANDROID_VR 1.65.10 links start to 403 after a good first range. */
        const val OFFSET = 1L shl 20
        const val BYTES = 16L * 1024

        /**
         * Past [OFFSET] when the file is known (the link's `clen`) to be longer than that window, so a link YouTube serves
         * only for its first few hundred KiB — the owner's npskyndTMVc, 403 at byte 196608 after a good start — fails here
         * instead of mid-song. Otherwise the first bytes.
         */
        fun range(clen: Long?): LongRange {
            val start = if (clen != null && clen > OFFSET + BYTES) OFFSET else 0L
            val last = start + BYTES - 1
            return start..(if (clen != null && clen > 0) minOf(last, clen - 1) else last)
        }

        /** The media itself (googlevideo answers audio/… or video/…); no type at all is not taken as a refusal. */
        fun isMedia(contentType: String?): Boolean =
            contentType.isNullOrBlank() || contentType.startsWith("audio/", true) || contentType.startsWith("video/", true) ||
                contentType.startsWith("application/octet-stream", true)
    }

    // 2026-08-23: the link check MUST replay the User-Agent of the client that resolved the URL.
    // googlevideo rejects requests whose UA does not match the persona that asked for the stream:
    // with the SimpMusic fingerprint (ANDROID_VR 1.65.10) /player finally returned direct URLs again,
    // but this probe went out with a Firefox web UA and every candidate died as 403 before ExoPlayer
    // (which DOES replay the resolving client's UA) ever fetched a byte. The old web-UA default was
    // one of the reasons the burned Echo Music cascade looked identical to a hard block.
    /**
     * Row 1491 (owner 2026-12-16): the link check asks what the player will ask, the way BitChord and SimpMusic check a
     * link. One ranged GET of [LinkProbe.BYTES] at [LinkProbe.range], dressed by [com.music.innertube.pages.StreamFetchUserAgent]
     * exactly like the player's byte fetch (MusicService's audio interceptor), read to the end so the player's first fetch
     * reuses the connection. It replaces a HEAD sent with the resolving client's agent (ANDROID_VR's, even for an
     * extractor `c=VISIONOS` link the player then fetched with another agent): it let through every link of the owner's
     * M0JFu58_G4I and npskyndTMVc (beta2 log, `ok=true`) while the player's own fetch of each got 403.
     */
    private fun validateStatus(url: String, userAgent: String): LinkCheck {
        Timber.tag(logTag).d("Validating stream URL status")
        try {
            val httpUrl = url.toHttpUrlOrNull() ?: return LinkCheck.UNKNOWN
            val c = httpUrl.queryParameter("c")?.trim().orEmpty()
            // The fetch's own agent for that `c=`; none of Aura's for an extractor link of an unknown version (null).
            val agent = if (c.isEmpty()) userAgent
                else com.music.innertube.pages.StreamFetchUserAgent.forAudio(c, httpUrl.queryParameter("cver"))
            val range = LinkProbe.range(httpUrl.queryParameter("clen")?.toLongOrNull())
            val requestBuilder = okhttp3.Request.Builder()
                .url(httpUrl)
                .header("Range", "bytes=${range.first}-${range.last}")
            if (agent != null) requestBuilder.header("User-Agent", agent)

            // Do NOT attach YouTube.cookie here. The main resolver client (ANDROID_VR) is loginSupported=false
            // and the real ExoPlayer byte fetch (OkHttpDataSource) sends NO cookie, so this validation GET
            // must mirror it. Attaching a stale/foreign cookie (e.g. one reinstalled by a backup restore, or an
            // expired session) makes googlevideo answer 401/403 → a perfectly playable URL is
            // discarded → all clients exhausted → NO_STREAM → "no reproduce". An invalid cookie here is
            // strictly worse than none.

            // FIX B2: use the SHORT-timeout validation client so a dead/slow candidate fails fast.
            // T21 (row 983, part 4): the player's connections when the playback service shared them.
            val client = playerValidateClient ?: validateHttpClient
            client.newCall(requestBuilder.build()).execute().use { response ->
                val code = response.code
                if (code == 401 || code == 403 || code == 404 || code == 410) {
                    Timber.tag(logTag).d("Stream URL validation: refused ($code)")
                    return LinkCheck.REFUSED
                }
                if (!response.isSuccessful) {
                    Timber.tag(logTag).d("Stream URL validation: failed ($code)")
                    return LinkCheck.UNKNOWN
                }
                // Row 1540: a 2xx page that is not media is the network's (captive portal, proxy), not YouTube's refusal.
                if (!LinkProbe.isMedia(response.header("Content-Type"))) {
                    Timber.tag(logTag).d("Stream URL validation: not media ($code)")
                    return LinkCheck.UNKNOWN
                }
                val wanted = range.last - range.first + 1
                val read = response.body?.source()?.let { source ->
                    source.request(wanted)
                    minOf(source.buffer.size, wanted)
                } ?: 0L
                Timber.tag(logTag).d("Stream URL validation: $code, $read of $wanted bytes")
                return if (read >= wanted || (code == 200 && read > 0)) LinkCheck.OK else LinkCheck.UNKNOWN
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(logTag).e(e, "Stream URL validation failed with exception")
            reportException(e)
        }
        return LinkCheck.UNKNOWN
    }
    data class SignatureTimestampResult(
        val timestamp: Int?,
        val isAgeRestricted: Boolean
    )

    /** True when the memoized sts was read from the player JS that is cached now (or came from the NewPipe fallback). */
    private fun stsMemoMatchesPlayer(): Boolean {
        val memoHash = cachedSignatureTimestampHash ?: return true
        return memoHash == PlayerJsFetcher.cachedPlayerHash()
    }

    private suspend fun getSignatureTimestampOrNull(videoId: String): SignatureTimestampResult {
        // Reuse the memoized sts if still fresh — it's the same for every video until the player rotates,
        // so this skips the per-song hop into the player JS (regex over the ~2.8 MB player JS, plus the
        // first-call download/parse) for a value that never changes between songs.
        val cached = cachedSignatureTimestamp
        if (cached != null &&
            android.os.SystemClock.elapsedRealtime() - cachedSignatureTimestampAtMs < SIGNATURE_TIMESTAMP_TTL_MS &&
            stsMemoMatchesPlayer()) {
            Timber.tag(logTag).d("Signature timestamp (cached): $cached")
            return SignatureTimestampResult(cached, isAgeRestricted = false)
        }
        // 2026-10-20: the sts the player response is requested with must belong to the SAME player.js the signatures are then
        // solved against (EJS reads it from PlayerJsFetcher). It is parsed from that very file, `signatureTimestamp:<5 digits>`,
        // exactly as yt-dlp does; nothing is guessed. NewPipe (below) re-downloads its own copy of the player, which can be a
        // different version, and it also refuses age-gated videos.
        val fromPlayer = runCatching { PlayerJsFetcher.currentSignatureTimestamp() }.getOrNull()
        if (fromPlayer != null) {
            val (timestamp, hash) = fromPlayer
            Timber.tag(TAG).i("STS source=player hash=%s", hash)
            cachedSignatureTimestamp = timestamp
            cachedSignatureTimestampHash = hash
            cachedSignatureTimestampAtMs = android.os.SystemClock.elapsedRealtime()
            return SignatureTimestampResult(timestamp, isAgeRestricted = false)
        }
        Timber.tag(logTag).d("Getting signature timestamp for videoId: $videoId")
        val result = NewPipeExtractor.getSignatureTimestamp(videoId)
        return result.fold(
            onSuccess = { timestamp ->
                Timber.tag(logTag).d("Signature timestamp obtained: $timestamp")
                cachedSignatureTimestamp = timestamp
                cachedSignatureTimestampHash = null
                cachedSignatureTimestampAtMs = android.os.SystemClock.elapsedRealtime()
                Timber.tag(TAG).i("STS source=newpipe")
                SignatureTimestampResult(timestamp, isAgeRestricted = false)
            },
            onFailure = { error ->
                val isAgeRestricted = error.message?.contains("age-restricted", ignoreCase = true) == true ||
                    error.cause?.message?.contains("age-restricted", ignoreCase = true) == true
                if (isAgeRestricted) {
                    Timber.tag(logTag).d("Age-restricted content detected from NewPipe")
                    Timber.tag(TAG).i("Age-restricted detected early via NewPipe: videoId=$videoId")
                } else {
                    Timber.tag(logTag).e(error, "Failed to get signature timestamp")
                    // Network-shaped failures (offline start, flaky link) are expected operating
                    // conditions, not defects — a Crashlytics non-fatal per offline launch is noise.
                    // Real parse/extractor failures still report.
                    val networkShaped = error is java.io.IOException || error.cause is java.io.IOException
                    if (!networkShaped) reportException(error)
                }
                SignatureTimestampResult(null, isAgeRestricted)
            }
        )
    }

    /**
     * Result of the stream-URL lookup. [nAlreadyDeobfuscated] is true when the URL came from the
     * NewPipe/StreamInfo extractor: its throttling ("n") parameter is ALREADY deobfuscated by the
     * extractor, so the caller must NOT run the n-transform on it again (re-running it scrambles a
     * good value — that turns a perfectly fetchable URL into a 403).
     */
    /**
     * Owner 2026-12-15 («el vídeo existe en YouTube y mi app no lo reproduce»): for some videos every extractor link is
     * refused (403) while YouTube's own link for the same format plays. A second refusal of the same video within
     * [REFUSAL_WINDOW_MS] makes [findUrlOrNull] use the player response's link for it during [SKIP_MS]; a single refusal
     * (the usual transient one) changes nothing.
     */
    internal object NewPipeRefusals {
        private const val REFUSAL_WINDOW_MS = 10 * 60_000L
        private const val SKIP_MS = 30 * 60_000L
        private val lastRefusalAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
        private val skipUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()
        // Row 1457: the 60 s retry window of [refusedInPlace] lives apart from the 30-min skip, so it neither blocks the
        // rescue ([refusedTwice]) nor stops a second refusal inside it from starting the 30-min skip.
        private val retrySkipUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

        /**
         * Row 1584 (owner, 2.0.76-beta3: «algunas canciones tengo que ponerlas dos veces … que empiece con la mejor opción
         * siempre … como Metrolist»): Metrolist's `ClientHealthTracker` puts a client that fails on several songs behind the
         * healthy ones for every song for 10 min. Here: extractor links refused on two different songs within
         * [REFUSAL_WINDOW_MS] make every song start with its /player link for [DEMOTE_MS]; the extractor rescue keeps its try.
         */
        @Volatile private var demotedUntil = 0L
        private const val DEMOTE_MS = 10 * 60_000L

        fun demoted(nowMs: Long = SystemClock.elapsedRealtime()): Boolean = demotedUntil > nowMs

        /** Row 1584: a new network gives a new IP; what was learnt on the old one is forgotten. */
        fun forgetDemotion() {
            demotedUntil = 0L
        }

        /** Playback rescue (owner 2026-12-17, the user's tap): every refusal kept here is forgotten. */
        fun forgetAll() {
            demotedUntil = 0L
            lastRefusalAt.clear()
            skipUntil.clear()
            retrySkipUntil.clear()
        }

        /** Row 2210: what was learnt about [videoId] alone. */
        fun forget(videoId: String) {
            lastRefusalAt.remove(videoId)
            skipUntil.remove(videoId)
            retrySkipUntil.remove(videoId)
        }

        fun note(videoId: String, nowMs: Long = SystemClock.elapsedRealtime()) {
            prune(nowMs)
            if (lastRefusalAt.any { (id, at) -> id != videoId && nowMs - at < REFUSAL_WINDOW_MS }) {
                if (!demoted(nowMs)) Timber.tag("YTPlayerUtils").i("NEWPIPE_DEMOTED all songs for %d min", DEMOTE_MS / 60_000L)
                demotedUntil = nowMs + DEMOTE_MS
            }
            val previous = lastRefusalAt.put(videoId, nowMs)
            if (previous != null && nowMs - previous < REFUSAL_WINDOW_MS && !refusedTwice(videoId, nowMs)) {
                skipUntil[videoId] = nowMs + SKIP_MS
                Timber.tag("YTPlayerUtils").i("NEWPIPE_SKIP id=%s (refused twice)", videoId)
            }
        }

        /** The extractor is not asked for [videoId]'s link: refused twice, or inside the in-place retry window. */
        fun skip(videoId: String, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
            refusedTwice(videoId, nowMs) || (retrySkipUntil[videoId] ?: 0L) > nowMs

        /** Row 1457: only the 30-min "refused twice" state; one transient refusal still leaves the rescue its try. */
        fun refusedTwice(videoId: String, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
            (skipUntil[videoId] ?: return false) > nowMs

        /** Row 1454: both maps grew for the whole session; past [PRUNE_ABOVE] ids, what can no longer matter is forgotten. */
        private fun prune(nowMs: Long) {
            if (lastRefusalAt.size > PRUNE_ABOVE) lastRefusalAt.values.removeAll { nowMs - it >= REFUSAL_WINDOW_MS }
            if (skipUntil.size > PRUNE_ABOVE) skipUntil.values.removeAll { it <= nowMs }
            if (retrySkipUntil.size > PRUNE_ABOVE) retrySkipUntil.values.removeAll { it <= nowMs }
        }

        internal const val PRUNE_ABOVE = 256

        /**
         * Row 1450 (owner 2026-12-16, beta1 log: FETCH 403 `c=VISIONOS`, DEAD_URL_REFRESH, the refresh resolved and the
         * retried load got 403 `c=VISIONOS` again 1.4 s later): the load retried in place after a refused link
         * (StreamLoadErrorPolicy) re-resolved through the extractor again, because one refusal alone changes nothing
         * ([note]) — so it got another extractor link of the same kind and was refused again, and the song failed when the
         * player reached it. That one retry, and any refresh of [videoId] within [RETRY_SKIP_MS] (the window in which the
         * resolver treats a resolve as that retry, `deadLinkItags`), takes the player response's link instead. Still counts
         * as a refusal for [note].
         */
        fun refusedInPlace(videoId: String, nowMs: Long = SystemClock.elapsedRealtime()) {
            note(videoId, nowMs)
            retrySkipUntil.merge(videoId, nowMs + RETRY_SKIP_MS) { a, b -> maxOf(a, b) }
        }

        /** Row 1450: same as the resolver's `deadLinkItags` freshness (StreamResolution.kt, 60 s). */
        internal const val RETRY_SKIP_MS = 60_000L
    }

    /**
     * Row 1490 (owner 2026-12-16, 2.0.76-beta2: «de la nada se quitó y puso la otra, y hay cosas que ahora no me reproduce»). His
     * log: for some ids every `c=ANDROID_VR` link from /player answered 403 at byte 0 (and mid-song), yet every resolve still
     * picked ANDROID_VR again — /player answers OK and the HEAD check passes — so IOS was never asked and the song was skipped
     * at the retry limit, again on every tap. A /player link of [clientName] refused for [videoId] now takes that client out of
     * the audio cascade for that id during [SKIP_MS]; the next resolve goes on with the next client. Once every audio client
     * is refused, the resolve fails at once (no network) until the window ends.
     */
    internal object ClientRefusals {
        internal const val SKIP_MS = 30 * 60_000L
        private val refusedUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

        private fun key(videoId: String, clientName: String) = "$videoId|${clientName.uppercase()}"

        /** Row 2210: what was learnt about [videoId] alone. */
        fun forget(videoId: String) {
            refusedUntil.keys.removeAll { it.startsWith("$videoId|") }
        }

        fun note(videoId: String, clientName: String, nowMs: Long = SystemClock.elapsedRealtime()) {
            if (clientName.isBlank()) return
            if (refusedUntil.size > NewPipeRefusals.PRUNE_ABOVE) refusedUntil.values.removeAll { it <= nowMs }
            refusedUntil[key(videoId, clientName)] = nowMs + SKIP_MS
            Timber.tag("YTPlayerUtils").i("CLIENT_REFUSED id=%s c=%s", videoId, clientName)
            // Row 1585: refused on DEMOTE_SONGS different songs within DEMOTE_MS → asked after the other SimpMusic client for every song.
            val songs = refusedSongs.getOrPut(clientName.uppercase()) { java.util.concurrent.ConcurrentHashMap() }
            songs.values.removeAll { nowMs - it >= DEMOTE_MS }
            songs[videoId] = nowMs
            if (songs.size >= DEMOTE_SONGS) {
                demotedUntil[clientName.uppercase()] = nowMs + DEMOTE_MS
                Timber.tag("YTPlayerUtils").i("CLIENT_DEMOTED c=%s songs=%d", clientName, songs.size)
            }
        }

        /**
         * Row 1585 (Metrolist ClientHealthTracker idea, owner 2026-12-16): a client whose links were refused on two different songs
         * within 10 min is asked AFTER the other SimpMusic client, for every song, for 10 min. Never skipped and never counted as
         * refused ([allAudioClientsRefused] reads [isRefused] only). Forgotten on a network change ([clearAll]).
         */
        internal const val DEMOTE_MS = 10 * 60_000L
        internal const val DEMOTE_SONGS = 2
        private val refusedSongs = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.ConcurrentHashMap<String, Long>>()
        private val demotedUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

        fun demoted(clientName: String, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
            (demotedUntil[clientName.uppercase()] ?: return false) > nowMs

        fun isRefused(videoId: String, clientName: String, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
            (refusedUntil[key(videoId, clientName)] ?: return false) > nowMs

        /**
         * Row 1541: a new default network (Wi-Fi ↔ mobile, a VPN) gives a new IP, and every link asked on the old one is refused
         * for that reason alone, so what was learnt about the clients there is forgotten.
         */
        fun clearAll() {
            webTokensRejectedUntil = 0L
            webRefusedSongs.clear()
            refusedSongs.clear()
            demotedUntil.clear()
            if (refusedUntil.isEmpty()) return
            refusedUntil.clear()
            Timber.tag("YTPlayerUtils").i("CLIENT_REFUSALS cleared (network changed)")
        }

        /**
         * Every client the audio cascade asks for a stream ([MAIN_CLIENT], [STREAM_FALLBACK_CLIENTS] and, row 1543,
         * [LAST_RESORT_AUDIO_CLIENTS]) is refused; the web last resort also counts as refused while [webTokensRejected].
         */
        fun allAudioClientsRefused(videoId: String, nowMs: Long = SystemClock.elapsedRealtime()): Boolean =
            isRefused(videoId, MAIN_CLIENT.clientName, nowMs) &&
                STREAM_FALLBACK_CLIENTS.all { isRefused(videoId, it.clientName, nowMs) } &&
                LAST_RESORT_AUDIO_CLIENTS.all {
                    isRefused(videoId, it.clientName, nowMs) ||
                        (it.useWebPoTokens && webTokensRejected(nowMs)) ||
                        // Row 1545: VISIONOS 0.1 is skipped while there is no visitorData — counts only for as long as it is missing.
                        (!it.useWebPoTokens && YouTube.visitorData.isNullOrBlank())
                }

        /**
         * Row 1543: YouTube refused a WEB_REMIX last-resort link even with a freshly minted token. For [WEB_TOKENS_SKIP_MS] no song
         * mints for that route (the 30 min of Metrolist's WebPoTokenHealth.REJECTION_TTL_MS). Forgotten on a network change.
         * Row 1544: only once [WEB_TOKENS_SONGS] different songs were refused within that window; one song's refusal stays its own
         * (the per-song [note] its refused link already made).
         */
        @Volatile private var webTokensRejectedUntil = 0L
        internal const val WEB_TOKENS_SKIP_MS = 30 * 60_000L
        internal const val WEB_TOKENS_SONGS = 2
        private val webRefusedSongs = java.util.concurrent.ConcurrentHashMap<String, Long>()

        fun noteWebTokensRejected(videoId: String, nowMs: Long = SystemClock.elapsedRealtime()) {
            webRefusedSongs.values.removeAll { nowMs - it >= WEB_TOKENS_SKIP_MS }
            webRefusedSongs[videoId] = nowMs
            if (webRefusedSongs.size >= WEB_TOKENS_SONGS) {
                webTokensRejectedUntil = nowMs + WEB_TOKENS_SKIP_MS
                Timber.tag("YTPlayerUtils").i("WEB_TOKENS_REJECTED songs=%d", webRefusedSongs.size)
            }
        }

        fun webTokensRejected(nowMs: Long = SystemClock.elapsedRealtime()): Boolean = nowMs < webTokensRejectedUntil
    }

    data class StreamUrlResult(
        val url: String,
        val nAlreadyDeobfuscated: Boolean,
    )

    suspend fun findUrlOrNull(
        format: PlayerResponse.StreamingData.Format,
        videoId: String,
        playerResponse: PlayerResponse,
        skipNewPipe: Boolean = false,
        // T21 (row 983, part 1): the resolve's early extraction, used when nobody took it yet; null = extract here.
        earlyNewPipe: EarlyNewPipe? = null,
    ): StreamUrlResult? {
        Timber.tag(logTag).d("Finding stream URL for format: ${format.mimeType}, videoId: $videoId, skipNewPipe: $skipNewPipe")

        // SIMPMUSIC MODEL (verified 2026-08-23 against SimpMusic v1.7.0 source, core@dae3ce98 —
        // Extractor.android.kt + YouTube.kt player()): SimpMusic does NOT play the URLs that the
        // InnerTube player response carries. It takes the stream URLs from the NewPipe extractor
        // (StreamInfo.getInfo → audioStreams/videoStreams/videoOnlyStreams), matches them to the
        // chosen format BY ITAG, and plays those. Those URLs fetch cleanly with a plain HTTP client
        // (SimpMusic's OkHttpDataSource has NO User-Agent override at all), which is exactly the
        // class of URL our fetch needs. So NewPipe is the PRIMARY provider here — the InnerTube
        // direct URL and the cipher paths remain only as fallbacks if the extractor has no match.
        // Row 1584: the extractor demoted for every song (refused on two songs): the /player link goes first.
        @Suppress("NAME_SHADOWING") val skipNewPipe = skipNewPipe || NewPipeRefusals.demoted()
        if (!skipNewPipe && !NewPipeRefusals.skip(videoId)) {
            val npStartMs = SystemClock.elapsedRealtime()
            val newPipeStreams = earlyNewPipe?.take() ?: extractNewPipe(videoId)
            // Log the RETURNED itags only (never the URLs — their query strings carry credentials).
            // "no match" alone could not say whether the extractor came back empty (blocked) or with
            // streams that simply lack the requested itag (fixable by picking another audio itag,
            // exactly what SimpMusic does).
            Timber.tag(logTag).d(
                "NewPipe stream lookup requested itag=${format.itag}, returned itags=${newPipeStreams.map { it.first }} in ${SystemClock.elapsedRealtime() - npStartMs}ms"
            )
            // SIMPMUSIC SELECTION (StreamRepositoryImpl.getStream): exact itag first, then ANY usable
            // audio itag. Their formatList.find { it.isAudio && url != null } becomes a fixed
            // preference order over the audio itags the extractor may carry.
            val newPipeUrl = newPipeStreams.firstOrNull { it.first == format.itag }?.second
                ?: AUDIO_ITAG_PREFERENCE.firstNotNullOfOrNull { wanted ->
                    newPipeStreams.firstOrNull { it.first == wanted }?.second
                }
            if (newPipeUrl != null) {
                return StreamUrlResult(newPipeUrl, nAlreadyDeobfuscated = true)
            }
        } else {
            // Not wanted here (age-restricted, or refused twice for this id): end the early extraction so it frees its slot.
            earlyNewPipe?.drop()
            Timber.tag(logTag).d("Skipping NewPipe methods (age-restricted or refused twice)")
        }


        if (!format.url.isNullOrEmpty()) {
            Timber.tag(logTag).d("Using URL from format directly")
            return StreamUrlResult(format.url!!, nAlreadyDeobfuscated = false)
        }


        val signatureCipher = format.signatureCipher ?: format.cipher
        if (!signatureCipher.isNullOrEmpty()) {
            Timber.tag(logTag).d("Format has signatureCipher, using custom deobfuscation")
            val customDeobfuscatedUrl = CipherDeobfuscator.deobfuscateStreamUrl(signatureCipher, videoId)
            if (customDeobfuscatedUrl != null) {
                Timber.tag(logTag).d("Stream URL obtained via custom cipher deobfuscation")
                return StreamUrlResult(customDeobfuscatedUrl, nAlreadyDeobfuscated = false)
            }
            Timber.tag(logTag).d("Custom cipher deobfuscation failed")
        }


        Timber.tag(logTag).e("No stream URL available from any provider for itag=${format.itag}")
        return null
    }
}
