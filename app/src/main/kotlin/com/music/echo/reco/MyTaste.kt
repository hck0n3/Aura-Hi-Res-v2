package iad1tya.echo.music.reco

/**
 * Row 1684 (owner 2026-12-18, «Mi gusto»): what the screen shows of what Aura learned, made from data the app already keeps —
 * the taste model's weight of each artist ([TasteProfile.learnedArtistWeight]), the style of each artist as the smart queue reads it, the
 * hours of the last weeks' plays ([DayMixName.partOf]) and the plays kept per kind of output ([RouteTaste.playsPerRoute]).
 * Pure (no Android, no database): the ViewModel does the reads, once when the screen opens and after each edit.
 */
object MyTaste {
    /** Artists listed (the pinned ones are always listed, on top of these). */
    const val MAX_ARTISTS = 15

    /** Most played artists read as candidates. */
    const val CANDIDATES = 60

    const val MAX_STYLES = 6

    /** Below this many plays the hours (resp. the outputs) are not shown: a share of 3 plays says nothing. Not measured. */
    const val MIN_HOUR_PLAYS = 10
    const val MIN_ROUTE_PLAYS = 10

    data class Candidate(val id: String?, val name: String, val thumbnailUrl: String?)

    data class ArtistRow(
        val id: String?,
        val name: String,
        val thumbnailUrl: String?,
        val weight: Double,
        val pinned: Boolean,
        val less: Boolean,
    )

    /**
     * The artists the model weighs above zero, plus every pinned one: pinned first, then by weight (most first). The same artist
     * twice (by id, else by name) counts once, the first with a thumbnail winning.
     */
    fun topArtists(
        candidates: List<Candidate>,
        weightOf: (Candidate) -> Double,
        isPinned: (Candidate) -> Boolean,
        isLess: (Candidate) -> Boolean,
    ): List<ArtistRow> {
        val seen = LinkedHashMap<String, Candidate>()
        for (c in candidates) {
            val key = c.id?.takeIf { it.isNotBlank() } ?: ArtistTasteEdits.nameKey(c.name) ?: continue
            val prev = seen[key]
            if (prev == null || (prev.thumbnailUrl == null && c.thumbnailUrl != null)) seen[key] = c
        }
        val rows = seen.values.map { c -> ArtistRow(c.id, c.name, c.thumbnailUrl, weightOf(c), isPinned(c), isLess(c)) }
            .filter { it.pinned || it.weight > 0.0 }
            .sortedWith(compareByDescending<ArtistRow> { it.pinned }.thenByDescending { it.weight }.thenBy { it.name.lowercase() })
        val pins = rows.count { it.pinned }
        return rows.take(maxOf(MAX_ARTISTS, pins))
    }

    /** The styles of [artists] (style id or null, weight), as shares of the weight whose style is known: most first, at most [MAX_STYLES]. */
    fun topStyles(artists: List<Pair<String?, Double>>): List<Pair<String, Int>> {
        val sum = HashMap<String, Double>()
        for ((style, w) in artists) if (style != null && w > 0.0) sum.merge(style, w, Double::plus)
        return percents(sum.entries.sortedByDescending { it.value }.map { it.key to it.value })
            .filter { it.second > 0 }
            .take(MAX_STYLES)
    }

    /** Each part of the day's share of [hours] (the local hour of each play), in day order; null below [MIN_HOUR_PLAYS]. */
    fun dayParts(hours: List<Int>): List<Pair<DayMixName.Part, Int>>? {
        if (hours.size < MIN_HOUR_PLAYS) return null
        val count = hours.groupingBy { DayMixName.partOf(Math.floorMod(it, 24)) }.eachCount()
        val order = listOf(DayMixName.Part.MORNING, DayMixName.Part.AFTERNOON, DayMixName.Part.NIGHT, DayMixName.Part.LATE_NIGHT)
        return percents(order.map { it to (count[it] ?: 0).toDouble() })
    }

    /** Each kind of output's share of the plays kept per output; null below [MIN_ROUTE_PLAYS]. */
    fun routes(counts: Map<RouteTaste.Route, Int>): List<Pair<RouteTaste.Route, Int>>? {
        if (counts.values.sum() < MIN_ROUTE_PLAYS) return null
        return percents(RouteTaste.Route.entries.map { it to (counts[it] ?: 0).toDouble() })
    }

    /** Whole percents that add up to 100 (largest remainder), in the order given; all zero when nothing was counted. */
    fun <K> percents(values: List<Pair<K, Double>>): List<Pair<K, Int>> {
        val total = values.sumOf { it.second.coerceAtLeast(0.0) }
        if (total <= 0.0) return values.map { it.first to 0 }
        val exact = values.map { it.second.coerceAtLeast(0.0) * 100.0 / total }
        val floors = exact.map { it.toInt() }.toMutableList()
        var left = 100 - floors.sum()
        exact.indices.sortedByDescending { exact[it] - floors[it] }.forEach { i -> if (left > 0) { floors[i]++; left-- } }
        return values.mapIndexed { i, (k, _) -> k to floors[i] }
    }
}
