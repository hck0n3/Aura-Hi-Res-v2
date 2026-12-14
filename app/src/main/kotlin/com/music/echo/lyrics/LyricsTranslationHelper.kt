

package iad1tya.echo.music.lyrics

import android.content.Context
import iad1tya.echo.music.api.DeepLService
import iad1tya.echo.music.api.MistralService
import iad1tya.echo.music.api.OpenRouterService
import iad1tya.echo.music.api.OpenRouterStreamingService
import iad1tya.echo.music.constants.LanguageCodeToName
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.LyricsEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Row 561 — how complete an answer is against the lines the lyric has: only COMPLETE is cached and saved; PARTIAL_USABLE (≥ 90 %) is shown once. */
internal enum class TranslationFit { COMPLETE, PARTIAL_USABLE, TOO_SHORT }

internal fun translationFit(got: Int, expected: Int): TranslationFit = when {
    got >= expected -> TranslationFit.COMPLETE
    got * 10 >= expected * 9 -> TranslationFit.PARTIAL_USABLE
    else -> TranslationFit.TOO_SHORT
}

/**
 * Parser for the dict-chrome-ex response shapes (both verified live 2026-08-29):
 *   ["line1\nline2"]                  — plain single-string array (sl known)
 *   [["line1\nline2","en"]]           — auto-detect pair (sl=auto)
 *   ["segment1", "segment2", ...]      — one entry per DETECTED SENTENCE (happens with mixed
 *                                        punctuation: each array slot covers part of the batch)
 * Internal for the JVM spec mirror (GoogleTranslatedAlignmentTest); production only calls it
 * from [LyricsTranslationHelper].
 */
internal fun parseGoogleTResponse(body: String): List<String>? = try {
    val arr = org.json.JSONArray(body)
    val text = buildString {
        for (i in 0 until arr.length()) {
            when (val slot = arr.opt(i)) {
                is String -> append(slot)
                is org.json.JSONArray -> append(slot.optString(0))
                else -> return null
            }
        }
    }
    if (text.isBlank()) null else text.split("\n").map { it.trimEnd() }
} catch (_: Exception) {
    null
}

/**
 * Parser for the gtx `single` response: [[[ "seg", "orig", ... ], ...], ..., "src", ...].
 * Segments concatenate; trailing "\n" markers inside segments keep line boundaries.
 * Internal for the JVM spec mirror (GoogleTranslatedAlignmentTest).
 */
internal fun parseGtxSingleResponse(body: String): List<String>? = try {
    val root = org.json.JSONArray(body)
    val segments = root.optJSONArray(0) ?: return null
    val sb = StringBuilder()
    for (i in 0 until segments.length()) {
        val seg = segments.optJSONArray(i) ?: continue
        sb.append(seg.optString(0))
    }
    if (sb.isBlank()) null else sb.toString().split("\n").map { it.trimEnd() }
} catch (_: Exception) {
    null
}

object LyricsTranslationHelper {
    private val _status = MutableStateFlow<TranslationStatus>(TranslationStatus.Idle)
    val status: StateFlow<TranslationStatus> = _status.asStateFlow()

    // REMOVED 2026-08-29 (follow-up to registry #192): the Pollinations last-resort step. Probed
    // live the same evening the rebuilt chain shipped: HTTP 402 "Payment Required" — the legacy
    // anonymous text API is dead for good. Keeping it was a guaranteed wasted round-trip on every
    // all-steps-fail translation (and three retries of it via the shared translate client), the
    // exact #42 anti-pattern: an endpoint nobody probed, quietly burning the error budget. The
    // keyless chain is Google → SimpMusic → Aura Worker, each probed live from this network.

    // FREE, reliable, keyless lyric translation — GOOGLE FIRST (owner directive 2026-08-29:
    // "quiero que las traducciones estén basadas en google translate"). The 2026-08-29 morning
    // probe found the classic gtx GET bot-blocked (Sorry HTML / 429 for both browser and okhttp
    // UAs) and Pollinations' legacy text API deprecated — the evening re-probe found TWO live
    // keyless Google paths (see GOOGLE_T_ENDPOINT_HOSTS / GOOGLE_GTX_POST_URL). Chain:
    //   1. Google Translate (dict-chrome-ex GET × 3 hosts, UA retry → gtx POST) — standard modes only.
    //   2. SimpMusic community translated API (api-lyrics.simpmusic.org/v1/translated/…) —
    //      keyless, human-made translations, but partial coverage (404 = nobody translated it yet).
    //   3. The owner's Aura Worker /ai (Llama 3.3 70B) — verified live, handles ALL modes
    //      including Romanized/Transcribed.
    private const val SIMPMUSIC_TRANSLATED_URL = "https://api-lyrics.simpmusic.org/v1/translated"
    private const val AURA_WORKER_AI_URL = "https://round-math-d64e.toberto4000.workers.dev/ai"
    private const val AURA_WORKER_AI_MODEL = "@cf/meta/llama-3.3-70b-instruct-fp8-fast"

