package iad1tya.echo.music.reco

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * A second opinion for the infinite queue, straight from the phone to Deezer's public API (no key, no
 * account, no server of ours): the artists Deezer says are similar to the one the queue grows from. A
 * candidate YouTube proposed whose artist Deezer also names gets a small lift in the ordering.
 *
 * Only an artist NAME is sent. Answers are kept on the device ([PREFS]), keyed by lowercased artist name,
 * so an artist is asked about once. Same failure contract as [GenreCache]: a definitive miss is stored as
 * a blank, a failed request stores nothing and is asked again after [FailedRecently.RELATED_RETRY_MS].
 */
object DeezerRelated {
    private const val PREFS = "deezer_related"
    private const val SEPARATOR = "\n"

    /** Seed artists looked up per call: the queue grows from at most this many seeds. */
    private const val MAX_BATCH = 5

    /** Deezer's own page size for `/artist/{id}/related`. */
    private const val RELATED_LIMIT = 25

    /** How many hits of the artist search are read to find the one with the same name. */
    private const val SEARCH_LIMIT = 5

    private val failedThisSession = FailedRecently(FailedRecently.RELATED_RETRY_MS)
    private val inFlight: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 12_000
                requestTimeoutMillis = 20_000
                socketTimeoutMillis = 20_000
            }
            expectSuccess = false
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun key(artistName: String): String = artistName.trim().lowercase()

    /** Lowercased names Deezer relates to any of [artistNames], from what is already stored. No network. */
    fun relatedOf(context: Context, artistNames: Collection<String>): Set<String> {
        val p = prefs(context)
        val out = HashSet<String>()
        for (name in artistNames) {
            p.getString(key(name), null)?.split(SEPARATOR)?.filterTo(out) { it.isNotBlank() }
        }
        return out
    }

    /** [relatedOf] in the order each answer was stored (Deezer's own order), the first artist's first; no artist twice. */
    fun relatedOrdered(context: Context, artistNames: Collection<String>): List<String> {
        val p = prefs(context)
        return artistNames.flatMap { p.getString(key(it), null)?.split(SEPARATOR).orEmpty() }.filter { it.isNotBlank() }.distinct()
    }

    /** Owner 2026-12-20 (registro29): where the lookup of each of [artistNames] stands. Stored data and memory only. */
    fun status(context: Context, artistNames: Collection<String>): RelatedLookupStatus {
        val p = prefs(context)
        return RelatedLookupStatus.of(artistNames.map { key(it) }.filter { it.isNotEmpty() }, { p.getString(it, null) }, failedThisSession, inFlight)
    }

    /** «Borrar historial de escucha»: the stored answers are keyed by the artists that were played. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
        failedThisSession.clear()
    }

    /** Asks Deezer about the [artistNames] not stored yet. Safe to call often; honours the mobile-data switch. */
    suspend fun ensure(context: Context, artistNames: Collection<String>) = withContext(Dispatchers.IO) {
        val p = prefs(context)
        val pending = artistNames.map { it.trim() }
            .filter { it.isNotBlank() && !p.contains(key(it)) && key(it) !in failedThisSession }
            .distinctBy { key(it) }
            .take(MAX_BATCH)
        if (pending.isEmpty() || !GenreCache.mayUseNetwork(context)) return@withContext
        // One request per artist at a time: the queue calls this on every batch.
        val mine = pending.filter { inFlight.add(key(it)) }
        try {
            for (name in mine) {
                val related = fetch(name)
                if (related == null) {
                    failedThisSession.add(key(name))
                    return@withContext
                }
                p.edit().putString(key(name), related.joinToString(SEPARATOR)).apply()
            }
        } finally {
            mine.forEach { inFlight.remove(key(it)) }
        }
    }

    /** Null = the request failed (store nothing); empty = Deezer answered and knows no such artist or no relatives. */
    private suspend fun fetch(artistName: String): List<String>? = runCatching {
        val search = client.get("https://api.deezer.com/search/artist") {
            parameter("q", artistName)
            parameter("limit", SEARCH_LIMIT.toString())
        }
        if (!search.status.isSuccess()) return@runCatching null
        val found = parseSearch(search.bodyAsText(), artistName) ?: return@runCatching null
        val id = found.ifEmpty { return@runCatching emptyList() }.first()
        val related = client.get("https://api.deezer.com/artist/$id/related") {
            parameter("limit", RELATED_LIMIT.toString())
        }
        if (!related.status.isSuccess()) return@runCatching null
        parseRelated(related.bodyAsText())
    }.getOrNull()

    /**
     * The Deezer id of [artistName] from a `/search/artist` body: a one-element list, an empty list when
     * Deezer answered but none of its hits has that name, null when the body is not a result page (Deezer
     * reports quota and other errors with status 200 and an `error` object).
     */
    internal fun parseSearch(body: String, artistName: String): List<Long>? {
        val data = runCatching { json.parseToJsonElement(body).jsonObject["data"]?.jsonArray }.getOrNull() ?: return null
        val wanted = key(artistName)
        for (hit in data) {
            val o = runCatching { hit.jsonObject }.getOrNull() ?: continue
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: continue
            val id = o["id"]?.jsonPrimitive?.longOrNull ?: continue
            if (key(name) == wanted) return listOf(id)
        }
        return emptyList()
    }

    /** Lowercased artist names of a `/artist/{id}/related` body; null when it is not a result page. */
    internal fun parseRelated(body: String): List<String>? {
        val data = runCatching { json.parseToJsonElement(body).jsonObject["data"]?.jsonArray }.getOrNull() ?: return null
        return data.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.let(::key)?.takeIf(String::isNotEmpty) }
    }
}
