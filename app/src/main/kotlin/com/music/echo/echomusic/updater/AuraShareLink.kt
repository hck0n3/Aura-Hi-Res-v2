package iad1tya.echo.music.echomusic.updater

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Owner 2026-12-03 («el enlace de compartir Aura me gustaría que siempre comparta la última versión de descarga directa, pero la
 * versión universal»): «Compartir Aura Hi-Res» sends the direct download of the universal APK of the latest STABLE release
 * (`releases/latest` never returns a beta). The asset name carries the version, so the URL is read from the release at share
 * time; offline or on any failure the release page is shared instead, as before.
 */
object AuraShareLink {
    const val RELEASES_LATEST_PAGE = "https://github.com/hck0n3/Aura-Hi-Res-v2/releases/latest"
    private const val RELEASES_LATEST_API = "https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/releases/latest"
    private const val TIMEOUT_MS = 5_000

    /** The universal APK's download URL in a `releases/latest` JSON body, or null when it has none. */
    fun universalApkUrl(releaseJson: String): String? = runCatching {
        val assets = JSONObject(releaseJson).optJSONArray("assets") ?: return null
        (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith("-universal.apk") }
            ?.optString("browser_download_url")
            ?.takeIf { it.startsWith("https://github.com/") }
    }.getOrNull()

    /** The arm64 APK's download URL (every phone of the last years; half the universal's size), or null. */
    fun arm64ApkUrl(releaseJson: String): String? = runCatching {
        val assets = JSONObject(releaseJson).optJSONArray("assets") ?: return null
        (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith("-arm64.apk") }
            ?.optString("browser_download_url")
            ?.takeIf { it.startsWith("https://github.com/") }
    }.getOrNull()

    private fun fetchLatestRelease(): String? = runCatching {
        val connection = URL(RELEASES_LATEST_API).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            if (connection.responseCode != 200) null
            else connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    /** Resolves the link off the main thread, then opens the share sheet with [text] built around it. */
    fun share(context: Context, chooserTitle: String, subject: String? = null, text: (link: String) -> String) {
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            // Owner 2026-12-15: the shared universal APK (~120 MB) did not install on other phones until he picked another
            // architecture. The arm64 APK goes first; the page with every APK follows for an older (32-bit) phone.
            val link = withContext(Dispatchers.IO) {
                fetchLatestRelease()?.let { json -> arm64ApkUrl(json) ?: universalApkUrl(json) }
            } ?: RELEASES_LATEST_PAGE
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (subject != null) putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(
                    Intent.EXTRA_TEXT,
                    if (link == RELEASES_LATEST_PAGE) text(link) else "${text(link)}\nMóviles antiguos: $RELEASES_LATEST_PAGE",
                )
            }
            runCatching { context.startActivity(Intent.createChooser(send, chooserTitle)) }
        }
    }
}
