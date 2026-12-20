package iad1tya.echo.music.reco

import android.content.Context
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

    /**
     * Row 1712 (owner 2026-12-20, «guardar las canciones parecidas»): each anchor's answer is kept on the phone (anchor key → the
     * time it was stored, then one «artist TAB title» per line), so closing the app does not ask ListenBrainz again. Guest mode keeps
     * its own ([iad1tya.echo.music.utils.GuestProfile.prefsName]); «Borrar historial de escucha» clears it; in «Copia de lo aprendido».
     */
    private const val PREFS = "listenbrainz_similar_tracks"

    /** The most anchors kept on the phone; past it the oldest stored goes. A chosen bound (~30 short lines each), not measured. */
    const val STORED_ANCHORS = 200

    private fun prefs(context: Context) = context.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    /** One stored answer: the time first, then the songs. Tabs and line breaks in a name become spaces. */
    internal fun encode(at: Long, tracks: List<Track>): String = (listOf(at.toString()) + tracks.map { t ->
        t.artist.replace('\t', ' ').replace('\n', ' ') + "\t" + t.title.replace('\t', ' ').replace('\n', ' ')
    }).joinToString("\n")

    /** [encode] read back: (time, songs); null when it is not one. An empty answer (ListenBrainz knows none) stays empty. */
    internal fun decode(stored: String): Pair<Long, List<Track>>? {
        val lines = stored.split('\n')
        val at = lines.first().toLongOrNull() ?: return null
        return at to lines.drop(1).mapNotNull { line ->
            val cut = line.indexOf('\t')
            if (cut <= 0 || cut == line.length - 1) null else Track(line.substring(0, cut), line.substring(cut + 1))
        }
    }

    /**
     * The answer stored for [anchorKey], or null. Disk read: off the main thread. Fresh review: its time is renewed, so the bound
     * drops the anchor used longest ago, not the one stored first (once per anchor per session: the queue keeps it in memory); only
     * when [renew] says so (not with «Pausar historial de escucha», not after a «Borrar historial de escucha» that ran meanwhile).
     */
    fun stored(context: Context, anchorKey: String, now: Long = System.currentTimeMillis(), renew: () -> Boolean): List<Track>? {
        val p = prefs(context)
        val tracks = p.getString(anchorKey, null)?.let { decode(it)?.second } ?: return null
        if (renew()) p.edit().putString(anchorKey, encode(now, tracks)).apply()
        return tracks
    }

    /** Keeps [tracks] for [anchorKey], dropping the oldest stored anchors past [STORED_ANCHORS]. Off the main thread. */
    fun store(context: Context, anchorKey: String, tracks: List<Track>, now: Long = System.currentTimeMillis()) {
        val p = prefs(context)
        val others = p.all.filterKeys { it != anchorKey }
        val edit = p.edit().putString(anchorKey, encode(now, tracks))
        if (others.size >= STORED_ANCHORS) {
            others.entries.sortedBy { (it.value as? String)?.let(::decode)?.first ?: 0L }
                .take(others.size - STORED_ANCHORS + 1)
                .forEach { edit.remove(it.key) }
        }
        edit.apply()
    }

    /** How many times [clear] ran this session: a search that started before one must not store its answer after it. */
    @Volatile
    var clears = 0
        private set

    /** «Borrar historial de escucha»: the anchors are songs that were played; the queue's copy in memory goes too. */
    fun clear(context: Context) {
        clears++
        prefs(context).edit().clear().apply()
        iad1tya.echo.music.playback.AuraOwnState.clearSimilar()
    }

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