    // The keyless Google request itself (endpoints, UA retry, gtx POST) lives in
    // [GoogleKeylessTranslate], shared with the artist and album information translation.
    // Keep each request well under URL/payload ceilings: a full lyric is ~1-3 KB, but batching by
    // lines bounds the worst case. 4000 chars matches MorpheApp's MAXIMUM_BATCH_CHARACTERS.
    private const val GOOGLE_BATCH_MAX_CHARS = 4000

    /**
     * Keyless step 1 (owner directive 2026-08-29: Google Translate is the primary translator).
     * Line-aligned machine translation via Google's keyless endpoints, both verified live:
     * first the dict-chrome-ex `translate_a/t` (GET, preserves "\n" so a whole lyric translates in
     * ONE request per batch), then the gtx `translate_a/single` via POST (the MorpheApp pattern
     * that passes per-IP GET blocks). Batches are built by whole lines up to
     * [GOOGLE_BATCH_MAX_CHARS]; results are re-joined 1:1 with the input line count — a batch
     * whose translated line count does not match is rejected (never a shifted mis-alignment).
     * Returns null on any failure so the chain can fall through; logs carry NO user data.
     */
    private fun googleTranslatedLines(
        nonEmptyLines: List<String>,
        targetLang: String,
    ): List<String>? {
        if (nonEmptyLines.isEmpty()) return null
        val tl = targetLang.substringBefore('-').lowercase()
        if (tl.isBlank()) return null
        val batches = buildList {
            var current = StringBuilder()
            var currentLines = 0
            for (line in nonEmptyLines) {
                if (currentLines > 0 && current.length + line.length + 1 > GOOGLE_BATCH_MAX_CHARS) {
                    add(current.toString())
                    current = StringBuilder()
                    currentLines = 0
                }
                if (currentLines > 0) current.append('\n')
                current.append(line)
                currentLines++
            }
            if (currentLines > 0) add(current.toString())
        }
        val translated = mutableListOf<String>()
        for (batch in batches) {
            val one = googleTranslateBatch(batch, tl) ?: return null
            // Merge multi-line batches: lines arriving inside segments stay line-aligned.
            val pieces = one.map { seg -> seg.split('\n') }
            translated.addAll(pieces.flatten().map { it.trimEnd() })
        }
        return if (translated.size == nonEmptyLines.size && translated.any { it.isNotBlank() }) {
            translated
        } else {
            null
        }
    }

    /**
     * One Google request for one batch, trying both endpoint shapes in order. Returns the
     * translated segments (one per input line) or null. Parsers are the top-level internal
     * functions above (shared with the JVM spec test).
     */
    private fun googleTranslateBatch(batch: String, tl: String): List<String>? =
        GoogleKeylessTranslate.batch(batch, tl, googleTranslateClient)?.segments

