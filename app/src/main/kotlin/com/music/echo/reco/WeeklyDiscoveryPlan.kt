package iad1tya.echo.music.reco

import iad1tya.echo.music.playback.NoRepeatKey

/**
 * «Descubrimiento semanal» (owner 2026-12-03): which candidates make the week's list. Pure: the worker gathers the candidates
 * (in the order of its sources) and the user's «already known» sets, this decides.
 *
 *  - Nothing the user knows: not by id, not by the song's identity (`title|artist`, [NoRepeatKey] — the same song arrives
 *    under several ids), nothing disliked, no repeats.
 *  - At most [PER_ARTIST] songs per primary artist.
 *  - At least half of the list by artists the taste profile does not know ([plan]'s `isKnownArtist`); when there are
 *    fewer of those, the list is shorter rather than mostly familiar.
 */
object WeeklyDiscoveryPlan {
    const val TARGET = 30
    const val PER_ARTIST = 2

    /** Weekly batches remembered as «already shown» (the current one included). */
    const val HISTORY_WEEKS = 4

    data class Candidate(
        val id: String,
        val title: String,
        val artistNames: List<String>,
        val artistIds: List<String?>,
        val albumId: String?,
    )

    fun songKey(c: Candidate): String = NoRepeatKey.of(c.title, c.artistNames.firstOrNull())

    fun plan(
        candidates: List<Candidate>,
        knownIds: Set<String>,
        knownKeys: Set<String>,
        isKnownArtist: (String) -> Boolean,
        isDisliked: (Candidate) -> Boolean,
        target: Int = TARGET,
        perArtist: Int = PER_ARTIST,
    ): List<Candidate> {
        if (target <= 0) return emptyList()
        val seenIds = HashSet<String>()
        val seenKeys = HashSet<String>()
        val perArtistCount = HashMap<String, Int>()
        val eligible = ArrayList<Candidate>()
        for (c in candidates) {
            if (c.id.isBlank() || c.id in knownIds || !seenIds.add(c.id)) continue
            val key = songKey(c)
            if (key in knownKeys || !seenKeys.add(key)) continue
            if (isDisliked(c)) continue
            val artist = NoRepeatKey.normalizeArtist(c.artistNames.firstOrNull()).ifEmpty { "#" + c.id }
            val n = perArtistCount[artist] ?: 0
            if (n >= perArtist) continue
            perArtistCount[artist] = n + 1
            eligible += c
        }
        val (familiar, fresh) = eligible.partition { c -> c.artistNames.any(isKnownArtist) }
        val freshTaken = fresh.take(target)
        val familiarTaken = familiar.take(minOf(target - freshTaken.size, freshTaken.size))
        val chosen = (freshTaken + familiarTaken).mapTo(HashSet()) { it.id }
        return eligible.filter { it.id in chosen }
    }

    /** [stored] with [batch] added as the newest week, keeping the last [keep] weeks. Ids never hold `,` or `;`. */
    fun pushHistory(stored: String?, batch: List<String>, keep: Int = HISTORY_WEEKS): String =
        (listOf(batch.joinToString(",")) + batches(stored)).take(keep).joinToString(";")

    /** Every id of the remembered weeks. */
    fun historyIds(stored: String?): Set<String> = batches(stored).flatMapTo(HashSet()) { it.split(',') }.filterTo(HashSet()) { it.isNotBlank() }

    private fun batches(stored: String?): List<String> = stored.orEmpty().split(';').filter { it.isNotBlank() }
}
