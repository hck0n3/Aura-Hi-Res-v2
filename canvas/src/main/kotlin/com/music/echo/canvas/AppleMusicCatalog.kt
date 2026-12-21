package iad1tya.echo.music.canvas

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException

/**
 * Owner 2026-12-21 («busca información de otro proveedor que esté igual de completo que Apple Music para completar»): a read of Apple
 * Music's catalog with the web player's token ([AppleMusicTokenProvider], the same one the artist backgrounds use), for the app's artist
 * discography: an artist's whole «view» (`/v1/catalog/{sf}/artists/{id}/view/singles`…), page by page, where the public «See All» page
 * stops at its first 20. Nothing is logged.
 */
object AppleMusicCatalog {
    private const val AMP_BASE_URL = "https://amp-api.music.apple.com"

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 15_000
            }
            expectSuccess = false
        }
    }

    /** The JSON answer to [path] (`/v1/catalog/…`, as Apple's own `next` members give it); null when Apple gave none. */
    suspend fun get(path: String): String? {
        if (!path.startsWith("/v1/catalog/")) return null
        return try {
            val token = AppleMusicTokenProvider.getToken()
            val response = client.get("$AMP_BASE_URL$path") {
                header("Authorization", "Bearer $token")
                header("Origin", "https://music.apple.com")
                header("Referer", "https://music.apple.com/")
                header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            }
            if (response.status != HttpStatusCode.OK) {
                if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
                    AppleMusicTokenProvider.invalidate()
                }
                null
            } else {
                response.bodyAsText()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
