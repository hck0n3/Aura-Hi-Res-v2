package com.music.innertube

import com.music.innertube.models.Context
import com.music.innertube.models.MediaInfo
import com.music.innertube.models.ReturnYouTubeDislikeResponse
import com.music.innertube.models.YouTubeClient
import com.music.innertube.models.YouTubeLocale
import com.music.innertube.models.body.*
import com.music.innertube.models.response.NextResponse
import com.music.innertube.pages.BLOCKED_IN_QUEUE_FIELDS
import com.music.innertube.pages.HOW_THIS_WAS_MADE_FIELDS
import com.music.innertube.utils.parseCookieString
import com.music.innertube.utils.renewCookie
import com.music.innertube.utils.sha1
import com.music.innertube.models.IpVersion
import okhttp3.Dns
import java.net.InetAddress
import java.net.Inet6Address
import java.net.Inet4Address
import kotlin.io.encoding.ExperimentalEncodingApi
import io.ktor.client.*
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.compression.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.ContentConvertException
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.net.Proxy
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import timber.log.Timber
import java.util.*
import kotlin.io.encoding.Base64

/**
 * Whether [InnerTube.withRetry] should treat [error] as transient. Socket-level IO errors
 * and HTTP 5xx (ktor maps them to [ServerResponseException] under `expectSuccess = true`)
 * are transient; 4xx ([ClientRequestException]) and everything else — including
 * cancellation — are final and rethrown at once.
 *
 * HALLAZGO-028: right after Google sign-in, `account_menu` answers with a transient 500
 * `backendError` while the session propagates on YouTube's side; the old IOException-only
 * retry surfaced it as the owner's "press Accede again, then go back" login ritual.
 */
fun retryableInnerTubeError(error: Throwable): Boolean =
    error is IOException || error is ServerResponseException

/**
 * Row 2300: [request] with the account, and without it when YouTube refuses the account's session (an expired cookie answers 401 to
 * everything that names the account). Without an account to sign with, it is asked once, as a guest. Offline is not a refusal.
 * Row 2307: an answer to the account that cannot be read counts as one, so [request] reads it too.
 */
suspend fun <T> accountOrGuest(withAccount: Boolean, request: suspend (login: Boolean) -> T): T {
    if (!withAccount) return request(false)
    return try {
        request(true)
    } catch (refused: ResponseException) {
        Timber.w("ACCOUNT_REFUSED status=%d, asking as a guest", refused.response.status.value)
        request(false)
    } catch (unread: Exception) {
        if (!unreadableAnswer(unread)) throw unread
        Timber.w("ACCOUNT_UNREADABLE %s, asking as a guest", unread.javaClass.simpleName)
        request(false)
    }
}

/** YouTube answered, with something the models do not read: another shape, or not JSON at all. */
private fun unreadableAnswer(error: Throwable): Boolean =
    error is ContentConvertException || error is SerializationException || error is NoTransformationFoundException

/**
 * Provide access to InnerTube endpoints.
 * For making HTTP requests, not parsing response.
 */
@OptIn(ExperimentalEncodingApi::class)
class InnerTube {
    private var httpClient = createClient()

    var locale = YouTubeLocale(
        gl = Locale.getDefault().country,
        hl = Locale.getDefault().toLanguageTag()
    )
    var visitorData: String? = null
    var dataSyncId: String? = null
    var cookie: String? = null
        // The same lock as [renewSession]: a renewal never puts back a session that was just left.
        @Synchronized set(value) {
            field = value
            cookieMap = if (value == null) emptyMap() else parseCookieString(value)
        }
    private var cookieMap = emptyMap<String, String>()

    /** The session in use after Google renewed part of it, for the app to store. */
    val renewedCookie = MutableStateFlow<String?>(null)

    /** [sent] is the session the answer is for: another account's, or one left meanwhile, changes nothing. */
    @Synchronized
    private fun renewSession(sent: String, setCookies: List<String>) {
        val current = cookie ?: return
        val account = cookieMap["SAPISID"] ?: return
        if (parseCookieString(sent)["SAPISID"] != account) return
        val renewed = renewCookie(current, setCookies) ?: return
        cookie = renewed
        renewedCookie.value = renewed
    }

