package iad1tya.echo.music.utils.cipher

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-healing remote player-config for the YouTube cipher.
 *
 * WHY: [FunctionNameExtractor.KNOWN_PLAYER_CONFIGS] is a HARDCODED map of player.js hash -> cipher
 * config. When YouTube rotates player.js to a brand-new hash that isn't in that map, signature/n-transform
 * extraction fails and streaming breaks — historically fixed only by shipping an app update. This object
 * lets the owner publish NEW configs for new hashes at runtime, so the app "heals" WITHOUT an update.
 *
 * SAFETY / SCOPE:
 *  - This is a SECOND, AUGMENT-ONLY source. It is consulted ONLY on a hardcoded miss (see the hook in
 *    [FunctionNameExtractor.getHardcodedConfig]); the hardcoded entries always take priority and their
 *    resolution path is completely unchanged.
 *  - Everything here is best-effort: a failed fetch, an offline launch, or malformed JSON leaves the app
 *    EXACTLY as it was (no throw, no crash, empty remote map = current behaviour).
 *  - It REUSES [FunctionNameExtractor.HardcodedPlayerConfig] — the config type is never redefined, so a
 *    remote entry is used byte-for-byte as if it had been hardcoded.
 *
 * ENTRY POINTS (the parent wires these; do NOT call from here):
 *  - [loadCache] — synchronous, cheap: populates the in-memory map from the on-disk cache so a resolution
 *    works immediately, even offline, on the very next extraction. Call once at startup.
 *  - [refresh]   — suspend, network: fetches the latest configs, merges them in, and rewrites the cache.
 *    Idempotent and throttled (a repeated call within [MIN_REFRESH_INTERVAL_MS] no-ops).
 *  - [forceRefresh] — suspend, network: REACTIVE self-healing. Called by the cipher path when it hits a
 *    player hash with no config anywhere; bypasses the 1h throttle but is bounded by a 5-minute cooldown.
 *  - [configEpoch] — bumped whenever the applied config set changes; the cipher orchestrator uses it to
 *    rebuild its WebView so a fetched fix applies WITHOUT an app restart.
 *
 * ─────────────────────────────────────────────────────────────────────────────────────────────────────
 * JSON SCHEMA the owner publishes at [REMOTE_CONFIG_URL]
 * ─────────────────────────────────────────────────────────────────────────────────────────────────────
 * Either a bare array, or an object with a "configs" array. Each entry mirrors a HardcodedPlayerConfig
 * plus the player.js "hash" it is keyed by. Absent/null optional fields are treated as null.
 *
 *   [
 *     {
 *       "hash": "ecd4b80a",              // REQUIRED: 8-hex player.js hash (as extracted by the app)
 *       "signatureTimestamp": 20613,     // REQUIRED: the player's signatureTimestamp / sts
 *
 *       // ── Expression-based form (the 2026 VM-dispatch players; PREFERRED) ──
 *       "sigFuncName": "_expr_sig",      // sentinel name used with an expression
 *       "sigJsExpression": "mP(4,155,INPUT)",
 *       "nFuncName": "_expr_n",          // sentinel name used with an expression
 *       "nJsExpression": "(function(n){try{var u=new g.Yx('https://x.googlevideo.com/videoplayback?n='+n,true);var t=u.get('n');return(t&&t!==n)?t:n;}catch(e){return n;}})(INPUT)",
 *
 *       // ── Legacy name/arg form (only if NOT using expressions; leave null otherwise) ──
 *       "sigConstantArg": null,          // Int  or null  (legacy single arg, e.g. 48)
 *       "sigConstantArgs": null,         // [Int] or null (e.g. [48, 1918])
 *       "sigPreprocessFunc": null,       // String or null (e.g. "f1")
 *       "sigPreprocessArgs": null,       // [Int] or null (e.g. [1, 6528])
 *       "nArrayIndex": null,             // Int  or null
 *       "nConstantArgs": null            // [Int] or null (e.g. [6, 6010])
 *     }
 *   ]
 *
 * NOTE: publish VERIFIED functions only. Do not ship placeholder/example values — they would be used
 * exactly as hardcoded and could break playback for the rotated hash.
 */
object RemotePlayerConfig {

