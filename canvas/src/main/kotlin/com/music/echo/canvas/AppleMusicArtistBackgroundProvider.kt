package iad1tya.echo.music.canvas

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.serialization.kotlinx.KotlinxSerializationConverter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Fetches Apple Music artist motion artwork (HLS canvas) for the artist screen.
 *
 * 1. Searches for the artist by name.
 * 2. Fetches the artist profile with `extend=editorialVideo,editorialArtwork`.
 *
 * Results are cached for 24 hours.
 */
object AppleMusicArtistBackgroundProvider {

    // Public read-only JWT used by the Apple Music web player for unauthenticated catalog reads.
    private const val APPLE_MUSIC_TOKEN =
        "eyJhbGciOiJFUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6IldlYlBsYXlLaWQifQ" +
        ".eyJpc3MiOiJBTVBXZWJQbGF5IiwiaWF0IjoxNzc0NDU2MzgyLCJleHAiOjE3ODE3" +
        "MTM5ODIsInJvb3RfaHR0cHNfb3JpZ2luIjpbImFwcGxlLmNvbSJdfQ" +
        ".4n8qYF4qa18sL1E0G9A3qX35cD8wQ-IJcS9Bh8ZT8JV_yLBtVq46B-9-2ZS3EvWHuw3yK9BYFYAhAdTaDm38vQ"