    var proxy: Proxy? = null
        set(value) {
            field = value
            httpClient.close()
            httpClient = createClient()
        }
    
    var proxyAuth: String? = null

    var ipVersion: IpVersion = IpVersion.AUTO
        set(value) {
            field = value
            httpClient.close()
            httpClient = createClient()
        }

    var useLoginForBrowse: Boolean = false

    @OptIn(ExperimentalSerializationApi::class)
    private fun createClient() = HttpClient(OkHttp) {
        expectSuccess = true

        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            })
        }

        install(ContentEncoding) {
            gzip(0.9F)
            deflate(0.8F)
        }

        // Enhanced network configuration for better performance
        engine {
            config {
                // OkHttp's own limit is 5 calls per host at once: the AI notes (30 at a time, [howThisWasMade]) waited in line, and held
                // up everything else asked of www.youtube.com.
                dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 40 })

                // Connection pool settings for better connection reuse
                connectionPool(
                    okhttp3.ConnectionPool(
                        10, // maxIdleConnections
                        5, // keepAliveDuration
                        java.util.concurrent.TimeUnit.MINUTES
                    )
                )
                
                // Timeout configurations
                connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                writeTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                
                // Enable HTTP/2 for better performance
                protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
                
                // Retry on connection failure
                retryOnConnectionFailure(true)
                
                // Cache configuration for better performance
                cache(
                    okhttp3.Cache(
                        directory = java.io.File(System.getProperty("java.io.tmpdir"), "http_cache"),
                        maxSize = 50L * 1024L * 1024L // 50 MB
                    )
                )
                
                // On the network, so an answer kept in the cache never brings an old session back.
                addNetworkInterceptor { chain ->
                    chain.proceed(chain.request()).also { response ->
                        val sent = response.request.header("cookie")
                        if (sent != null && response.isSuccessful) renewSession(sent, response.headers("Set-Cookie"))
                    }
                }

                // Apply IP version filtering
                dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        val addresses = Dns.SYSTEM.lookup(hostname)
                        return when (this@InnerTube.ipVersion) {
                            IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                            IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                            IpVersion.AUTO -> addresses
                        }
                    }
                })

                // Apply proxy configuration
                this@InnerTube.proxy?.let { proxyConfig ->
                    proxy(proxyConfig)
                }
                
                // Apply proxy authentication
                this@InnerTube.proxyAuth?.let { auth ->
                    proxyAuthenticator { _, response ->
                        response.request.newBuilder()
                            .header("Proxy-Authorization", auth)
                            .build()
                    }
                }
            }
        }

        // Request timeout configuration
        install(HttpTimeout) {
            requestTimeoutMillis = 60000
            connectTimeoutMillis = 30000
            socketTimeoutMillis = 60000
        }

        defaultRequest {
            url(YouTubeClient.API_URL_YOUTUBE_MUSIC)
            // Add common headers for better compatibility
            header("Accept", "application/json")
            header("Accept-Language", "en-US,en;q=0.9")
            header("Cache-Control", "no-cache")
        }
    }

    /** [cookie], [visitorData]: the session in use, or another one for this request alone ([accountMenu]). */
    private fun HttpRequestBuilder.ytClient(
        client: YouTubeClient,
        setLogin: Boolean = false,
        cookie: String? = this@InnerTube.cookie,
        visitorData: String? = this@InnerTube.visitorData,
    ) {
        contentType(ContentType.Application.Json)
        headers {
            append("X-Goog-Api-Format-Version", "1")
            append("X-YouTube-Client-Name", client.clientId /* Not a typo. The Client-Name header does contain the client id. */)
            append("X-YouTube-Client-Version", client.clientVersion)
            // The age-gate clients live on the www host: the origin the hash is computed for must be the one the request names.
            val origin = if (client.useWwwHost) YouTubeClient.ORIGIN_YOUTUBE_WWW else YouTubeClient.ORIGIN_YOUTUBE_MUSIC
            append("X-Origin", origin)
            append("Referer", if (client.useWwwHost) YouTubeClient.REFERER_YOUTUBE_WWW else YouTubeClient.REFERER_YOUTUBE_MUSIC)
            visitorData?.let { append("X-Goog-Visitor-Id", it) }
            if (setLogin && client.loginSupported) {
                cookie?.let { cookie ->
                    append("cookie", cookie)
                    if (client.useWwwHost) {
                        append("X-Goog-AuthUser", "0")
                        append("X-Youtube-Bootstrap-Logged-In", "true")
                    }
                    val cookieMap = if (cookie == this@InnerTube.cookie) this@InnerTube.cookieMap else parseCookieString(cookie)
                    if ("SAPISID" !in cookieMap) return@let
                    val currentTime = System.currentTimeMillis() / 1000
                    val sapisidHash = sha1("$currentTime ${cookieMap["SAPISID"]} $origin")
                    append("Authorization", "SAPISIDHASH ${currentTime}_${sapisidHash}")
                }
            }
        }
        userAgent(client.userAgent)
        parameter("prettyPrint", false)
    }

    /**
     * Simple retry wrapper for transient errors (socket aborts, timeouts, HTTP 5xx).
     * Retries the given block up to [maxAttempts] times with exponential backoff.
     * Cancellation is respected: [retryableInnerTubeError] is false for
     * [kotlinx.coroutines.CancellationException], so it is rethrown at once.
     */
    private suspend fun <T> withRetry(
        maxAttempts: Int = 3,
        initialDelay: Long = 500L,
        factor: Double = 2.0,
        block: suspend () -> T,
    ): T {
        var currentDelay = initialDelay
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: Exception) {
                if (!retryableInnerTubeError(e)) throw e
                attempt++
                if (attempt >= maxAttempts) throw e
                delay(currentDelay)
                currentDelay = (currentDelay * factor).toLong()
            }
        }
    }

    suspend fun search(
        client: YouTubeClient,
        query: String? = null,
        params: String? = null,
        continuation: String? = null,
        // Row 997: an ANONYMOUS search the user did not type (no cookie, SAPISIDHASH or onBehalfOfUser; visitorData kept, as
        // [browse]'s noLogin), so it never reaches their search history or recommendations. The user's own searches keep login.
        noLogin: Boolean = false,
    ) = withRetry {
        val login = !noLogin && cookie != null
        httpClient.post("search") {
            // Always attempt login on search so a logged-in user gets the same personalized
            // ranking as the official YouTube Music app. onBehalfOfUser goes only with the cookie:
            // alone, YouTube answers 401 (row 2300).
            ytClient(client, setLogin = login)
            setBody(
                SearchBody(
                    context = client.toContext(
                        locale,
                        visitorData,
                        if (login) dataSyncId else null
                    ),
                    query = query,
                    params = params
                )
            )
            parameter("continuation", continuation)
            parameter("ctoken", continuation)
        }
    }

    suspend fun player(
        client: YouTubeClient,
        videoId: String,
        playlistId: String?,
        signatureTimestamp: Int?,
        poToken: String? = null,
        // Send this ONE request without the login cookie. Mirrors browse(noLogin): a per-call flag, never
        // a temporary mutation of the shared YouTube.cookie — two concurrent resolves (playback + the
        // crossfade prefetch) would interleave save/restore and could strand the cookie at null, silently
        // signing the user out. visitorData is kept: it is anonymous device identity, present for
        // logged-out sessions too.
        noLogin: Boolean = false,
    ) = withRetry {
        // The age-gate clients (web_embedded, tv_samsung) are served by www.youtube.com, as yt-dlp does; every other client
        // keeps the music host it always used (an absolute URL overrides the client's default one).
        httpClient.post(if (client.useWwwHost) YouTubeClient.API_URL_YOUTUBE_WWW + "player" else "player") {
            ytClient(client, setLogin = !noLogin)
            setBody(
                PlayerBody(
                    // dataSyncId must be dropped too, not just the cookie. toContext puts it in
                    // user.onBehalfOfUser for every loginSupported client, so keeping it meant the
                    // "anonymous" retry still named the account — YouTube either rejects that without a
                    // matching auth header or resolves it against the same dead session, so the recovery
                    // recovered nothing and only cost a second 30s timeout. browse(noLogin) already nulls
                    // it; this is the half of that pattern that was missed.
                    context = client.toContext(locale, visitorData, if (noLogin) null else dataSyncId).let {
                        if (client.isEmbedded) {
                            it.asEmbedded(client.embedUrl ?: "https://www.youtube.com/watch?v=${videoId}")
                        } else it
                    },
                    videoId = videoId,
                    playlistId = playlistId,
                    playbackContext = if (client.useSignatureTimestamp && signatureTimestamp != null) {
                        PlayerBody.PlaybackContext(
                            PlayerBody.PlaybackContext.ContentPlaybackContext(
                                signatureTimestamp
                            )
                        )
                    } else null,
                    serviceIntegrityDimensions = if (client.useWebPoTokens && poToken != null) {
                        PlayerBody.ServiceIntegrityDimensions(poToken)
                    } else null,
                )
            )
        }
    }

    suspend fun registerPlayback(
        url: String,
        cpn: String,
        playlistId: String?,
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
    ) = withRetry {
        httpClient.get(url) {
            ytClient(client, true)
            parameter("ver", "2")
            parameter("c", client.clientName)
            parameter("cpn", cpn)

            if (playlistId != null) {
                parameter("list", playlistId)
                parameter("referrer", "https://music.youtube.com/playlist?list=$playlistId")
            }
        }
    }

    /**
     * ATR (attitude/transition) tracking ping a real client POSTs alongside the playback
     * registration. Same shape as [registerPlayback] but POST with the event-time headers —
     * mirrors SimpMusic v2.0.0's Ytmusic.atr.
     */
    suspend fun atr(
        url: String,
        cpn: String,
        playlistId: String?,
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
    ) = withRetry {
        val nowMs = System.currentTimeMillis().toString()
        httpClient.post(url) {
            ytClient(client, true)
            headers {
                append("X-Goog-Event-Time", nowMs)
                append("X-Goog-Request-Time", nowMs)
            }
            parameter("cpn", cpn)
            if (playlistId != null) {
                parameter("list", playlistId)
                parameter("referrer", "https://music.youtube.com/playlist?list=$playlistId")
            }
        }
    }

    /**
     * Watchtime ping. VERIFIED against SimpMusic v2.0.0 (Ytmusic.initPlayback → YouTube.updateWatchTime):
     * a real client does NOT send `cmt` on these pings — it sends the last two cumulative listen marks
     * as comma-separated `st` (start) / `et` (end) pairs, e.g. st="0,5.54" et="5.54,17.82". Every mark
     * so far is NOT resent; only the last window moves. The X-Goog-Event/Request-Time headers mirror
     * SimpMusic's initPlayback (they are present on ALL its tracking GETs).
     */
    suspend fun updateWatchTime(
        url: String,
        cpn: String,
        playlistId: String?,
        st: String,
        et: String,
        client: YouTubeClient = YouTubeClient.WEB_REMIX,
    ) = withRetry {
        val nowMs = System.currentTimeMillis().toString()
        httpClient.get(url) {
            ytClient(client, true)
            headers {
                append("X-Goog-Event-Time", nowMs)
                append("X-Goog-Request-Time", nowMs)
            }
            parameter("ver", "2")
            parameter("c", client.clientName)
            parameter("cpn", cpn)
            parameter("st", st)
            parameter("et", et)
            if (playlistId != null) {
                parameter("list", playlistId)
                parameter("referrer", "https://music.youtube.com/playlist?list=$playlistId")
            }
        }
    }

    suspend fun browse(
        client: YouTubeClient,
        browseId: String? = null,
        params: String? = null,
        continuation: String? = null,
        setLogin: Boolean = false,
        // Force an ANONYMOUS request even when logged in / useLoginForBrowse: drops the auth cookie +
        // SAPISIDHASH Authorization header (ytClient) and the onBehalfOfUser dataSyncId (context).
        // visitorData is kept — it's anonymous device identity, present for logged-out sessions too.
        // Used for endpoints whose signed-in layout is broken (e.g. FEmusic_new_releases_albums).
        noLogin: Boolean = false,
    ) = withRetry {
        val login = !noLogin && (setLogin || useLoginForBrowse)
        httpClient.post("browse") {
            ytClient(client, setLogin = login)
            setBody(
                BrowseBody(
                    context = client.toContext(
                        locale,
                        visitorData,
                        if (login) dataSyncId else null
                    ),
                    browseId = browseId,
                    params = params,
                    continuation = continuation
                )
            )
        }
    }

    /**
     * The «How this was made» note of a video's description, and nothing else of the page (the field mask leaves about 1 KB of 350).
     * Only the WEB client's answer carries it. Anonymous, one try.
     */
    suspend fun howThisWasMade(videoId: String) =
        httpClient.post(YouTubeClient.API_URL_YOUTUBE_WWW + "next") {
            ytClient(YouTubeClient.WEB.copy(useWwwHost = true))
            header("X-Goog-FieldMask", HOW_THIS_WAS_MADE_FIELDS)
            timeout { requestTimeoutMillis = 8_000 }
            setBody(
                NextBody(
                    context = YouTubeClient.WEB.toContext(locale, visitorData, null),
                    videoId = videoId,
                    playlistId = null,
                    playlistSetVideoId = null,
                    index = null,
                    params = null,
                    continuation = null,
                )
            )
        }

    suspend fun next(
        client: YouTubeClient,
        videoId: String?,
        playlistId: String?,
        playlistSetVideoId: String?,
        index: Int?,
        params: String?,
        continuation: String? = null,
    ) = withRetry {
        httpClient.post("next") {
            ytClient(client, setLogin = true)
            setBody(
                NextBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    videoId = videoId,
                    playlistId = playlistId,
                    playlistSetVideoId = playlistSetVideoId,
                    index = index,
                    params = params,
                    continuation = continuation
                )
            )
        }
    }

    suspend fun feedback(
        client: YouTubeClient,
        tokens: List<String>
    ) = withRetry {
        httpClient.post("feedback") {
            ytClient(client, setLogin = true)
            setBody(
                FeedbackBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    feedbackTokens = tokens
                )
            )
        }
    }

    suspend fun getSearchSuggestions(
        client: YouTubeClient,
        input: String,
        setLogin: Boolean = false,
    ) = withRetry {
        httpClient.post("music/get_search_suggestions") {
            ytClient(client, setLogin)
            setBody(
                GetSearchSuggestionsBody(
                    context = client.toContext(locale, visitorData, if (setLogin) dataSyncId else null),
                    input = input
                )
            )
        }
    }

    suspend fun getQueue(
        client: YouTubeClient,
        videoIds: List<String>?,
        playlistId: String?,
    ) = withRetry {
        httpClient.post("music/get_queue") {
            ytClient(client)
            setBody(
                GetQueueBody(
                    context = client.toContext(locale, visitorData, null),
                    videoIds = videoIds,
                    playlistId = playlistId
                )
            )
        }
    }

    /** `get_queue` cut down to which of [videoIds] cannot be played ([BLOCKED_IN_QUEUE_FIELDS]). */
    suspend fun blockedInQueue(videoIds: List<String>) = withRetry {
        httpClient.post("music/get_queue") {
            ytClient(YouTubeClient.WEB_REMIX)
            header("X-Goog-FieldMask", BLOCKED_IN_QUEUE_FIELDS)
            timeout { requestTimeoutMillis = 8_000 }
            setBody(
                GetQueueBody(
                    context = YouTubeClient.WEB_REMIX.toContext(locale, visitorData, null),
                    videoIds = videoIds,
                    playlistId = null,
                )
            )
        }
    }

    suspend fun getTranscript(
        client: YouTubeClient,
        videoId: String,
    ) = withRetry {
        httpClient.post("https://music.youtube.com/youtubei/v1/get_transcript") {
            parameter("key", "AIzaSyC9XL3ZjWddXya6X74dJoCTL-WEYFDNX3")
            headers {
                append("Content-Type", "application/json")
            }
            setBody(
                GetTranscriptBody(
                    context = client.toContext(locale, null, null),
                    params = Base64.Default.encode(
                        "\n${11.toChar()}$videoId".encodeToByteArray()
                    )
                )
            )
        }
    }

    suspend fun getSwJsData() = withRetry { httpClient.get("https://music.youtube.com/sw.js_data") }

    // HALLAZGO-028: the post-login 500 backendError clears within ~1-2 s as the Google
    // session propagates, so this one endpoint retries on a slower clock than the default.
    suspend fun accountMenu(
        client: YouTubeClient,
        cookie: String? = this.cookie,
        visitorData: String? = this.visitorData,
        dataSyncId: String? = this.dataSyncId,
    ) = withRetry(initialDelay = 1000L) {
        httpClient.post("account/account_menu") {
            ytClient(client, setLogin = true, cookie = cookie, visitorData = visitorData)
            setBody(AccountMenuBody(client.toContext(locale, visitorData, dataSyncId)))
        }
    }

    suspend fun likeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = withRetry {
        httpClient.post("like/like") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.VideoTarget(videoId)
                )
            )
        }
    }

    suspend fun unlikeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = withRetry {
        httpClient.post("like/removelike") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.VideoTarget(videoId)
                )
            )
        }
    }

    /**
     * Thumbs-DOWN on a song for the signed-in account ("No me gusta"). Same family, same body and same
     * login handling as [likeVideo]/[unlikeVideo]: only the path differs (`like/dislike`, the third
     * member of the like/like - like/removelike - like/dislike trio YouTube Music's web client uses for
     * a song rating). A dislike REPLACES a like on the account, so no separate removelike is needed.
     * Single item, user-initiated only (see AccountPush).
     */
    suspend fun dislikeVideo(
        client: YouTubeClient,
        videoId: String,
    ) = withRetry {
        httpClient.post("like/dislike") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.VideoTarget(videoId)
                )
            )
        }
    }

    suspend fun subscribeChannel(
        client: YouTubeClient,
        channelId: String,
    ) = withRetry {
        httpClient.post("subscription/subscribe") {
            ytClient(client, setLogin = true)
            setBody(
                SubscribeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    channelIds = listOf(channelId)
                )
            )
        }
    }

    suspend fun unsubscribeChannel(
        client: YouTubeClient,
        channelId: String,
    ) = withRetry {
        httpClient.post("subscription/unsubscribe") {
            ytClient(client, setLogin = true)
            setBody(
                SubscribeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    channelIds = listOf(channelId)
                )
            )
        }
    }

    suspend fun likePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = withRetry {
        httpClient.post("like/like") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.PlaylistTarget(playlistId)
                )
            )
        }
    }

    suspend fun unlikePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = withRetry {
        httpClient.post("like/removelike") {
            ytClient(client, setLogin = true)
            setBody(
                LikeBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    target = LikeBody.Target.PlaylistTarget(playlistId)
                )
            )
        }
    }

    suspend fun addToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoId: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId.removePrefix("VL"),
                    actions = listOf(
                        Action.AddVideoAction(addedVideoId = videoId)
                    )
                )
            )
        }
    }

    suspend fun addPlaylistToPlaylist(
        client: YouTubeClient,
        playlistId: String,
        addPlaylistId: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId.removePrefix("VL"),
                    actions = listOf(
                        Action.AddPlaylistAction(addedFullListId = addPlaylistId)
                    )
                )
            )
        }
    }

    suspend fun removeFromPlaylist(
        client: YouTubeClient,
        playlistId: String,
        videoId: String,
        setVideoId: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId.removePrefix("VL"),
                    actions = listOf(
                        Action.RemoveVideoAction(
                            removedVideoId = videoId,
                            setVideoId = setVideoId,
                        )
                    )
                )
            )
        }
    }

    suspend fun moveSongPlaylist(
        client: YouTubeClient,
        playlistId: String,
        setVideoId: String,
        successorSetVideoId: String?,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.MoveVideoAction(
                            movedSetVideoIdSuccessor = successorSetVideoId,
                            setVideoId = setVideoId,
                        )
                    )
                )
            )
        }
    }

    suspend fun createPlaylist(
        client: YouTubeClient,
        title: String,
    ) = withRetry {
        httpClient.post("playlist/create") {
            ytClient(client, true)
            setBody(
                CreatePlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    title = title
                )
            )
        }
    }

    suspend fun renamePlaylist(
        client: YouTubeClient,
        playlistId: String,
        name: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.RenamePlaylistAction(
                            playlistName = name
                        )
                    )
                )
            )
        }
    }
    
    suspend fun getUploadCustomThumbnailLink(
        client: YouTubeClient,
        contentLength: Int
    ) = withRetry {
        httpClient.post("https://music.youtube.com/playlist_image_upload/playlist_custom_thumbnail") {
            ytClient(client, setLogin = true)
            headers {
                append("X-Goog-Upload-Command", "start")
                append("X-Goog-Upload-Protocol", "resumable")
                append("X-Goog-Upload-Header-Content-Length", contentLength.toString())
            }
        }
    }

    suspend fun uploadCustomThumbnail(
        client: YouTubeClient,
        uploadId: String,
        image: ByteArray,
    ) = withRetry {
        httpClient.post("https://music.youtube.com/playlist_image_upload/playlist_custom_thumbnail") {
            ytClient(client, setLogin = true)
            parameter("upload_id", uploadId)
            parameter("upload_protocol", "resumable")
            headers {
                append("X-Goog-Upload-Command", "upload, finalize")
                append("X-Goog-Upload-Offset", "0")
            }
            setBody(image)
        }
    }

    suspend fun setThumbnailPlaylist(
        client: YouTubeClient,
        playlistId: String,
        blobId: String,
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.SetCustomThumbnailAction(
                            addedCustomThumbnail = Action.SetCustomThumbnailAction.AddedCustomThumbnail(
                                playlistScottyEncryptedBlobId = blobId
                            )
                        )
                    )
                )
            )
        }
    }

    suspend fun removeThumbnailPlaylist(
        client: YouTubeClient,
        playlistId: String
    ) = withRetry {
        httpClient.post("browse/edit_playlist") {
            ytClient(client, setLogin = true)
            setBody(
                EditPlaylistBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId,
                    actions = listOf(
                        Action.RemoveCustomThumbnailAction()
                    )
                )
            )
        }
    }

    suspend fun deletePlaylist(
        client: YouTubeClient,
        playlistId: String,
    ) = withRetry {
        httpClient.post("playlist/delete") {
            timber.log.Timber.i("Deleting a playlist on YouTube")
            ytClient(client, setLogin = true)
            setBody(
                PlaylistDeleteBody(
                    context = client.toContext(locale, visitorData, dataSyncId),
                    playlistId = playlistId
                )
            )
        }
    }

    private suspend fun returnYouTubeDislike(videoId: String) = withRetry {
        httpClient.get("https://returnyoutubedislikeapi.com/Votes?videoId=$videoId") {
            contentType(ContentType.Application.Json)
        }
    }


    suspend fun getMediaInfo(videoId: String): Result<MediaInfo> =
        runCatching {
            val response = next(client = YouTubeClient.WEB, videoId, null, null, null, null, null).body<NextResponse>()

            val baseForInfo =
                response.contents.twoColumnWatchNextResults
                    ?.results
                    ?.results
                    ?.content
                    ?.find {
                        it?.videoSecondaryInfoRenderer != null
                    }?.videoSecondaryInfoRenderer

            val baseForTitle =
                response.contents.twoColumnWatchNextResults
                    ?.results
                    ?.results
                    ?.content
                    ?.find {
                        it?.videoPrimaryInfoRenderer != null
                    }?.videoPrimaryInfoRenderer

            val returnYouTubeDislikeResponse =
                returnYouTubeDislike(videoId).body<ReturnYouTubeDislikeResponse>()

            return@runCatching MediaInfo(
                videoId = videoId,
                title = baseForTitle
                    ?.title
                    ?.runs
                    ?.firstOrNull()
                    ?.text,
                author = baseForInfo
                    ?.owner
                    ?.videoOwnerRenderer
                    ?.title
                    ?.runs
                    ?.firstOrNull()
                    ?.text,
                authorId =
                    baseForInfo
                        ?.owner
                        ?.videoOwnerRenderer
                        ?.navigationEndpoint
                        ?.browseEndpoint
                        ?.browseId,
                authorThumbnail =
                    baseForInfo
                        ?.owner
                        ?.videoOwnerRenderer
                        ?.thumbnail
                        ?.thumbnails
                        ?.find {
                            it.height == 48
                        }?.url
                        ?.replace("s48", "s960"),
                description = baseForInfo?.attributedDescription?.content,
                subscribers =
                    baseForInfo
                        ?.owner
                        ?.videoOwnerRenderer
                        ?.subscriberCountText
                        ?.simpleText?.split(" ")?.firstOrNull(),
                uploadDate = baseForTitle?.dateText?.simpleText,
                viewCount = returnYouTubeDislikeResponse.viewCount,
                like = returnYouTubeDislikeResponse.likes,
                dislike = returnYouTubeDislikeResponse.dislikes,
            )

        }


}
