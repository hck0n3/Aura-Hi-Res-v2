package iad1tya.echo.music.reco

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

/**
 * A third opinion for the infinite queue, after YouTube and [DeezerRelated]: the artists ListenBrainz's
 * public similarity data relates to the one the queue grows from. ListenBrainz only knows MusicBrainz ids,
 * so the artist is first looked up by name on MusicBrainz. Both are asked straight from the phone, with no
 * account and no server of ours; only an artist NAME is sent.
 *
 * A reinforcement, never a requirement: MusicBrainz allows one request per second and sometimes answers
 * «busy», and the similarity endpoint is a labs API that may change. Same storage and failure contract as
 * [DeezerRelated].
 */
object ListenBrainzSimilar {
    private const val PREFS = "listenbrainz_similar"
    private const val SEPARATOR = "\n"

    /** Seed artists looked up per call, like [DeezerRelated]. */
    private const val MAX_BATCH = 5

    /** How many of the most similar artists are kept, like Deezer's page of related artists. */
    private const val SIMILAR_LIMIT = 25

    /** How many hits of the artist search are read to find the one with the same name. */
    private const val SEARCH_LIMIT = 5

    /** The similarity dataset the public ListenBrainz site itself queries. */
    private const val ALGORITHM = "session_based_days_7500_session_300_contribution_5_threshold_10_limit_100_filter_True_skip_30"

    /** MusicBrainz refuses requests without a client name. */
    private const val USER_AGENT = "AuraHiRes/2.0 (music player)"

    /** MusicBrainz asks for at most one request per second from a client. */
    private const val MUSICBRAINZ_GAP_MS = 1_100L

    private val musicBrainzTurn = Mutex()
    private var lastMusicBrainzAt = 0L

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

    /**
     * Owner 2026-12-15 («pedí merengue… luego me salió bachata, cumbia… regional»): the artist's style by the genre tags MusicBrainz's
     * listeners gave it, read from the same artist search (no extra request). Key → style id, "" = the tags name none or tie.
     */
    private const val STYLE_PREFS = "musicbrainz_artist_style"

    private fun stylePrefs(context: Context) = context.getSharedPreferences(STYLE_PREFS, Context.MODE_PRIVATE)

    /**
     * Owner 2026-12-17 («investigar de todas las fuentes posibles»): whether the artist's MusicBrainz tags say Christian ("c") or
     * secular ("s"), read from the same artist search as the style (no extra request); "" = the tags say neither.
     */
    private const val FAITH_PREFS = "musicbrainz_artist_faith"

    private fun faithPrefs(context: Context) = context.getSharedPreferences(FAITH_PREFS, Context.MODE_PRIVATE)

    /** artist key → true Christian / false secular by its MusicBrainz tags; artists not asked or with nothing to say are left out. */
    fun faithSnapshot(context: Context): Map<String, Boolean> =
        faithPrefs(context).all.mapNotNull { (k, v) ->
            when (v as? String) {
                "c" -> k to true
                "s" -> k to false
                else -> null
            }
        }.toMap()

    private fun storeFaith(context: Context, artistName: String, body: String) {
        val faith = when (parseFaith(body, artistName)) {
            true -> "c"
            false -> "s"
            null -> ""
        }
        faithPrefs(context).edit().putString(DeezerRelated.key(artistName), faith).apply()
    }

