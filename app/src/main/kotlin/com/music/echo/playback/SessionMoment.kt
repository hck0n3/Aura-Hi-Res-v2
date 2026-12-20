package iad1tya.echo.music.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Registry row 1690 (owner 2026-12-18, «Detectar el momento: si estás haciendo ejercicio, concentrado o de fiesta, por el ritmo de
 * lo que pones y lo que saltas, y seguir ese momento»; UI chosen: a chip in the queue). Pure, no Android types.
 *
 * What one song says ([paceOf]): its genre class as «Transición DJ» already knows it ([DjGenreTable.GenreClass]: ENERGETIC = fast,
 * SOFT = calm; reggaetón is energetic at ~95 BPM, so the class wins) and otherwise its measured tempo (≥ [FAST_BPM] fast, ≤ [CALM_BPM]
 * calm). Rock, a tempo in between or nothing known: no vote at all.
 *
 * The vote of one song that ended ([Tracker.onSong]): heard to its end, its own pace; skipped early, the OTHER pace (skipping slow
 * songs says «fast»). Only the last [WINDOW] votes count.
 *
 * The rule, with hysteresis (it never flips per song):
 *  · Enter: no moment and at least [ENTER_VOTES] of the last [WINDOW] votes are one pace, at least [ENTER_HEARD] of them songs heard
 *    to the end. Fast → [Moment.PARTY] on a speaker in the evening ([isPartyHour]), else [Moment.EXERCISE]; calm → [Moment.RELAX] at
 *    night ([QueueEnergy.isNight]), else [Moment.FOCUS]. The kind is decided once, on entering.
 *  · Leave: at least [LEAVE_VOTES] of the last [WINDOW] votes are the other pace (then the other pace may enter on the same rule).
 *  · A pause longer than [SESSION_GAP_MS] starts a new session: votes, moment and the user's choice are forgotten.
 *  · The user's choice in the chip ([Tracker.choose]) sticks for the session; «Quitar» stops detecting for the session.
 *
 * Every number here is a chosen value, not measured.
 */
internal object SessionMoment {

    enum class Moment(val key: String, val fast: Boolean) {
        EXERCISE("exercise", true),
        PARTY("party", true),
        FOCUS("focus", false),
        RELAX("relax", false),
    }

    enum class Pace { FAST, CALM }

    /** Not measured: a tempo at or above this is fast (workout / dance). */
    const val FAST_BPM = 118.0

    /** Not measured: a tempo at or below this is calm. */
    const val CALM_BPM = 100.0

    /** Not measured: a calm moment lifts only tempos under the reggaetón/dembow band (~88–105 BPM, energetic though slow). */
    const val CALM_LIFT_BPM = 85.0

    /** Not measured: the last votes that count. */
    const val WINDOW = 6

    /** Not measured: votes of one pace among the last [WINDOW] to enter a moment. */
    const val ENTER_VOTES = 4

    /** Not measured: of those, songs heard to the end (skips alone never start a moment). */
    const val ENTER_HEARD = 2

    /** Not measured: votes of the other pace among the last [WINDOW] to leave it. */
    const val LEAVE_VOTES = 4

    /** Not measured: a pause this long starts a new listening session. */
    const val SESSION_GAP_MS = 45L * 60_000L

    /** Not measured: the most places a fitting song moves up in an infinite-queue batch (inside `TailRerank.PULL_CAP`). */
    const val QUEUE_RANKS = 2.0

    /** Party hours, local time: from 20:00 to 03:59. Not measured. */
    fun isPartyHour(hour: Int): Boolean = hour >= 20 || hour < 4

    /** The pace of one song: its genre class first, then its tempo; null = no vote. */
    fun paceOf(genre: DjGenreTable.GenreClass?, tempo: Double?): Pace? = when {
        genre == DjGenreTable.GenreClass.ENERGETIC -> Pace.FAST
        genre == DjGenreTable.GenreClass.SOFT -> Pace.CALM
        tempo == null || tempo <= 0.0 -> null
        tempo >= FAST_BPM -> Pace.FAST
        tempo <= CALM_BPM -> Pace.CALM
        else -> null
    }

    /** The kind of moment a [pace] starts at [hour] on a speaker or not. */
    fun kindOf(pace: Pace, hour: Int, speaker: Boolean): Moment = when (pace) {
        Pace.FAST -> if (speaker && isPartyHour(hour)) Moment.PARTY else Moment.EXERCISE
        Pace.CALM -> if (QueueEnergy.isNight(hour)) Moment.RELAX else Moment.FOCUS
    }

