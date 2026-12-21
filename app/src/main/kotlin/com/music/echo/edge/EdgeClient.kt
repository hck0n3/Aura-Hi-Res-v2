package iad1tya.echo.music.edge

import android.content.Context
import iad1tya.echo.music.utils.AppLogger
import iad1tya.echo.music.utils.dataStore
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import timber.log.Timber

/**
 * The app's only door to Aura's edge Worker. Rules (docs/PLAN_WORKER_9_FUNCIONES.md, Phase A): off when there is no address; short
 * time limits; one attempt per call, never a retry loop; the last good config is kept; the log carries status codes and counts only.
 */
object EdgeClient {
    private const val TAG = "Edge"
    private const val PREFS = "aura_edge"
    private const val CHECK_EVERY_MS = 6 * 3600_000L
    private const val TIMEOUT_MS = 5_000
    private const val TAGS_TIMEOUT_MS = 1_500
    private const val JUDGE_TIMEOUT_MS = 6_000
    private const val MAX_CONFIG_BYTES = 16 * 1024
    private const val MAX_DIAG_BYTES = 900 * 1024

    /** What a screen can say about the layer. */
    enum class State { Off, NoAddress, NoKey, NeverChecked, Ok, Failed }

    @Volatile
    var lastState: State = State.NeverChecked
        private set

    /** Kept at app start so callers without a Context (the AI request chain) can still use the shared caches. */
    @Volatile
    private var appContext: Context? = null

    private data class Settings(val enabled: Boolean, val base: String, val key: String)

    private suspend fun settings(context: Context): Settings {
        val d = context.dataStore.data.first()
        return Settings(
            enabled = d[EdgeEnabledKey] ?: true,
            base = (d[EdgeUrlKey] ?: "").trim().ifBlank { EDGE_DEFAULT_URL }.trimEnd('/'),
            key = EDGE_PUBLIC_KEY.ifBlank { (d[EdgePublicKeyKey] ?: "").trim() },
        )
    }