    /**
     * Keyless step 2: the SimpMusic community translated-lyrics cache. A 200 with data is a
     * human-made translation for THIS videoId+language; a 404 is a clean miss (nobody translated it
     * yet) and any other outcome is treated as a miss — this step can only help, never block.
     * Returns the plain translated lines (one per non-empty input line) or null.
     */
    private fun simpmusicTranslatedLines(
        songId: String,
        nonEmptyCount: Int,
        targetLang: String,
    ): List<String>? = try {
        if (songId.isBlank()) return null
        val tl = targetLang.substringBefore('-').lowercase()
        if (tl.isBlank()) return null
        val request = Request.Builder()
            .url("$SIMPMUSIC_TRANSLATED_URL/$songId/$tl")
            .header("User-Agent", "okhttp/5.4.0")
            .get()
            .build()
        googleTranslateClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val data = JSONObject(body).optJSONArray("data") ?: return null
            val lyric = data.optJSONObject(0)?.optString("translatedLyric")?.takeIf { it.isNotBlank() }
                ?: data.optJSONObject(0)?.optString("lyrics")?.takeIf { it.isNotBlank() }
                ?: return null
            val lines = lyric.split("\n").map { it.trim() }
            // Accept only a shape we can align 1:1 with the requested non-empty lines: synced
            // translations carry timestamps ([00:12.34] text) which we strip before counting. An
            // empty/blank payload (split yields [""]) must never be accepted as a translation.
            val clean = lines.map { l -> l.replace("""^\[\d{2}:\d{2}\.\d{2}\]\s*""".toRegex(), "") }
            if (clean.size == nonEmptyCount && clean.any { it.isNotBlank() }) clean else null
        }
    } catch (e: Exception) {
        Timber.w(e, "SimpMusic translated-lyrics lookup failed")
        null
    }

    // Overall budget for the whole keyless path so the UI can never hang on "Translating" forever.
    // 30 s is generous for the live-verified latencies (Google GET ~0.3-0.7 s; Worker ~1-2 s), and
    // still bounded if an endpoint stalls. Each step below now has timeouts that add up UNDER this
    // budget instead of theoretically exceeding it (the old config could spend 6×10 s in the
    // Google step alone: 3 hosts × 10 s connect + 10 s read, then SimpMusic and the Worker on the
    // same oversized client — the withTimeoutOrNull saved the UI, but every step after a stall
    // arrived already cancelled, i.e. wasted).
    private const val KEYLESS_TRANSLATE_TIMEOUT_MS = 30_000L

    // Fast client for the keyless Google/SimpMusic lookups: the live probes answer in well under
    // a second; anything slower than this is a stall, not a slow translation, and the next host /
    // step should get its turn inside the 30 s budget. 8 s keeps a batch-heavy worst case (a 4-batch
    // lyric at the cap) comfortably inside the budget even if one batch has to retry.
    private val googleTranslateClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }



    private val _hasActiveTranslations = MutableStateFlow(false)
    val hasActiveTranslations: StateFlow<Boolean> = _hasActiveTranslations.asStateFlow()

    private val _manualTrigger = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val manualTrigger: SharedFlow<Unit> = _manualTrigger.asSharedFlow()

    private val _clearTranslationsTrigger = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val clearTranslationsTrigger: SharedFlow<Unit> = _clearTranslationsTrigger.asSharedFlow()

    private val _translationSaved = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val translationSaved: SharedFlow<Unit> = _translationSaved.asSharedFlow()

    private var translationJob: Job? = null

    /**
     * Row 1196 (review 2): which translation is the current one ([translateLyrics] bumps it), the song it is for and the scope
     * it runs in. A job only clears these, or the status, while it is still the current one.
     */
    @Volatile
    private var translationGeneration = 0
    @Volatile
    private var inFlightSongId: String? = null
    @Volatile
    private var translationJobScope: CoroutineScope? = null

    /**
     * Review 3: guards [translationGeneration], [inFlightSongId], [translationJobScope] and the status a job writes when it ends.
     * [translateLyrics] (main thread) takes the new generation, its fields and «Translating» under it BEFORE cancelling the old
     * job, and a job's `finally` (IO thread) checks and clears under it — so an old job can never clear the new one's.
     */
    private val jobLock = Any()

    /**
     * Review 3 (row 1196): the lines of the translation running or last finished, for one song, by lyric line index. A lyrics
     * view of that song that did not start it (it found it already running, `isTranslating`) reads its lines from here, also
     * a 90-99 % answer that is shown but never saved to the database.
     */
    class LiveTranslation(
        val songId: String,
        val lineCount: Int,
        val targetLanguage: String,
        val mode: String,
        val lines: Map<Int, String>,
    )

    private val _liveTranslation = MutableStateFlow<LiveTranslation?>(null)
    val liveTranslation: StateFlow<LiveTranslation?> = _liveTranslation.asStateFlow()

    /** Publishes [lines] (line index → text) of the job [generation] for [songId], unless a newer job took over. */
    private fun publishLines(
        generation: Int,
        songId: String,
        lineCount: Int,
        targetLanguage: String,
        mode: String,
        lines: List<Pair<Int, String>>,
    ) {
        if (songId.isEmpty() || lines.isEmpty()) return
        synchronized(jobLock) {
            if (translationGeneration != generation) return
            val current = _liveTranslation.value
            val base = if (current != null && current.songId == songId && current.lineCount == lineCount) current.lines else emptyMap()
            _liveTranslation.value = LiveTranslation(songId, lineCount, targetLanguage, mode, base + lines)
        }
    }
    @Volatile
    private var isCompositionActive = true


    private val translationCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    private fun getCacheKey(lyricsText: String, mode: String, language: String): String =
        "${lyricsText.hashCode()}_${mode}_$language"

    
    private fun tryParsePartialTranslation(content: String, expectedCount: Int): List<String> {
        val startIdx = content.indexOf('[')
        if (startIdx == -1) return emptyList()

        val result = mutableListOf<String>()
        var pos = startIdx + 1
        var inString = false
        var escaping = false
        val currentString = StringBuilder()

        while (pos < content.length && result.size < expectedCount) {
            val char = content[pos]

            when {
                escaping -> {
                    currentString.append(char)
                    escaping = false
                }
                char == '\\' && inString -> {
                    currentString.append(char)
                    escaping = true
                }
                char == '"' -> {
                    if (inString) {
                        result.add(currentString.toString())
                        currentString.clear()
                        inString = false
                    } else {
                        inString = true
                    }
                }
                inString -> {
                    currentString.append(char)
                }
                char == ']' -> {
                    break
                }
            }
            pos++
        }

        return result
    }

    fun getCachedTranslations(lyrics: List<LyricsEntry>, mode: String, language: String): List<String>? {
        val lyricsText = lyrics.filter { it.text.isNotBlank() }.joinToString("\n") { it.text }
        val key = getCacheKey(lyricsText, mode, language)
        return translationCache[key]
    }

    fun applyCachedTranslations(lyrics: List<LyricsEntry>, mode: String, language: String): Boolean {
        val cached = getCachedTranslations(lyrics, mode, language) ?: return false
        val nonEmptyEntries = lyrics.mapIndexedNotNull { index, entry ->
            if (entry.text.isNotBlank()) index to entry else null
        }

        if (cached.size >= nonEmptyEntries.size) {
            nonEmptyEntries.forEachIndexed { idx, (originalIndex, _) ->
                lyrics[originalIndex].translatedTextFlow.value = cached[idx]
            }
            return true
        }
        return false
    }

    fun triggerManualTranslation() {
        _manualTrigger.tryEmit(Unit)
    }

    fun triggerClearTranslations() {
        _hasActiveTranslations.value = false
        _liveTranslation.value = null
        _clearTranslationsTrigger.tryEmit(Unit)
    }

    fun hasTranslations(lyricsEntity: LyricsEntity?): Boolean = !lyricsEntity?.translatedLyrics.isNullOrBlank()

    fun clearTranslations(lyricsEntity: LyricsEntity): LyricsEntity =
        lyricsEntity.copy(
            translatedLyrics = "",
            translationLanguage = "",
            translationMode = "",
        )

    fun resetStatus() {
        _status.value = TranslationStatus.Idle
    }

    fun clearCache() {
        translationCache.clear()
    }

    fun setCompositionActive(active: Boolean) {
        isCompositionActive = active
    }

    fun cancelTranslation() {
        isCompositionActive = false
        translationJob?.cancel()
        translationJob = null
        _status.value = TranslationStatus.Idle
    }

    /**
     * Row 1196 (review 2): a translation for [songId] is running now, whichever lyrics view started it — another view opening
     * on the same song (the card → full screen → card) waits for it instead of starting it again.
     */
    fun isTranslating(songId: String?): Boolean =
        songId != null && inFlightSongId == songId && translationJob?.isActive == true

    /**
     * Row 1196 (review 2): a lyrics view composed in [viewScope] is leaving. It stops the translation only if it started it (or
     * none is running): one the player's lyrics card started runs in the player's scope and is left to land in the database.
     */
    fun leaveView(viewScope: CoroutineScope) {
        if (translationJob?.isActive == true && translationJobScope !== viewScope) return
        cancelTranslation()
    }

    /**
     * Row 1196 (review 2): the song changed. A translation still running for another song is stopped, so its result can never
     * mark the new song as translated (the «traducida» pill, `hasActiveTranslations`).
     */
    fun cancelForOtherSong(songId: String?) {
        val running = inFlightSongId ?: return
        if (running != songId && translationJob?.isActive == true) {
            translationJob?.cancel()
            translationJob = null
            _status.value = TranslationStatus.Idle
        }
    }

    
    fun loadTranslationsFromDatabase(
        lyrics: List<LyricsEntry>,
        lyricsEntity: LyricsEntity?,
        targetLanguage: String,
        mode: String,
    ) {
        
        lyrics.forEach { it.translatedTextFlow.value = null }

        
        if (lyricsEntity?.translatedLyrics.isNullOrBlank()) {
            _hasActiveTranslations.value = false
            return
        }
        if (lyricsEntity.translationLanguage != targetLanguage) {
            _hasActiveTranslations.value = false
            return
        }
        if (lyricsEntity.translationMode != mode) {
            _hasActiveTranslations.value = false
            return
        }

        val translatedLines = lyricsEntity.translatedLyrics.lines()
        val nonEmptyEntries = lyrics.mapIndexedNotNull { index, entry ->
            if (entry.text.isNotBlank()) index to entry else null
        }
        // Row 561: a translation saved by an older build may be SHORT (it was stored even when the model returned fewer lines). It is
        // not used: the lines stay untranslated and the next translation replaces it, instead of showing a half-translated song for ever.
        if (translatedLines.size < nonEmptyEntries.size) {
            Timber.tag("LyricsTranslate").i("LYRICS_TRANSLATE saved translation is short (%d/%d) — ignored", translatedLines.size, nonEmptyEntries.size)
            _hasActiveTranslations.value = false
            return
        }

        nonEmptyEntries.forEachIndexed { idx, (originalIndex, _) ->
            if (idx < translatedLines.size) {
                lyrics[originalIndex].translatedTextFlow.value = translatedLines[idx]
            }
        }

        
        
        
        val lyricsText = lyrics.filter { it.text.isNotBlank() }.joinToString("\n") { it.text }
        val cacheKey = getCacheKey(lyricsText, mode, targetLanguage)
        translationCache[cacheKey] = translatedLines
        _hasActiveTranslations.value = true
    }

    fun translateLyrics(
        lyrics: List<LyricsEntry>,
        targetLanguage: String,
        apiKey: String,
        baseUrl: String,
        model: String,
        mode: String,
        scope: CoroutineScope,
        context: Context,
        provider: String = "OpenRouter",
        deeplApiKey: String = "",
        deeplFormality: String = "default",
        useStreaming: Boolean = true,
        songId: String = "",
        database: MusicDatabase? = null,
        keyless: Boolean = false,
    ) {
        // Review 3: the new job's generation, fields and status first, THEN the old job is cancelled — its `finally` then sees
        // a newer generation and leaves them alone, whichever thread it ends on.
        val (generation, previous) = synchronized(jobLock) {
            val next = ++translationGeneration
            inFlightSongId = songId.ifEmpty { null }
            translationJobScope = scope
            _status.value = TranslationStatus.Translating
            _liveTranslation.value = null
            next to translationJob
        }
        previous?.cancel()

        
        lyrics.forEach { it.translatedTextFlow.value = null }

        translationJob = scope.launch(Dispatchers.IO) {
            try {
                
                val effectiveApiKey = if (provider == "DeepL") deeplApiKey else apiKey
                // keyless = FREE built-in AI (no user key needed): skip the "key required" abort and
                // route through the keyless endpoint/model cascade below. DeepL never runs keyless.
                if (!keyless && effectiveApiKey.isBlank()) {
                    _status.value = TranslationStatus.Error(context.getString(iad1tya.echo.music.R.string.ai_error_api_key_required))
                    return@launch
                }

                if (lyrics.isEmpty()) {
                    _status.value = TranslationStatus.Error(context.getString(iad1tya.echo.music.R.string.ai_error_no_lyrics))
                    return@launch
                }

                
                val nonEmptyEntries = lyrics.mapIndexedNotNull { index, entry ->
                    if (entry.text.isNotBlank()) index to entry else null
                }

                if (nonEmptyEntries.isEmpty()) {
                    _status.value = TranslationStatus.Error(context.getString(iad1tya.echo.music.R.string.ai_error_lyrics_empty))
                    return@launch
                }

                
                val fullText = nonEmptyEntries.joinToString("\n") { it.second.text }

                
                val cacheKey = getCacheKey(fullText, mode, targetLanguage)
                val cachedTranslations = translationCache[cacheKey]
                if (cachedTranslations != null && cachedTranslations.size >= nonEmptyEntries.size) {
                    
                    nonEmptyEntries.forEachIndexed { idx, (originalIndex, _) ->
                        if (idx < cachedTranslations.size) {
                            lyrics[originalIndex].translatedTextFlow.value = cachedTranslations[idx]
                        }
                    }
                    publishLines(
                        generation, songId, lyrics.size, targetLanguage, mode,
                        nonEmptyEntries.mapIndexedNotNull { idx, (originalIndex, _) -> cachedTranslations.getOrNull(idx)?.let { originalIndex to it } },
                    )
                    _hasActiveTranslations.value = true
                    _status.value = TranslationStatus.Success

                    
                    
                    if (songId.isNotBlank() && database != null) {
                        try {
                            val currentLyrics = database.lyrics(songId).first()
                            if (currentLyrics != null && currentLyrics.translatedLyrics.isNullOrBlank()) {
                                database.query {
                                    upsert(
                                        currentLyrics.copy(
                                            translatedLyrics = cachedTranslations.joinToString("\n"),
                                            translationLanguage = targetLanguage,
                                            translationMode = mode,
                                        ),
                                    )
                                }
                                _translationSaved.tryEmit(Unit)
                            }
                        } catch (e: Exception) {
                            Timber.e(e, "Failed to persist cached translations to database")
                        }
                    }

                    delay(3000)
                    if (_status.value is TranslationStatus.Success) {
                        _status.value = TranslationStatus.Idle
                    }
                    return@launch
                }

                
                if (targetLanguage.isBlank()) {
                    _status.value = TranslationStatus.Error(context.getString(iad1tya.echo.music.R.string.ai_error_language_required))
                    return@launch
                }

                
                val fullLanguageName = LanguageCodeToName[targetLanguage]
                    ?: try {
                        Locale.forLanguageTag(targetLanguage).displayLanguage.takeIf { it.isNotBlank() && it != targetLanguage }
                    } catch (e: Exception) { null }
                    ?: targetLanguage

                val result = if (provider == "DeepL") {
                    Timber.d("Using DeepL for translation")
                    DeepLService.translate(
                        text = fullText,
                        targetLanguage = targetLanguage,
                        apiKey = deeplApiKey,
                        formality = deeplFormality,
                    )
                } else if (provider == "Mistral") {
                    Timber.d("Using Mistral for translation")
                    MistralService.translate(
                        text = fullText,
                        targetLanguage = fullLanguageName,
                        apiKey = apiKey,
                        model = model,
                        mode = mode,
                    )
                } else if (keyless) {
                    // FREE keyless path (owner directive 2026-08-29: GOOGLE FIRST). Verified live:
                    //   1. Google Translate — dict-chrome-ex GET (3 hosts, UA retry) then gtx POST;
                    //      standard modes only (Romanized/Transcribed cannot machine-translate).
                    //   2. SimpMusic community translated API (human translations, standard modes).
                    //   3. Aura Worker (Llama 3.3) — handles every mode.
                    // Pollinations was step 4 until the same-day re-probe returned 402 Payment
                    // Required (removed — a guaranteed dead round-trip, see #42).
                    Timber.d("Using FREE keyless translation (Google → SimpMusic → Aura Worker)")
                    val standardTranslate = mode != "Romanized" && mode != "Transcribed"
                    // Offline shows a CLEAR reason instead of burning three timeouts on a network
                    // that cannot answer. Radio/captive-portal "connected" cases still run the
                    // chain — the per-step timeouts bound them.
                    if (!isOnline(context)) {
                        Result.failure(Exception(context.getString(iad1tya.echo.music.R.string.error_no_internet)))
                    } else withTimeoutOrNull(KEYLESS_TRANSLATE_TIMEOUT_MS) {
                        var freeResult: Result<List<String>> =
                            Result.failure(Exception("No free translation available"))

                        // 1) Google Translate (owner directive: the primary). One batched,
                        // line-aligned request; falls through on any failure.
                        if (standardTranslate) {
                            val google = googleTranslatedLines(
                                nonEmptyLines = nonEmptyEntries.map { it.second.text },
                                targetLang = targetLanguage,
                            )
                            if (google != null) {
                                Timber.d("Google Translate returned ${google.size} lines")
                                freeResult = Result.success(google)
                            }
                        }

                        // 2) SimpMusic community cache (no key, human translations, standard modes only).
                        if (freeResult.isFailure && standardTranslate) {
                            val community = simpmusicTranslatedLines(
                                songId = songId,
                                nonEmptyCount = nonEmptyEntries.size,
                                targetLang = targetLanguage,
                            )
                            if (community != null) {
                                Timber.d("SimpMusic translated API returned ${community.size} lines")
                                freeResult = Result.success(community)
                            }
                        }

                        // 3) Aura Worker (owner-hosted keyless LLM relay). Works for every mode.
                        if (freeResult.isFailure) {
                            Timber.d("Falling back to Aura Worker translation")
                            freeResult = OpenRouterService.translate(
                                text = fullText,
                                targetLanguage = fullLanguageName,
                                apiKey = "",
                                baseUrl = AURA_WORKER_AI_URL,
                                model = AURA_WORKER_AI_MODEL,
                                mode = mode,
                            )
                        }
                        // Every keyless step failed. The user-facing banner gets the clean,
                        // translated "translation failed" message — the raw cause ("Max retries
                        // exceeded", HTTP dumps) is developer noise shown in the user's face and
                        // sometimes leaks English into a Spanish UI; the cause goes to the log
                        // only (it carries no user data — statuses and retry counters).
                        if (freeResult.isFailure) {
                            Timber.w(
                                freeResult.exceptionOrNull(),
                                "Keyless translation chain failed at every step (Google, SimpMusic, Aura Worker)",
                            )
                            Result.failure(
                                Exception(context.getString(iad1tya.echo.music.R.string.ai_error_translation_failed)),
                            )
                        } else {
                            freeResult
                        }
                    } ?: Result.failure(
                        Exception(context.getString(iad1tya.echo.music.R.string.ai_error_translation_failed)),
                    )
                } else if (useStreaming && provider != "Custom") {
                    Timber.d("Using streaming for translation with provider: $provider")
                    var translatedLines: List<String>? = null
                    var hasError = false
                    var errorMessage = ""
                    val contentAccumulator = StringBuilder()

                    OpenRouterStreamingService.streamTranslation(
                        text = fullText,
                        targetLanguage = fullLanguageName,
                        apiKey = apiKey,
                        baseUrl = baseUrl,
                        model = model,
                        mode = mode,
                    ).collect { chunk ->
                        Timber.v("Received streaming chunk: $chunk")
                        when (chunk) {
                            is OpenRouterStreamingService.StreamChunk.Content -> {
                                contentAccumulator.append(chunk.text)

                                val partialContent = contentAccumulator.toString()
                                val partialResult = tryParsePartialTranslation(partialContent, nonEmptyEntries.size)
                                if (partialResult.isNotEmpty()) {
                                    partialResult.forEachIndexed { idx, translation ->
                                        if (idx < nonEmptyEntries.size && translation.isNotBlank()) {
                                            val originalIndex = nonEmptyEntries[idx].first
                                            lyrics[originalIndex].translatedTextFlow.value = translation
                                        }
                                    }
                                    publishLines(
                                        generation, songId, lyrics.size, targetLanguage, mode,
                                        partialResult.mapIndexedNotNull { idx, translation ->
                                            if (idx < nonEmptyEntries.size && translation.isNotBlank()) nonEmptyEntries[idx].first to translation else null
                                        },
                                    )
                                    _status.value = TranslationStatus.Translating
                                }
                            }
                            is OpenRouterStreamingService.StreamChunk.Complete -> {
                                Timber.d("Streaming complete with ${chunk.translatedLines.size} lines")
                                translatedLines = chunk.translatedLines
                            }
                            is OpenRouterStreamingService.StreamChunk.Error -> {
                                Timber.e("Streaming error: ${chunk.message}")
                                hasError = true
                                errorMessage = chunk.message
                            }
                        }
                    }

                    Timber.d("Streaming collection complete. hasError=$hasError, translatedLines=${translatedLines?.size}")
                    if (hasError) {
                        Result.failure(Exception(errorMessage))
                    } else if (translatedLines != null) {
                        Result.success(translatedLines)
                    } else {
                        Result.failure(Exception("No translation received"))
                    }
                } else {
                    Timber.d("Using non-streaming for translation")
                    OpenRouterService.translate(
                        text = fullText,
                        targetLanguage = fullLanguageName,
                        apiKey = apiKey,
                        baseUrl = baseUrl,
                        model = model,
                        mode = mode,
                    )
                }

                result.onSuccess { translatedLines ->
                    // Row 561 (owner 2026-10-31: «a veces las traducciones fallan… no sale ningún mensaje, solo no las traduce»). Three silent
                    // paths, closed here: (1) a SHORT answer (the Aura Worker's model may return fewer lines than the lyric has) was
                    // cached and saved as if complete, so the missing lines stayed untranslated for ever and were never retried;
                    // (2) an answer that arrived while the lyrics view was not active was thrown away without a word; (3) nothing
                    // said which step answered. Now: only a COMPLETE answer is cached and saved; one that is at least 90 % complete is
                    // shown (not saved, so the next open tries again); a shorter one is an error the user can see.
                    val expectedCount = nonEmptyEntries.size
                    val fit = translationFit(translatedLines.size, expectedCount)
                    val complete = fit == TranslationFit.COMPLETE
                    val usable = fit != TranslationFit.TOO_SHORT
                    Timber.tag("LyricsTranslate").i(
                        "LYRICS_TRANSLATE lines=%d/%d complete=%b viewActive=%b provider=%s",
                        translatedLines.size, expectedCount, complete, isCompositionActive, provider,
                    )

                    if (complete) {
                        val cacheKey2 = getCacheKey(fullText, mode, targetLanguage)
                        translationCache[cacheKey2] = translatedLines

                        if (songId.isNotBlank() && database != null) {
                            scope.launch(Dispatchers.IO) {
                                try {
                                    val currentLyrics = database.lyrics(songId).first()
                                    if (currentLyrics != null) {
                                        database.query {
                                            upsert(
                                                currentLyrics.copy(
                                                    translatedLyrics = translatedLines.joinToString("\n"),
                                                    translationLanguage = targetLanguage,
                                                    translationMode = mode,
                                                ),
                                            )
                                        }

                                        _translationSaved.tryEmit(Unit)
                                    }
                                } catch (e: Exception) {
                                    timber.log.Timber.e(e, "Failed to save translated lyrics to database")
                                }
                            }
                        }
                    }

                    // The view went away while the answer was on its way: it is saved above (when complete) and is picked up when the
                    // lyrics open again; there is no screen to update now.
                    if (!isCompositionActive) {
                        return@onSuccess
                    }

                    if (usable) {
                        nonEmptyEntries.forEachIndexed { idx, (originalIndex, _) ->
                            if (idx < translatedLines.size) {
                                lyrics[originalIndex].translatedTextFlow.value = translatedLines[idx]
                            }
                        }
                        publishLines(
                            generation, songId, lyrics.size, targetLanguage, mode,
                            nonEmptyEntries.mapIndexedNotNull { idx, (originalIndex, _) -> translatedLines.getOrNull(idx)?.let { originalIndex to it } },
                        )
                        _hasActiveTranslations.value = true
                        _status.value = TranslationStatus.Success
                    } else {
                        _status.value = TranslationStatus.Error(context.getString(iad1tya.echo.music.R.string.ai_error_translation_failed))
                    }

                    delay(3000)
                    if (_status.value is TranslationStatus.Success) {
                        _status.value = TranslationStatus.Idle
                    }
                }.onFailure { error ->
                    // A cancellation is not a failure to show (row 1196, review 2): the `finally` below settles the status.
                    if (!isCompositionActive || error is kotlinx.coroutines.CancellationException) {
                        return@onFailure
                    }

                    val errorMessage = error.message ?: context.getString(iad1tya.echo.music.R.string.ai_error_unknown)
                    _status.value = TranslationStatus.Error(errorMessage)
                }
            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException && isCompositionActive) {
                    val errorMessage = e.message ?: context.getString(iad1tya.echo.music.R.string.ai_error_translation_failed)
                    _status.value = TranslationStatus.Error(errorMessage)
                }
            } finally {
                // Row 1196 (review 2): however this job ends — cancelled with the view or the song included — it never leaves
                // «Traduciendo…» behind (a cancellation writes no status above), unless a newer translation took over.
                synchronized(jobLock) {
                    if (translationGeneration == generation) {
                        inFlightSongId = null
                        translationJobScope = null
                        if (_status.value is TranslationStatus.Translating) _status.value = TranslationStatus.Idle
                    }
                }
            }
        }
    }

    /**
     * Cheap connectivity pre-check for the keyless chain (the same ConnectivityManager idiom as
     * GenreCache). Read-only, no callback, no per-frame polling — runs once per translation.
     */
    private fun isOnline(context: Context): Boolean = try {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager
        cm?.activeNetwork != null
    } catch (_: Exception) {
        // Never let a pre-check block translation: on any failure assume online and let the
        // chain's own timeouts handle it.
        true
    }

    sealed class TranslationStatus {
        data object Idle : TranslationStatus()
        data object Translating : TranslationStatus()
        data object Success : TranslationStatus()
        data class Error(val message: String) : TranslationStatus()
    }
}
