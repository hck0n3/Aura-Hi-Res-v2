package iad1tya.echo.music.reco

import kotlin.random.Random

/**
 * Taste seeds of the daily "Recomendado para ti (IA)" playlist, weighted to what the user listened to
 * RECENTLY (owner 2026-12-03: «La lista IA me gustaría que cambie cada día según lo que yo escuché»).
 * Before, the worker read the all-time top 20 + the 20 latest likes, so a day of listening barely moved it.
 *
 * Pure (no Room, no Android) so the ordering and caps are unit-tested in [RecoTasteSeedsTest].
 */
object RecoTasteSeeds {
    /** Where a seed came from, newest window first. [weight] ranks the anchor artists. */
    enum class Tier(val weight: Int) { LAST_2_DAYS(4), LAST_7_DAYS(3), LAST_30_DAYS(2), ALL_TIME(1), LIKED(1) }

    data class Seed<T>(val item: T, val tier: Tier)

    const val CAP_LAST_2_DAYS = 10
    const val CAP_LAST_7_DAYS = 8
    const val CAP_LAST_30_DAYS = 6
    const val CAP_LIKED = 6

    /** All-time top only tops the history seeds up to this many (new user, or nothing played lately). */
    const val THIN_HISTORY = 10

    /** Songs sent to the AI (the privacy policy promises "up to 16"); likes keep at most [PROMPT_LIKED]. */
    const val PROMPT_MAX = 16
    const val PROMPT_LIKED = 4

    /** The non-AI fallback seeds from the first [FALLBACK_POOL] seeds (the most recent), shuffled. */
    const val FALLBACK_POOL = 12
    const val FALLBACK_SEEDS = 8

    /**
     * Ordered distinct seeds: last 2 days, then last 7 days, then last 30 days (each list is the window's
     * most played, so a song already taken from a newer window is skipped), then the all-time top ONLY
     * while the history seeds are fewer than [THIN_HISTORY], then the recent likes.
     */
    fun <T> select(
        last2Days: List<T>,
        last7Days: List<T>,
        last30Days: List<T>,
        allTime: List<T>,
        liked: List<T>,
        idOf: (T) -> String,
    ): List<Seed<T>> {
        val seen = HashSet<String>()
        val out = ArrayList<Seed<T>>()
        fun take(source: List<T>, tier: Tier, cap: Int) {
            var added = 0
            for (item in source) {
                if (added >= cap) return
                if (seen.add(idOf(item))) {
                    out += Seed(item, tier)
                    added++
                }
            }
        }
        take(last2Days, Tier.LAST_2_DAYS, CAP_LAST_2_DAYS)
        take(last7Days, Tier.LAST_7_DAYS, CAP_LAST_7_DAYS)
        take(last30Days, Tier.LAST_30_DAYS, CAP_LAST_30_DAYS)
        take(allTime, Tier.ALL_TIME, THIN_HISTORY - out.size)
        take(liked, Tier.LIKED, CAP_LIKED)
        return out
    }

    /** Ids of EVERY song read as taste input (not only the capped seeds): all of them are excluded as "new". */
    fun <T> knownIds(lists: List<List<T>>, idOf: (T) -> String): Set<String> =
        lists.flatten().mapTo(HashSet(), idOf)

    /** At most [PROMPT_MAX] seeds for the prompt: history first (newest window first), likes keep their share. */
    fun <T> forPrompt(seeds: List<Seed<T>>): List<Seed<T>> {
        val history = seeds.filter { it.tier != Tier.LIKED }
        val liked = seeds.filter { it.tier == Tier.LIKED }
        val historyRoom = PROMPT_MAX - minOf(liked.size, PROMPT_LIKED)
        val fromHistory = history.take(historyRoom)
        return fromHistory + liked.take(PROMPT_MAX - fromHistory.size)
    }

    /** Anchor artists: each appearance counts its seed's [Tier.weight], so this week's artists lead. */
    fun <T> rankArtists(seeds: List<Seed<T>>, artistsOf: (T) -> List<String>, take: Int): List<String> {
        val score = LinkedHashMap<String, Int>()
        for (seed in seeds) {
            for (name in artistsOf(seed.item)) {
                if (name.isBlank()) continue
                score[name] = (score[name] ?: 0) + seed.tier.weight
            }
        }
        return score.entries.sortedByDescending { it.value }.take(take).map { it.key }
    }

    /** «Mix diario»: at most [DAILY_MIX_SEEDS] seeds, chosen among the first [DAILY_MIX_POOL] artists of the taste order. */
    const val DAILY_MIX_SEEDS = 3
    const val DAILY_MIX_POOL = 9

    /**
     * The seeds of Inicio's «Mix diario» shelves: [ranked] (best fit first) keeps the first song of each main artist ([artistOf];
     * a song without one counts alone), and of the first [pool] of those, [count] are chosen by [daySeed] — the same ones all
     * day, others on another day. The order of [ranked] is kept. Pure.
     */
    fun <T> dailyMixSeeds(
        ranked: List<T>,
        daySeed: Long,
        count: Int = DAILY_MIX_SEEDS,
        pool: Int = DAILY_MIX_POOL,
        idOf: (T) -> String,
        artistOf: (T) -> String?,
    ): List<T> {
        val perArtist = ranked.distinctBy { artistOf(it)?.takeIf { a -> a.isNotBlank() } ?: ("\u0000" + idOf(it)) }.take(pool)
        if (perArtist.size <= count) return perArtist
        val chosen = perArtist.map(idOf).sortedBy { Random(daySeed * 31 + it.hashCode()).nextLong() }.take(count).toSet()
        return perArtist.filter { idOf(it) in chosen }
    }

    /**
     * Row 2181: the seeds of Inicio's «Similares a…» rows: [count] of the first 3 × [count] artists of the taste order [ranked] (the
     * proportion of «Mix diario»), other ones on every load so the rows still change. With fewer artists than
     * rows, their next songs complete them. Pure.
     */
    fun <T> similarSeeds(ranked: List<T>, count: Int, idOf: (T) -> String, artistOf: (T) -> String?, random: Random = Random): List<T> {
        val seeds = dailyMixSeeds(ranked, random.nextLong(), count = count, pool = count * 3, idOf = idOf, artistOf = artistOf)
        return (seeds + ranked).distinctBy(idOf).take(count)
    }

    /** Seeds for the YouTube related/radio fallback: the most recent ones, in a new order every run. */
    fun <T> fallbackSeeds(seeds: List<Seed<T>>, random: Random = Random): List<T> =
        seeds.take(FALLBACK_POOL).shuffled(random).take(FALLBACK_SEEDS).map { it.item }
}
