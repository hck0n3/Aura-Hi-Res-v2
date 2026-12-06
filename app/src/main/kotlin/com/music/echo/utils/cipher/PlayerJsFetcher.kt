package iad1tya.echo.music.utils.cipher

import com.music.innertube.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File

/**
 * Fetches and caches YouTube's player.js for cipher operations.
 *
 * The player.js contains the signature deobfuscation and n-transform functions
 * that are required to access stream URLs on web clients.
 */
object PlayerJsFetcher {
    private const val TAG = "Metrolist_CipherFetcher"
    private const val IFRAME_API_URL = "https://www.youtube.com/iframe_api"
    private const val PLAYER_JS_URL_TEMPLATE = "https://www.youtube.com/s/player/%s/player_ias.vflset/en_GB/base.js"
    private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L // 6 hours

    private val httpClient = OkHttpClient.Builder()
        .proxy(YouTube.proxy)
        // HALLAZGO-019 (FASE 22): per-phase timeouts so a hostile/slow network cannot hang the
        // resolve path indefinitely. No callTimeout: base.js is ~2MB and a whole-call cap would
        // kill legitimate slow downloads — the 30s read bound caps stalls only.
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    // Regex to extract player hash from iframe_api response
    private val PLAYER_HASH_REGEX = Regex("""\\?/s\\?/player\\?/([a-zA-Z0-9_-]+)\\?/""")

    private fun getCacheDir(): File = File(CipherDeobfuscator.appContext.filesDir, "cipher_cache")

    private fun getCacheFile(hash: String): File = File(getCacheDir(), "player_$hash.js")

    private fun getHashFile(): File = File(getCacheDir(), "current_hash.txt")

