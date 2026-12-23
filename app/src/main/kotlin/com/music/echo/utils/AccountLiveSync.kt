package iad1tya.echo.music.utils

/** Row 2102: the pure rules of the live refresh of likes and subscriptions (`SyncUtils.refreshAccountState`). */
object AccountLiveSync {
    /** While the app is on screen the account is asked this often: one page of likes and one of subscriptions. */
    const val EVERY_MS = 5L * 60_000L

    /** The same on a connection that is paid by use. */
    const val EVERY_METERED_MS = 15L * 60_000L

    /** How long until the next look while the app stays on screen; null = not again until the user comes back (Data Saver, which only counts on such a connection). */
    fun nextLookMs(metered: Boolean, dataSaver: Boolean): Long? = if (!metered) EVERY_MS else if (dataSaver) null else EVERY_METERED_MS

    /** Two triggers closer than this (coming back to the app, a screen) are one. */
    const val MIN_GAP_MS = 60_000L

    /** A whole subscriptions read shows what was removed on YouTube; the first page only shows what was added. */
    const val FULL_SUBSCRIPTIONS_MS = 2L * 60 * 60_000L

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
    fun changes(before: Set<String>, now: Set<String>, whole: Boolean, countAgrees: Boolean = false): LikeChanges = LikeChanges(
        added = now - before,
        // YouTube's own count of the list ([countAgrees]) makes even one cut to less than half believable.
        removed = if (whole && now.isNotEmpty() && (countAgrees || AccountLibraryReconcile.remoteListSafeToDropMissing(now.size, before.size))) before - now else emptySet(),
    )

    /**
     * Which of the likes [missing] from a whole read are really gone. A list this long can move while it is read and skip one, so
     * the read must hold as many songs as YouTube says there are ([countAgrees]), or two whole reads in a row must miss it.
     */
    fun goneLikes(missing: Set<String>, missingBefore: Set<String>, countAgrees: Boolean): Set<String> =
        if (countAgrees) missing else missing intersect missingBefore

    /**
     * Row 2103: what the user removed on YouTube from a list Aura reads whole (saved albums, lists, library songs). Only something
     * the account's list HELD before ([seen]) can be gone, and only when two whole reads in a row miss it ([missingBefore]). A list
     * that comes back empty or with less than half is NEVER believed, however often it repeats: these lists carry no count to check
     * it against, and a change in YouTube's page or a lost account context gives the same wrong answer every time.
     */
    data class Removals(val gone: Set<String>, val seen: Set<String>, val waiting: Set<String>)

    fun removals(seen: Set<String>?, missingBefore: Set<String>, now: Set<String>): Removals {
        if (seen == null || seen.isEmpty()) return Removals(emptySet(), now, emptySet())
        if (!AccountLibraryReconcile.remoteListSafeToDropMissing(now.size, seen.size)) return Removals(emptySet(), seen + now, emptySet())
        val missing = seen - now
        val gone = missing intersect missingBefore
        return Removals(gone, now + (missing - gone), missing - gone)
    }

    /** The second look at a list that misses something comes this soon. */
    const val SECOND_LOOK_MS = 10L * 60_000L

    /** The likes that wait for a second sighting: a read of only the first page says nothing about the ones further down. */
    fun stillInDoubt(doubted: Set<String>, before: Set<String>, seen: Set<String>, whole: Boolean): Set<String> =
        if (whole) doubted else doubted + (before - seen)

    /** How many songs YouTube says a list has; the same line can carry its views instead, which say nothing. */
    fun countOf(text: String?): Int? = text?.takeIf { !VIEWS.containsMatchIn(it) }?.filter(Char::isDigit)?.toIntOrNull()

    private val VIEWS = Regex("view|vista|visuali|reproduc|play", RegexOption.IGNORE_CASE)
}
