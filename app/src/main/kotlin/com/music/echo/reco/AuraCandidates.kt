package iad1tya.echo.music.reco

/**
 * Owner 2026-12-20 («siento que domina más la cola de YouTube que toda la que hemos programado»; chose «Aura propone la mitad»):
 * the smart queue's batches stop being only YouTube's radio. Half of each batch's head is proposed by Aura — songs of the artists
 * Deezer and ListenBrainz call similar to the one the queue follows, the ones the user already likes first — and YouTube's radio
 * fills the other half. Every gate after this (style, language, faith, no-repeat, «No recomendar», the taste order) still decides.
 * Pure.
 */
object AuraCandidates {
    /** Artists Aura searches per batch. */
    const val ARTISTS_PER_BATCH = 4

    /** Songs of one artist offered per batch. */
    const val SONGS_PER_ARTIST = 3

    /** An artist used in one of the last batches waits for the others first. */
    const val ROTATION = 8

    /**
     * Which [related] artists (keys) to search for this batch: liked ones first (by [weight], most first), then the new ones in
     * their given order. Those in [recent] (most recent last) go after the rest; the current artists ([seeds]) never.
     */
    fun pickArtists(
        related: List<String>,
        seeds: Collection<String>,
        weight: (String) -> Double,
        recent: List<String>,
        count: Int = ARTISTS_PER_BATCH,
    ): List<String> {
        val seedKeys = seeds.mapTo(HashSet()) { it.trim().lowercase() }
        val pool = related.map { it.trim().lowercase() }.filter { it.isNotBlank() && it !in seedKeys }.distinct()
        if (pool.isEmpty() || count <= 0) return emptyList()
        val ranked = pool.withIndex()
            .sortedWith(compareByDescending<IndexedValue<String>> { weight(it.value).coerceAtLeast(0.0) }.thenBy { it.index })
            .map { it.value }
        val recentKeys = recent.takeLast(ROTATION).map { it.trim().lowercase() }
        val fresh = ranked.filter { it !in recentKeys }
        // Used longest ago first.
        val reused = recentKeys.filter { it in pool }.distinct()
        return (fresh + reused).take(count)
    }

    /**
     * YouTube's [theirs] and Aura's [ours] one and one (theirs first, so the song that follows the one playing stays the most
     * related), then the rest of each; the first time an id appears wins.
     */
    fun <T> interleave(theirs: List<T>, ours: List<T>, idOf: (T) -> String): List<T> {
        val out = ArrayList<T>(theirs.size + ours.size)
        val seen = HashSet<String>()
        fun add(t: T) { if (seen.add(idOf(t))) out.add(t) }
        val n = maxOf(theirs.size, ours.size)
        for (i in 0 until n) {
            theirs.getOrNull(i)?.let(::add)
            ours.getOrNull(i)?.let(::add)
        }
        return out
    }
}
