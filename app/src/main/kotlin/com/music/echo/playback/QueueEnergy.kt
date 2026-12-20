package iad1tya.echo.music.playback

import kotlin.math.abs

/**
 * Registry row 1682 (owner 2026-12-18, «Cola con energía suave: ordena las siguientes canciones para que el ritmo no salte de
 * golpe, y más tranquilas de noche (usa los BPM que Aura ya mide)»): a gentle last pass over one batch the infinite queue adds
 * itself, AFTER its own order and artist spacing.
 *
 *  · Only songs whose tempo Aura already measured move ([DjTrackFactsStore], «Transición DJ», rows 1474/1598); a song of
 *    unknown tempo keeps its exact place, and the songs of known tempo only trade places among themselves. Review 2026-12-18:
 *    a song with no tempo of its own takes its primary artist's typical one ([artistTempos]), and no swap crosses a sunk song.
 *  · Each swap must make the batch strictly smoother (the sum of the tempo jumps between neighbours, the song it follows
 *    included), and at night ([isNight]) put the slower song first; no song ends more than [MAX_SHIFT] places from where the
 *    queue's own order put it, and no swap may add a same-artist pair inside the spacing window ([ArtistSpacing.WINDOW]).
 *
 * Nothing is measured here and nothing is logged but counts. Pure, no Android types.
 */
internal object QueueEnergy {
    /** The most places a song moves from the queue's own order. A chosen value, not measured («a few places»). */
    const val MAX_SHIFT = 3

    /** Night, local time: from 22:00 to 05:59 (the owner's «de noche»). */
    fun isNight(hour: Int): Boolean = hour >= 22 || hour < 6

    /**
     * One tempo for a song from its two measured readings (start [bpmA], end [bpmZ]; -1 = not measured, 0 = no steady beat):
     * the one steady reading, or the mean of two that agree ([DjGenreTable.TEMPO_AGREE], as row 1598 reads them). Null when
     * nothing steady was measured or the two readings disagree (a half / double tempo reading is not a tempo to order by).
     */
    fun tempoOf(bpmA: Double, bpmZ: Double): Double? {
        val bpms = listOf(bpmA, bpmZ).filter { it > 0.0 }
        if (bpms.isEmpty()) return null
        if (bpms.size == 2 && abs(bpms[0] - bpms[1]) > DjGenreTable.TEMPO_AGREE * bpms.max()) return null
        return bpms.average()
    }

    /** Review 2026-12-18: the fewest measured songs of one artist for its typical tempo ([artistTempos]). */
    const val MIN_ARTIST_SONGS = 2

    /** The key [artistTempos] and its readers share: the primary artist's name, trimmed and lowercase; null when blank. */
    fun artistKey(name: String?): String? = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /**
     * Review 2026-12-18 (owner's pick «Ritmo típico del artista»): a song the queue adds was never heard in 90 days, so it has no
     * tempo of its own; its primary artist's typical tempo stands in. [measured]: (primary artist, [tempoOf] of one measured song).
     * Per artist with at least [MIN_ARTIST_SONGS] measured songs, the median of their tempos; others have none.
     */
    fun artistTempos(measured: List<Pair<String?, Double>>): Map<String, Double> {
        val byArtist = HashMap<String, MutableList<Double>>()
        for ((artist, tempo) in measured) {
            val key = artistKey(artist) ?: continue
            if (tempo > 0.0) byArtist.getOrPut(key) { ArrayList() }.add(tempo)
        }
        val out = HashMap<String, Double>()
        for ((key, tempos) in byArtist) {
            if (tempos.size < MIN_ARTIST_SONGS) continue
            tempos.sort()
            val mid = tempos.size / 2
            out[key] = if (tempos.size % 2 == 1) tempos[mid] else (tempos[mid - 1] + tempos[mid]) / 2.0
        }
        return out
    }

