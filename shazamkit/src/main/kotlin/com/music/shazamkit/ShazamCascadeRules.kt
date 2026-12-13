package com.music.shazamkit

/**
 * The two cascade decisions of [Shazam.recognizeWithFallback] as pure functions, so the app's unit tests can pin them
 * (review 2026-12-13, row 1126).
 */
object ShazamCascadeRules {

    /** Route names that reach Shazam directly from the device (they share its address, so they share its rate limit). */
    val DIRECT_ROUTES: Set<String> = setOf("direct", "shazam", "direct-cdn", "cdn")

    /**
     * A direct route that ended with HTTP 429 (after its own retries/backoff) means Shazam is throttling this device:
     * the other direct route would only repeat the same retries, so it is skipped for this window. The relay leaves
     * from another address and still runs.
     */
    fun skipsOtherDirectRoutes(route: String, httpStatus: Int?): Boolean = httpStatus == 429 && route in DIRECT_ROUTES

    /**
     * A tag answer always carries `matches` (an empty list when nothing matched) or a `track`. A 200 JSON with neither
     * is not a tag answer (another endpoint, an error page in JSON): unreadable, never «no match».
     */
    fun isTagAnswer(hasTrack: Boolean, hasMatches: Boolean): Boolean = hasTrack || hasMatches
}
