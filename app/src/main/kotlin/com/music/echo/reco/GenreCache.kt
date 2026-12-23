package iad1tya.echo.music.reco

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService
import iad1tya.echo.music.utils.iTunesDiscography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * On-device cache of "artist -> primary genre" (from iTunes), so the taste engine can reason about real
 * genres (Latin, Rock, Hip-Hop, Christian & Gospel...) instead of only the built-in keyword lanes.
 *
 * Keyed by lowercased artist name so it matches both local songs and YouTube items. A blank value is a
 * cached DEFINITIVE "unknown" (iTunes answered and knows no genre) so we don't keep re-fetching the same
 * artist; transient fetch FAILURES are never persisted. Fetching runs in the background on any network
 * (owner 2026-12-18: always on, no switch; see the note in [enrich]) — taste falls
 * back gracefully to artist affinity until it fills in.
 */
object GenreCache {
    private const val PREFS = "artist_genres"

    /**
     * Abort an enrich batch once this many fetches FAIL in a row — several consecutive failures is a
     * throttle/outage tell, and each enrich trigger (context finish, pagination batch, Home refresh)
     * must not turn into a doomed request burst (battery gate).
     */
    private const val MAX_CONSECUTIVE_FAILURES = 3

    /** iTunes allows ~20 requests/min; keep one enrich burst comfortably under that. */
    private const val MAX_BATCH = 15

    /**
     * Owner 2026-12-18 («Más artistas por tanda», 20 artists per learning run): [MAX_BATCH] held for one call, but a run makes two
     * (the anchor, then the page) and runs can follow each other, so the same ceiling now holds for every iTunes request of this
     * cache in any minute. A request over it is left for a later run, not failed.
     */
    private val itunesBudget = RequestBudget(limit = MAX_BATCH, windowMs = 60_000L)

    /** Row 2134: the few more iTunes takes a minute, on top of [itunesBudget] (19 in all, under iTunes' ~20), kept
     * for the unknown singers a Christian search brings (see [enrich]'s `reserved`). */
    private val reservedBudget = RequestBudget(limit = 4, windowMs = 60_000L)

    /**
     * Artists whose genre fetch FAILED this process (exception / non-2xx / garbage body). Deliberately
     * in-memory only: a transient failure must NEVER be persisted (that permanently poisoned the cache
     * as "unknown genre"), but we also must not re-attempt on every enrich trigger — so a failed artist
     * waits until the next app session for its retry.
     */
    private val failedThisSession: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * Owner 2026-12-17 («puse salsa secular y me detectó salsa cristiana»): genres cached before [iTunesDiscography.fetchArtistGenre]
     * voted across the artist's own albums came from ONE album, maybe another artist's. Once per install the Christian ones are
     * dropped so the next enrich asks again with the new rule; every other entry is kept. A Boolean under a key no artist uses:
     * [snapshot] reads String values only.
     */
    private const val MAJORITY_RULE_HEALED = "#itunes_majority_genre_v1"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Owner 2026-12-17 («investigar de todas las fuentes posibles»): the genre of the artist's OWN iTunes record
     * ([iTunesDiscography.fetchArtistRecordGenre]) — a second iTunes opinion for [ArtistFaith] — and the iTunes id it is read by,
     * kept from the album search. Same keys as [PREFS]; "" = a definitive miss; failures are never stored.
     */
    private const val RECORD_PREFS = "artist_itunes_record_genre"
    private const val ID_PREFS = "artist_itunes_id"

    private fun recordPrefs(context: Context) = context.getSharedPreferences(RECORD_PREFS, Context.MODE_PRIVATE)
    private fun idPrefs(context: Context) = context.getSharedPreferences(ID_PREFS, Context.MODE_PRIVATE)

