package iad1tya.echo.music.lyrics

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ResponseException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/**
 * A "no lyrics from this source" outcome. It is an [IllegalStateException] so LyricsHelper logs it as one
 * terse line, and its message is always ours: never a request URL (it carries the song's title and artist)
 * nor a response body, both of which would end up in the app.log the user shares (AGENTS.md rule 4). An
 * HTTP failure keeps the ktor exception as its cause, so the circuit breaker still sees 401/403/429.
 */
internal class LyricsSourceMiss(reason: String, cause: Throwable? = null) : IllegalStateException(reason, cause)

/** Shared plumbing for the Limusic, Netease and QQ Music providers (adapted from SimoHypers/limusic). */
internal object LyricsSourceSupport {
    const val USER_AGENT = "AuraHiRes (https://github.com/hck0n3)"

    /** How far a search hit's length may sit from the playing track (limusic `MATCH_TOLERANCE_SECS`). */
    private const val MATCH_TOLERANCE_SECONDS = 5.0

    val client by lazy {
        HttpClient(OkHttp) {
            expectSuccess = true
        }
    }

    /** Runs [block], turning every failure except cancellation into a [LyricsSourceMiss]. */
    suspend fun fetch(block: suspend () -> String): Result<String> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: LyricsSourceMiss) {
            Result.failure(e)
        } catch (e: ResponseException) {
            Result.failure(LyricsSourceMiss("HTTP ${e.response.status.value}", e))
        } catch (e: Exception) {
            // The cause stays (review of row 1233) so a network failure is told apart from «no lyrics»; the message is ours.
            Result.failure(LyricsSourceMiss(e.javaClass.simpleName, e))
        }

    /**
     * The candidate closest in length to the playing track, rejecting anything further off than
     * [MATCH_TOLERANCE_SECONDS]. With no length on our side ([ourSeconds] <= 0) the first hit stands. A
     * candidate whose own length is missing ranks last but is not dropped.
     */
    fun <T> bestByDuration(ourSeconds: Int, candidates: List<T>, seconds: (T) -> Double?): T? {
        if (ourSeconds <= 0) return candidates.firstOrNull()
        return candidates
            .map { c -> (seconds(c)?.let { abs(it - ourSeconds) } ?: Double.POSITIVE_INFINITY) to c }
            .filter { (distance, _) -> distance <= MATCH_TOLERANCE_SECONDS || distance.isInfinite() }
            .minByOrNull { it.first }
            ?.second
    }

    /**
     * Only the timestamped lines of an LRC text, or null when it has none. Netease and QQ open their LRC
     * with credit/metadata lines (`[ti:…]`, JSON credits) that LyricsHelper would otherwise take as the
     * first line and rank the whole result as unsynced.
     */
    fun timedLrc(raw: String): String? =
        raw.lines()
            .map { it.trim() }
            .filter { LyricsUtils.LINE_REGEX.matches(it) }
            .joinToString("\n")
            .ifBlank { null }
}
