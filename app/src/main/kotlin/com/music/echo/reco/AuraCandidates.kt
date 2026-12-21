package iad1tya.echo.music.reco

/**
 * Owner 2026-12-20 («siento que domina más la cola de YouTube que toda la que hemos programado»; chose «Aura propone la mitad»):
 * the smart queue's batches stop being only YouTube's radio. Half of each batch's head is proposed by Aura — songs of the artists
 * Deezer and ListenBrainz call similar to the one the queue follows, the ones the user already likes first — and YouTube's radio
 * fills the other half. Every gate after this (style, language, faith, no-repeat, «No recomendar», the taste order) still decides.
 * Owner 2026-12-21 («Aura primero, YouTube rellena»): Aura's songs come first and YouTube's only fill after them ([balance]).
 * Pure.
 */
object AuraCandidates {
    /** Songs of one artist offered per batch. */
    const val SONGS_PER_ARTIST = 4

    /** The most artists searched for one batch. */
    const val MAX_ARTISTS_PER_BATCH = 8

    /**
     * The songs Aura proposes for one batch. Owner 2026-12-21 («Aura primero, YouTube rellena»): always this many, whatever YouTube
     * brought, also when YouTube brought none (it was half of YouTube's batch, at most this).
     */
    const val MAX_OWN_PER_BATCH = 24

    /** How many artists to search for [target] songs. */
    fun artistsFor(target: Int): Int = ((target + SONGS_PER_ARTIST - 1) / SONGS_PER_ARTIST).coerceIn(0, MAX_ARTISTS_PER_BATCH)

    /** An artist used in one of the last batches waits for the others first. */
    const val ROTATION = 8

    /**
     * Which [related] artists (keys) to search for this batch: liked ones first (by [weight], most first), then the new ones in
     * their given order. Those in [recent] (most recent last) go after the rest; the current artists ([seeds]) and the [excluded]
     * ones («No recomendar», lowercased names) never.
     */
    fun pickArtists(
        related: List<String>,
        seeds: Collection<String>,
        weight: (String) -> Double,
        recent: List<String>,
        count: Int,
        excluded: Set<String> = emptySet(),
    ): List<String> {
        val seedKeys = seeds.mapTo(HashSet()) { it.trim().lowercase() }
        val pool = related.map { it.trim().lowercase() }.filter { it.isNotBlank() && it !in seedKeys && it !in excluded }.distinct()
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
     * Owner 2026-12-21 («Aura primero, YouTube rellena»): the batch is Aura's [ours] first, in Aura's order, then every song of YouTube's
     * [theirs] not proposed by Aura. Nothing of YouTube's is cut before the gates: when a gate turns some of Aura's songs away, YouTube's
     * still fill the batch. The first time an id appears wins.
     */
    fun <T> balance(theirs: List<T>, ours: List<T>, idOf: (T) -> String): List<T> {
        val seen = HashSet<String>()
        return (ours + theirs).filter { seen.add(idOf(it)) }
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
