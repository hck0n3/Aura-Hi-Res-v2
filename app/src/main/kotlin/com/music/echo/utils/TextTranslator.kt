package iad1tya.echo.music.utils

import android.content.Context
import iad1tya.echo.music.lyrics.GoogleKeylessTranslate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Owner 2026-12-03: the artist's bio and the album's notes that exist only in another language are offered translated («Traducido del
 * inglés · Ver original»). The lyrics' keyless Google step ([GoogleKeylessTranslate], rows 192/193) for any text: one request per
 * 4 000-character batch, the same 8 s per request and 30 s in all, only when there is a network. A result is kept in memory and in a
 * small file in the cache folder (by a hash of the text, never the text as key), so a page seen again costs no request. The log
 * carries the outcome, the source and target languages and the length only — never the text (AGENTS rule 4).
 */
object TextTranslator {
    sealed class Result {
        /** [text] in the target language; [sourceLanguage] the one it was in (null: unknown). */
        data class Translated(val text: String, val sourceLanguage: String?) : Result()

        /** The text already is in the target language (or Google gave it back unchanged). */
        data class NotNeeded(val sourceLanguage: String?) : Result()

        /** No answer (offline, blocked, timed out): asked again next time. */
        data object Failed : Result()
    }

    private const val TIMEOUT_MS = 30_000L
    private const val BATCH_MAX_CHARS = 4000
    private const val MEMORY_ENTRIES = 64
    private const val DISK_ENTRIES = 120
    private const val DISK_FILE = "info_translations.txt"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val memory = BoundedLru<String, TranslationEntry>(MEMORY_ENTRIES)
    private val disk = BoundedLru<String, TranslationEntry>(DISK_ENTRIES)
    @Volatile private var diskLoaded = false
    private val diskLock = Any()

    private fun toResult(entry: TranslationEntry): Result =
        entry.translated?.let { Result.Translated(it, entry.sourceLanguage) } ?: Result.NotNeeded(entry.sourceLanguage)

    /** The answer this session already has for [text] in [targetLanguage], without any disk or network access; null when none. */
    fun cached(text: String?, targetLanguage: String): Result? {
        if (text.isNullOrBlank()) return null
        return memory[translationCacheKey(text, targetLanguage)]?.let(::toResult)
    }

    /**
     * [text] in [targetLanguage]. [sourceHint] is the language its source says it is in (null: Google detects it). Off the main thread;
     * never throws (cancellation aside).
     */
    suspend fun translate(context: Context, text: String, targetLanguage: String, sourceHint: String?): Result = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext Result.NotNeeded(sourceHint)
        if (sourceHint != null && InfoLanguage.same(sourceHint, targetLanguage)) return@withContext Result.NotNeeded(sourceHint)
        val key = translationCacheKey(text, targetLanguage)
        memory[key]?.let { return@withContext toResult(it) }
        loadDisk(context)
        disk[key]?.let { memory[key] = it; return@withContext toResult(it) }
        // Review fix (rule 7): an unanswered text is not asked again for [FAILURE_BACKOFF_MS], and the screens that show the same
        // text at once (the artist page and the player's card) share one request.
        if (failures.blocked(key, System.currentTimeMillis())) return@withContext Result.Failed
        val (owner, pending) = synchronized(inFlight) {
            inFlight[key]?.let { false to it } ?: (true to CompletableDeferred<Result>().also { inFlight[key] = it })
        }
        if (!owner) return@withContext pending.await()
        try {
            requestTranslation(context, key, text, targetLanguage, sourceHint).also { pending.complete(it) }
        } catch (e: Throwable) {
            pending.completeExceptionally(e)
            throw e
        } finally {
            synchronized(inFlight) { inFlight.remove(key) }
        }
    }

    private const val FAILURE_BACKOFF_MS = 5 * 60_000L
    private val failures = RecentFailures(FAILURE_BACKOFF_MS)
    private val inFlight = HashMap<String, CompletableDeferred<Result>>()

    private suspend fun requestTranslation(context: Context, key: String, text: String, targetLanguage: String, sourceHint: String?): Result {
        if (!isOnline(context)) return Result.Failed
        val tl = InfoLanguage.base(targetLanguage) ?: return Result.Failed
        // Review fix: the 30 s hold over blocking OkHttp calls through a deadline each request respects (a coroutine timeout cannot
        // stop a call that is already running); a cancelled caller interrupts the thread.
        val deadline = System.nanoTime() + TIMEOUT_MS * 1_000_000
        val entry = runInterruptible { google(text, tl, sourceHint, targetLanguage, deadline) }
        if (entry == null) {
            failures.record(key, System.currentTimeMillis())
            Timber.tag("InfoTranslate").i("INFO_TRANSLATE failed chars=%d source=%s target=%s", text.length, sourceHint ?: "auto", tl)
            return Result.Failed
        }
        Timber.tag("InfoTranslate").i(
            "INFO_TRANSLATE %s chars=%d source=%s target=%s",
            if (entry.translated == null) "not-needed" else "translated",
            text.length,
            entry.sourceLanguage ?: "unknown",
            tl,
        )
        memory[key] = entry
        disk[key] = entry
        saveDisk(context)
        return toResult(entry)
    }

    private fun google(text: String, tl: String, hint: String?, target: String, deadlineNanos: Long): TranslationEntry? {
        val plan = TranslationText.plan(text, BATCH_MAX_CHARS)
        if (plan.pieces.isEmpty()) return TranslationEntry(null, hint)
        val translated = ArrayList<String>(plan.pieces.size)
        var detected: String? = null
        for (batch in TranslationText.batches(plan.pieces, BATCH_MAX_CHARS)) {
            if (System.nanoTime() >= deadlineNanos) return null
            val answer = GoogleKeylessTranslate.batch(batch.joinToString("\n"), tl, client, deadlineNanos) ?: return null
            if (detected == null) detected = answer.detectedLanguage
            val lines = answer.segments.flatMap { it.split('\n') }.map { it.trimEnd() }
            // A batch whose line count does not match is never shifted onto the wrong paragraphs.
            if (lines.size != batch.size) return null
            translated.addAll(lines)
        }
        val rebuilt = TranslationText.rebuild(plan, translated) ?: return null
        return TranslationDecision.decide(text, rebuilt, detected, hint, target)
    }

    private fun loadDisk(context: Context) {
        if (diskLoaded) return
        synchronized(diskLock) {
            if (diskLoaded) return
            runCatching {
                val file = File(context.cacheDir, DISK_FILE)
                if (file.isFile) TranslationCacheCodec.decode(file.readText()).forEach { (key, entry) -> disk[key] = entry }
            }
            diskLoaded = true
        }
    }

    private fun saveDisk(context: Context) {
        synchronized(diskLock) {
            // Review fix: written whole to a temporary file and renamed over the old one, so a killed process never leaves half a file.
            runCatching {
                val temp = File(context.cacheDir, "$DISK_FILE.tmp")
                temp.writeText(TranslationCacheCodec.encode(disk.entries()))
                if (!temp.renameTo(File(context.cacheDir, DISK_FILE))) temp.delete()
            }
        }
    }

    /** The lyrics' connectivity pre-check: no network, no request. */
    private fun isOnline(context: Context): Boolean = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        cm?.activeNetwork != null
    } catch (_: Exception) {
        true
    }
}
