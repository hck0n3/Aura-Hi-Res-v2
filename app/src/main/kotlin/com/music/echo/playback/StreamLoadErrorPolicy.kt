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
 * never heals by retrying the same URL, so the same link is never asked twice.
 *
 * Owner 2026-12-14 («necesito que arregles esos cortes»; his log: FETCH 403 on a link resolved moments before, then
 * ERR_BR=expired_403 and ~2 s of silence, once 38 s after the refusal, when the preloaded buffer ran dry): when
 * [dropDeadUrl] forgets the link, that load is retried at once, so the resolver hands it a fresh link while the
 * buffered audio keeps playing (row 1612: up to [MAX_IN_PLACE_REFRESHES] times, see below). Any other refusal is fatal at once and onPlayerError refreshes the URL (bounded by
 * MAX_RETRY_PER_SONG). Every other error keeps the default behaviour.
 *
 * Row 1612 (owner 2026-12-16, beta6 log: C3XpZz4HH1U's ANDROID_VR link refused, the in-place refresh gave IOS, IOS refused
 * too; that second refusal was fatal, surfaced only when the 384 KB head ran dry 23 s later, and the audio cut ~1 s until
 * VISIONOS played): each refused link gets its in-place refresh, up to [MAX_IN_PLACE_REFRESHES] in a row, so the cascade
 * (ANDROID_VR, IOS, VISIONOS, WEB_REMIX) is walked while the buffered audio keeps playing.
 */
internal class StreamLoadErrorPolicy(
    private val dropDeadUrl: (key: String) -> Boolean = { false },
) : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val code = deadResponseCodeIn(loadErrorInfo.exception) {
            (it as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        }
        if (code == null) return super.getRetryDelayMsFor(loadErrorInfo)
        // Row 2301: the audio half of a video carries the "yt-video-<id>" key; its link is the song's, kept under the plain id.
        val key = loadErrorInfo.loadEventInfo.dataSpec.key?.removePrefix("yt-video-")
        return if (refreshesDeadUrl(loadErrorInfo.errorCount, key, dropDeadUrl)) 0L else C.TIME_UNSET
    }

    internal companion object {
        private val DEAD_URL_CODES = setOf(403, 410)
        private const val MAX_CAUSE_DEPTH = 8

        /** Row 1612: in-place refreshes per run of refusals; each refused client is noted, so each refresh asks the next one. */
        const val MAX_IN_PLACE_REFRESHES = 3

        /** True for the first [MAX_IN_PLACE_REFRESHES] refusals of a load whose link [dropDeadUrl] actually forgot. */
        fun refreshesDeadUrl(errorCount: Int, key: String?, dropDeadUrl: (String) -> Boolean): Boolean =
            errorCount in 1..MAX_IN_PLACE_REFRESHES && key != null && dropDeadUrl(key)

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
