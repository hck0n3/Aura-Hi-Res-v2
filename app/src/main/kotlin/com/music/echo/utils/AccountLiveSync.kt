package iad1tya.echo.music.utils

/** Row 2080: the pure rules of the live refresh of likes and subscriptions (`SyncUtils.refreshAccountState`). */
object AccountLiveSync {
    /** While the app is on screen the account is asked this often: one page of likes and one of subscriptions. */
    const val EVERY_MS = 5L * 60_000L

    /** Two triggers closer than this (coming back to the app, a screen) are one. */
    const val MIN_GAP_MS = 60_000L

    /** A whole subscriptions read shows what was removed on YouTube; the first page only shows what was added. */
    const val FULL_SUBSCRIPTIONS_MS = 6L * 60 * 60_000L

    /** The same when an artist's page says the account and Aura disagree. */
    const val FULL_SUBSCRIPTIONS_ASKED_MS = 10L * 60_000L

    /** A subscriptions read that was cut short is tried again after this. */
    const val CUT_READ_RETRY_MS = 30L * 60_000L

    /** How often one artist unfollowed here but still listed by the account is asked about. */
    const val RESUBSCRIBED_ASK_MS = 30L * 60_000L

    const val FULL_LIKES_MIN_GAP_MS = 30L * 60_000L
    const val FULL_LIKES_MS = 24L * 60 * 60_000L

    /** An elapsed time outside `0 until every` is due: a clock rolled back must not block it for ever. */
    fun due(lastMs: Long, nowMs: Long, everyMs: Long): Boolean = lastMs <= 0L || nowMs - lastMs !in 0 until everyMs

    /**
     * Must the whole «Me gusta» list be read? [count] is the number YouTube shows for it, [expected] what it should be if nothing
     * but the additions seen on the first page changed (null = not known yet).
     */
    fun needsWholeLikes(count: Int?, expected: Int?, firstPageAllNew: Boolean, hasMore: Boolean, lastMs: Long, nowMs: Long): Boolean = when {
        !due(lastMs, nowMs, FULL_LIKES_MIN_GAP_MS) -> false
        firstPageAllNew && hasMore -> true
        count != null && expected == null -> true
        count != null && count != expected -> true
        else -> due(lastMs, nowMs, FULL_LIKES_MS)
    }

    data class LikeChanges(val added: Set<String>, val removed: Set<String>)

    /**
     * What changed ON THE ACCOUNT since [before] (its list at the last read). Comparing with that list, not with this phone's likes,
     * is what lets it run next to the sync between devices: a list that has not caught up with a tap yet shows no change at all.
     */
    fun changes(before: Set<String>, now: Set<String>, whole: Boolean): LikeChanges = LikeChanges(
        added = now - before,
        removed = if (whole && AccountLibraryReconcile.remoteListSafeToDropMissing(now.size, before.size)) before - now else emptySet(),
    )

    fun countOf(text: String?): Int? = text?.filter(Char::isDigit)?.toIntOrNull()
}
