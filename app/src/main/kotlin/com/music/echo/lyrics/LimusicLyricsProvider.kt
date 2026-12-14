package iad1tya.echo.music.lyrics

import android.content.Context
import iad1tya.echo.music.constants.EnableLimusicKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.util.Locale

/**
 * Limusic Lyrics (lyrics.limusic.app): word-timed lyrics filed by YouTube video id, with the singer
 * (`agent`) and background vocals (`bg`). Read-only: limusic's hints/votes are not ported.
 * Adapted from SimoHypers/limusic `limusic_get` / `limusic_fetch` (GPL-3.0).
 */
object LimusicLyricsProvider : LyricsProvider {
    override val name = "Limusic"

    private const val BASE_URL = "https://lyrics.limusic.app"

    /** limusic `LIMUSIC_TIMEOUT`: a hit or a miss comes off Cloudflare's edge in well under a second. */
    private const val TIMEOUT_MS = 2_000L

    private val json by lazy { Json { ignoreUnknownKeys = true } }

    @Serializable
    private data class Answer(
        val lines: List<Line> = emptyList(),
        val instrumental: Boolean = false,
    )

    @Serializable
    private data class Line(
        @SerialName("time_ms") val timeMs: Long? = null,
        val text: String = "",
        val words: List<Word>? = null,
        val agent: String? = null,
    )

    @Serializable
    private data class Word(
        val text: String = "",
        @SerialName("start_ms") val startMs: Long = 0,
        @SerialName("end_ms") val endMs: Long = 0,
        val bg: Boolean = false,
    )

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableLimusicKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> =
        LyricsSourceSupport.fetch {
            // The id goes into the path as it is, so only an id the server can know.
            if (id.isEmpty() || !id.all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' }) {
                throw LyricsSourceMiss("No video id")
            }
            val body = withTimeoutOrNull(TIMEOUT_MS) {
                try {
                    LyricsSourceSupport.client.get("$BASE_URL/v1/lyrics/$id") {
                        header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                        // The song's name lets Limusic answer with another upload's lyric; only with a
                        // length, or it could be any version.
                        if (duration > 0) {
                            parameter("title", title.trim())
                            parameter("artist", artist.trim())
                            parameter("duration", duration)
                        }
                    }.bodyAsText()
                } catch (e: ClientRequestException) {
                    if (e.response.status == HttpStatusCode.NotFound) throw LyricsSourceMiss("Lyrics unavailable")
                    throw e
                }
            } ?: throw LyricsSourceMiss("Timed out", java.net.SocketTimeoutException()) // a timeout, not «no lyrics» (row 1233)
            parse(body) ?: throw LyricsSourceMiss("Lyrics unavailable")
        }.onFailure { e -> Timber.tag(name).d("Lyrics fetch failed: ${e.message}") }

    internal fun parse(body: String): String? = toLrc(json.decodeFromString<Answer>(body))

    /**
     * Aura's lyric carrier (the same one `TTMLParser.toLRC` writes): `[mm:ss.cc]{agent:v1}text`, then a
     * `<word:start:end|…>` line with the word times in seconds; background vocals as their own `{bg}` line.
     * An instrumental mark has no lines to show here, so it is a miss and the other providers stay free.
     */
    private fun toLrc(answer: Answer): String? {
        if (answer.instrumental) return null
        val timed = answer.lines.filter { it.timeMs != null }
        if (timed.isEmpty()) {
            return answer.lines.map { it.text.trim() }.filter { it.isNotEmpty() }.joinToString("\n").ifBlank { null }
        }
        return buildString {
            timed.forEach { line ->
                val words = line.words.orEmpty().filter { it.text.isNotBlank() }
                val agent = line.agent?.takeIf { it.isNotBlank() }?.let { "{agent:$it}" }.orEmpty()
                if (words.isEmpty()) {
                    line.text.trim().takeIf { it.isNotEmpty() }?.let { appendLine("${lrcTime(line.timeMs!!)}$agent$it") }
                    return@forEach
                }
                val (back, lead) = words.partition { it.bg }
                if (lead.isNotEmpty()) {
                    appendLine("${lrcTime(line.timeMs!!)}$agent${lead.joinToString("") { it.text }.trim()}")
                    appendLine(wordLine(lead))
                }
                if (back.isNotEmpty()) {
                    appendLine("${lrcTime(back.first().startMs)}{bg}${back.joinToString("") { it.text }.trim()}")
                    appendLine(wordLine(back))
                }
            }
        }.trimEnd().ifBlank { null }
    }

    private fun lrcTime(ms: Long): String =
        String.format(Locale.US, "[%02d:%02d.%02d]", ms / 60_000, (ms % 60_000) / 1_000, (ms % 1_000) / 10)

    private fun wordLine(words: List<Word>): String =
        words.joinToString("|", prefix = "<", postfix = ">") { "${it.text.trim()}:${it.startMs / 1000.0}:${it.endMs / 1000.0}" }
}