    /**
     * How well a queue candidate of [tempo] fits [moment]: 1 when it does, else 0. A lift only, never a demotion: a tempo reading
     * can be half or double the real one, and a danceable style can sit under [FAST_BPM]. Unknown tempo: 0.
     */
    fun fit(moment: Moment, tempo: Double?, genre: DjGenreTable.GenreClass? = null): Double = when {
        // Row 1710: the genre class first, as [paceOf] reads a song (reggaetón is energetic at ~95 BPM); works without «Transición DJ».
        genre == DjGenreTable.GenreClass.ENERGETIC -> if (moment.fast) 1.0 else 0.0
        genre == DjGenreTable.GenreClass.SOFT -> if (moment.fast) 0.0 else 1.0
        tempo == null || tempo <= 0.0 -> 0.0
        moment.fast -> if (tempo >= FAST_BPM) 1.0 else 0.0
        else -> if (tempo <= CALM_LIFT_BPM) 1.0 else 0.0
    }

    /** What the queue shows: the moment and whether the user chose it. */
    data class Active(val moment: Moment, val chosen: Boolean)

    /** One vote: the pace it is for and whether the song was heard to its end. */
    class Vote(val pace: Pace, val heard: Boolean)

    /** Pure: the moment after [votes] (oldest first, at most [WINDOW] read) when [current] was active. */
    fun decide(current: Moment?, votes: List<Vote>, hour: Int, speaker: Boolean): Moment? {
        val last = votes.takeLast(WINDOW)
        if (current != null) {
            val mine = if (current.fast) Pace.FAST else Pace.CALM
            if (last.count { it.pace != mine } < LEAVE_VOTES) return current
        }
        for (pace in Pace.values()) {
            val forIt = last.filter { it.pace == pace }
            if (forIt.size >= ENTER_VOTES && forIt.count { it.heard } >= ENTER_HEARD) return kindOf(pace, hour, speaker)
        }
        return null
    }

    /** Change reported by [Tracker.onSong], for one log line (counts and the moment id only). */
    class Change(val from: Moment?, val to: Moment?, val votes: Int)

    /**
     * The session's moment. Written on the player (main) thread only; [active] is read from any thread.
     */
    class Tracker {
        private val votes = ArrayDeque<Vote>()
        private var lastAtMs = Long.MIN_VALUE
        private var stopped = false
        private val _active = MutableStateFlow<Active?>(null)
        val active: StateFlow<Active?> = _active

        /** The moment the queue follows now, or null. */
        val moment: Moment? get() = _active.value?.moment

        /** A song started ([nowMs] elapsed realtime): a pause longer than [SESSION_GAP_MS] ends the old session first. */
        fun touch(nowMs: Long) = newSessionIfIdle(nowMs)

        private fun newSessionIfIdle(nowMs: Long) {
            if (lastAtMs != Long.MIN_VALUE && nowMs - lastAtMs > SESSION_GAP_MS) {
                votes.clear()
                stopped = false
                _active.value = null
            }
            lastAtMs = nowMs
        }

        /**
         * A song ended: [pace] its pace (null = no vote), [heard] to its end (false = skipped early), at [hour] on a speaker or not,
         * at [nowMs] (elapsed realtime). Returns the change of moment, or null.
         */
        fun onSong(pace: Pace?, heard: Boolean, hour: Int, speaker: Boolean, nowMs: Long): Change? {
            newSessionIfIdle(nowMs)
            if (pace == null) return null
            val vote = if (heard) pace else if (pace == Pace.FAST) Pace.CALM else Pace.FAST
            votes.addLast(Vote(vote, heard))
            while (votes.size > WINDOW) votes.removeFirst()
            val now = _active.value
            if (stopped || now?.chosen == true) return null
            val next = decide(now?.moment, votes.toList(), hour, speaker)
            if (next == now?.moment) return null
            _active.value = next?.let { Active(it, chosen = false) }
            return Change(now?.moment, next, votes.size)
        }

        /** The user's pick in the chip: another moment (sticks for the session) or null («Quitar»: no moment, no detection). */
        fun choose(moment: Moment?, nowMs: Long) {
            newSessionIfIdle(nowMs)
            stopped = moment == null
            _active.value = moment?.let { Active(it, chosen = true) }
        }
    }
}
