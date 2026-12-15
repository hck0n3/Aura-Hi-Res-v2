package iad1tya.echo.music.playback

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * Stops media3 from retrying a DEAD stream URL. The default policy retries every load error with a
 * growing delay capped at 5 s, and a progressive source only surfaces the error once its buffer runs
 * dry — so a googlevideo URL that answers 403 was re-requested ~55 times over 4+ minutes (app.log
 * 2026-09-13 17:49–17:53) before MusicService's expired-URL recovery could re-resolve it. A 403/410
 * never heals by retrying the same URL, so it is made fatal at once; onPlayerError then refreshes the
 * URL (bounded by MAX_RETRY_PER_SONG). Every other error keeps the default behaviour.
 */
/**
 * Owner 2026-12-14 («necesito que arregles esos cortes»; his log: FETCH 403 on a link resolved moments before, then
 * ERR_BR=expired_403 and ~2 s of silence, sometimes 38 s after the refusal, when the preloaded buffer ran dry): the dead
 * link is still never asked twice, but when [dropDeadUrl] forgets it the same load is retried ONCE, at once, so the
 * resolver hands it a fresh link while the buffered audio keeps playing. A second refusal is fatal as before.
 */
internal class StreamLoadErrorPolicy(
    private val dropDeadUrl: (key: String) -> Boolean = { false },
) : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val code = deadResponseCodeIn(loadErrorInfo.exception) {
            (it as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        }
        if (code == null) return super.getRetryDelayMsFor(loadErrorInfo)
        return if (refreshesDeadUrl(loadErrorInfo.errorCount, loadErrorInfo.loadEventInfo.dataSpec.key, dropDeadUrl)) 0L else C.TIME_UNSET
    }

    internal companion object {
        private val DEAD_URL_CODES = setOf(403, 410)
        private const val MAX_CAUSE_DEPTH = 8

        /** True only for the FIRST refusal of a load whose link [dropDeadUrl] actually forgot. */
        fun refreshesDeadUrl(errorCount: Int, key: String?, dropDeadUrl: (String) -> Boolean): Boolean =
            errorCount == 1 && key != null && dropDeadUrl(key)

        /** The first dead-URL HTTP status found in [error]'s cause chain, or null. */
        fun deadResponseCodeIn(error: Throwable, responseCodeOf: (Throwable) -> Int?): Int? {
            var current: Throwable? = error
            repeat(MAX_CAUSE_DEPTH) {
                val throwable = current ?: return null
                responseCodeOf(throwable)?.takeIf { it in DEAD_URL_CODES }?.let { return it }
                current = throwable.cause?.takeIf { it !== throwable }
            }
            return null
        }
    }
}