    /** At app start: install the last good config at once (no network), then refresh if it is time. */
    suspend fun start(context: Context) = withContext(Dispatchers.IO) {
        appContext = context.applicationContext
        val s = settings(context)
        if (!s.enabled) {
            RemoteConfigs.install(null)
            lastState = State.Off
            return@withContext
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString("envelope", null)?.let { stored ->
            if (s.key.isNotBlank()) RemoteConfigs.install(RemoteConfigs.accept(stored, s.key))
        }
        if (System.currentTimeMillis() - prefs.getLong("checkedAt", 0L) >= CHECK_EVERY_MS) refresh(context)
    }

    /** One conditional GET of `/v1/config`. */
    suspend fun refresh(context: Context): State = withContext(Dispatchers.IO) {
        val s = settings(context)
        val state = when {
            !s.enabled -> State.Off
            s.base.isBlank() -> State.NoAddress
            s.key.isBlank() -> State.NoKey
            else -> fetchConfig(context, s)
        }
        lastState = state
        state
    }

    private fun fetchConfig(context: Context, s: Settings): State {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("${s.base}/v1/config").openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                prefs.getString("etag", null)?.let { setRequestProperty("If-None-Match", it) }
            }
            val code = conn.responseCode
            prefs.edit().putLong("checkedAt", System.currentTimeMillis()).apply()
            when (code) {
                304 -> State.Ok
                200 -> {
                    val body = readCapped(conn, MAX_CONFIG_BYTES)
                    val config = body?.let { RemoteConfigs.accept(it, s.key) }
                    if (config == null) {
                        Timber.tag(TAG).w("EDGE config rejected (size or signature)")
                        State.Failed
                    } else {
                        RemoteConfigs.install(config)
                        prefs.edit().putString("envelope", body).putString("etag", conn.getHeaderField("ETag")).apply()
                        Timber.tag(TAG).i("EDGE config ok flags=%d notice=%b", config.flags.size, config.notice != null)
                        State.Ok
                    }
                }
                else -> {
                    Timber.tag(TAG).i("EDGE config status=%d", code)
                    if (code == 404) State.Ok else State.Failed // 404 = nothing published yet: every default stays
                }
            }
        } catch (e: Exception) {
            Timber.tag(TAG).i("EDGE config failed: %s", e.javaClass.simpleName)
            State.Failed
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Function 8: the user pressed «Enviar registro». Uploads the same `app.log` they would otherwise share by hand (already
     * filtered by AppLogger, rule 4), headed by the system exits and the last crash (both redacted), and returns the short case code to hand over. Never called on its own.
     */
    suspend fun sendDiagnostics(context: Context): Result<String> = withContext(Dispatchers.IO) {
        val s = settings(context)
        if (!s.enabled || s.base.isBlank()) return@withContext Result.failure(IllegalStateException("no-address"))
        var conn: HttpURLConnection? = null
        try {
            // The log rotates: what happened a few minutes ago may already be in the backup file, so send both, oldest first
            // (owner 2026-10-30: the first upload held 9 minutes and missed the library sync that had run before).
            AppLogger.flushBlocking()
            val files = listOf(AppLogger.backupFile(context), AppLogger.logFile(context)).filter { it.exists() && it.length() > 0L }
            // A close the system decides (low memory, ANR, native crash) never reaches app.log: its reason and the last crash
            // go at the head, so the size cap only ever trims the oldest part of the log (owner 2026-12-05, TV closing at start).
            val head = buildString {
                AppLogger.readExitReasons(context).takeIf { it.isNotBlank() }?.let { append("--- SYSTEM EXITS ---\n").append(it.trimEnd()).append("\n\n") }
                AppLogger.readLastCrash(context).takeIf { it.isNotBlank() }?.let { append("--- LAST CRASH ---\n").append(it.trimEnd()).append("\n\n") }
                if (isNotEmpty() && files.isNotEmpty()) append("--- APP LOG ---\n")
            }.toByteArray(Charsets.UTF_8).let { if (it.size > MAX_DIAG_BYTES / 2) it.copyOfRange(it.size - MAX_DIAG_BYTES / 2, it.size) else it }
            if (files.isEmpty() && head.isEmpty()) return@withContext Result.failure(IllegalStateException("empty"))
            val all = ByteArrayOutputStream()
            files.forEach { all.write(it.readBytes()) }
            val room = MAX_DIAG_BYTES - head.size
            val log = all.toByteArray().let { if (it.size > room) it.copyOfRange(it.size - room, it.size) else it }
            val bytes = head + log
            conn = (URL("${s.base}/v1/diag").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code != 200) return@withContext Result.failure(IllegalStateException("status-$code"))
            val body = readCapped(conn, 2048) ?: return@withContext Result.failure(IllegalStateException("bad-answer"))
            val id = (Json.parseToJsonElement(body).jsonObject["code"] as? JsonPrimitive)?.contentOrNull
            Timber.tag(TAG).i("EDGE diag sent bytes=%d", bytes.size)
            if (id.isNullOrBlank()) Result.failure(IllegalStateException("bad-answer")) else Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    // ── Function 5: encrypted cloud backup ─────────────────────────────────────────────────────────────────────────────────────

    /** What the user's account of copies holds: how many, and when the newest was made (epoch ms). */
    data class BackupInfo(val copies: Int, val newestAtMs: Long, val newestSize: Long)

    private const val BACKUP_MAX_BYTES = 24 * 1024 * 1024
    private const val BACKUP_TIMEOUT_MS = 60_000

    /** The Worker's BACKUP_COPIES (docs/worker/edge/src/index.js): how many copies it keeps at one address. */
    private const val BACKUP_COPIES_KEPT = 3

    /**
     * Encrypts [plain] with [secret] (see [BackupCrypto]) and stores it as the newest copy. Row 1832: a ZIP bigger than one copy goes
     * up in parts ([BackupParts]): the tail parts first, at addresses of this upload's own random token (no other upload, here or on
     * another device, can write or delete them), then the head. An upload that fails or is left deletes its own tail parts; one
     * that succeeds deletes those of the heads this device made that left the Worker's last 3 ([PARTS_PREFS]).
     * Failure reasons: no-address, too-big, status-N.
     */
    suspend fun backupUpload(context: Context, secret: String, plain: java.io.File): Result<Int> = withContext(Dispatchers.IO) {
        val s = settings(context)
        if (!s.enabled || s.base.isBlank()) return@withContext Result.failure(IllegalStateException("no-address"))
        try {
            val size = plain.length()
            val total = BackupParts.count(size)
            if (total > BackupParts.MAX_PARTS) return@withContext Result.failure(IllegalStateException("too-big"))
            val headId = BackupCrypto.backupId(secret)
            if (total == 1) {
                // One copy, exactly as before: an older app restores it.
                val bytes = BackupCrypto.encrypt(secret, plain.readBytes())
                val (code, n) = putCopy(s.base, headId, bytes)
                Timber.tag(TAG).i("EDGE backup upload status=%d bytes=%d", code, bytes.size)
                if (code == 200) dropRotatedParts(context, s.base, secret, headId, n, null)
                return@withContext if (code == 200) Result.success(bytes.size) else Result.failure(IllegalStateException("status-$code"))
            }
            val token = ByteArray(BackupParts.TOKEN_BYTES).also { java.security.SecureRandom().nextBytes(it) }
            val tailIds = (1 until total).map { BackupCrypto.backupId(BackupParts.tailSecret(secret, token, it)) }
            var sent = 0
            var headNumber: Long? = null
            val failure: String? = java.io.RandomAccessFile(plain, "r").use { raf ->
                for (index in (1 until total) + 0) {
                    // Left mid-upload (the screen closed): stop between parts, and the parts already up are deleted below.
                    if (!isActive) return@use "cancelled"
                    val offset = index.toLong() * BackupParts.CHUNK_BYTES
                    val slice = ByteArray(minOf(BackupParts.CHUNK_BYTES.toLong(), size - offset).toInt())
                    raf.seek(offset)
                    raf.readFully(slice)
                    val bytes = BackupCrypto.encrypt(secret, BackupParts.frame(token, index, total, slice))
                    val (code, n) = putCopy(s.base, if (index == 0) headId else tailIds[index - 1], bytes)
                    Timber.tag(TAG).i("EDGE backup upload part=%d/%d status=%d bytes=%d", index, total, code, bytes.size)
                    if (code != 200) return@use "status-$code"
                    if (index == 0) headNumber = n
                    sent += bytes.size
                }
                null
            }
            if (failure != null) {
                withContext(kotlinx.coroutines.NonCancellable) { tailIds.forEach { deleteCopies(s.base, it) } }
                return@withContext Result.failure(IllegalStateException(failure))
            }
            dropRotatedParts(context, s.base, secret, headId, headNumber, BackupParts.hex(token) to total)
            Result.success(sent)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.failure(e)
        }
    }

    /** Row 1832: which of this device's heads in parts are where, by head address and number: `<id>:<n>` → `<token hex>|<parts>`. */
    private const val PARTS_PREFS = "aura_cloud_parts"

    /**
     * Row 1832: after head [n] went up at [headId], remembers its parts ([parts] = token and count, null for a single copy) and deletes
     * the tail parts of this device's heads numbered n-3 or lower (the Worker keeps the last 3). Best effort.
     */
    private fun dropRotatedParts(context: Context, base: String, secret: String, headId: String, n: Long?, parts: Pair<String, Int>?) {
        if (n == null) return
        val prefs = context.getSharedPreferences(PARTS_PREFS, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        if (parts != null) edit.putString("$headId:$n", "${parts.first}|${parts.second}")
        for ((key, value) in prefs.all) {
            if (!key.startsWith("$headId:")) continue
            val number = key.substringAfter(':').toLongOrNull() ?: continue
            if (number > n - BACKUP_COPIES_KEPT) continue
            val token = BackupParts.unhex((value as? String)?.substringBefore('|').orEmpty())
            val count = (value as? String)?.substringAfter('|')?.toIntOrNull() ?: 0
            if (token != null) {
                for (index in 1 until count.coerceAtMost(BackupParts.MAX_PARTS)) {
                    deleteCopies(base, BackupCrypto.backupId(BackupParts.tailSecret(secret, token, index)))
                }
            }
            edit.remove(key)
        }
        edit.apply()
    }

    /**
     * The newest copy, decrypted into [out]. Row 1832: a copy in parts is taken only when every part with its head's token is there;
     * an older head is tried only when a part is truly missing (gone or of another upload), never after a network or server error.
     * Failure reasons: no-address, no-backup, wrong-secret (or a damaged copy), status-N.
     */
    suspend fun backupDownload(context: Context, secret: String, out: java.io.File): Result<Unit> = withContext(Dispatchers.IO) {
        val s = settings(context)
        if (!s.enabled || s.base.isBlank()) return@withContext Result.failure(IllegalStateException("no-address"))
        try {
            val headId = BackupCrypto.backupId(secret)
            val numbers = listCopies(s.base, headId) ?: return@withContext Result.failure(IllegalStateException("status-list"))
            if (numbers.isEmpty()) return@withContext Result.failure(IllegalStateException("no-backup"))
            var lastFailure = "no-backup"
            for (n in numbers) {
                val (code, raw) = getCopy(s.base, headId, n)
                if (code == 404) continue
                if (code != 200) return@withContext Result.failure(IllegalStateException("status-$code"))
                if (raw == null) return@withContext Result.failure(IllegalStateException("too-big"))
                val plain = BackupCrypto.decrypt(secret, raw) ?: return@withContext Result.failure(IllegalStateException("wrong-secret"))
                val head = BackupParts.parse(plain)
                if (head == null) {
                    out.writeBytes(plain)
                    Timber.tag(TAG).i("EDGE backup download ok bytes=%d", plain.size)
                    return@withContext Result.success(Unit)
                }
                val total = head.number
                if (total < 2 || total > BackupParts.MAX_PARTS) return@withContext Result.failure(IllegalStateException("wrong-secret"))
                var serverError: Int? = null
                val complete = java.io.FileOutputStream(out).use { sink ->
                    sink.write(head.slice)
                    (1 until total).all { index ->
                        val (partCode, partRaw) = getCopy(s.base, BackupCrypto.backupId(BackupParts.tailSecret(secret, head.token, index)), null)
                        if (partCode != 200 && partCode != 404) serverError = partCode
                        val part = if (partCode == 200 && partRaw != null) BackupCrypto.decrypt(secret, partRaw)?.let(BackupParts::parse) else null
                        if (part != null && BackupParts.belongs(part, head.token, index)) {
                            sink.write(part.slice)
                            true
                        } else {
                            false
                        }
                    }
                }
                if (complete) {
                    Timber.tag(TAG).i("EDGE backup download ok parts=%d bytes=%d", total, out.length())
                    return@withContext Result.success(Unit)
                }
                serverError?.let {
                    out.delete()
                    return@withContext Result.failure(IllegalStateException("status-$it"))
                }
                Timber.tag(TAG).w("EDGE backup download: a copy in parts is incomplete, trying an older one")
                lastFailure = "wrong-secret"
            }
            out.delete()
            Result.failure(IllegalStateException(lastFailure))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            out.delete()
            Result.failure(e)
        }
    }

    /** PUT one encrypted copy at [id]: the HTTP status and, on 200, the number the Worker gave it (null when it did not say). */
    private fun putCopy(base: String, id: String, bytes: ByteArray): Pair<Int, Long?> {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$base/v1/backup/$id").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = TIMEOUT_MS
                readTimeout = BACKUP_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/octet-stream")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code != 200) return code to null
            val n = runCatching {
                (Json.parseToJsonElement(readCapped(conn, 4096) ?: "{}").jsonObject["n"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
            }.getOrNull()
            return code to n
        } finally {
            conn?.disconnect()
        }
    }

    /** Deletes every copy at [id] (best effort: a failure leaves a part nothing names, never a copy a head needs). */
    private fun deleteCopies(base: String, id: String) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$base/v1/backup/$id").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            conn.responseCode
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        } finally {
            conn?.disconnect()
        }
    }

    /** GET the newest copy at [id] (or copy [n]): the status and, on 200, the bytes (null when over the size limit). */
    private fun getCopy(base: String, id: String, n: Long?): Pair<Int, ByteArray?> {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$base/v1/backup/$id" + (n?.let { "?n=$it" } ?: "")).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = BACKUP_TIMEOUT_MS
            }
            val code = conn.responseCode
            if (code != 200) return code to null
            val all = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    all.write(buf, 0, read)
                    if (all.size() > BACKUP_MAX_BYTES + 1024) return code to null
                }
            }
            return code to all.toByteArray()
        } finally {
            conn?.disconnect()
        }
    }

    /** The copy numbers the Worker keeps at [id], newest first; null when it could not be read. */
    private fun listCopies(base: String, id: String): List<Long>? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("$base/v1/backup/$id/list").openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            if (conn.responseCode != 200) return null
            val copies = Json.parseToJsonElement(readCapped(conn, 4096) ?: return null).jsonObject["copies"] as? kotlinx.serialization.json.JsonArray
            copies.orEmpty().mapNotNull { ((it as? kotlinx.serialization.json.JsonObject)?.get("n") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() }
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun backupInfo(context: Context, secret: String): BackupInfo? = withContext(Dispatchers.IO) {
        val s = settings(context)
        if (!s.enabled || s.base.isBlank()) return@withContext null
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("${s.base}/v1/backup/${BackupCrypto.backupId(secret)}/list").openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            if (conn.responseCode != 200) return@withContext null
            val copies = Json.parseToJsonElement(readCapped(conn, 4096) ?: return@withContext null).jsonObject["copies"] as? kotlinx.serialization.json.JsonArray
            val first = copies?.firstOrNull() as? kotlinx.serialization.json.JsonObject ?: return@withContext BackupInfo(0, 0L, 0L)
            fun num(k: String) = (first[k] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            BackupInfo(copies.size, num("at"), num("size"))
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Function 3: the shared motion cover of an album (key = [iad1tya.echo.music.ui.player.CanvasAlbumMemo.key]), or null → the provider chain as before. */
    suspend fun canvasLookup(context: Context, key: String): iad1tya.echo.music.canvas.CanvasArtwork? = withContext(Dispatchers.IO) {
        val s = settings(context)
        if (!s.enabled || s.base.isBlank() || key.isBlank()) return@withContext null
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("${s.base}/v1/canvas?k=" + java.net.URLEncoder.encode(key, "UTF-8")).openConnection() as HttpURLConnection).apply {
                connectTimeout = TAGS_TIMEOUT_MS
                readTimeout = TAGS_TIMEOUT_MS
            }
            if (conn.responseCode != 200) return@withContext null
            readCapped(conn, MAX_CONFIG_BYTES)?.let(EdgeCanvas::parse)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Function 3: tell the cache what the provider chain found, so nobody else repeats the search. Best effort, once, never for «none». */
    suspend fun canvasShare(context: Context, key: String, artwork: iad1tya.echo.music.canvas.CanvasArtwork) = withContext(Dispatchers.IO) {
        val s = settings(context)
        if (!s.enabled || s.base.isBlank() || key.isBlank() || artwork.preferredAnimationUrl.isNullOrBlank()) return@withContext
        var conn: HttpURLConnection? = null
        try {
            val bytes = EdgeCanvas.body(key, artwork).toByteArray(Charsets.UTF_8)
            conn = (URL("${s.base}/v1/canvas").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            Timber.tag(TAG).i("EDGE canvas shared status=%d", conn.responseCode)
        } catch (_: Exception) {
            // Sharing is a courtesy: a failure changes nothing for this user.
        } finally {
            conn?.disconnect()
        }
    }

    /** «Pedir música»: the answer another listener already got for the same request, or null → the AI is asked as before. */
    suspend fun askLookup(key: String): List<iad1tya.echo.music.api.TrackQuery>? = withContext(Dispatchers.IO) {
        val context = appContext ?: return@withContext null
        val s = settings(context)
        if (!s.enabled || s.base.isBlank() || key.isBlank()) return@withContext null
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("${s.base}/v1/ask?k=" + java.net.URLEncoder.encode(key, "UTF-8")).openConnection() as HttpURLConnection).apply {
                connectTimeout = TAGS_TIMEOUT_MS
                readTimeout = TAGS_TIMEOUT_MS
            }
            if (conn.responseCode != 200) return@withContext null
            readCapped(conn, MAX_CONFIG_BYTES)?.let(EdgeAsk::parse)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** «Pedir música»: file what the AI proposed so the next identical request skips it. Best effort; the typed text never travels. */
    suspend fun askShare(key: String, tracks: List<iad1tya.echo.music.api.TrackQuery>) = withContext(Dispatchers.IO) {
        val context = appContext ?: return@withContext
        val s = settings(context)
        if (!s.enabled || s.base.isBlank() || key.isBlank() || tracks.size < 3) return@withContext
        var conn: HttpURLConnection? = null
        try {
            val bytes = EdgeAsk.body(key, tracks).toByteArray(Charsets.UTF_8)
            conn = (URL("${s.base}/v1/ask").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            Timber.tag(TAG).i("EDGE ask shared status=%d tracks=%d", conn.responseCode, tracks.size)
        } catch (_: Exception) {
            // Sharing is a courtesy: a failure changes nothing for this user.
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Row 606: the AI's second opinion on the songs the smart queue's own filter could not classify. Returns the positions (in [candidates])
     * the AI would keep, or null on ANY problem (switch off, no network, slow, 503/429, junk) — the queue then goes on exactly as before.
     * Counts only in the log: never a title, an artist or an id (AGENTS.md rule 4).
     */
    suspend fun judgeQueue(
        context: List<EdgeJudge.Song>,
        candidates: List<EdgeJudge.Song>,
        styles: List<String>,
        language: String?,
        faith: Boolean,
    ): Set<Int>? = withContext(Dispatchers.IO) {
        val app = appContext ?: return@withContext null
        val s = settings(app)
        if (!s.enabled || s.base.isBlank() || context.isEmpty() || candidates.isEmpty()) return@withContext null
        if (app.dataStore.data.first()[QueueAiJudgeKey] != true) return@withContext null
        var conn: HttpURLConnection? = null
        try {
            val bytes = EdgeJudge.body(context, candidates, styles, language, faith).toByteArray(Charsets.UTF_8)
            conn = (URL("${s.base}/v1/judge").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = JUDGE_TIMEOUT_MS
                readTimeout = JUDGE_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            if (conn.responseCode != 200) {
                Timber.tag(TAG).i("EDGE judge status=%d asked=%d", conn.responseCode, candidates.size)
                return@withContext null
            }
            val asked = minOf(candidates.size, EdgeJudge.MAX_CANDIDATES)
            val kept = EdgeJudge.believable(readCapped(conn, MAX_CONFIG_BYTES)?.let { EdgeJudge.parse(it, asked) }, asked)
            Timber.tag(TAG).i("EDGE judge asked=%d kept=%s", candidates.size, kept?.size?.toString() ?: "-")
            kept
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun readCapped(conn: HttpURLConnection, max: Int): String? {
        val out = ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val buf = ByteArray(2048)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > max) return null
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