    private const val TAG = "Metrolist_RemotePlayerCfg"

    /**
     * URL of the published config JSON. The OWNER controls this file (host it wherever you like — a raw
     * GitHub file, a gist, an object-store URL, …). Point it at your own published `player_configs.json`.
     */
    const val REMOTE_CONFIG_URL =
        "https://raw.githubusercontent.com/hck0n3/Aura-Hi-Res-v2/main/player_configs.json"

    /**
     * Row 1203: detached signature of [REMOTE_CONFIG_URL] — one line `<sha256 hex of the json> <base64 DER ECDSA P-256 /
     * SHA-256 signature>` (format in [PlayerConfigSignature]). Valid → accepted; for these bytes but invalid → the remote
     * file is rejected and the last good set kept; absent or for another version of the json (stale) → accepted while
     * [PlayerConfigSignature.REQUIRE_SIGNATURE] is false, otherwise kept out and a stale pair retried once.
     */
    const val REMOTE_CONFIG_SIG_URL = "$REMOTE_CONFIG_URL.sig"

    /**
     * Secondary tables (owner 2026-12-10, path A): same idea as SimpMusic reading Faraday after its own
     * registry. Aura's [REMOTE_CONFIG_URL] always wins on a shared hash; these only fill hashes we lack.
     * Faraday/SimpMusic schema (`players` + `sig`/`nClass`/`sts`) is converted here — never published blindly
     * into our JSON (autoheal still verifies before writing main).
     * Row 1203 (owner 2026-12-14): their bodies go through [parseThirdPartyConfigs] only — that schema, every field
     * checked against a strict grammar — because the `sig` they publish is executed as JS in the cipher WebView.
     * Pairs are (source name for the log, url).
     */
    private val FALLBACK_CONFIG_URLS = listOf(
        "simpmusic" to "https://raw.githubusercontent.com/maxrave-dev/simpmusic-files/main/registry/player_configs.json",
        "faraday" to "https://raw.githubusercontent.com/MetrolistGroup/faraday/master/registry/player_configs.json",
    )

    private const val CACHE_FILE_NAME = "player_configs_cache.json"
    private const val ETAG_FILE_NAME = "player_configs_cache.etag"

    // Guard against pathological downloads: Aura's table is tens of KB; Faraday/SimpMusic registries are larger.
    private const val MAX_BODY_BYTES = 2 * 1024 * 1024

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    // Idempotent/cheap: a successful refresh is not repeated within this window (per process).
    private const val MIN_REFRESH_INTERVAL_MS = 60L * 60L * 1_000L // 1 hour

    // Bound for the REACTIVE (failure-triggered) refetch: when YouTube rotates to a hash the owner
    // has not published a fix for yet, the extra network cost is at most one small GET per window.
    private const val FORCE_REFRESH_COOLDOWN_MS = 5L * 60L * 1_000L // 5 minutes

    // Immutable map behind a volatile reference => lock-free, thread-safe reads from configFor().
    // Writes replace the whole reference atomically (last-writer-wins), so readers never see a torn map.
    @Volatile
    private var remoteConfigs: Map<String, FunctionNameExtractor.HardcodedPlayerConfig> = emptyMap()

    @Volatile
    private var lastRefreshAtMs: Long = 0L

    @Volatile
    private var lastForcedAttemptMs: Long = 0L

    // Row 1203: the transition-mode INFO line is written once per process, not on every refresh.
    @Volatile
    private var loggedUnsigned = false

    // Row 1203: a json/.sig pair from two versions (the CDN caches the two URLs separately, up to 5 min) is retried ONCE
    // per json version, shortly after, outside the forceRefresh cooldown. Only reachable with REQUIRE_SIGNATURE = true.
    private const val STALE_RETRY_DELAY_MS = 75_000L
    private val staleRetryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var staleRetriedForSha: String? = null

    /**
     * Monotonic version of the APPLIED config set: bumped every time the in-memory map actually
     * changes (startup cache load, periodic refresh, or a reactive [forceRefresh]). The cipher
     * orchestrator records the epoch its WebView was built against and rebuilds when the epoch
     * moves, so a freshly published fix is applied WITHOUT restarting the app.
     */
    @Volatile
    var configEpoch: Int = 0
        private set

