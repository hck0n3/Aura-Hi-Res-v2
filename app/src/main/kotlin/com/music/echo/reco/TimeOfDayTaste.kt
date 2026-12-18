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
     * Row 1683 (owner 2026-12-18, «Que la cola mire la hora»): the places an infinite-queue song of an artist he plays at this
     * part of the day moves up, inside the same cap as the other lifts (`TailRerank.PULL_CAP`). Below the learned chain
     * (`SongChainMemory`: 2.5 for an artist, 3 for a song) and the route (`RouteTaste.QUEUE_RANKS`, 3): a small nudge. Not measured.
     */
    const val QUEUE_RANKS = 2.0

    /** The key [hourArtists] and its readers share: a primary artist's name, trimmed and lowercase; null when blank. */
    fun artistKey(name: String?): String? = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /**
     * Row 1683: the primary artists of [topIds] (the hour's most played songs, from [topIds]), by [artistOf] song id. Empty with fewer
     * than [MIN_SONGS] songs, the floor under which the mix is also as before.
     */
    fun hourArtists(topIds: List<String>, artistOf: Map<String, String?>): Set<String> {
        if (topIds.distinct().size < MIN_SONGS) return emptySet()
        return topIds.mapNotNullTo(HashSet()) { artistKey(artistOf[it]) }
    }

    /** Row 1683 review: on fewer distinct days than this at the part of the day, «Sueles escuchar a X a esta hora» is not true yet. */
    const val MIN_ARTIST_DAYS = 2

    /**
     * Row 1683 review (2026-12-18): of [plays], the primary artists (by [artistOf] song id, keyed as [artistKey]) he played at
     * [bucket]'s hours on at least [MIN_ARTIST_DAYS] different days, counting only the plays after [forgottenAt] (a stored
     * `event.timestamp`, or null) for that artist («Olvidar» in «Mi gusto», row 1684). A night's day starts at 5 h, so one night
     * that crosses midnight is one day.
     */
    fun steadyArtists(
        plays: List<StatsPlayRow>,
        bucket: Int,
        artistOf: Map<String, String?>,
        forgottenAt: (String) -> Long?,
    ): Set<String> {
        val days = HashMap<String, HashSet<Long>>()
        for (play in plays) {
            if (bucketOf(hourOfStored(play.timestamp)) != bucket) continue
            val artist = artistKey(artistOf[play.songId]) ?: continue
            val forgotten = forgottenAt(artist)
            if (forgotten != null && play.timestamp <= forgotten) continue
            days.getOrPut(artist) { HashSet() }.add(Math.floorDiv(play.timestamp - DAY_START_MS, 86_400_000L))
        }
        return days.filterValues { it.size >= MIN_ARTIST_DAYS }.keys
    }

    private const val DAY_START_MS = 5 * 3_600_000L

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
