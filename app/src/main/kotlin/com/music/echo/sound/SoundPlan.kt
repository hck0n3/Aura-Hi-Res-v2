package iad1tya.echo.music.sound

/** Row 1691 («Similitud por sonido»): what one run of [SoundAnalysisWorker] analyses and how much of each song it fetches. Pure. */
object SoundPlan {
    /** The part of the song analysed (the owner's «varios trozos»: windows at ~10 s, ~25 s and the end of it). */
    const val CLIP_SECONDS = 50

    /** Container headers before the audio (WebM SeekHead/Cues, MP4 moov), as the ringtone's prefix fetch allows. */
    const val HEADER_SLACK_BYTES = 256L * 1024L

    /** When nothing says how big the clip is: at most this much is fetched. Chosen, not measured (≈ 50 s at 256 kbps). */
    const val FALLBACK_BYTES = 1_600_000L

    /**
     * Heard to the end or liked (newest first: only the newest [SoundVectors.TASTE_EVENTS] events, the ones the taste reads, so a song
     * the store forgot is not fetched again and again), then the queue's candidates (newest first). Never one already stored, one
     * that failed and waits for its retry ([blocked]) or a song of his own files or cloud ([isLocal]: no catalogue id to fetch).
     * Third fresh review: songs already tried without a result ([softTried], [softAttempted]) go after every untried one, so they
     * never starve the backlog.
     */
    fun plan(
        tasteNewestFirst: List<String>,
        pending: List<String>,
        known: Set<String>,
        blocked: Set<String>,
        isLocal: (String) -> Boolean,
        max: Int,
        softTried: Set<String> = emptySet(),
    ): List<String> {
        val all = (tasteNewestFirst + pending)
            .filter { it.isNotBlank() && it !in known && it !in blocked && !isLocal(it) }
            .distinct()
        return (all.filterNot { it in softTried } + all.filter { it in softTried }).take(max)
    }

    // ---- songs that could not be analysed (fresh review) ----

    /** After a first failure a song waits this long before it is tried again. Chosen, not measured. */
    const val RETRY_FIRST_MS = 7L * 24 * 60 * 60 * 1000

    /** After a second (or later) failure. Chosen, not measured. */
    const val RETRY_AGAIN_MS = 30L * 24 * 60 * 60 * 1000

    /** Records kept at most (the ones touched longest ago are forgotten first, after [pruned]). Chosen, not measured. */
    const val FAILED_CAP = 1000

    /** Runs that may end a song without a result ([withSoftAttempts]) before it counts as failed. Chosen, not measured. */
    const val SOFT_ATTEMPTS_MAX = 3

    /**
     * A song that could not be analysed: [count] failures (each one blocks it until [retryAtMs]), and (third fresh review) [soft]
     * runs since the last one that ended it without a result; [atMs] (fourth review): when it was last tried, the key [capped]
     * keeps by. A record with only soft attempts is not blocked ([retryAtMs] = the attempt). Written
     * `id<TAB>count<TAB>retryAt[<TAB>soft[<TAB>at]]`.
     */
    class Failure(val id: String, val count: Int, val retryAtMs: Long, val soft: Int = 0, val atMs: Long = retryAtMs)

    fun encodeFailure(f: Failure): String = "${f.id}\t${f.count}\t${f.retryAtMs}\t${f.soft}\t${f.atMs}"

