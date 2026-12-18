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
     */
    fun plan(
        tasteNewestFirst: List<String>,
        pending: List<String>,
        known: Set<String>,
        blocked: Set<String>,
        isLocal: (String) -> Boolean,
        max: Int,
    ): List<String> =
        (tasteNewestFirst + pending).asSequence()
            .filter { it.isNotBlank() && it !in known && it !in blocked && !isLocal(it) }
            .distinct().take(max).toList()

    // ---- songs that could not be analysed (fresh review) ----

    /** After a first failure a song waits this long before it is tried again. Chosen, not measured. */
    const val RETRY_FIRST_MS = 7L * 24 * 60 * 60 * 1000

    /** After a second (or later) failure. Chosen, not measured. */
    const val RETRY_AGAIN_MS = 30L * 24 * 60 * 60 * 1000

    /** Failed songs remembered at most (the ones whose retry comes soonest are forgotten first). Chosen, not measured. */
    const val FAILED_CAP = 1000

    /** A song that could not be analysed (no stream, too short, not decodable, too slow), [count] times, next tried at [retryAtMs]. */
    class Failure(val id: String, val count: Int, val retryAtMs: Long)

    fun encodeFailure(f: Failure): String = "${f.id}\t${f.count}\t${f.retryAtMs}"

    fun decodeFailure(line: String): Failure? {
        val p = line.split('\t')
        if (p.size != 3 || p[0].isBlank()) return null
        val count = p[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
        return Failure(p[0], count, p[2].toLongOrNull() ?: return null)
    }

    /** [old] with one more failure of each of [ids] at [nowMs]: 7 days after the first, 30 days after any later one. */
    fun withFailures(old: List<Failure>, ids: Collection<String>, nowMs: Long, cap: Int = FAILED_CAP): List<Failure> {
        if (ids.isEmpty()) return old
        val byId = LinkedHashMap<String, Failure>()
        for (f in old) byId[f.id] = f
        for (id in ids) {
            if (id.isBlank()) continue
            val count = (byId[id]?.count ?: 0) + 1
            byId[id] = Failure(id, count, nowMs + if (count == 1) RETRY_FIRST_MS else RETRY_AGAIN_MS)
        }
        val all = byId.values.toList()
        return if (all.size <= cap) all else all.sortedByDescending { it.retryAtMs }.take(cap)
    }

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
     * `StreamResolutionException.contentLevel`: unavailable / not playable), and only once a resolve of this run succeeded (the
     * session is proven fine: an identity refusal also arrives as UNPLAYABLE).
     */
    fun songUnavailable(contentLevel: Boolean, resolvedThisRun: Boolean): Boolean = contentLevel && resolvedThisRun

    /** Pure: the resolve-failure streak of a run: [failed] adds one, anything else ends it; [stop] after [MAX_RESOLVE_FAILURES_IN_A_ROW]. */
    class ResolveStreak {
        var inARow = 0
            private set

        fun record(failed: Boolean) {
            inARow = if (failed) inARow + 1 else 0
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