    /**
     * Get player.js content and hash.
     *
     * Uses cached version if available and not expired, otherwise fetches fresh.
     * Returns Pair(playerJs, hash) or null if failed.
     */
    suspend fun getPlayerJs(forceRefresh: Boolean = false): Pair<String, String>? = withContext(Dispatchers.IO) {
        Timber.tag(TAG).d("=== GET PLAYER.JS ===")
        Timber.tag(TAG).d("forceRefresh: $forceRefresh")

        try {
            val cacheDir = getCacheDir()
            if (!cacheDir.exists()) {
                Timber.tag(TAG).d("Creating cache directory: ${cacheDir.absolutePath}")
                cacheDir.mkdirs()
            }

            // Check cache first (unless forced refresh)
            if (!forceRefresh) {
                val cached = readFromCache()
                if (cached != null) {
                    Timber.tag(TAG).d("=== CACHE HIT ===")
                    Timber.tag(TAG).d("Using cached player JS (hash=${cached.second}, length=${cached.first.length})")
                    return@withContext cached
                }
                Timber.tag(TAG).d("Cache miss, will fetch fresh")
            }

            // Fetch player hash from iframe_api
            Timber.tag(TAG).d("Fetching player hash from iframe_api...")
            val hash = fetchPlayerHash()
            if (hash == null) {
                Timber.tag(TAG).e("Failed to extract player hash from iframe_api")
                return@withContext null
            }
            Timber.tag(TAG).d("Extracted player hash: $hash")

            // Download player JS
            Timber.tag(TAG).d("Downloading player JS for hash: $hash...")
            val playerJs = downloadPlayerJs(hash)
            if (playerJs == null) {
                Timber.tag(TAG).e("Failed to download player JS for hash=$hash")
                return@withContext null
            }

            Timber.tag(TAG).d("=== PLAYER.JS DOWNLOADED ===")
            Timber.tag(TAG).d("hash: $hash")
            Timber.tag(TAG).d("length: ${playerJs.length} chars")
            Timber.tag(TAG).d("preview: ${playerJs.take(100)}...")

            // Cache the result
            writeToCache(hash, playerJs)

            Pair(playerJs, hash)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "getPlayerJs exception: ${e.message}")
            null
        }
    }

    /**
     * Invalidate the player.js cache.
     * Call this when cipher operations fail to force a fresh fetch.
     */
    fun invalidateCache() {
        Timber.tag(TAG).d("Invalidating cache...")
        try {
            val cacheDir = getCacheDir()
            if (cacheDir.exists()) {
                val files = cacheDir.listFiles()
                Timber.tag(TAG).d("Deleting ${files?.size ?: 0} cache files")
                files?.forEach {
                    // The EJS solver's preprocessed player is keyed by hash: it stays valid, and rebuilding it is the slow part.
                    if (it.name.startsWith("ejs_pre_")) return@forEach
                    Timber.tag(TAG).v("Deleting: ${it.name}")
                    it.delete()
                }
            }
            Timber.tag(TAG).d("Cache invalidated successfully")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to invalidate cache: ${e.message}")
        }
    }

    /** The signatureTimestamp written in [playerJs] (`signatureTimestamp:20352`), or null if the file carries none. */
    fun signatureTimestampOf(playerJs: String): Int? = PlayerSts.parse(playerJs)

    @Volatile private var stsMemo: Pair<String, Int>? = null

    /**
     * The signatureTimestamp of the CURRENT cached player and its hash, read from that very file (memoized per hash), or null.
     * The sts a player request carries must belong to the player.js its signatures are then solved against: both come from here.
     */
    suspend fun currentSignatureTimestamp(): Pair<Int, String>? {
        val hash = cachedPlayerHash()
        stsMemo?.let { if (hash != null && it.first == hash) return it.second to it.first }
        val (js, jsHash) = getPlayerJs(forceRefresh = false) ?: return null
        val sts = signatureTimestampOf(js) ?: return null
        stsMemo = jsHash to sts
        return sts to jsHash
    }

    /**
     * The player hash last written to the on-disk cache (first line of current_hash.txt), or null.
     * Tiny file, no network, no 2.8 MB read — cheap enough to call before an extraction (row 337).
     */
    fun cachedPlayerHash(): String? = runCatching {
        getHashFile().takeIf { it.exists() }?.readText()?.lineSequence()?.firstOrNull()?.trim()
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /**
     * T21 (registry row ROWN10A, part 5): the hash [getPlayerJs] would answer from its cache right now — the same checks as
     * [readFromCache] (hash file, write time inside the TTL, a non-empty player file) without reading the ~2.8 MB player —
     * or null when it would fetch instead. For callers that need only the hash (the PipePipe decoder, once per extraction).
     */
    fun freshCachedPlayerHash(): String? {
        return runCatching {
            val hashFile = getHashFile()
            if (!hashFile.exists()) return@runCatching null
            val hashData = hashFile.readText().split("\n")
            if (hashData.size < 2) return@runCatching null
            val hash = hashData[0]
            val timestamp = hashData[1].toLongOrNull() ?: return@runCatching null
            if (System.currentTimeMillis() - timestamp !in 0..CACHE_TTL_MS) return@runCatching null
            hash.takeIf { getCacheFile(it).length() > 0L }
        }.getOrNull()
    }

    /**
     * Row 945: the player hash iframe_api names right now — one small GET, no player download, no cache write — or
     * null on any failure. Tells the cipher path "YouTube rotated" from "same player" without the 3 MB file.
     */
    suspend fun fetchLivePlayerHash(): String? = withContext(Dispatchers.IO) {
        try {
            fetchPlayerHash()
        } catch (e: Exception) {
            Timber.tag(TAG).d("Live player hash check failed: ${e.message}")
            null
        }
    }

    private fun readFromCache(): Pair<String, String>? {
        Timber.tag(TAG).d("Checking cache...")
        try {
            val hashFile = getHashFile()
            if (!hashFile.exists()) {
                Timber.tag(TAG).d("Hash file does not exist")
                return null
            }

            val hashData = hashFile.readText().split("\n")
            if (hashData.size < 2) {
                Timber.tag(TAG).d("Hash file malformed (expected 2 lines, got ${hashData.size})")
                return null
            }

            val hash = hashData[0]
            val timestamp = hashData[1].toLongOrNull()
            if (timestamp == null) {
                Timber.tag(TAG).d("Could not parse timestamp from hash file")
                return null
            }

            val ageMs = System.currentTimeMillis() - timestamp
            val ageHours = ageMs / (1000 * 60 * 60)
            Timber.tag(TAG).d("Cache age: ${ageHours}h (TTL: ${CACHE_TTL_MS / (1000 * 60 * 60)}h)")

            // Check TTL. A NEGATIVE age means the wall clock was rolled back past the write time;
            // without this guard such a cache would count as "valid" forever. Treat it as expired
            // and refetch.
            if (ageMs !in 0..CACHE_TTL_MS) {
                Timber.tag(TAG).d("Cache expired or clock rolled back (hash=$hash, age=${ageHours}h)")
                return null
            }

            val cacheFile = getCacheFile(hash)
            if (!cacheFile.exists()) {
                Timber.tag(TAG).d("Cache file does not exist for hash: $hash")
                return null
            }

            val playerJs = cacheFile.readText()
            if (playerJs.isEmpty()) {
                Timber.tag(TAG).d("Cache file is empty")
                return null
            }

            Timber.tag(TAG).d("Cache valid: hash=$hash, length=${playerJs.length}, age=${ageHours}h")
            return Pair(playerJs, hash)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error reading cache: ${e.message}")
            return null
        }
    }

    // Serializes the whole write path: TWO real concurrent writers exist (the cipher path via
    // CipherDeobfuscator and the SABR n-transform solver via EjsNTransformSolver), and interleaved
    // clean+write could otherwise leave a truncated player_*.js that readFromCache accepts as valid.
    private val cacheWriteMutex = Mutex()

    private suspend fun writeToCache(hash: String, playerJs: String) = cacheWriteMutex.withLock {
        Timber.tag(TAG).d("Writing to cache: hash=$hash, length=${playerJs.length}")
        try {
            val cacheDir = getCacheDir()

            // Clean old cache files (also sweeps orphaned *.tmp from a crashed earlier write)
            val oldFiles = cacheDir.listFiles()?.filter { it.name.startsWith("player_") && it != getCacheFile(hash) }
            Timber.tag(TAG).d("Cleaning ${oldFiles?.size ?: 0} old cache files")
            oldFiles?.forEach { it.delete() }

            // Atomic publish: readers either see the complete new file or the old state, never a
            // half-written body. The hash/timestamp pointer is written LAST so it can only ever
            // point at fully-written content.
            writeAtomic(getCacheFile(hash), playerJs)
            writeAtomic(getHashFile(), "$hash\n${System.currentTimeMillis()}")

            Timber.tag(TAG).d("Cache written successfully")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error writing cache: ${e.message}")
        }
    }

    /**
     * Write [content] to a sibling temp file and rename it over [file]. rename() within the same
     * directory is atomic on Android/Linux; if the filesystem still refuses to rename over an
     * existing file, delete the target and retry, falling back to a direct write as a last resort.
     */
    private fun writeAtomic(file: File, content: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) {
                Timber.tag(TAG).w("Atomic rename failed twice for ${file.name}; falling back to direct write")
                file.writeText(content)
                tmp.delete()
            }
        }
    }

    private fun fetchPlayerHash(): String? {
        Timber.tag(TAG).d("Fetching iframe_api from: $IFRAME_API_URL")

        val request = Request.Builder()
            .url(IFRAME_API_URL)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()

        httpClient.newCall(request).execute().use { response ->
            Timber.tag(TAG).d("iframe_api response: HTTP ${response.code}")

            if (!response.isSuccessful) {
                Timber.tag(TAG).e("iframe_api HTTP ${response.code}")
                return null
            }

            val body = response.body?.string()
            if (body == null) {
                Timber.tag(TAG).e("iframe_api response body is null")
                return null
            }

            Timber.tag(TAG).d("iframe_api body length: ${body.length}")
            Timber.tag(TAG).v("iframe_api body preview: ${body.take(200)}...")

            val match = PLAYER_HASH_REGEX.find(body)
            if (match == null) {
                Timber.tag(TAG).e("Could not find player hash in iframe_api response")
                Timber.tag(TAG).d("Regex pattern: ${PLAYER_HASH_REGEX.pattern}")
                return null
            }

            val hash = match.groupValues[1]
            Timber.tag(TAG).d("Found player hash: $hash")
            return hash
        }
    }

    private fun downloadPlayerJs(hash: String): String? {
        val url = PLAYER_JS_URL_TEMPLATE.format(hash)
        Timber.tag(TAG).d("Downloading player.js from: $url")

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()

        val response = httpClient.newCall(request).execute()
        Timber.tag(TAG).d("player.js response: HTTP ${response.code}")

        if (!response.isSuccessful) {
            Timber.tag(TAG).e("player.js download HTTP ${response.code}")
            return null
        }

        val body = response.body?.string()
        if (body == null) {
            Timber.tag(TAG).e("player.js response body is null")
            return null
        }

        Timber.tag(TAG).d("player.js downloaded: ${body.length} chars")
        return body
    }

    /**
     * Debug method: Get cache information
     */
    fun getCacheInfo(): Map<String, Any?> {
        return try {
            val hashFile = getHashFile()
            if (!hashFile.exists()) {
                return mapOf("exists" to false)
            }

            val hashData = hashFile.readText().split("\n")
            val hash = hashData.getOrNull(0)
            val timestamp = hashData.getOrNull(1)?.toLongOrNull()
            val cacheFile = hash?.let { getCacheFile(it) }

            mapOf(
                "exists" to true,
                "hash" to hash,
                "timestamp" to timestamp,
                "ageMs" to (timestamp?.let { System.currentTimeMillis() - it }),
                "fileExists" to (cacheFile?.exists() == true),
                "fileSize" to (cacheFile?.length()),
            )
        } catch (e: Exception) {
            mapOf("error" to e.message)
        }
    }
}
