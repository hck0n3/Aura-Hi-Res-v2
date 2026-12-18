package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow

/**
 * Registry row 1674 (owner 2026-12-18, «Cansancio de canciones»: «si una canción sonó demasiado esta semana, descansa unos días
 * en Inicio y en los mixes, para que no se sienta siempre lo mismo»): a song with [TIRED_PLAYS] or more full listens
 * ([OnRepeat.isFullListen]) in the last [WINDOW_DAYS] days is «tired» and rests [REST_DAYS] days from the last of those listens.
 * Resting only takes it out of the suggestion shelves Inicio builds itself ([rest]); never out of «En repetición», the user's
 * lists, the library, search or anything the user picks or queues.
 *
 * Pure (no Android, no database): HomeViewModel does the reads and passes the rows in. Values given by the owner, adjustable.
 */
object SongFatigue {
    /** How far back the full listens are counted. */
    const val WINDOW_DAYS = 7L

    /** This many full listens in [WINDOW_DAYS] and the song is tired. */
    const val TIRED_PLAYS = 8

    /** How long a tired song rests, from the last of those listens. */
    const val REST_DAYS = 3L

    private const val DAY_MS = 86_400_000L

    /** The songs with at least [TIRED_PLAYS] listens of any kind in [plays]: only these need their length read. */
    fun candidates(plays: List<StatsPlayRow>): List<String> =
        plays.groupingBy { it.songId }.eachCount().filterValues { it >= TIRED_PLAYS }.keys.sorted()

    /**
     * The songs resting at [nowStored] (now as a stored `event.timestamp`): at least [TIRED_PLAYS] full listens in the
     * [WINDOW_DAYS] before it, the last of them less than [REST_DAYS] ago. [durationSec]: each candidate's length in seconds
     * (missing or ≤ 0 = unknown, as [OnRepeat.isFullListen] reads it).
     */
    fun tired(plays: List<StatsPlayRow>, durationSec: Map<String, Int>, nowStored: Long): Set<String> {
        val since = nowStored - WINDOW_DAYS * DAY_MS
        val full = HashMap<String, Int>()
        val last = HashMap<String, Long>()
        for (play in plays) {
            if (play.timestamp <= since || play.timestamp > nowStored) continue
            if (!OnRepeat.isFullListen(play.playTime, durationSec[play.songId] ?: -1)) continue
            full[play.songId] = (full[play.songId] ?: 0) + 1
            if (play.timestamp > (last[play.songId] ?: Long.MIN_VALUE)) last[play.songId] = play.timestamp
        }
        return full.filter { (id, n) -> n >= TIRED_PLAYS && nowStored < last.getValue(id) + REST_DAYS * DAY_MS }.keys
    }

    /**
     * [items] without the [tired] songs — unless that leaves fewer than half of them: then [items] as they came (the same
     * instance), so resting never empties or thins a shelf.
     */
    fun <T> rest(items: List<T>, tired: Set<String>, id: (T) -> String): List<T> {
        if (tired.isEmpty() || items.isEmpty()) return items
        val left = items.filterNot { id(it) in tired }
        return if (left.size * 2 < items.size) items else left
    }
}