    // Serializes refresh/forceRefresh (fetch + apply + cache write): with the reactive path there
    // are now two real writers, and an unserialized cache write could publish a truncated file.
    private val refreshMutex = Mutex()

    /**
     * The merged (remote + cached) config for [hash], or null if none is known remotely.
     * Thread-safe, allocation-free, and side-effect-free — safe to call from the extraction path.
     */
    fun configFor(hash: String): FunctionNameExtractor.HardcodedPlayerConfig? =
        remoteConfigs[hash.trim().lowercase()]

    /**
     * Populate the in-memory map from the on-disk cache. Synchronous and cheap (a small local file), so a
     * cached config is available for the very first extraction, even with no network. Best-effort: any
     * failure leaves the current (possibly empty) map untouched. Call once at startup, ideally off the
     * main thread.
     */
    fun loadCache(context: Context) {
        try {
            val file = cacheFile(context)
            if (!file.exists()) return
            val body = file.readText()
            val parsed = parseConfigs(body)
            if (parsed.isNotEmpty()) {
                applyConfigs(parsed)
                Timber.tag(TAG).d("Loaded ${parsed.size} cached remote config(s): ${parsed.keys.joinToString()}")
            }
        } catch (e: Exception) {
            // Offline-safe: a missing/corrupt cache must never affect startup.
            Timber.tag(TAG).w(e, "loadCache failed (ignored)")
        }
    }

