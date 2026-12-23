package iad1tya.echo.music.reco

/** Row 2161: which songs «Recomendado para ti (IA)» keeps. Pure. */
object DailyListPlan {
    /** Songs per main artist while there is anything else to offer, as the weekly discovery. */
    const val PER_ARTIST = 2

    /**
     * [chosen] plus songs of [from], in order, up to [limit]: never the same song twice ([keyOf]), at most [perArtist] per
     * [artistOf]. While that leaves the list short, the cap opens one song at a time (up to [maxPerArtist]), so no artist takes the
     * rest of the list.
     */
    fun <T> fill(
        chosen: List<T>,
        from: List<T>,
        limit: Int,
        keyOf: (T) -> String,
        artistOf: (T) -> String,
        perArtist: Int = PER_ARTIST,
        maxPerArtist: Int = Int.MAX_VALUE,
    ): List<T> {
        val out = ArrayList(chosen)
        val keys = chosen.mapTo(HashSet(), keyOf)
        val count = HashMap<String, Int>()
        chosen.forEach { count.merge(artistOf(it), 1, Int::plus) }
        var cap = perArtist
        while (out.size < limit) {
            var capped = false
            for (item in from) {
                if (out.size >= limit) break
                val key = keyOf(item)
                if (key in keys) continue
                val artist = artistOf(item)
                if ((count[artist] ?: 0) >= cap) {
                    capped = true
                    continue
                }
                keys += key
                count.merge(artist, 1, Int::plus)
                out += item
            }
            if (!capped || cap >= maxPerArtist) break
            cap++
        }
        return out
    }
}
