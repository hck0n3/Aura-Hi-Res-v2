package iad1tya.echo.music.playback

import iad1tya.echo.music.db.entities.PlaylistEntity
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
     * The list's own [songs] the queue will really play, before the weave: each id once, without the ones playQueue drops
     * AFTER it — [isHidden] (a video while «hide videos» / data saver is on) and [isUnavailable] (known unavailable and not
     * fully on disk, MusicService.playQueue's UNAVAILABLE filter). Dropped later, they would put two suggestions together
     * and leave K computed on songs that never play.
     */
    fun <T> playableOwn(
        songs: List<T>,
        id: (T) -> String,
        isHidden: (T) -> Boolean,
        isUnavailable: (String) -> Boolean,
    ): List<T> = songs.distinctBy(id).filter { !isHidden(it) && !isUnavailable(id(it)) }

    /**
     * The list's own songs still to hear in this lap, shuffled, with the artist spacing the player applies to a shuffle
     * ([ShuffleOrdering.spaceArtists]), which a smart mix does not get from the player because it plays with shuffle off.
     *
     * The [heard] ones are LEFT OUT, not put at the end: a smart mix plays in timeline order with shuffle off, and the early
     * radio handoff that stops a shuffled list before its heard tail (MusicService, «EARLY radio handoff») only runs with
     * shuffle on — a heard tail here would simply play again (rows 87/92/322). The mix therefore ends with its last unheard
     * song and continues into the radio like any finished queue. Empty = nothing left in this lap: the mix is then only new songs
     * that fit the list (LocalPlaylistViewModel.buildSmartMix). Start over passes no heard ids, so the whole list comes back.
     */
    fun <T> orderOwn(songs: List<T>, heard: (T) -> Boolean, artistOf: (T) -> String?, random: Random): List<T> {
        val base = songs.filterNot(heard).shuffled(random)
        val n = base.size
        if (n < 3) return base
        val keys = HashMap<String, Int>()
        val artistKey = IntArray(n) { i ->
            artistOf(base[i])?.takeIf { it.isNotBlank() }?.let { keys.getOrPut(it) { keys.size + 1 } }
                ?: ShuffleOrdering.ARTIST_UNKNOWN
        }
        val counts = artistKey.filter { it != ShuffleOrdering.ARTIST_UNKNOWN }.groupingBy { it }.eachCount()
        val window = ShuffleOrdering.artistWindowFor(counts.size, n, counts.values.maxOrNull() ?: 0)
        val order = ShuffleOrdering.spaceArtists(IntArray(n) { it }, artistKey, IntArray(n), window)
        return order.map { base[it] }
    }

    /**
     * Up to [limit] suggestions from [candidates], in their order: never a song of the list ([excludedIds]), one already in
     * the library, liked or heard ([isOwned] — a smart mix brings music the user does not have yet), one marked «No me gusta»
     * (song, artist or album: [isDisliked]), one known to be unavailable or one the queue would drop anyway ([isHidden]:
     * a video while «hide videos» / data saver is on — playQueue filters it AFTER the weave, which would put two
     * suggestions together); each id once.
     */
    fun <T> pickSuggestions(
        candidates: List<T>,
        limit: Int,
        id: (T) -> String,
        excludedIds: Set<String>,
        isOwned: (T) -> Boolean,
        isDisliked: (T) -> Boolean,
        isUnavailable: (String) -> Boolean,
        isHidden: (T) -> Boolean = { false },
    ): List<T> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<T>(limit)
        for (c in candidates) {
            val cid = id(c)
            if (cid in excludedIds || !seen.add(cid)) continue
            // [isOwned] last: it may be a database read.
            if (isDisliked(c) || isUnavailable(cid) || isHidden(c) || isOwned(c)) continue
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

    /** Songs [smoothTempo] looks at together: bounds its cost on a long list (rule 7). */
    const val TEMPO_BLOCK = 30

    /**
     * Row 2080: the woven [items] with neighbours of closer tempo, by the infinite queue's own gentle pass ([QueueEnergy.arrange]):
     * only songs of a measured tempo trade places, each at most [QueueEnergy.MAX_SHIFT] places away, never putting an artist
     * closer to itself. A null [tempoOf] keeps its exact place, so the suggestions stay at 3, 6, 9….
     */
    fun <T> smoothTempo(items: List<T>, tempoOf: (T) -> Double?, artistOf: (T) -> String?): List<T> {
        val out = ArrayList<T>(items.size)
        val blocks = items.chunked(TEMPO_BLOCK)
        blocks.forEachIndexed { i, block ->
            val arranged = QueueEnergy.arrange(
                items = block,
                tempoOf = tempoOf,
                artistOf = artistOf,
                leadingArtists = out.takeLast(ArtistSpacing.WINDOW).mapNotNull(artistOf),
                previousTempo = out.lastOrNull()?.let(tempoOf),
                night = false,
            ).items
            // The pass knows the songs before the block, not the ones after it: never closer to those either.
            val next = blocks.getOrNull(i + 1).orEmpty().take(ArtistSpacing.WINDOW)
            out += if (borderRepeats(arranged, next, artistOf) > borderRepeats(block, next, artistOf)) block else arranged
        }
        return out
    }

    /** Same-artist pairs across the border of [block] and [next] inside the spacing window; the closer, the heavier. */
    private fun <T> borderRepeats(block: List<T>, next: List<T>, artistOf: (T) -> String?): Int {
        val tail = block.takeLast(ArtistSpacing.WINDOW).asReversed()
        var sum = 0
        tail.forEachIndexed { before, a ->
            next.forEachIndexed { after, b ->
                val distance = before + after + 1
                val artist = artistOf(a)
                if (artist != null && artist == artistOf(b) && distance <= ArtistSpacing.WINDOW) {
                    sum += if (distance == 1) 100 else 1
                }
            }
        }
        return sum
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

    /**
     * The coverage of a smart mix's list: its own songs when the mix started ([base]) plus each suggestion on the timeline
     * ([suggestionIdsInQueue]) that is in the list now ([listIds]), whichever road put it there; one taken out of the list
     * again counts no more. Each id once, so adding the same song twice never counts it twice.
     */
    fun coverageWithAdded(base: Int, suggestionIdsInQueue: Collection<String>, listIds: Collection<String>): Int {
        val inList = listIds.toHashSet()
        return base + suggestionIdsInQueue.toHashSet().count { it in inList }
    }

    /**
     * Row 2082: the songs related to several of the list's own ([lanes], one per song) as one list, a song from each lane in
     * turn; each id once, and past [perArtist] songs of one artist the rest of that artist's go to the end.
     */
    fun <T> blend(lanes: List<List<T>>, id: (T) -> String, artistOf: (T) -> String?, perArtist: Int = 2): List<T> {
        val seen = HashSet<String>()
        val count = HashMap<String, Int>()
        val head = ArrayList<T>()
        val tail = ArrayList<T>()
        for (row in 0 until (lanes.maxOfOrNull { it.size } ?: 0)) {
            for (lane in lanes) {
                val song = lane.getOrNull(row) ?: continue
                if (!seen.add(id(song))) continue
                val artist = artistOf(song)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                val n = artist?.let { count.merge(it, 1, Int::plus) } ?: 0
                if (n > perArtist) tail += song else head += song
            }
        }
        return head + tail
    }

    /**
     * The list a queue's shuffle context names: an own playlist (`PL:<local id>`, [ShuffleContexts.playlist]) or, row 2082,
     * «Me gusta» ([PlaylistEntity.LIKED_PLAYLIST_ID]); null for any other.
     */
    fun sourcePlaylistId(contextId: String?): String? {
        if (contextId == ShuffleContexts.LIKED) return PlaylistEntity.LIKED_PLAYLIST_ID
        val prefix = ShuffleContexts.playlist("")
        return contextId?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.takeIf { it.isNotBlank() }
    }
}
