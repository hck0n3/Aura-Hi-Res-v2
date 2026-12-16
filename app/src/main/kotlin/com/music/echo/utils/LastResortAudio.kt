package iad1tya.echo.music.utils

import kotlin.random.Random

/**
 * Row 1543 (owner 2026-12-16, «Sí, como último recurso»): the media-URL rules of the audio last resorts in
 * [YTPlayerUtils] (VISIONOS 0.1, then WEB_REMIX).
 *
 * Adapted from InnerTubeX v0.11.7 (e4fb0003ce, GPL-3.0): `extraction/PlaybackNonce.kt` (the `cpn`) and
 * `InnerTubeExtractor.withPoToken` (the `pot=`, never twice), with youtubei.js 18.3.0 `core/Player.js` (no `pot` on a SABR
 * URL). Pure string work: no network, nothing logged.
 */
internal object LastResortAudio {
    private const val CPN_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
    private const val CPN_LENGTH = 16

    /** A client playback nonce: 16 characters of [CPN_ALPHABET], as InnerTubeX's generateClientPlaybackNonce. */
    fun newCpn(random: Random = Random.Default): String =
        buildString(CPN_LENGTH) { repeat(CPN_LENGTH) { append(CPN_ALPHABET[random.nextInt(CPN_ALPHABET.length)]) } }

    /**
     * [url] with the GVS PO token as `pot=` (skipped when blank, already present, or on a SABR URL `sabr=1`) and [cpn] as
     * `cpn=` (skipped when present or not a valid nonce). Anything after `#` stays at the end.
     */
    fun mediaUrl(url: String, gvsPoToken: String?, cpn: String): String {
        var out = url
        val names = queryNames(url)
        if (!gvsPoToken.isNullOrBlank() && "pot" !in names && queryValue(url, "sabr") != "1") {
            out = addParameter(out, "pot=" + java.net.URLEncoder.encode(gvsPoToken, "UTF-8"))
        }
        if ("cpn" !in names && cpn.length == CPN_LENGTH && cpn.all { it in CPN_ALPHABET }) {
            out = addParameter(out, "cpn=$cpn")
        }
        return out
    }

    /** The URL had an `n` and the solver handed it back unchanged, i.e. it could not answer it. */
    fun nUnsolved(before: String, after: String): Boolean {
        val n = queryValue(before, "n") ?: return false
        return queryValue(after, "n") == n
    }

    private fun query(url: String): String = url.substringBefore('#').substringAfter('?', "")

    private fun queryNames(url: String): Set<String> =
        query(url).split('&').filter { it.isNotEmpty() }.map { it.substringBefore('=') }.toSet()

    private fun queryValue(url: String, name: String): String? =
        query(url).split('&').firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")

    private fun addParameter(url: String, parameter: String): String {
        val fragmentAt = url.indexOf('#')
        val head = if (fragmentAt < 0) url else url.substring(0, fragmentAt)
        val fragment = if (fragmentAt < 0) "" else url.substring(fragmentAt)
        return head + (if ('?' in head) "&" else "?") + parameter + fragment
    }
}