    /** Artists whose record lookup FAILED this process; asked again in the next session, like [failedThisSession]. */
    private val recordFailedThisSession: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** artist key → the genre of its own iTunes record; artists not looked up or with none are left out. Off the main thread. */
    fun artistSnapshot(context: Context): Map<String, String> =
        recordPrefs(context).all.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotBlank() }?.let { k to it } }.toMap()

    private fun healChristianOnce(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(MAJORITY_RULE_HEALED, false)) return
        val stale = p.all.filter { (_, v) -> (v as? String)?.let { it.isNotBlank() && GenreLane.isChristianGenre(it) } == true }.keys
        p.edit().also { e -> stale.forEach { e.remove(it) } }.putBoolean(MAJORITY_RULE_HEALED, true).apply()
    }

    /**
     * Row 1668: genres cached before [iTunesDiscography.artistGenre] counted the Christian albums can be a Christian artist's «Latin».
     * Once per install the non-Christian entries are dropped (the Christian ones and the blanks cannot change by that rule), and each
     * is asked again when its artist next comes up, inside [enrich]'s usual [MAX_BATCH] and the iTunes budget.
     */
    private const val CHRISTIAN_FLOOR_HEALED = "#itunes_christian_floor_v1"

    private fun healChristianFloorOnce(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(CHRISTIAN_FLOOR_HEALED, false)) return
        val stale = p.all.filter { (_, v) -> (v as? String)?.let { it.isNotBlank() && !GenreLane.isChristianGenre(it) } == true }.keys
        p.edit().also { e -> stale.forEach { e.remove(it) } }.putBoolean(CHRISTIAN_FLOOR_HEALED, true).apply()
    }

    /**
     * Review 2026-12-17: [iTunesDiscography.creditedTo] compared names without folding accents («Hector Lavoe» / «Héctor Lavoe»), so
     * no album was the artist's and "" was cached as «no genre» for good. Once per install the cached blanks are dropped; each is
     * asked again when its artist next comes up, inside [enrich]'s usual [MAX_BATCH].
     */
    private const val ACCENT_FOLD_HEALED = "#itunes_accent_fold_v1"

    private fun healBlankOnce(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(ACCENT_FOLD_HEALED, false)) return
        val stale = p.all.filter { (_, v) -> (v as? String)?.isBlank() == true }.keys
        p.edit().also { e -> stale.forEach { e.remove(it) } }.putBoolean(ACCENT_FOLD_HEALED, true).apply()
    }

    /** True when [name]'s lookup failed in this session ([enrich] does not ask for it again). */
    fun failedNow(name: String): Boolean = name.trim().lowercase() in failedThisSession

    /**
     * Owner 2026-12-16 (Elvis Crespo → música cristiana, row 309): ONE more lookup for an artist whose lookup failed earlier in this
     * session — the caller allows it once per queue, for the queue's seed artist only. Review 2026-12-16: only when the user's
     * network preference lets a lookup go out now ([mayUseNetwork], as every enrich does), and whatever happens the artist stays
     * marked failed unless it got an answer, so no later batch asks again. Row 1663 (owner 2026-12-18): except when the shared
     * per-minute budget ([itunesBudget]) left no room for the request: one never made is no failure, so a later run may ask.
     */
    suspend fun retryFailed(context: Context, name: String) {
        val key = name.trim().lowercase()
        if (key !in failedThisSession || !mayUseNetwork(context)) return
        failedThisSession.remove(key)
        val overBudget = HashSet<String>()
        try {
            enrich(context, listOf(name), onlyWifi = true, overBudget = overBudget)
        } finally {
            if (!has(context, key)) failedThisSession.add(key)
            if (key in overBudget) failedThisSession.remove(key)
        }
    }

    fun snapshot(context: Context): Map<String, String> =
        prefs(context).all.mapNotNull { (k, v) ->
            val g = v as? String
            if (g.isNullOrBlank()) null else k to g
        }.toMap()

    /** Row 2134: which of [names] [enrich] would still ask about: no answer stored (a blank one is an answer) and not failed lately. */
    fun unanswered(context: Context, names: List<String>): List<String> =
        names.filter { n -> n.trim().lowercase().let { it.isNotEmpty() && !has(context, it) && it !in failedThisSession } }

    private fun has(context: Context, key: String) = prefs(context).contains(key)

    private fun put(context: Context, key: String, genre: String) {
        prefs(context).edit().putString(key, genre).apply()
    }

    /** True when the active network is WiFi (used to honour the "solo con WiFi" preference). */
    fun isWifi(context: Context): Boolean {
        val cm = context.getSystemService<ConnectivityManager>() ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    /** Any active network that claims internet. Guards the opted-in mobile path so airplane mode / no
     *  network doesn't burn artists into [failedThisSession] on attempts that cannot possibly succeed. */
    private fun hasInternet(context: Context): Boolean {
        val cm = context.getSystemService<ConnectivityManager>() ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Whether a small background lookup may go out now: on WiFi always, on mobile data too (owner 2026-12-18: no switch). */
    suspend fun mayUseNetwork(context: Context): Boolean {
        if (isWifi(context)) return true
        return hasInternet(context)
    }

    /**
     * Fill in genres for [artistNames] we don't know yet. Safe to call often (it skips known artists and
     * bounds the work).
     *
     * FAILURE vs MISS (see [iTunesDiscography.fetchArtistGenre]'s contract): a DEFINITIVE miss ("") is
     * cached as a blank so it isn't refetched; a FAILURE (null) persists NOTHING — it only lands in
     * [failedThisSession] so it isn't re-attempted until the next app session, and the cache can only
     * ever GAIN entries. After [MAX_CONSECUTIVE_FAILURES] failures in a row the batch aborts; artists it
     * never attempted stay eligible for later enrich runs.
     *
     * Network gate: `onlyWifi = true` (what every call site passes) now means "any network that has
     * internet" — mobile data always allowed, no switch since 2026-12-18 (see the comment at the gate itself
     * for why WiFi-only killed the feature in the car).
     * `onlyWifi = false` still means "no gate".
     */
    suspend fun enrich(
        context: Context,
        artistNames: List<String>,
        onlyWifi: Boolean,
        // Row 1663: filled with the artists whose album search the budget did not let go out (see [retryFailed]).
        overBudget: MutableSet<String>? = null,
        // Row 2134: these use [reservedBudget] first, then the usual budget.
        reserved: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        // withContext(IO) is a self-defence, not a formality: this is reachable from MusicService's scope, which
        // is Main (the player's looper). The WiFi check is a binder IPC and `has()` can force a synchronous XML
        // load — neither belongs on the playback thread, whatever the caller passes.
        healChristianOnce(context)
        healBlankOnce(context)
        healChristianFloorOnce(context)
        if (onlyWifi && !isWifi(context)) {
            // Not on WiFi: proceed only if there is actually a network to talk to.
            //
            // DEFAULT FLIPPED TO ON. WiFi-only was chosen as the conservative default, but it made the
            // feature dead exactly where the owner listens — in the car, on mobile data, every artist the
            // infinite radio surfaces stayed permanently unknown for the whole drive, so the genre steer
            // had nothing to steer with and the smart queue mixed genres. The payload it buys back is
            // trivially small: at most [MAX_BATCH] iTunes lookups per trigger (a few KB each), only for
            // artists we have never seen, with definitive misses cached forever — so the cost decays to
            // zero as the cache fills. Owner 2026-12-18: always on, no switch — a stored OFF is ignored.
            if (!hasInternet(context)) return@withContext
        }
        val pending = artistNames
            .map { it.trim() }
            .filter { it.isNotBlank() && !has(context, it.lowercase()) && it.lowercase() !in failedThisSession }
            .distinctBy { it.lowercase() }
            .take(MAX_BATCH)
        if (pending.isEmpty()) {
            enrichRecords(context, artistNames, MAX_BATCH)
            return@withContext
        }

        val sem = Semaphore(4)
        val consecutiveFailures = AtomicInteger(0)
        val results = coroutineScope {
            pending.map { name ->
                async {
                    sem.withPermit {
                        // With 4-way concurrency "consecutive" is approximate — good enough for a
                        // throttle tell. Skipped artists are NOT marked failed: they were never tried.
                        if (consecutiveFailures.get() >= MAX_CONSECUTIVE_FAILURES) return@withPermit null
                        if (!(reserved && reservedBudget.tryTake())) if (!itunesBudget.tryTake()) {
                            overBudget?.let { synchronized(it) { it.add(name.lowercase()) } }
                            return@withPermit null
                        }
                        val key = name.lowercase()
                        val answer = iTunesDiscography.fetchArtistGenreAndId(name)
                        if (answer == null) {
                            failedThisSession.add(key)
                            consecutiveFailures.incrementAndGet()
                            null
                        } else {
                            consecutiveFailures.set(0)
                            Triple(key, answer.genre, answer.artistId)
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (results.isNotEmpty()) {
            // Persist ALL results in ONE SharedPreferences commit instead of one apply() fsync per artist.
            // Blank values are DEFINITIVE misses cached as "unknown" so they aren't refetched; failures never
            // reach this point.
            prefs(context).edit().also { e ->
                results.forEach { (key, genre, _) -> e.putString(key, genre) }
            }.apply()
            idPrefs(context).edit().also { e ->
                results.forEach { (key, _, id) -> if (id != null) e.putString(key, id) }
            }.apply()
        }
        enrichRecords(context, artistNames, MAX_BATCH - pending.size)
    }

    /**
     * Owner 2026-12-17: the artists' own iTunes records ([artistSnapshot]) for [artistNames] whose albums say Christian (the case a
     * salsero's Christian albums decided before), whose album search gave an id and whose record is not known yet — inside the same
     * burst as [enrich]: at most [room] lookups (what its searches left of [MAX_BATCH]), one at a time, so a secular artist costs no
     * request and the wait before a queue's first batch grows only for those. Stops after [MAX_CONSECUTIVE_FAILURES] failures in a
     * row; a failure is not stored.
     */
    private suspend fun enrichRecords(context: Context, artistNames: List<String>, room: Int) {
        if (room <= 0) return
        val ids = idPrefs(context)
        val records = recordPrefs(context)
        val albums = prefs(context)
        val pending = artistNames.map { it.trim().lowercase() }.distinct()
            .filter { it.isNotBlank() && !records.contains(it) && it !in recordFailedThisSession }
            .filter { key -> albums.getString(key, null)?.let { it.isNotBlank() && GenreLane.isChristianGenre(it) } == true }
            .mapNotNull { key -> ids.getString(key, null)?.takeIf { it.isNotBlank() }?.let { key to it } }
            .take(room)
        var failures = 0
        for ((key, id) in pending) {
            if (failures >= MAX_CONSECUTIVE_FAILURES) return
            if (!itunesBudget.tryTake()) return
            val genre = iTunesDiscography.fetchArtistRecordGenre(id)
            if (genre == null) {
                recordFailedThisSession.add(key)
                failures++
            } else {
                failures = 0
                records.edit().putString(key, genre).apply()
            }
        }
    }
}
