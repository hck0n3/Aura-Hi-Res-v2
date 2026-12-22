package iad1tya.echo.music.lyrics

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber

/**
 * The language Google detected in a dict-chrome-ex `translate_a/t` answer asked with `sl=auto`: the second slot of its
 * `[["text","lang"]]` pair shape. Null for the plain shape or anything else. Pure, for the JVM test.
 */
internal fun parseGoogleTDetectedLanguage(body: String): String? = try {
    (org.json.JSONArray(body).opt(0) as? org.json.JSONArray)?.optString(1)?.trim()?.takeIf { it.isNotEmpty() }
} catch (_: Exception) {
    null
}

/** The language Google detected in a gtx `translate_a/single` answer (`[[segments], null, "en", …]`); null otherwise. */
internal fun parseGtxDetectedLanguage(body: String): String? = try {
    (org.json.JSONArray(body).opt(2) as? String)?.trim()?.takeIf { it.isNotEmpty() }
} catch (_: Exception) {
    null
}

/**
 * Google's keyless translation, one request per batch: the step of the lyrics' keyless chain (rows 192/193), moved here unchanged so
 * the artist and album information can use it too ([iad1tya.echo.music.utils.TextTranslator]). [batch] answers the translated
 * segments as the lyrics have always read them and, besides, the language Google detected.
 */
internal object GoogleKeylessTranslate {
    // GOOGLE TRANSLATE, keyless, verified live 2026-08-29 (owner directive: "quiero que las
    // traducciones estén basadas en google translate"). The classic gtx GET is bot-blocked per-IP
    // (Sorry HTML / 429 — the reason translation "never translated" on the owner's carrier IP),
    // but TWO Google paths are alive and verified with 200 JSON from THIS network:
    //   · clients5.google.com/translate_a/t?client=dict-chrome-ex — the Chrome Google Dictionary
    //     extension endpoint. GET (POST for a long text), no key, no special UA, preserves "\n" (line-aligned output),
    //     45-line lyrics verified in one request, no visible rate limit at burst-of-5.
    //   · translate.googleapis.com/translate_a/single?client=gtx via POST form-urlencoded — the
    //     pattern of MorpheApp's TextTranslator (the most robust 2026 open-source reference found);
    //     the POST body passes per-IP filters that block the GET.
    private val GOOGLE_T_ENDPOINT_HOSTS = listOf(
        "https://clients5.google.com",
        "https://translate.googleapis.com",
        "https://translate.google.com",
    )
    private const val GOOGLE_GTX_POST_URL = "https://translate.googleapis.com/translate_a/single"
    // The dict-chrome-ex endpoint needs no special UA (verified live with okhttp's own UA AND with
    // no UA at all), but per-IP bot filters can tighten without notice; on a 429/Sorry answer each
    // host gets ONE immediate retry with a plain browser UA before the path gives that host up.
    private const val GOOGLE_BROWSER_UA = "Mozilla/5.0"
    // Measured 2026-12-22: the GET answers 200 with 13,197 encoded characters and 400 from 16,497 on. Each Korean, Japanese,
    // Cyrillic or Arabic letter takes 6 to 9 once encoded, so a long lyric in those scripts never fitted. The same endpoint
    // takes the text in a POST body (200 with 36,306, a full batch of Japanese, lines kept), used above this size.
    private const val GOOGLE_T_GET_MAX_ENCODED = 12_000

    /** One answered batch: the translated segments and the source language Google detected (null when the answer does not say). */
    class Batch(val segments: List<String>, val detectedLanguage: String?)

    /**
     * One Google request for one batch, trying both endpoint shapes in order. Returns the
     * translated segments (one per input line) or null. Parsers are the top-level internal
     * functions of LyricsTranslationHelper.kt and this file (shared with the JVM spec tests).
     * [deadlineNanos] ([System.nanoTime]): no request starts after it and none runs past it (each is given what is left as its
     * call timeout); null — the lyrics — keeps every request on [client]'s own timeouts, as always.
     */
    fun batch(batch: String, tl: String, client: OkHttpClient, deadlineNanos: Long? = null): Batch? {
        // Path A: translate_a/t?client=dict-chrome-ex (GET; POST over [GOOGLE_T_GET_MAX_ENCODED]). Verified: "a\nb\nc" in → one string
        // "a'\nb'\nc'" out (shape ["..."]); with sl=auto the shape is [["text","lang"]] instead.
        // No UA is sent by default (OkHttp adds none), matching the verified-live behaviour; a
        // 429/Sorry answer gets ONE retry per host with a plain browser UA (filters can tighten
        // per-IP without notice — this is the "retry with UA alternativo" guard).
        val encoded = java.net.URLEncoder.encode(batch, "UTF-8")
        val form = "application/x-www-form-urlencoded".toMediaType()
        for (host in GOOGLE_T_ENDPOINT_HOSTS) {
            for (ua in listOf(null, GOOGLE_BROWSER_UA)) {
                try {
                    val url = "$host/translate_a/t?client=dict-chrome-ex&sl=auto&tl=$tl"
                    val builder = if (encoded.length <= GOOGLE_T_GET_MAX_ENCODED) {
                        Request.Builder().url("$url&q=$encoded").get()
                    } else {
                        Request.Builder().url(url).post("q=$encoded".toRequestBody(form))
                    }
                    if (ua != null) builder.header("User-Agent", ua)
                    val call = clientUntil(client, deadlineNanos) ?: return null
                    call.newCall(builder.build()).execute().use { response ->
                        if (!response.isSuccessful) return@use
                        val body = response.body?.string() ?: return@use
                        if (body.isBlank() || body.startsWith("<")) return@use
                        parseGoogleTResponse(body)?.let { return Batch(it, parseGoogleTDetectedLanguage(body)) }
                    }
                } catch (_: Exception) {
                    // next UA / host
                }
            }
        }
        // Path B: translate_a/single?client=gtx (POST form-urlencoded) — the GET variant of this
        // endpoint is per-IP bot-blocked (429/Sorry HTML); the POST passed when the chain was
        // rebuilt (MorpheApp pattern). If the POST is ALSO blocked from the current IP (it was
        // 429 on the 2026-08-29 late-evening re-probe), the chain falls through to SimpMusic and
        // the Aura Worker — never hangs, never shows a raw HTTP dump.
        try {
            val body = "q=$encoded".toRequestBody(form)
            val request = Request.Builder()
                .url("$GOOGLE_GTX_POST_URL?client=gtx&sl=auto&dt=t&tl=$tl")
                .header("User-Agent", GOOGLE_BROWSER_UA)
                .post(body)
                .build()
            val call = clientUntil(client, deadlineNanos) ?: return null
            call.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                if (body.isBlank() || body.startsWith("<")) return null
                return parseGtxSingleResponse(body)?.let { Batch(it, parseGtxDetectedLanguage(body)) }
            }
        } catch (e: Exception) {
            Timber.w(e, "Google gtx POST translation failed")
            return null
        }
    }

    /** [client] itself without a deadline; with one, a client whose call timeout is what is left of it, or null once it passed. */
    private fun clientUntil(client: OkHttpClient, deadlineNanos: Long?): OkHttpClient? {
        if (deadlineNanos == null) return client
        val leftMs = (deadlineNanos - System.nanoTime()) / 1_000_000
        if (leftMs <= 0) return null
        return client.newBuilder().callTimeout(leftMs, java.util.concurrent.TimeUnit.MILLISECONDS).build()
    }
}