    fun decodeFailure(line: String): Failure? {
        val p = line.split('\t')
        if (p.size !in 3..5 || p[0].isBlank()) return null
        val count = p[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val soft = if (p.size >= 4) p[3].toIntOrNull()?.takeIf { it >= 0 } ?: return null else 0
        if (count == 0 && soft == 0) return null
        val retryAt = p[2].toLongOrNull() ?: return null
        // An older line has no last-tried time: a soft attempt wrote it as its retry date, a failure [failed] 7 days (first) or 30
        // (later) before it, so an old hard record never ranks newer in [capped] than one written now (fifth fresh review). A
        // damaged value is kept between 0 and the retry date.
        val at = if (p.size == 5) p[4].toLongOrNull() ?: return null
            else if (soft > 0) retryAt else retryAt - if (count == 1) RETRY_FIRST_MS else RETRY_AGAIN_MS
        return Failure(p[0], count, retryAt, soft, at.coerceIn(0L, maxOf(retryAt, 0L)))
    }

    private fun failed(id: String, before: Failure?, nowMs: Long): Failure {
        val count = (before?.count ?: 0) + 1
        return Failure(id, count, nowMs + if (count == 1) RETRY_FIRST_MS else RETRY_AGAIN_MS, atMs = nowMs)
    }

    /** Over [cap]: keeps the records written at [nowMs], then the ones still blocking their song, then the most recently tried. */
    private fun capped(byId: Map<String, Failure>, cap: Int, nowMs: Long): List<Failure> {
        val all = byId.values.toList()
        return if (all.size <= cap) all
        else all.sortedWith(
            compareByDescending<Failure> { it.atMs >= nowMs }.thenByDescending { it.retryAtMs > nowMs }.thenByDescending { it.atMs },
        ).take(cap)
    }

    /** A record not touched for this long, whose song is not [pruned]'s `live`, is forgotten. Chosen, not measured. */
    const val FORGET_AFTER_MS = 90L * 24 * 60 * 60 * 1000

    /**
     * Pure (fourth and fifth fresh reviews): [failures] without the records whose retry date has passed ([nowMs]), whose song is not
     * wanted now ([live]: the taste window and the waiting list) and that were last tried more than [FORGET_AFTER_MS] ago. The
     * waiting list drops a blocked song and the infinite queue may add it again later, so a record keeps its counts that long.
     */
    fun pruned(failures: List<Failure>, nowMs: Long, live: Set<String>): List<Failure> =
        failures.filter { it.retryAtMs > nowMs || it.id in live || nowMs - it.atMs <= FORGET_AFTER_MS }

    /** [old] with one more failure of each of [ids] at [nowMs]: 7 days after the first, 30 days after any later one. */
    fun withFailures(old: List<Failure>, ids: Collection<String>, nowMs: Long, cap: Int = FAILED_CAP): List<Failure> {
        if (ids.isEmpty()) return old
        val byId = LinkedHashMap<String, Failure>()
        for (f in old) byId[f.id] = f
        for (id in ids) {
            if (id.isBlank()) continue
            byId[id] = failed(id, byId[id], nowMs)
        }
        return capped(byId, cap, nowMs)
    }

    /**
     * Third fresh review: [old] after a run that ended each of [ids] without a result (a failed resolve, a broken or stalled
     * connection, a throwing clip source or model). The [SOFT_ATTEMPTS_MAX]-th such run turns it into a failure ([withFailures]'s
     * back-off). One per run at most (a run plans a song once).
     */
    fun withSoftAttempts(old: List<Failure>, ids: Collection<String>, nowMs: Long, cap: Int = FAILED_CAP): List<Failure> {
        if (ids.isEmpty()) return old
        val byId = LinkedHashMap<String, Failure>()
        for (f in old) byId[f.id] = f
        for (id in ids) {
            if (id.isBlank()) continue
            val before = byId[id]
            val soft = (before?.soft ?: 0) + 1
            byId[id] = if (soft >= SOFT_ATTEMPTS_MAX) failed(id, before, nowMs)
            else Failure(id, before?.count ?: 0, maxOf(before?.retryAtMs ?: 0L, nowMs), soft, atMs = nowMs)
        }
        return capped(byId, cap, nowMs)
    }

    /** The songs tried at least once without a result and not blocked now: [plan] puts them last. */
    fun softAttempted(failures: List<Failure>, nowMs: Long): Set<String> =
        failures.filter { it.soft > 0 && it.retryAtMs <= nowMs }.mapTo(HashSet()) { it.id }

    /** [old] without [ids] (analysed now). */
    fun withoutFailures(old: List<Failure>, ids: Set<String>): List<Failure> =
        if (ids.isEmpty()) old else old.filterNot { it.id in ids }

    /** The songs still waiting for their retry at [nowMs]. */
    fun blocked(failures: List<Failure>, nowMs: Long): Set<String> =
        failures.filter { it.retryAtMs > nowMs }.mapTo(HashSet()) { it.id }

    // ---- what a failure says (second fresh review) ----

    /** Resolve failures in a row that end the run (the next periodic run tries again). Chosen, not measured. */
    const val MAX_RESOLVE_FAILURES_IN_A_ROW = 3

    /**
     * Pure: whether a failed resolve says something about the SONG. A background resolve skips the player's recoveries (guest
     * rotation, anonymous retry, web player), so a failure can be the session's, YouTube slowing down, the resolve's own timeout or
     * the player's 30-min refusal of that id: none of those marks the song. Only YouTube's own verdict on the song ([contentLevel],
     * `StreamResolutionException.contentLevel`: unavailable / not playable), and (third fresh review) only when the PREVIOUS song of
     * this run ended OK ([previousOk]: its clip downloaded with a 2xx answer and was analysed): an identity refusal also arrives as
     * UNPLAYABLE, and proof from earlier in the run, a cached clip or a 403 / empty answer does not show the session is fine now.
     */
    fun songUnavailable(contentLevel: Boolean, previousOk: Boolean): Boolean = contentLevel && previousOk

    /**
     * Pure: the no-result streak of a run. Every song that ends online without a result adds one: a failed resolve (YouTube's
     * verdicts on a song included) and, fourth fresh review, a stalled or cut download or a model error ([noResult]); an analysed
     * song ends it; offline, or any other outcome, leaves it as it is. [stop] after [MAX_RESOLVE_FAILURES_IN_A_ROW].
     */
    class ResolveStreak {
        var inARow = 0
            private set

        fun onSong(analysed: Boolean, noResult: Boolean, online: Boolean) {
            when {
                analysed -> inARow = 0
                noResult && online -> inARow++
            }
        }

        val stop: Boolean get() = inARow >= MAX_RESOLVE_FAILURES_IN_A_ROW
    }

    // ---- data on metered networks (fresh review) ----

    /** Clip bytes a day on a metered network (mobile data); none counted or capped on Wi-Fi. Chosen, not measured. */
    const val METERED_BYTES_PER_DAY = 40L * 1024 * 1024

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** The local day of [nowMs] ([offsetMs]: the time zone's offset at that moment). */
    fun dayOf(nowMs: Long, offsetMs: Int): Long = Math.floorDiv(nowMs + offsetMs, DAY_MS)

    /** Bytes fetched on metered networks on [day], from the stored `day<TAB>bytes` ([stored], null when none). */
    fun usedOn(stored: String?, day: Long): Long {
        val p = stored?.trim()?.split('\t') ?: return 0L
        if (p.size != 2 || p[0].toLongOrNull() != day) return 0L
        return p[1].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    }

    fun encodeUsed(day: Long, bytes: Long): String = "$day\t$bytes"

    /** A clip of [want] bytes still fits today's metered budget after [used]. */
    fun fits(used: Long, want: Long): Boolean = used + want <= METERED_BYTES_PER_DAY

    /**
     * The bytes that hold the first [seconds] of a stream of [length] bytes, from its [bitrate] (bits/s) or else its [durationSec],
     * with a quarter more for a variable bitrate (the ringtone's prefix rule); never more than [length]. Null when nothing is known.
     */
    fun prefixBytes(length: Long?, durationSec: Int?, bitrate: Int?, seconds: Int = CLIP_SECONDS): Long? {
        val byRate = if (bitrate != null && bitrate > 0) HEADER_SLACK_BYTES + (seconds * bitrate / 8.0 * 1.25).toLong() else null
        val byLength = if (length != null && length > 0 && durationSec != null && durationSec > 0) {
            HEADER_SLACK_BYTES + (length.toDouble() * seconds / durationSec * 1.25).toLong()
        } else null
        val want = byRate ?: byLength ?: return length?.takeIf { it > 0 }?.coerceAtMost(FALLBACK_BYTES)
        return if (length != null && length > 0) minOf(length, want) else want
    }
}
