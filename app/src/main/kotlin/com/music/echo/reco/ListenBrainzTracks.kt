package iad1tya.echo.music.reco

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.Normalizer

/**
 * Owner 2026-12-20 («Canciones parecidas, no solo artistas»): the SONGS people play around a given song, from ListenBrainz's
 * public labs data (no account, no server of ours; only the song's artist and title are sent). Last.fm's track.getSimilar is
 * not an option: Aura's key gets «Pro Required» (see WeeklyDiscoveryWorker).
 *
 * Measured 2026-12-20: `recording-search/json?query=` answers a list of {recording_mbid, recording_name, artist_credit_name};
 * `similar-recordings/json` takes ONE recording_mbid (two give 400) and answers a list in score order; the first hit of a search
 * may have no data while another release of the same song has (so up to [MAX_TRIES] ids are tried).
 */
object ListenBrainzTracks {
    data class Track(val artist: String, val title: String) {
        val key: String get() = norm(artist) + "|" + norm(title)
    }

    /** A dataset listed by the labs similar-recordings page (2026-12-20). */
    private const val ALGORITHM = "session_based_days_7500_session_300_contribution_5_threshold_15_limit_50_skip_30"
    private const val BASE = "https://labs.api.listenbrainz.org"
    private const val MAX_TRIES = 3
    const val MAX_TRACKS = 30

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

    /** Lowercase, no accents, no «(…)»/«[…]» parts, only letters and digits split by single spaces. */
    fun norm(s: String): String {
        val noParts = s.replace(Regex("""[(\[][^)\]]*[)\]]"""), " ")
        val plain = Normalizer.normalize(noParts, Normalizer.Form.NFD).replace(Regex("""\p{Mn}+"""), "")
        return plain.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
    }

    /** Whether the credit [credit] («Eslabón Armado × Peso Pluma») names the artist [artist], word for word. */
    fun creditNames(credit: String, artist: String): Boolean {
        val a = norm(artist)
        if (a.isEmpty()) return false
        val c = " " + norm(credit) + " "
        return c.contains(" $a ")
    }

    /**
     * The ids of the search hits that are this very song by this very artist (no covers, no «8-bit» versions), best first; null
     * when the answer is not a list (a failure, not a miss).
     */
    fun pickMbids(body: String, artist: String, title: String): List<String>? {
        val hits = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return null
        val t = norm(title)
        if (t.isEmpty()) return emptyList()
        return hits.mapNotNull { e ->
            val o = runCatching { e.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = o["recording_mbid"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = o["recording_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val credit = o["artist_credit_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            id.takeIf { norm(name) == t && creditNames(credit, artist) }
        }.distinct().take(MAX_TRIES)
    }

    /** The similar songs of one answer, in its order, without repeats; at most [MAX_TRACKS]; null when it is not a list. */
    fun parseSimilar(body: String): List<Track>? {
        val rows = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return null
        val seen = HashSet<String>()
        return rows.mapNotNull { e ->
            val o = runCatching { e.jsonObject }.getOrNull() ?: return@mapNotNull null
            val artist = o["artist_credit_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val title = o["recording_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            Track(artist, title).takeIf { artist.isNotEmpty() && title.isNotEmpty() && seen.add(it.key) }
        }.take(MAX_TRACKS)
    }

    /**
     * The songs similar to [title] by [artist]: an empty list when ListenBrainz knows none, null when it could not be asked
     * (so the caller may ask again later). Up to 1 + [MAX_TRIES] requests.
     */
    suspend fun similarTo(artist: String, title: String): List<Track>? {
        return try {
            val search = client.get("$BASE/recording-search/json") { parameter("query", "$artist $title") }
            if (!search.status.isSuccess()) return null
            val ids = pickMbids(search.bodyAsText(), artist, title) ?: return null
            for (id in ids) {
                val r = client.get("$BASE/similar-recordings/json") {
                    parameter("recording_mbids", id)
                    parameter("algorithm", ALGORITHM)
                }
                if (!r.status.isSuccess()) return null
                val tracks = parseSimilar(r.bodyAsText()) ?: return null
                if (tracks.isNotEmpty()) return tracks
            }
            emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