    /**
     * Row 1710: a song's place on a 2-step scale from its genre class (calm 1, energetic 2; rock and unknown: none), for [arrange] when
     * no tempo was measured at all. An order, never mixed with measured tempos.
     */
    fun classStep(genre: DjGenreTable.GenreClass?): Double? = when (genre) {
        DjGenreTable.GenreClass.SOFT -> 1.0
        DjGenreTable.GenreClass.ENERGETIC -> 2.0
        else -> null
    }

    class Result<T>(val items: List<T>, val moved: Int, val known: Int)

    /**
     * [items] in the queue's own order; [tempoOf] a song's tempo or null; [artistOf] its lowercase primary artist (null =
     * unknown); [leadingArtists] the artists of the songs the batch follows (oldest first, as [ArtistSpacing.space] reads
     * them); [previousTempo] the tempo of the song right before the batch, or null. [sunk] (review 2026-12-18): a song the
     * caller sank behind everything else (`orderedByTaste`'s `deprioritized`); no swap ever crosses that boundary.
     */
    fun <T> arrange(
        items: List<T>,
        tempoOf: (T) -> Double?,
        artistOf: (T) -> String?,
        leadingArtists: List<String>,
        previousTempo: Double?,
        night: Boolean,
        sunk: (T) -> Boolean = { false },
    ): Result<T> {
        val tempos = items.map(tempoOf)
        val slots = tempos.indices.filter { tempos[it] != null }
        if (slots.size < 2) return Result(items, 0, slots.size)
        val artists = items.map(artistOf)
        val sunkFlags = items.map(sunk)
        val lead = leadingArtists.mapNotNull { it.trim().lowercase().takeIf { s -> s.isNotEmpty() } }.takeLast(ArtistSpacing.WINDOW)
        // order[position] = the item's index in [items]; only positions in [slots] ever change.
        val order = IntArray(items.size) { it }

        fun jumps(): Double {
            var sum = 0.0
            var before = previousTempo
            for (pos in order.indices) {
                val t = tempos[order[pos]]
                if (t != null && before != null) sum += abs(t - before)
                before = t
            }
            return sum
        }

        // (adjacent same-artist pairs, same artist inside the spacing window): a swap may make neither count larger.
        fun spacing(): Pair<Int, Int> {
            val placed = ArrayList<String?>(lead)
            var adjacent = 0
            var window = 0
            for (pos in order.indices) {
                val a = artists[order[pos]]
                if (a != null) {
                    if (placed.isNotEmpty() && placed.last() == a) adjacent++
                    if (a in placed.takeLast(ArtistSpacing.WINDOW)) window++
                }
                placed.add(a)
            }
            return adjacent to window
        }

        // Best swap first, one at a time: each one lowers the jumps (by day) or puts a slower song first (at night), so it ends.
        var steps = 0
        while (steps++ < items.size * items.size) {
            val baseJumps = jumps()
            val baseSpacing = spacing()
            var best = -1
            var bestGain = 0.0
            for (k in 0 until slots.size - 1) {
                val a = slots[k]
                val b = slots[k + 1]
                val ia = order[a]
                val ib = order[b]
                if (abs(ia - b) > MAX_SHIFT || abs(ib - a) > MAX_SHIFT) continue
                // Never across the sunk boundary: every song from a to b must be on the same side of it.
                if ((a..b).any { sunkFlags[order[it]] != sunkFlags[ia] }) continue
                val ta = tempos[ia]!!
                val tb = tempos[ib]!!
                if (night && ta <= tb) continue
                order[a] = ib
                order[b] = ia
                val gain = if (night) ta - tb else baseJumps - jumps()
                val spaced = spacing()
                if (gain > 1e-9 && gain > bestGain && spaced.first <= baseSpacing.first && spaced.second <= baseSpacing.second) {
                    best = k
                    bestGain = gain
                }
                order[a] = ia
                order[b] = ib
            }
            if (best < 0) break
            val a = slots[best]
            val b = slots[best + 1]
            val swap = order[a]
            order[a] = order[b]
            order[b] = swap
        }
        val moved = order.indices.count { order[it] != it }
        return Result(if (moved == 0) items else order.map { items[it] }, moved, slots.size)
    }
}