    /** artist key → style id, from what is already stored. No network; off the main thread. */
    fun styleSnapshot(context: Context): Map<String, String> {
        healWeakStylesOnce(context)
        val stored = stylePrefs(context).all.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotBlank() }?.let { k to it } }.toMap()
        val memory = if (stored.values.none { it.startsWith(WEAK) }) emptyMap()
        else runCatching { ArtistStyleMemory.snapshot(context) }.getOrDefault(emptyMap())
        return trusted(stored, memory)
    }

    /**
     * Row 2134 (owner 2026-12-23, Marcos Witt → rancheras): mark of a style too few listeners named next to what the artist mostly is
     * ([isWeakStyle]); [UNCHECKED] marks one stored before that was looked at, which is asked again; [RECHECK] one of an artist
     * nothing calls Christian, which still counts until it is asked again.
     */
    private const val WEAK = "?"
    private const val UNCHECKED = "??"
    private const val RECHECK = "~"

    /** Pure — the stored styles that count: a weak one only when a title of the artist's own says it too ([ArtistStyleMemory]). */
    internal fun trusted(stored: Map<String, String>, memory: ArtistStyleMemory.Memory): Map<String, String> =
        stored.mapNotNull { (k, v) ->
            val style = v.trimStart('?', '~')
            if (!v.startsWith(WEAK) || memory[k]?.containsKey(style) == true) k to style else null
        }.toMap()

    private const val WEAK_HEALED = "#weak_styles_v1"

    /** Once: the styles were kept without their votes; each is asked again, and one of an artist tagged Christian waits for that answer. */
    private fun healWeakStylesOnce(context: Context) {
        val p = stylePrefs(context)
        if (p.contains(WEAK_HEALED)) return
        val faith = faithSnapshot(context)
        val edit = p.edit().putBoolean(WEAK_HEALED, true)
        p.all.forEach { (k, v) -> if (v is String && v.isNotBlank() && !v.startsWith(WEAK)) edit.putString(k, (if (faith[k] == true) UNCHECKED else RECHECK) + v) }
        edit.apply()
    }

    private fun styleAnswered(styles: android.content.SharedPreferences, key: String): Boolean =
        styles.contains(key) && runCatching { styles.getString(key, null) }.getOrNull().orEmpty().let { !it.startsWith(UNCHECKED) && !it.startsWith(RECHECK) }

    /** What is stored of an answer: its style, marked when it is weak; "" = none. */
    internal fun styleToStore(body: String, artistName: String): String {
        val style = parseStyle(body, artistName) ?: return ""
        return if (isWeakStyle(body, artistName, style)) WEAK + style else style
    }

    /** [relatedOf] in the order each answer was stored, the first artist's first; no artist twice. */
    fun relatedOrdered(context: Context, artistNames: Collection<String>): List<String> {
        val p = prefs(context)
        return artistNames.flatMap { p.getString(DeezerRelated.key(it), null)?.split(SEPARATOR).orEmpty() }.filter { it.isNotBlank() }.distinct()
    }

    /** Lowercased names ListenBrainz relates to any of [artistNames], from what is already stored. No network. */
    fun relatedOf(context: Context, artistNames: Collection<String>): Set<String> {
        val p = prefs(context)
        val out = HashSet<String>()
        for (name in artistNames) {
            p.getString(DeezerRelated.key(name), null)?.split(SEPARATOR)?.filterTo(out) { it.isNotBlank() }
        }
        return out
    }

    /** Owner 2026-12-20 (registro29): where the lookup of each of [artistNames] stands. Stored data and memory only. */
    fun status(context: Context, artistNames: Collection<String>): RelatedLookupStatus {
        val p = prefs(context)
        return RelatedLookupStatus.of(artistNames.map { DeezerRelated.key(it) }.filter { it.isNotEmpty() }, { p.getString(it, null) }, failedThisSession, inFlight)
    }

    /** «Borrar historial de escucha»: the stored answers are keyed by the artists that were played. */
    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
        stylePrefs(context).edit().clear().apply()
        faithPrefs(context).edit().clear().apply()
        failedThisSession.clear()
    }

    /** Asks about the [artistNames] not stored yet. Safe to call often; honours the mobile-data switch. */
    suspend fun ensure(context: Context, artistNames: Collection<String>) = withContext(Dispatchers.IO) {
        healWeakStylesOnce(context)
        val p = prefs(context)
        val styles = stylePrefs(context)
        val pending = artistNames.map { it.trim() }
            .filter {
                it.isNotBlank() && (!p.contains(DeezerRelated.key(it)) || !styleAnswered(styles, DeezerRelated.key(it))) &&
                    DeezerRelated.key(it) !in failedThisSession
            }
            .distinctBy { DeezerRelated.key(it) }
            .take(MAX_BATCH)
        if (pending.isEmpty() || !GenreCache.mayUseNetwork(context)) return@withContext
        val mine = pending.filter { inFlight.add(DeezerRelated.key(it)) }
        try {
            for (name in mine) {
                val related = fetch(name) { body ->
                    styles.edit().putString(DeezerRelated.key(name), styleToStore(body, name)).apply()
                    storeFaith(context, name, body)
                }
                if (related == null) {
                    failedThisSession.add(DeezerRelated.key(name))
                    return@withContext
                }
                p.edit().putString(DeezerRelated.key(name), related.joinToString(SEPARATOR)).apply()
            }
        } finally {
            mine.forEach { inFlight.remove(DeezerRelated.key(it)) }
        }
    }

    /**
     * Row 1410 (owner 2026-12-16: «estoy escuchando merengue y se me desvía por ratos a salsa, bachata y cumbia», in general for every
     * genre): only the STYLE of [artistNames] by their MusicBrainz tags — one artist search each, no similar-artists request — for the
     * candidates of a smart queue whose sub-genre nothing else knows (iTunes files them as «Tropical», «Latin», «Salsa y Tropical»).
     * At most [MAX_BATCH] per call, one request per second (the shared turn), never an artist already stored or failed in the last few minutes;
     * honours the mobile-data switch. Returns how many artists got a style. Nothing is logged. Row 1418: [stillWanted] is asked
     * before each request (the queue that wanted them may be gone: its lookups stop and free the shared turn), and a cancelled
     * call ends without marking its artist as failed.
     */
    suspend fun ensureStyles(context: Context, artistNames: Collection<String>, stillWanted: () -> Boolean = { true }): Int = withContext(Dispatchers.IO) {
        val styles = stylePrefs(context)
        val pending = unansweredStyles(context, artistNames).take(MAX_BATCH)
        if (pending.isEmpty() || !GenreCache.mayUseNetwork(context)) return@withContext 0
        val mine = pending.filter { inFlight.add(DeezerRelated.key(it)) }
        var learned = 0
        try {
            for (name in mine) {
                if (!stillWanted()) return@withContext learned
                val body = try {
                    searchBody(name)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    null
                }
                if (body == null) {
                    failedThisSession.add(DeezerRelated.key(name))
                    return@withContext learned
                }
                val style = styleToStore(body, name)
                styles.edit().putString(DeezerRelated.key(name), style).apply()
                storeFaith(context, name, body)
                if (style.isNotEmpty() && !style.startsWith(WEAK)) learned++
            }
        } finally {
            mine.forEach { inFlight.remove(DeezerRelated.key(it)) }
        }
        learned
    }

    /**
     * Row 1418 — which of [artistNames] (trimmed, one per artist) [ensureStyles] would still ask about: not answered yet — an artist
     * MusicBrainz answered with no style («» stored) counts as answered — and not failed in the last few minutes. Reads stored data only.
     * Owner 2026-12-17: an artist whose style was stored before the faith was read is asked once more, within the same budgets.
     */
    fun unansweredStyles(context: Context, artistNames: Collection<String>): List<String> {
        healWeakStylesOnce(context)
        val styles = stylePrefs(context)
        val faith = faithPrefs(context)
        return artistNames.map { it.trim() }
            .filter {
                it.isNotBlank() && (!styleAnswered(styles, DeezerRelated.key(it)) || !faith.contains(DeezerRelated.key(it))) &&
                    DeezerRelated.key(it) !in failedThisSession
            }
            .distinctBy { DeezerRelated.key(it) }
            // Row 2134: never asked goes before asked again.
            .sortedBy { if (styles.contains(DeezerRelated.key(it))) 1 else 0 }
    }

    /** One artist search on MusicBrainz, its body when it is a result page; null when it failed. A «busy» answer gets one more try. */
    private suspend fun searchBody(artistName: String): String? =
        // One caller at a time and never two requests within the gap, whoever asks.
        musicBrainzTurn.withLock {
            for (attempt in 0 until 2) {
                val wait = lastMusicBrainzAt + MUSICBRAINZ_GAP_MS - System.currentTimeMillis()
                if (wait > 0) delay(wait)
                val search = client.get("https://musicbrainz.org/ws/2/artist") {
                    header(HttpHeaders.UserAgent, USER_AGENT)
                    parameter("query", "artist:\"" + artistName.replace("\"", " ") + "\"")
                    parameter("limit", SEARCH_LIMIT.toString())
                    parameter("fmt", "json")
                }
                lastMusicBrainzAt = System.currentTimeMillis()
                val body = if (search.status.isSuccess()) search.bodyAsText() else null
                if (body != null && parseSearch(body, artistName) != null) return@withLock body
            }
            null
        }

    /** Null = a request failed (store nothing); empty = both answered and know no such artist or no similar ones. */
    private suspend fun fetch(artistName: String, onSearch: (String) -> Unit): List<String>? = runCatching {
        val body = searchBody(artistName) ?: return@runCatching null
        onSearch(body)
        val found = parseSearch(body, artistName) ?: return@runCatching null
        val mbid = found.ifEmpty { return@runCatching emptyList() }.first()
        val similar = client.get("https://labs.api.listenbrainz.org/similar-artists/json") {
            parameter("artist_mbids", mbid)
            parameter("algorithm", ALGORITHM)
        }
        if (!similar.status.isSuccess()) return@runCatching null
        parseSimilar(similar.bodyAsText())
    }.getOrNull()

    /**
     * The MusicBrainz id of [artistName] from an artist-search body: a one-element list (the first hit with
     * that name — hits come best match first), an empty list when none has it, null when the body is not a
     * result page.
     */
    internal fun parseSearch(body: String, artistName: String): List<String>? {
        val artists = runCatching { json.parseToJsonElement(body).jsonObject["artists"]?.jsonArray }.getOrNull() ?: return null
        val wanted = DeezerRelated.key(artistName)
        for (hit in artists) {
            val o = runCatching { hit.jsonObject }.getOrNull() ?: continue
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: continue
            val id = o["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
            if (DeezerRelated.key(name) == wanted) return listOf(id)
        }
        return emptyList()
    }

    /**
     * The style of [artistName] by its tags in an artist-search body (the same hit [parseSearch] picks): each tag a known style names
     * adds its vote count; the concrete style with the most (a generic one, «pop», never decides — it gives way as in
     * [MusicStyle.fromText]), null when none or two share the most. Pure.
     */
    internal fun parseStyle(body: String, artistName: String): String? {
        val artists = runCatching { json.parseToJsonElement(body).jsonObject["artists"]?.jsonArray }.getOrNull() ?: return null
        val wanted = DeezerRelated.key(artistName)
        val hit = artists.firstOrNull { h ->
            runCatching { h.jsonObject["name"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.let(DeezerRelated::key) == wanted &&
                runCatching { h.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.isNotBlank() == true
        } ?: return null
        val votes = HashMap<String, Int>()
        val tags = runCatching { hit.jsonObject["tags"]?.jsonArray }.getOrNull() ?: return null
        for (tag in tags) {
            val o = runCatching { tag.jsonObject }.getOrNull() ?: continue
            val count = o["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: continue
            if (count <= 0) continue
            val style = MusicStyle.fromText(o["name"]?.jsonPrimitive?.contentOrNull) ?: continue
            votes.merge(style, count, Int::plus)
        }
        val concrete = votes.filterKeys { it !in MusicStyle.YIELDING }
        val best = concrete.maxOfOrNull { it.value } ?: return null
        return concrete.filterValues { it == best }.keys.singleOrNull()
    }

    /**
     * Row 2134 — whether [style] ([parseStyle]'s answer) is only a stray vote: a tag that says the faith or a generic style («pop») has at
     * least [WEAK_RATIO] times its votes, or the artist's tags say Christian and a single vote names it. A tag that says both («christian
     * rap») is no stray vote. Pure.
     */
    internal fun isWeakStyle(body: String, artistName: String, style: String): Boolean {
        val artists = runCatching { json.parseToJsonElement(body).jsonObject["artists"]?.jsonArray }.getOrNull() ?: return false
        val wanted = DeezerRelated.key(artistName)
        val hit = artists.firstOrNull { h ->
            runCatching { h.jsonObject["name"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.let(DeezerRelated::key) == wanted &&
                runCatching { h.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.isNotBlank() == true
        } ?: return false
        var votes = 0
        var topOther = 0
        for (tag in runCatching { hit.jsonObject["tags"]?.jsonArray }.getOrNull().orEmpty()) {
            val o = runCatching { tag.jsonObject }.getOrNull() ?: continue
            val count = o["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()?.takeIf { it > 0 } ?: continue
            val name = o["name"]?.jsonPrimitive?.contentOrNull?.let { MusicStyle.fold(it).trim() } ?: continue
            val named = MusicStyle.fromText(name)
            when {
                named == style && name in FAITH_TAGS -> return false
                named == style -> votes += count
                name in FAITH_TAGS || named in MusicStyle.YIELDING -> topOther = maxOf(topOther, count)
            }
        }
        return topOther >= votes * WEAK_RATIO || (votes < 2 && parseFaith(body, artistName) == true)
    }

    private const val WEAK_RATIO = 3

    /**
     * Owner 2026-12-17: MusicBrainz tag names (folded: «praise & worship» is «praise worship») that name Christian music. Only whole
     * tag names count: a tag «christian nodal» (a name) is none of them (row 41).
     */
    private val FAITH_TAGS = setOf(
        "christian", "gospel", "worship", "ccm", "contemporary christian", "christian rock", "christian rap", "christian hip hop",
        "christian pop", "christian metal", "christian music", "praise worship", "praise and worship",
        "alabanza", "cristiana", "cristiano", "adoracion", "musica cristiana",
    )

    /** A faith tag holding at least this share of the tag votes says Christian even when it is not the top tag. */
    private const val FAITH_TAG_SHARE = 0.4

    /**
     * The faith of [artistName] by its tags in an artist-search body (the hit [parseStyle] reads): Christian when a faith tag
     * ([FAITH_TAGS]) has more votes than any other tag or the faith tags hold [FAITH_TAG_SHARE] of all votes; secular when no tag is
     * a faith tag and at least two tags name a music style ([MusicStyle.fromText]); else null. Never the artist's name. Pure.
     */
    internal fun parseFaith(body: String, artistName: String): Boolean? {
        val artists = runCatching { json.parseToJsonElement(body).jsonObject["artists"]?.jsonArray }.getOrNull() ?: return null
        val wanted = DeezerRelated.key(artistName)
        val hit = artists.firstOrNull { h ->
            runCatching { h.jsonObject["name"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.let(DeezerRelated::key) == wanted &&
                runCatching { h.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.getOrNull()?.isNotBlank() == true
        } ?: return null
        val tags = runCatching { hit.jsonObject["tags"]?.jsonArray }.getOrNull() ?: return null
        var total = 0
        var faithVotes = 0
        var topFaith = 0
        var topOther = 0
        val styles = HashSet<String>()
        var anyFaith = false
        for (tag in tags) {
            val o = runCatching { tag.jsonObject }.getOrNull() ?: continue
            val count = o["count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: continue
            val name = o["name"]?.jsonPrimitive?.contentOrNull?.let { MusicStyle.fold(it).trim() } ?: continue
            if (count <= 0 || name.isEmpty()) continue
            total += count
            if (name in FAITH_TAGS) {
                anyFaith = true
                faithVotes += count
                topFaith = maxOf(topFaith, count)
            } else {
                topOther = maxOf(topOther, count)
                MusicStyle.fromText(name)?.let { styles += it }
            }
        }
        return when {
            anyFaith && (topFaith > topOther || faithVotes >= FAITH_TAG_SHARE * total) -> true
            !anyFaith && styles.size >= 2 -> false
            else -> null
        }
    }

    /** Lowercased names of the first [SIMILAR_LIMIT] artists of a similar-artists body (most similar first); null when it is not a list. */
    internal fun parseSimilar(body: String): List<String>? {
        val list = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return null
        return list.mapNotNull { hit ->
            runCatching { hit.jsonObject["name"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                ?.let(DeezerRelated::key)?.takeIf(String::isNotEmpty)
        }.take(SIMILAR_LIMIT)
    }
}
