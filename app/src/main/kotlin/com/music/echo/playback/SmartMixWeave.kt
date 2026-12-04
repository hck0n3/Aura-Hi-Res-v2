package iad1tya.echo.music.playback

import kotlin.random.Random

/**
 * «Mezcla inteligente» (owner-approved, like Spotify's Smart Shuffle): the pure half — the order of the list's own songs,
 * which songs may be suggested, where they go in the queue and what «Quitar todas las sugerencias» removes. No Android or
 * media3 types, so every rule is pinned by SmartMixWeaveTest.
 */
object SmartMixWeave {
    /** Never more suggestions than this in one mix. */
    const val MAX_SUGGESTIONS = 30

    /** One slot in every [PERIOD] is a suggestion: positions 3, 6, 9… (1-based) of the first `3 × K`. */
    const val PERIOD = 3

    /** K: how many suggestions a list of [ownCount] songs gets — one per three songs, at most [MAX_SUGGESTIONS]. */
    fun suggestionCount(ownCount: Int): Int = minOf(MAX_SUGGESTIONS, ownCount / PERIOD).coerceAtLeast(0)

    /**
     * The list's own songs in the order its «Aleatorio» button plays them — never heard in this lap first, then the heard
     * ones, each half shuffled — plus the artist spacing the player applies to a shuffle ([ShuffleOrdering.spaceArtists]),
     * which a smart mix does not get from the player because it plays with shuffle off. Spacing never moves a song across
     * the heard/unheard boundary.
     */
    fun <T> orderOwn(songs: List<T>, heard: (T) -> Boolean, artistOf: (T) -> String?, random: Random): List<T> {
        val (unheard, played) = songs.partition { !heard(it) }
        val base = unheard.shuffled(random) + played.shuffled(random)
        val n = base.size
        if (n < 3) return base
        val keys = HashMap<String, Int>()
        val artistKey = IntArray(n) { i ->
            artistOf(base[i])?.takeIf { it.isNotBlank() }?.let { keys.getOrPut(it) { keys.size + 1 } }
                ?: ShuffleOrdering.ARTIST_UNKNOWN
        }
        val groupKey = IntArray(n) { i -> if (i < unheard.size) 0 else 1 }
        val counts = artistKey.filter { it != ShuffleOrdering.ARTIST_UNKNOWN }.groupingBy { it }.eachCount()
        val window = ShuffleOrdering.artistWindowFor(counts.size, n, counts.values.maxOrNull() ?: 0)
        val order = ShuffleOrdering.spaceArtists(IntArray(n) { it }, artistKey, groupKey, window)
        return order.map { base[it] }
    }

    /**
     * Up to [limit] suggestions from [candidates], in their order: never a song of the list ([excludedIds]), one already in
     * the library or liked ([isOwned] — a smart mix brings music the user does not have yet), one marked «No me gusta»
     * (song, artist or album: [isDisliked]) or one known to be unavailable; each id once.
     */
    fun <T> pickSuggestions(
        candidates: List<T>,
        limit: Int,
        id: (T) -> String,
        excludedIds: Set<String>,
        isOwned: (T) -> Boolean,
        isDisliked: (T) -> Boolean,
        isUnavailable: (String) -> Boolean,
    ): List<T> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<T>(limit)
        for (c in candidates) {
            val cid = id(c)
            if (cid in excludedIds || !seen.add(cid)) continue
            // [isOwned] last: it may be a database read.
            if (isDisliked(c) || isUnavailable(cid) || isOwned(c)) continue
            out += c
            if (out.size == limit) break
        }
        return out
    }

    /**
     * The queue: [own] untouched, with the first K [suggestions] at positions 3, 6, 9… — never first, never two in a row.
     *
     * Adapted from N-Zik-Group/N-Zik@e769d0a (GPL-3.0), `playback/utils/SmartShuffleRecommendations.kt`
     * (`recommendationGaps` + `spreadSmartShuffleRecommendations`): walk the gaps before and between the own songs and drop
     * each suggestion into its gap, so neither group is reordered. N-Zik spreads them evenly from a RANDOM offset over the
     * whole queue, which can open the queue with one or put two together; here suggestion `i` goes into the fixed gap
     * `(i + 1) × (PERIOD - 1)`, i.e. after every two own songs.
     */
    fun <T> weave(own: List<T>, suggestions: List<T>): List<T> {
        val k = minOf(suggestions.size, suggestionCount(own.size))
        if (k == 0) return own
        val gaps = IntArray(k) { i -> (i + 1) * (PERIOD - 1) }
        return buildList(own.size + k) {
            var next = 0
            for (gap in 0..own.size) {
                while (next < k && gaps[next] == gap) add(suggestions[next++])
                own.getOrNull(gap)?.let(::add)
            }
        }
    }

    /**
     * What «Quitar todas las sugerencias» (and turning shuffle on during a mix) removes: every flagged index except [keep]
     * (the song playing now), as contiguous ranges from the END of the queue first, so removing one never shifts the
     * indices of the next.
     */
    fun removalRanges(flags: List<Boolean>, keep: Int): List<IntRange> {
        val ranges = ArrayList<IntRange>()
        var i = flags.size - 1
        while (i >= 0) {
            if (flags[i] && i != keep) {
                val last = i
                while (i - 1 >= 0 && flags[i - 1] && i - 1 != keep) i--
                ranges += i..last
            }
            i--
        }
        return ranges
    }

    /** The own playlist a queue's shuffle context names (`PL:<local id>`, [ShuffleContexts.playlist]); null for any other. */
    fun sourcePlaylistId(contextId: String?): String? {
        val prefix = ShuffleContexts.playlist("")
        return contextId?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotBlank() }
    }
}
