package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow
import kotlin.random.Random

/**
 * Registry row 1622 (owner 2026-12-18, «Mix según la hora»): Inicio's «Mix de la mañana / de la tarde / de la noche» leans on
 * what the user actually plays at those hours, read from the local `event` table (the last [DAYS] days only, never the whole
 * history; no network). With fewer than [MIN_SONGS] songs played at those hours the mix is exactly the one it was before.
 *
 * Pure (no Android, no database): HomeViewModel does the reads and passes the rows in.
 */
object TimeOfDayTaste {
    /** How far back the hour's listening is read. Not measured: four weeks, so each part of the day has had several days. */
    const val DAYS = 28L

    /** Fewer distinct songs than this at the hour, and the mix is as before (the mix's own floor of 4 songs). */
    const val MIN_SONGS = 4

    /** How many of the hour's most played songs are read from the database, at most. */
    const val CANDIDATES = 20

    /** Of the mix's [SIZE] songs, up to this many are the hour's own; the rest come from the pool as before. Not measured. */
    const val HOUR_SHARE = 8

    /** The mix's length (as before). */
    const val SIZE = 12

    /** 0 = morning (5-11 h), 1 = afternoon (12-18 h), 2 = night: the mix's own buckets. */
    fun bucketOf(hour: Int): Int = when (hour) {
        in 5..11 -> 0
        in 12..18 -> 1
        else -> 2
    }

    /** The hour of a stored `event.timestamp` (local wall-clock time read as UTC, as `ListeningStats.fromStored` reads it). */
    fun hourOfStored(ms: Long): Int = Math.floorMod(Math.floorDiv(ms, 3_600_000L), 24L).toInt()

    /** The songs played most at [bucket]'s hours, most first (a tie: the latest played first), at most [CANDIDATES]. */
    fun topIds(plays: List<StatsPlayRow>, bucket: Int): List<String> {
        val count = HashMap<String, Int>()
        val latest = HashMap<String, Long>()
        for (play in plays) {
            if (bucketOf(hourOfStored(play.timestamp)) != bucket) continue
            count[play.songId] = (count[play.songId] ?: 0) + 1
            if (play.timestamp > (latest[play.songId] ?: Long.MIN_VALUE)) latest[play.songId] = play.timestamp
        }
        return count.keys
            .sortedWith(compareByDescending<String> { count.getValue(it) }.thenByDescending { latest.getValue(it) })
            .take(CANDIDATES)
    }

    /**
     * The mix: up to [HOUR_SHARE] of [hourSongs] (the hour's most played, picked by [seed]), then [pool] (taken as before, by
     * [seed]) up to [SIZE] with no song twice, in an order set by [seed]. Null when [hourSongs] has fewer than [MIN_SONGS]: the
     * caller then builds the mix as before.
     */
    fun <T> mix(hourSongs: List<T>, pool: List<T>, seed: Long, id: (T) -> String): List<T>? {
        val own = hourSongs.distinctBy(id)
        if (own.size < MIN_SONGS) return null
        val picked = own.shuffled(Random(seed)).take(HOUR_SHARE)
        val taken = picked.mapTo(HashSet(), id)
        val rest = pool.shuffled(Random(seed)).filter { taken.add(id(it)) }
        return (picked + rest).take(SIZE).shuffled(Random(seed + 1))
    }
}