    /**
     * Fetch the latest configs from [REMOTE_CONFIG_URL], merge them in, and rewrite the cache. Runs on
     * [Dispatchers.IO], never throws, and is a no-op if a successful refresh already happened within
     * [MIN_REFRESH_INTERVAL_MS]. A failed/empty/malformed fetch keeps whatever was already loaded.
     */
    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            // Cheap/idempotent: skip if we already have configs and refreshed recently. The lower
            // bound guards clock rollback: a NEGATIVE elapsed (wall clock moved back past the last
            // refresh) would otherwise count as "recent" and block refreshing until the clock
            // catches up — treat drift as stale and refetch instead.
            val sinceLast = System.currentTimeMillis() - lastRefreshAtMs
            if (remoteConfigs.isNotEmpty() && sinceLast in 0 until MIN_REFRESH_INTERVAL_MS) return@withLock
            fetchAndApply(context)
        }
    }

    /**
     * REACTIVE self-healing: refetch [REMOTE_CONFIG_URL] (+ fallbacks) for [missingHash].
     *
     * Default: only when that hash is still missing (YouTube rotated past everything we know).
     * [replaceExisting]=true: also refetch when we already have an entry but cipher failed with it
     * (owner 2026-12-10: a bad publish must not stick until the user opens Ajustes). Still bounded by
     * [FORCE_REFRESH_COOLDOWN_MS]. Best-effort: never throws.
     *
     * @return true if a config for [missingHash] is available after the call.
     */
    suspend fun forceRefresh(
        context: Context,
        missingHash: String,
        replaceExisting: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val hash = missingHash.trim().lowercase()
        if (hash.isBlank()) return@withContext false
        refreshMutex.withLock {
            if (!replaceExisting && remoteConfigs.containsKey(hash)) return@withLock true

            // Same clock-drift discipline as refresh(): negative elapsed = cooldown expired.
            val sinceForced = System.currentTimeMillis() - lastForcedAttemptMs
            if (sinceForced in 0 until FORCE_REFRESH_COOLDOWN_MS) {
                Timber.tag(TAG).d("forceRefresh($hash) skipped (cooldown)")
                return@withLock remoteConfigs.containsKey(hash)
            }
            lastForcedAttemptMs = System.currentTimeMillis()
            // A corrected publish must not 304 against the etag of the bad body we already cached.
            if (replaceExisting) writeEtag(context, null)
            fetchAndApply(context)
            remoteConfigs.containsKey(hash)
        }
    }

    // ==================== SETTINGS-SCREEN SURFACE (additive, read/trigger only) ====================
    // These expose the ALREADY-EXISTING self-healing machinery to the "Descifrado de YouTube" settings
    // screen. They add NO new behaviour: manualRefresh() just runs the same fetch path on demand, and the
    // two getters only read state that already changes above. The cipher resolution path is untouched.

    /**
     * User-initiated manual refresh for the "Descifrado de YouTube" settings screen. Performs a real
     * conditional GET IMMEDIATELY, bypassing the periodic [MIN_REFRESH_INTERVAL_MS] throttle used by
     * [refresh] (this is an explicit, UI-rate-limited action), while keeping every other guarantee: it is
     * serialized by the same [refreshMutex], is best-effort, and NEVER throws. It does NOT touch the
     * reactive [forceRefresh] cooldown.
     *
     * @return true if the remote server was reached — a fresh config was applied OR a 304 confirmed the
     *   current set is already up to date; false on an offline/network failure (existing configs kept).
     */
    suspend fun manualRefresh(context: Context): Boolean = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            // fetchAndApply advances lastRefreshAtMs ONLY when the server was reached (a 2xx apply or a
            // 304), never on an offline/network error — so this before/after check is an accurate
            // "reached server" signal without changing fetchAndApply.
            val before = lastRefreshAtMs
            fetchAndApply(context)
            lastRefreshAtMs != before
        }
    }

    /** Wall-clock ms of the last successful remote contact this process (fresh fetch or 304), or 0 if none yet. */
    fun lastRefreshTimeMs(): Long = lastRefreshAtMs

    /** Number of self-healing player-config hashes currently applied (remote + cached); 0 if none yet. */
    fun knownHashCount(): Int = remoteConfigs.size

    // ==================== INTERNAL ====================

    /** Fetch + parse + apply + rewrite cache. Must be called with [refreshMutex] held. Never throws. */
    private fun fetchAndApply(context: Context) {
        try {
            // Conditional GET: send If-None-Match only when we actually hold configs a 304 would
            // preserve (guards the corner case of a persisted ETag with a lost/corrupt body cache).
            val etag = if (remoteConfigs.isNotEmpty()) readEtag(context) else null
            val result = httpGet(REMOTE_CONFIG_URL, etag)
            var primary = remoteConfigs
            var primaryBody: String? = null
            var primaryEtag: String? = null
            var reachedPrimary = false
            when {
                result == null -> {
                    Timber.tag(TAG).d("refresh: primary unreachable; trying fallbacks with current set")
                }
                result.notModified -> {
                    reachedPrimary = true
                    Timber.tag(TAG).d("refresh: primary unchanged (304)")
                }
                else -> {
                    val bytes = result.bytes
                    // Row 1203: the signature covers the exact bytes served; checked before anything is parsed.
                    val verdict = bytes?.let {
                        PlayerConfigSignature.verify(it, httpGet(REMOTE_CONFIG_SIG_URL, null, missingIsExpected = true)?.body)
                    }
                    val body = if (verdict != null && PlayerConfigSignature.accepts(verdict)) result.body else null
                    if (verdict == null) {
                        Timber.tag(TAG).d("refresh: primary empty body")
                    } else if (body == null && verdict == PlayerConfigSignature.Verdict.STALE) {
                        // A mismatched pair, not a forgery: the server WAS reached (manualRefresh must not report a
                        // connection failure); keep the last good set and look again once the CDN has caught up.
                        reachedPrimary = true
                        Timber.tag(TAG).i("remote player config signature is for another version of the file: kept the last good config, retrying once")
                        bytes?.let { scheduleStaleRetry(context, PlayerConfigSignature.sha256Hex(it)) }
                    } else if (body == null) {
                        Timber.tag(TAG).w("remote player config signature %s: rejected, keeping the last good config", verdict)
                    } else {
                        if (verdict == PlayerConfigSignature.Verdict.ABSENT && !loggedUnsigned) {
                            loggedUnsigned = true
                            Timber.tag(TAG).i("remote player config has no signature yet: accepted (transition mode)")
                        }
                        if (verdict == PlayerConfigSignature.Verdict.STALE) {
                            Timber.tag(TAG).i("remote player config signature is for another version of the file: accepted (transition mode)")
                        }
                        val parsed = parseConfigs(body)
                        if (parsed.isEmpty()) {
                            Timber.tag(TAG).d("refresh: primary parsed 0 entries")
                        } else {
                            reachedPrimary = true
                            primary = parsed
                            primaryBody = body
                            primaryEtag = result.etag
                        }
                    }
                }
            }
            val merged = LinkedHashMap<String, FunctionNameExtractor.HardcodedPlayerConfig>()
            for ((source, url) in FALLBACK_CONFIG_URLS) {
                val body = httpGet(url, ifNoneMatch = null)?.body ?: continue
                for ((hash, config) in parseThirdPartyConfigs(body, source)) {
                    merged.putIfAbsent(hash, config)
                }
            }
            // Aura's table wins on every shared hash (never let a fallback overwrite a verified entry).
            merged.putAll(primary)
            if (merged.isEmpty()) {
                Timber.tag(TAG).d("refresh: no configs from primary or fallbacks; keeping existing")
                return
            }
            applyConfigs(merged)
            if (reachedPrimary) lastRefreshAtMs = System.currentTimeMillis()
            if (primaryBody != null) {
                runCatching {
                    writeAtomic(cacheFile(context), primaryBody)
                    writeEtag(context, primaryEtag)
                }.onFailure { Timber.tag(TAG).w(it, "refresh: cache write failed (ignored)") }
            }
            Timber.tag(TAG).d("refresh: applied ${merged.size} remote config(s) (epoch=$configEpoch)")
        } catch (e: Exception) {
            // Best-effort: any network/parse error leaves the app exactly as-is.
            Timber.tag(TAG).w(e, "refresh failed (ignored)")
        }
    }

    /**
     * Row 1203: one delayed refetch for the json version [jsonSha] whose `.sig` named another version. Never twice for the
     * same json (an unsigned hand edit that stays would otherwise refetch forever); does not touch the forceRefresh cooldown.
     */
    private fun scheduleStaleRetry(context: Context, jsonSha: String) {
        if (staleRetriedForSha == jsonSha) return
        staleRetriedForSha = jsonSha
        val appContext = context.applicationContext
        staleRetryScope.launch {
            delay(STALE_RETRY_DELAY_MS)
            refreshMutex.withLock { fetchAndApply(appContext) }
        }
    }

    /** Replace the in-memory map; bumps [configEpoch] only when the applied set actually changed. */
    private fun applyConfigs(parsed: Map<String, FunctionNameExtractor.HardcodedPlayerConfig>) {
        val changed = parsed != remoteConfigs
        remoteConfigs = parsed
        if (changed) configEpoch++
    }

    private fun cacheFile(context: Context): File = File(context.filesDir, CACHE_FILE_NAME)

    private fun etagFile(context: Context): File = File(context.filesDir, ETAG_FILE_NAME)

    private fun readEtag(context: Context): String? = runCatching {
        etagFile(context).takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun writeEtag(context: Context, etag: String?) {
        runCatching {
            val file = etagFile(context)
            if (etag.isNullOrBlank()) file.delete() else writeAtomic(file, etag)
        }
    }

    /**
     * Temp-file + rename publish (rename within one directory is atomic on Android/Linux), with a
     * delete-and-retry fallback and a direct write as the last resort — a reader never sees a
     * half-written cache accepted as valid.
     */
    private fun writeAtomic(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(content)
                tmp.delete()
            }
        }
    }

    private class FetchResult(val bytes: ByteArray?, val etag: String?, val notModified: Boolean) {
        val body: String? get() = bytes?.toString(Charsets.UTF_8)
    }

    /**
     * Best-effort conditional GET. 2xx => body (capped) + response ETag; 304 => notModified; any
     * other code or error => null. Never throws. [missingIsExpected]: a 404 is a normal answer (the `.sig` before the
     * robot signs) and returns null without the WARN line.
     */
    private fun httpGet(urlStr: String, ifNoneMatch: String?, missingIsExpected: Boolean = false): FetchResult? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Aura-Hi-Res-v2")
                setRequestProperty("Accept", "application/json")
                if (!ifNoneMatch.isNullOrBlank()) setRequestProperty("If-None-Match", ifNoneMatch)
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                return FetchResult(bytes = null, etag = ifNoneMatch, notModified = true)
            }
            if (missingIsExpected && code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code !in 200..299) {
                // This is the SELF-HEALING channel: publishing one JSON is how a YouTube cipher
                // rotation gets fixed for every user without an app update. A silent failure here means
                // the fix never arrives and nobody ever finds out why the repair "didn't work".
                Timber.tag("RESOLVE_CIPHER").w("remote player config fetch HTTP $code")
                return null
            }
            // Raw bytes (row 1203): the signature is checked over exactly what was served.
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.size > MAX_BODY_BYTES) {
                Timber.tag("RESOLVE_CIPHER").w("remote player config too large (${bytes.size} bytes), ignored")
                null
            } else {
                FetchResult(bytes = bytes, etag = conn.getHeaderField("ETag"), notModified = false)
            }
        } catch (e: Exception) {
            Timber.tag("RESOLVE_CIPHER").w("remote player config unreachable: ${e.javaClass.simpleName}: ${e.message}")
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * Parse published JSON into hash -> config. Accepts Aura's bare array / `{ "configs": [...] }` and the
     * Faraday/SimpMusic `{ "players": { hash: { sig, nClass, sts, aliases } } }` form. Skips malformed
     * entries; returns emptyMap() on structural failure.
     */
    internal fun parseConfigs(json: String): Map<String, FunctionNameExtractor.HardcodedPlayerConfig> {
        val trimmed = json.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyMap()
            obj.optJSONObject("players")?.let { return parseFaradayPlayers(it, source = "aura") }
            obj.optJSONArray("configs")?.let { return parseAuraArray(it) }
            return emptyMap()
        }
        if (trimmed.startsWith("[")) {
            val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyMap()
            return parseAuraArray(arr)
        }
        return emptyMap()
    }

    private fun parseAuraArray(arr: JSONArray): Map<String, FunctionNameExtractor.HardcodedPlayerConfig> {
        val out = LinkedHashMap<String, FunctionNameExtractor.HardcodedPlayerConfig>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val hash = o.optString("hash").trim().lowercase()
            if (hash.isBlank()) continue
            out[hash] = FunctionNameExtractor.HardcodedPlayerConfig(
                sigFuncName = strOrEmpty(o, "sigFuncName"),
                sigConstantArg = intOrNull(o, "sigConstantArg"),
                sigConstantArgs = intListOrNull(o, "sigConstantArgs"),
                sigPreprocessFunc = strOrNull(o, "sigPreprocessFunc"),
                sigPreprocessArgs = intListOrNull(o, "sigPreprocessArgs"),
                sigJsExpression = strOrNull(o, "sigJsExpression"),
                nFuncName = strOrEmpty(o, "nFuncName"),
                nArrayIndex = intOrNull(o, "nArrayIndex"),
                nConstantArgs = intListOrNull(o, "nConstantArgs"),
                nJsExpression = strOrNull(o, "nJsExpression"),
                signatureTimestamp = o.optInt("signatureTimestamp", 0),
            )
        }
        return out
    }

    /**
     * Row 1203: a THIRD-PARTY registry body (SimpMusic, Faraday). Only their own `{ "players": { … } }` schema is
     * read — never Aura's array form, whose `sigJsExpression`/`nJsExpression` are free JS — and every field must
     * match [parseFaradayPlayers]' strict grammar. A rejection logs only [source] and the field, never the value.
     */
    internal fun parseThirdPartyConfigs(
        json: String,
        source: String,
    ): Map<String, FunctionNameExtractor.HardcodedPlayerConfig> {
        val players = json.trim().takeIf { it.startsWith("{") }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?.optJSONObject("players")
        if (players == null) {
            Timber.tag(TAG).w("third-party player config rejected: source=%s field=players", source)
            return emptyMap()
        }
        return parseFaradayPlayers(players, source)
    }

    /**
     * Strict grammar (row 1203), taken from the real registries (2026-12-14: Faraday 588 players, SimpMusic 483, every
     * entry matches) and from Aura's own verified table:
     *  - hash and aliases: 8 lowercase hex ([HASH_RE]);
     *  - `nClass`: one identifier ([N_CLASS_RE]); it is spliced into `new g.<nClass>(…)`;
     *  - `sts`: a JSON integer > 0 (a string or a fraction is rejected);
     *  - `sig`: [THIRD_PARTY_SIG_RE] — `id(int,int,INPUT)`, optionally nested up to the 3 calls Aura's own table uses.
     * A key that is not a hash, or an entry with any other shape, is dropped; one WARN per rejected field, no values.
     */
    private fun parseFaradayPlayers(
        players: JSONObject,
        source: String,
    ): Map<String, FunctionNameExtractor.HardcodedPlayerConfig> {
        val out = LinkedHashMap<String, FunctionNameExtractor.HardcodedPlayerConfig>(players.length())
        val rejected = LinkedHashMap<String, Int>()
        fun reject(field: String) { rejected[field] = (rejected[field] ?: 0) + 1 }
        val keys = players.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val hash = key.trim().lowercase()
            if (!HASH_RE.matches(hash)) { reject("hash"); continue }
            val o = players.optJSONObject(key)
            if (o == null) { reject("entry"); continue }
            val sig = o.optString("sig").trim()
            val nClass = o.optString("nClass").trim()
            val sts = when (val raw = o.opt("sts")) {
                is Int -> raw
                is Long -> if (raw in 1..Int.MAX_VALUE) raw.toInt() else 0
                else -> 0
            }
            if (!THIRD_PARTY_SIG_RE.matches(sig)) { reject("sig"); continue }
            if (!N_CLASS_RE.matches(nClass)) { reject("nClass"); continue }
            if (sts <= 0) { reject("sts"); continue }
            val config = FunctionNameExtractor.HardcodedPlayerConfig(
                sigFuncName = "_expr_sig",
                sigConstantArg = null,
                sigJsExpression = sig,
                nFuncName = "_expr_n",
                nArrayIndex = null,
                nConstantArgs = null,
                nJsExpression = nExpressionFor(nClass),
                signatureTimestamp = sts,
            )
            out[hash] = config
            val aliases = o.optJSONArray("aliases") ?: continue
            for (i in 0 until aliases.length()) {
                val alias = aliases.optString(i).trim().lowercase()
                if (HASH_RE.matches(alias)) out.putIfAbsent(alias, config) else reject("aliases")
            }
        }
        for ((field, count) in rejected) {
            Timber.tag(TAG).w("player config entries rejected: source=%s field=%s count=%d", source, field, count)
        }
        return out
    }

    private fun nExpressionFor(nClass: String): String =
        "(function(n){try{var u=new g.$nClass('https://x.googlevideo.com/videoplayback?n='+n,true);" +
            "var t=u.get('n');return(t&&t!==n)?t:n;}catch(e){return n;}})(INPUT)"

    private val HASH_RE = Regex("^[a-f0-9]{8}$")
    private val N_CLASS_RE = Regex("^[A-Za-z_$][\\w$]*$")

    // One `id(int,int,` opening; the int args are the player's own small constants (seen up to 4 digits).
    private const val SIG_CALL_OPEN = "[A-Za-z_$][\\w$]*\\(\\d{1,5},\\d{1,5},"

    /** `id(1,2,INPUT)`, `id(1,2,id(3,4,INPUT))` or three calls deep — nothing else reaches the WebView from a third party. */
    internal val THIRD_PARTY_SIG_RE = Regex(
        "^$SIG_CALL_OPEN(?:INPUT|$SIG_CALL_OPEN(?:INPUT|${SIG_CALL_OPEN}INPUT\\))\\))\\)$",
    )

    private fun strOrEmpty(o: JSONObject, key: String): String =
        if (o.has(key) && !o.isNull(key)) o.optString(key) else ""

    private fun strOrNull(o: JSONObject, key: String): String? =
        if (o.has(key) && !o.isNull(key)) o.optString(key).takeIf { it.isNotBlank() } else null

    private fun intOrNull(o: JSONObject, key: String): Int? =
        if (o.has(key) && !o.isNull(key)) o.optInt(key) else null

    private fun intListOrNull(o: JSONObject, key: String): List<Int>? {
        if (!o.has(key) || o.isNull(key)) return null
        val a = o.optJSONArray(key) ?: return null
        val list = ArrayList<Int>(a.length())
        for (i in 0 until a.length()) list += a.optInt(i)
        return list
    }
}