    private const val AMP_BASE_URL = "https://amp-api.music.apple.com"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(json)
                register(ContentType.Text.JavaScript, KotlinxSerializationConverter(json))
            }
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 25_000
                socketTimeoutMillis = 25_000
            }
            install(ContentEncoding) {
                gzip()
                deflate()
            }
            // Owner 2026-12-03 (OOM on beta38): no ktor HttpCache — its default storage is unbounded and in memory, and this
            // provider already keeps its own 24 h cache of what it needs.
            expectSuccess = false
        }
    }

    private data class CacheEntry(
        val videoUrl: String?,
        val expiresAtMs: Long,
        val savedAtMs: Long,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private const val CACHE_TTL_MS = 1000L * 60 * 60 * 24 // 24 hours
    private const val NO_ANSWER_TTL_MS = 3L * 60 * 1000
    private const val SEARCH_REJECTED_TTL_MS = 60L * 60 * 1000
    private const val LOOKUP_TIMEOUT_MS = 10_000L
    private const val MAX_ENTRIES = 500

    suspend fun getByArtistName(
        artistName: String,
        storefront: String = "us",
    ): String? {
        if (artistName.isBlank()) return null
        return remembered(cacheKey("artist", artistName, storefront)) {
            // The token first and OUTSIDE the cap: a cold extraction (row 508) cut at 10 s on a slow network would start over on
            // every lookup and never finish. Only Apple's catalog requests are capped.
            val token = AppleMusicTokenProvider.getToken()
            var finished = false
            val verdict = withTimeoutOrNull(LOOKUP_TIMEOUT_MS) {
                searchAndFetchArtistMotion(artistName, storefront, token).also { finished = true }
            }
            if (!finished) AppleCanvasDiagnostics.log("APPLE_ARTIST timeout")
            verdict ?: Verdict(null, NO_ANSWER_TTL_MS)
        }
    }

    /**
     * Registry row 1054 (review): the motion background of the Apple artist who IS this YouTube artist, as BitChord's
     * `AppleArtistArtRepository.artFor` decides it — only a same-named Apple artist (case, accents and punctuation aside) whose
     * catalogue (the names of its albums and top songs, never their albums' names: compilations prove nothing) the app accepts as
     * this artist's ([sameArtist]: row 1039's rule, decided in the app module). A homonym (row 1039's «Funky») is skipped.
     * Kept per YouTube channel ([channelId]), not per name. [getByArtistName] and its callers are unchanged.
     */
    suspend fun getVerifiedByArtist(
        channelId: String,
        artistName: String,
        storefront: String = "us",
        sameArtist: (appleTitles: List<String>) -> Boolean,
    ): String? {
        val key = matchKey(artistName)
        if (channelId.isBlank() || key.isEmpty()) return null
        return remembered(cacheKey("verified", channelId, storefront)) {
            val token = AppleMusicTokenProvider.getToken()
            withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { searchVerified(artistName, key, sameArtist, storefront, token) }
                ?: Verdict(null, NO_ANSWER_TTL_MS)
        }
    }

    /** BitChord's `AppleCatalogue.matchKey`: case, accents and punctuation are not what makes two names different. Pure. */
    fun matchKey(name: String): String =
        java.text.Normalizer.normalize(name.lowercase(Locale.ROOT).replace('$', 's'), java.text.Normalizer.Form.NFD)
            .filter { it.isLetterOrDigit() }

    private suspend fun searchVerified(
        artistName: String,
        key: String,
        sameArtist: (List<String>) -> Boolean,
        storefront: String,
        token: String,
    ): Verdict? =
        runCatching {
            val response = client.get("$AMP_BASE_URL/v1/catalog/$storefront/search") {
                header("Authorization", "Bearer $token")
                header("Origin", "https://music.apple.com")
                header("Referer", "https://music.apple.com/")
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                parameter("term", artistName)
                parameter("types", "artists")
                parameter("limit", "5")
            }
            if (response.status != HttpStatusCode.OK) {
                // The old lookup's rules (searchAndFetchArtistMotion): a rejected token is dropped; a search Apple refuses
                // (400 / 404) is kept an hour, not asked again every few minutes.
                if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
                    AppleMusicTokenProvider.invalidate()
                }
                if (response.status == HttpStatusCode.BadRequest || response.status == HttpStatusCode.NotFound) {
                    return@runCatching Verdict(null, SEARCH_REJECTED_TTL_MS)
                }
                return@runCatching null
            }
            val results = response.body<JsonObject>()["results"]?.jsonObject?.get("artists")?.jsonObject?.get("data")?.jsonArray
                ?: return@runCatching Verdict(null)
            // Every same-named candidate is checked, not only the first: the one Apple ranks highest is often the wrong one.
            for (item in results) {
                val obj = item.jsonObject
                val name = obj["attributes"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull ?: continue
                if (matchKey(name) != key) continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                val artist = fetchArtistWithCatalogue(id, storefront, token) ?: return@runCatching null
                if (!sameArtist(artist.second)) continue
                return@runCatching Verdict(artist.first)
            }
            Verdict(null)
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()

    /** One Apple artist: its motion background (or null) and the names of its albums and top songs; null = no answer. */
    private suspend fun fetchArtistWithCatalogue(artistId: String, storefront: String, token: String): Pair<String?, List<String>>? {
        val response = client.get("$AMP_BASE_URL/v1/catalog/$storefront/artists/$artistId") {
            header("Authorization", "Bearer $token")
            header("Origin", "https://music.apple.com")
            header("Referer", "https://music.apple.com/")
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            parameter("extend", "editorialVideo,editorialArtwork")
            parameter("include", "albums")
            parameter("views", "top-songs")
        }
        if (response.status != HttpStatusCode.OK) {
            // As the old lookup's fetchArtistMotionByAppleId: a rejected token is dropped; no answer either way.
            if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
                AppleMusicTokenProvider.invalidate()
            }
            return null
        }
        val artist = response.body<JsonObject>()["data"]?.jsonArray?.firstOrNull()?.jsonObject ?: return Pair(null, emptyList())
        val attributes = artist["attributes"]?.jsonObject
        val video = listOfNotNull(attributes?.get("editorialVideo")?.jsonObject, attributes?.get("editorialArtwork")?.jsonObject)
            .firstNotNullOfOrNull { extractEditorialVideoUrl(it)?.takeIf { url -> url.isNotBlank() } }
        val names = mutableListOf<String>()
        artist["relationships"]?.jsonObject?.get("albums")?.jsonObject?.get("data")?.jsonArray?.forEach { album ->
            album.jsonObject["attributes"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull?.let(names::add)
        }
        artist["views"]?.jsonObject?.get("top-songs")?.jsonObject?.get("data")?.jsonArray?.forEach { song ->
            song.jsonObject["attributes"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull?.let(names::add)
        }
        return video to names
    }

    /**
     * Apple's answer for one artist, kept [ttlMs]: [videoUrl] null = no motion background. A lookup that got no answer (offline,
     * a rejected token, an error, Apple's requests taking more than [LOOKUP_TIMEOUT_MS]) is kept only [NO_ANSWER_TTL_MS], so the player does not ask again
     * on every song meanwhile.
     */
    class Verdict(val videoUrl: String?, val ttlMs: Long = CACHE_TTL_MS)

    /** The cache around [lookup]: a [Verdict] is kept its [Verdict.ttlMs]; a null and a cancelled lookup are not kept. */
    suspend fun remembered(key: String, now: Long = System.currentTimeMillis(), lookup: suspend () -> Verdict?): String? {
        cache[key]?.takeIf { it.expiresAtMs > now }?.let { return it.videoUrl }
        val verdict = lookup() ?: return null
        cache[key] = CacheEntry(verdict.videoUrl, now + verdict.ttlMs, now)
        if (cache.size > MAX_ENTRIES) {
            cache.entries.removeIf { it.key != key && it.value.expiresAtMs <= now }
            cache.entries.filter { it.key != key }.sortedBy { it.value.savedAtMs }
                .take((cache.size - MAX_ENTRIES).coerceAtLeast(0)).forEach { cache.remove(it.key, it.value) }
        }
        return verdict.videoUrl
    }

    /** How many artists are remembered (never more than [MAX_ENTRIES] after a lookup). */
    val rememberedCount: Int get() = cache.size

    private suspend fun searchAndFetchArtistMotion(
        artistName: String,
        storefront: String,
        token: String,
    ): Verdict? {
        return runCatching {
            val url = "$AMP_BASE_URL/v1/catalog/$storefront/search"
            val response = client.get(url) {
                header("Authorization", "Bearer $token")
                header("Origin", "https://music.apple.com")
                header("Referer", "https://music.apple.com/")
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                parameter("term", artistName)
                parameter("types", "artists")
                parameter("limit", "3")
            }
            if (response.status != HttpStatusCode.OK) {
                AppleCanvasDiagnostics.log("APPLE_ARTIST search status=${response.status.value}")
                if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
                    AppleMusicTokenProvider.invalidate()
                }
                if (response.status == HttpStatusCode.BadRequest || response.status == HttpStatusCode.NotFound) {
                    return@runCatching Verdict(null, SEARCH_REJECTED_TTL_MS)
                }
                return@runCatching null
            }

            val root = response.body<JsonObject>()
            val results = root["results"]?.jsonObject?.get("artists")?.jsonObject?.get("data")?.jsonArray ?: return@runCatching Verdict(null)
            
            val scoredResults = results.mapNotNull { item ->
                val obj = item.jsonObject
                val attributes = obj["attributes"]?.jsonObject ?: return@mapNotNull null
                val resultName = attributes["name"]?.jsonPrimitive?.contentOrNull ?: ""
                
                if (!resultName.contains(artistName, ignoreCase = true) && 
                    !artistName.contains(resultName, ignoreCase = true)) return@mapNotNull null
                
                var score = 0
                if (resultName.equals(artistName, ignoreCase = true)) score += 10
                else if (resultName.contains(artistName, ignoreCase = true) || artistName.contains(resultName, ignoreCase = true)) score += 5
                
                score to obj
            }.sortedByDescending { it.first }
            
            var answered = true
            var exactSeen = false
            var exactAllAnswered = true
            for ((score, obj) in scoredResults) {
                if (score < 4) continue 
                val artistId = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                val fetched = fetchArtistMotionByAppleId(artistId, storefront, token)
                if (fetched == null) answered = false
                if (score >= 10) {
                    exactSeen = true
                    if (fetched == null) exactAllAnswered = false
                }
                if (fetched?.videoUrl != null) return@runCatching fetched
            }
            if (answered || (exactSeen && exactAllAnswered)) Verdict(null) else null
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    }

    private suspend fun fetchArtistMotionByAppleId(
        artistId: String,
        storefront: String,
        token: String,
    ): Verdict? {
        return runCatching {
            val url = "$AMP_BASE_URL/v1/catalog/$storefront/artists/$artistId"
            val response = client.get(url) {
                header("Authorization", "Bearer $token")
                header("Origin", "https://music.apple.com")
                header("Referer", "https://music.apple.com/")
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                parameter("extend", "editorialVideo,editorialArtwork")
            }
            if (response.status != HttpStatusCode.OK) {
                AppleCanvasDiagnostics.log("APPLE_ARTIST lookup status=${response.status.value}")
                if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
                    AppleMusicTokenProvider.invalidate()
                }
                return@runCatching null
            }

            val root = response.body<JsonObject>()
            val data = root["data"]?.jsonArray
            if (data.isNullOrEmpty()) return@runCatching Verdict(null)
            
            val artistObj = data.firstOrNull()?.jsonObject ?: return@runCatching Verdict(null)
            val attributes = artistObj["attributes"]?.jsonObject
            
            // Look for editorialVideo first
            val ev = attributes?.get("editorialVideo")?.jsonObject
            if (ev != null) {
                val videoUrl = extractEditorialVideoUrl(ev)
                if (!videoUrl.isNullOrBlank()) {
                    return@runCatching Verdict(videoUrl)
                }
            }

            // Fallback to editorialArtwork
            val ea = attributes?.get("editorialArtwork")?.jsonObject
            if (ea != null) {
                val videoUrl = extractEditorialVideoUrl(ea)
                if (!videoUrl.isNullOrBlank()) {
                    return@runCatching Verdict(videoUrl)
                }
            }

            Verdict(null)
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    }

    fun extractEditorialVideoUrl(editorialData: JsonObject): String? {
        val preferredKeys = listOf("motionDetailRaw", "motionDetailTall", "motionDetailSquare", "motionSquareVideo1x1", "motionTallVideo3x4")
        for (key in preferredKeys) {
            val videoUrl = editorialData[key]?.jsonObject?.get("video")?.jsonPrimitive?.contentOrNull
            if (!videoUrl.isNullOrBlank()) return videoUrl
        }
        for ((_, value) in editorialData) {
            val videoUrl = (value as? JsonObject)?.get("video")?.jsonPrimitive?.contentOrNull
            if (!videoUrl.isNullOrBlank()) return videoUrl
        }
        return null
    }

    private fun cacheKey(prefix: String, vararg parts: String): String {
        return "$prefix|" + parts.joinToString("|") { it.trim().lowercase(Locale.ROOT) }
    }
}
