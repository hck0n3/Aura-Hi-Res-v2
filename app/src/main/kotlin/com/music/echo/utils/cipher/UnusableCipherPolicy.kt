package iad1tya.echo.music.utils.cipher

/**
 * Row 991 (owner 2026-12-06): remembers that the cipher WebView for one player hash and one
 * [RemotePlayerConfig.configEpoch] LOADED fine and still solved neither sig nor n, so the next songs skip the
 * ~7 s rebuild for [windowMs] and go straight to the clients that work. Only that proven outcome is recorded, and
 * only while iframe_api still names that player ([onLiveCheck]): timeouts, renderer deaths, cancellations,
 * download and JS load failures never reach it. Another hash, a new config epoch (a fix published or loaded from
 * the cache) or the end of the window ends the skip.
 *
 * Pure (no Android) so it is pinned by JVM tests; callers pass SystemClock.elapsedRealtime() and hold the
 * cipher mutex.
 */
class UnusableCipherPolicy(
    private val windowMs: Long = WINDOW_MS,
    private val logEveryMs: Long = LOG_EVERY_MS,
) {
    private var hash: String? = null
    private var epoch = 0
    private var atMs = 0L
    private var lastLogMs: Long? = null

    val hasEntry: Boolean get() = hash != null

    fun record(hash: String, epoch: Int, nowMs: Long) {
        this.hash = hash
        this.epoch = epoch
        atMs = nowMs
    }

    fun clear() {
        hash = null
    }

    /**
     * After the WebView built for [builtHash] under [epoch] loaded and proved unusable, [liveHash] is what iframe_api
     * names now. Same player: the skip is (re)recorded and true is returned (no fresh download: it is the same file).
     * Another player (YouTube rotated) or no answer (null, network): nothing is recorded and false keeps the retry.
     */
    fun onLiveCheck(builtHash: String, epoch: Int, liveHash: String?, nowMs: Long): Boolean {
        if (liveHash == null || liveHash != builtHash) {
            clear()
            return false
        }
        record(builtHash, epoch, nowMs)
        return true
    }

    /**
     * Age of the entry when [currentHash] and [currentEpoch] match it inside the window (skip the WebView), else
     * null (try it). An entry that no longer matches or has expired is dropped.
     */
    fun skipAgeMs(currentHash: String?, currentEpoch: Int, nowMs: Long): Long? {
        val h = hash ?: return null
        val age = nowMs - atMs
        if (currentHash != h || currentEpoch != epoch || age !in 0 until windowMs) {
            clear()
            return null
        }
        return age
    }

    /** Rate limit for the CIPHER_SKIP line: true at most once per [logEveryMs]. */
    fun shouldLog(nowMs: Long): Boolean {
        val last = lastLogMs
        if (last != null && nowMs - last in 0 until logEveryMs) return false
        lastLogMs = nowMs
        return true
    }

    companion object {
        const val WINDOW_MS = 10 * 60_000L
        const val LOG_EVERY_MS = 60_000L
    }
}
