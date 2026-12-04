package iad1tya.echo.music.reco

import android.content.Context
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.constants.ListenBrainzTasteCacheKey
import iad1tya.echo.music.constants.ListenBrainzTasteFetchedAtKey
import iad1tya.echo.music.constants.UseListenBrainzTasteKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * SECONDARY, opt-in taste source: the user's ListenBrainz top artists + loved recordings as a small
 * `lowercased-artist-name -> weight` map that [AffinityEngine] folds into per-NAME affinity only, capped (it takes
 * the place of the Last.fm import removed on 2026-12-04). Fetched by the daily [ListenBrainzTasteWorker] and cached
 * in DataStore; the recommendation path only ever reads [cached]. Best-effort: a failure keeps the previous cache.
 */
object ListenBrainzTasteSource {
    private const val TAG = "ListenBrainzTaste"
    private const val API = "https://api.listenbrainz.org/1"
    private const val TOP_ARTISTS = 100
    private const val LOVED = 200

    private val userAgent = "AuraHiRes/${BuildConfig.VERSION_NAME}"
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val mapSerializer = MapSerializer(String.serializer(), Double.serializer())

    private class Answer(val code: Int, val body: String, val stop: Boolean)

    private fun call(url: HttpUrl, token: String): Answer =
        httpClient.newCall(
            Request.Builder()
                .url(url)
                .addHeader("Authorization", "Token $token")
                .addHeader("User-Agent", userAgent)
                .build(),
        ).execute().use { resp ->
            val body = if (resp.code == 200) resp.body?.string().orEmpty() else ""
            Answer(resp.code, body, ListenBrainzTaste.rateLimited(resp.code, resp.header("X-RateLimit-Remaining")))
        }

    /**
     * Resolves the token's user, fetches top artists (last six months, all time when that range is not calculated
     * yet) and loved recordings, and caches the weighted map with its fetch time. Nothing fetched => the previous
     * cache stays. A rate limit ends the run with what was already fetched. Blocking network: call it off Main.
     */
    suspend fun fetchAndCache(context: Context, token: String) {
        if (token.isBlank()) return
        val validate = call("$API/validate-token".toHttpUrl(), token)
        val user = ListenBrainzTaste.parseUserName(validate.body)
        if (user == null) {
            Timber.tag(TAG).w("validate-token: HTTP %d, no user", validate.code)
            return
        }
        if (validate.stop) {
            Timber.tag(TAG).w("rate limited after validate-token")
            return
        }

        var top = emptyList<Pair<String, Int>>()
        var stop = false
        for (range in listOf("half_yearly", "all_time")) {
            val url = "$API/stats/user".toHttpUrl().newBuilder()
                .addPathSegment(user).addPathSegment("artists")
                .addQueryParameter("range", range)
                .addQueryParameter("count", TOP_ARTISTS.toString())
                .build()
            val answer = call(url, token)
            stop = answer.stop
            top = ListenBrainzTaste.parseTopArtists(answer.body)
            if (answer.code != 200) Timber.tag(TAG).i("top artists (%s): HTTP %d", range, answer.code)
            if (top.isNotEmpty() || stop || answer.code != 204) break
        }
        if (stop) Timber.tag(TAG).w("rate limited after top artists")

        val loved = if (stop) emptyList() else {
            val url = "$API/feedback/user".toHttpUrl().newBuilder()
                .addPathSegment(user).addPathSegment("get-feedback")
                .addQueryParameter("score", "1")
                .addQueryParameter("count", LOVED.toString())
                .addQueryParameter("metadata", "true")
                .build()
            val answer = call(url, token)
            if (answer.code != 200) Timber.tag(TAG).i("loved recordings: HTTP %d", answer.code)
            ListenBrainzTaste.parseLovedArtists(answer.body)
        }

        val weights = ListenBrainzTaste.weights(top, loved)
        if (weights.isEmpty()) return // nothing usable (stats not calculated yet, offline, limit) — keep the cache
        val blob = runCatching { json.encodeToString(mapSerializer, weights) }.getOrNull() ?: return
        context.dataStore.edit { prefs ->
            // The switch may have gone OFF while this run was on the network: never write after it cleared.
            if (prefs[UseListenBrainzTasteKey] == true) {
                prefs[ListenBrainzTasteCacheKey] = blob
                prefs[ListenBrainzTasteFetchedAtKey] = System.currentTimeMillis()
                Timber.tag(TAG).i("taste cached: %d artists", weights.size)
            }
        }
    }

    /** Live status for the settings row: (fetchedAtEpochMillis, cachedArtistCount); 0L = never synced. */
    fun statusFlow(context: Context): Flow<Pair<Long, Int>> =
        context.dataStore.data.map { prefs ->
            val at = prefs[ListenBrainzTasteFetchedAtKey] ?: 0L
            val blob = prefs[ListenBrainzTasteCacheKey] ?: ""
            val count = if (blob.isBlank()) 0
            else runCatching { json.decodeFromString(mapSerializer, blob).size }.getOrDefault(0)
            at to count
        }

    /** The cached map (lowercased artist name -> weight), or empty if none / it fails to parse. */
    fun cached(context: Context): Map<String, Double> {
        val blob = context.dataStore.get(ListenBrainzTasteCacheKey, "")
        if (blob.isBlank()) return emptyMap()
        return runCatching { json.decodeFromString(mapSerializer, blob) }.getOrDefault(emptyMap())
    }

    /** Switch turned ON: stores it before the caller queues the first run, so that run never reads it still OFF. */
    suspend fun enable(context: Context) {
        context.dataStore.edit { prefs -> prefs[UseListenBrainzTasteKey] = true }
    }

    /**
     * Switch turned OFF: writes it OFF and removes the cached map and its fetch time in ONE edit, so a run still on
     * the network when the switch went OFF finds it OFF and writes nothing afterwards.
     */
    suspend fun disableAndClear(context: Context) {
        context.dataStore.edit { prefs ->
            prefs[UseListenBrainzTasteKey] = false
            prefs.remove(ListenBrainzTasteCacheKey)
            prefs.remove(ListenBrainzTasteFetchedAtKey)
        }
    }
}
