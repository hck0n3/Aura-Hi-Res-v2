package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow
import kotlin.math.pow

/**
 * Registry row 1673 (owner 2026-12-18, «Canciones en repetición»: «Aura aprende qué CANCIONES exactas te encantan, no solo
 * artistas, y te las devuelve en una sección de Inicio»): Inicio's «En repetición» shelf (the old «Lo más escuchado este mes»,
 * which only summed listening time) ranks each song by its listens of the last [DAYS] days read from the local `event` table:
 * a full listen counts more than a partial one, each listen counts less the older it is, and a liked song a little more.
 * A song heard once is not «on repeat» ([MIN_PLAYS]).
 *
 * Pure (no Android, no database): HomeViewModel does the reads and passes the rows in.
 */
object OnRepeat {
    /** How far back the listens are read. */
    const val DAYS = 30L

    /** A listen from this many days ago counts half as much as one today. Not measured: a week, so «now» wins. */
    const val HALF_LIFE_DAYS = 7.0

    /** A listen of at least this share of the song is a full listen. Not measured. */
    const val FULL_LISTEN_SHARE = 0.8

    /** What a partial listen (or one heard on another device, with no listening time here) counts, against 1 for a full one. */
    const val PARTIAL_WEIGHT = 0.5

    /** A liked song's score is multiplied by this. Not measured: a nudge between songs heard about as much. */
    const val LIKED_BOOST = 1.25

    /** Fewer listens than this in the window and the song is not on repeat. */
    const val MIN_PLAYS = 2

    /** How many songs are read from the database, at most (the most listened first). */
    const val CANDIDATES = 80

    /** The shelf's length. */
    const val SIZE = 25

    private const val DAY_MS = 86_400_000L

    /** What the shelf needs of a stored song: its length in seconds (≤ 0 = unknown) and whether it is liked. */
    data class Info(val durationSec: Int, val liked: Boolean)

    /**
     * A full listen: at least [FULL_LISTEN_SHARE] of the song. A listen with no listening time (one another device heard) is
     * never full; with the length unknown it is not full either (fresh review: the history keeps listens from about 30 s on, so
     * eight skips of a song with no stored length would have made it «tired»). It still counts as a partial listen.
     */
    fun isFullListen(playTimeMs: Long, durationSec: Int): Boolean = when {
        playTimeMs <= 0L -> false
        durationSec <= 0 -> false
        else -> playTimeMs >= FULL_LISTEN_SHARE * durationSec * 1000.0
    }

    /** The songs with at least [MIN_PLAYS] listens in [plays], most listens first (a tie: the latest heard), at most [CANDIDATES]. */
    fun candidates(plays: List<StatsPlayRow>): List<String> {
        val count = HashMap<String, Int>()
        val latest = HashMap<String, Long>()
        for (play in plays) {
            count[play.songId] = (count[play.songId] ?: 0) + 1
            if (play.timestamp > (latest[play.songId] ?: Long.MIN_VALUE)) latest[play.songId] = play.timestamp
        }
        return count.keys.filter { count.getValue(it) >= MIN_PLAYS }
            .sortedWith(compareByDescending<String> { count.getValue(it) }.thenByDescending { latest.getValue(it) }.thenBy { it })
            .take(CANDIDATES)
    }

    /**
     * The shelf's order: the songs of [info] (read for [candidates]) by score, highest first (a tie: the latest heard); the caller
     * filters and keeps [SIZE]. [nowStored] is now as a stored `event.timestamp` (local wall-clock time read as UTC). A song [info]
     * lacks is left out.
     */
    fun rank(plays: List<StatsPlayRow>, info: Map<String, Info>, nowStored: Long): List<String> {
        val score = HashMap<String, Double>()
        val count = HashMap<String, Int>()
        val latest = HashMap<String, Long>()
        for (play in plays) {
            val song = info[play.songId] ?: continue
            val ageDays = (nowStored - play.timestamp).coerceAtLeast(0L).toDouble() / DAY_MS
            val weight = if (isFullListen(play.playTime, song.durationSec)) 1.0 else PARTIAL_WEIGHT
            score[play.songId] = (score[play.songId] ?: 0.0) + weight * 0.5.pow(ageDays / HALF_LIFE_DAYS)
            count[play.songId] = (count[play.songId] ?: 0) + 1
            if (play.timestamp > (latest[play.songId] ?: Long.MIN_VALUE)) latest[play.songId] = play.timestamp
        }
        fun final(id: String) = score.getValue(id) * if (info.getValue(id).liked) LIKED_BOOST else 1.0
        return score.keys.filter { count.getValue(it) >= MIN_PLAYS }
            .sortedWith(compareByDescending<String> { final(it) }.thenByDescending { latest.getValue(it) }.thenBy { it })
    }
}
