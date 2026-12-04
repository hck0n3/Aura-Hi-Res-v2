package iad1tya.echo.music.reco

import iad1tya.echo.music.playback.NoRepeatKey
import java.text.Normalizer

/**
 * Owner-approved «Radio de artista mejorada»: the artist radio as Spotify builds it — the artist's own popular songs mixed
 * with songs of similar artists, in a fixed proportion, instead of YouTube Music's artist mix as it comes.
 *
 * The pure policy (no Android, no network, unit-tested on the JVM); [iad1tya.echo.music.playback.queues.ArtistRadioShaper]
 * feeds it and turns its batches into queue pages.
 *
 *  · Proportion: one song of the artist, then two of similar artists ([PATTERN]: ~1/3 the artist, ~2/3 similar).
 *  · Never two songs of the same artist in a row while another one can be placed; the similar artists take turns (the one
 *    used longest ago — never used first, in the order they arrived — goes next), so the radio is not one similar artist.
 *  · Nothing twice in the session: neither the same id nor the same song in another version or upload ([sameSongKey]).
 *  · Studio first: a live / acoustic / remix / processed version ([isAltVersion]) waits behind the studio songs of its
 *    artist, unless the artist's own popular songs are mostly such versions (an artist known for live records); an
 *    audio track goes before a video of its artist.
 *  · Batches of at most [BATCH_MAX]; what does not fit stays pending for the next page. A similar slot with no similar
 *    song ends the batch while more similar artists are coming (the artist's songs wait, so the proportion holds); with
 *    none coming, the artist's songs fill it ([nextBatch] `similarComing`). When the source has no more pages ([nextBatch]
 *    `last`), everything placeable goes out and what cannot be placed without breaking the rules is dropped, so a radio
 *    that ran dry ends instead of repeating one artist.
 */
class ArtistRadioMix<T>(
    private val idOf: (T) -> String,
    /** Same song across versions and uploads (see [sameSongKey]). */
    private val songKeyOf: (T) -> String,
    /** Primary artist, folded ([artistKey]); null = unknown. */
    private val artistOf: (T) -> String?,
    /** The radio's own artist. */
    private val isSeed: (T) -> Boolean,
    private val isAlt: (T) -> Boolean,
    private val isVideo: (T) -> Boolean,
) {
    private val emittedIds = HashSet<String>()
    private val emittedKeys = HashSet<String>()
    private val own = ArrayList<T>()
    private val similar = LinkedHashMap<String, ArrayList<T>>()
    private val lastUse = HashMap<String, Long>()
    private var clock = 0L
    private var slot = 0
    private var lastArtist: String? = null
    private val recent = ArrayDeque<String>()
    private var preferAlt: Boolean? = null

    /** The artist's own songs, most popular first; any artist credit is taken as his (his popular list may lead with a feature). */
    fun addOwn(items: List<T>) {
        for (item in items) if (isFresh(item)) own.add(item)
    }

    /** Songs from any source: the artist's go to his pool, the rest to their artist's turn, at most [PER_ARTIST] pending each. */
    fun add(items: List<T>) {
        for (item in items) {
            if (!isFresh(item)) continue
            if (isSeed(item)) {
                own.add(item)
                continue
            }
            val artist = artistOf(item) ?: UNKNOWN
            val bucket = similar.getOrPut(artist) { ArrayList() }
            if (bucket.size < PER_ARTIST && bucket.none { idOf(it) == idOf(item) }) bucket.add(item)
        }
    }

    /** Removes every pending song [drop] selects (the artist's and the similar artists'); placed songs are not touched. */
    fun dropWhere(drop: (T) -> Boolean) {
        own.removeAll(drop)
        similar.values.forEach { it.removeAll(drop) }
    }

    /** Songs still waiting to be placed. */
    fun pending(): Int = own.count(::isFresh) + similar.values.sumOf { b -> b.count(::isFresh) }

    /** Similar songs still waiting to be placed. */
    fun pendingSimilar(): Int = similar.values.sumOf { b -> b.count(::isFresh) }

    /**
     * The next batch. [last]: the source has no more pages, so nothing waits for a next one. [similarComing]: more similar
     * artists are still to be added; when none are, a slot its pool cannot fill takes from the other one, and the artist's
     * own songs then follow one another when no one else can be placed, so an artist without similar artists still gets a
     * radio.
     */
    fun nextBatch(last: Boolean, similarComing: Boolean = true): List<T> {
        if (preferAlt == null && own.isNotEmpty()) {
            val head = own.take(ALT_SAMPLE)
            preferAlt = head.count(isAlt) * 2 >= head.size
        }
        val out = ArrayList<T>()
        while (out.size < BATCH_MAX) {
            val wantOwn = slot % PATTERN == 0
            // The artist's slot falls to a similar artist only when he has nothing left: never just to fill a batch.
            var pick = if (wantOwn) takeOwn() ?: (if (ownEmpty()) takeSimilar() else null) else takeSimilar()
            if (pick == null && !last && !similarComing) {
                pick = (if (wantOwn) takeSimilar() else takeOwn()) ?: takeOwn(sameArtistInARow = true)
            }
            if (pick == null && last) pick = if (wantOwn) takeSimilar() else takeOwn()
            if (pick == null) break
            place(pick)
            out.add(pick)
            slot++
        }
        if (last && out.size < BATCH_MAX) {
            own.clear()
            similar.clear()
        }
        return out
    }

    /**
     * [items] not placed yet, in their own order, taken out of the pools as placed (one per song). For a first batch too short
     * to start a radio ([MIN_FIRST_BATCH]): the rest of the source's page follows it as the source gave it.
     */
    fun takeRest(items: List<T>): List<T> {
        val out = ArrayList<T>()
        for (item in items) {
            if (!isFresh(item)) continue
            own.remove(item)
            similar.values.forEach { it.remove(item) }
            place(item)
            out.add(item)
        }
        return out
    }

    private fun ownEmpty(): Boolean = own.none(::isFresh)

    private fun isFresh(item: T): Boolean = idOf(item) !in emittedIds && songKeyOf(item) !in emittedKeys

    private fun tier(item: T): Int =
        (if (preferAlt != true && isAlt(item)) 2 else 0) + (if (isVideo(item)) 1 else 0)

    /** The best-tier fresh item of [pool], the earliest among equals; stale items are dropped on the way. */
    private fun best(pool: MutableList<T>): T? {
        pool.removeAll { !isFresh(it) }
        return pool.minByOrNull(::tier)
    }

    private fun takeOwn(sameArtistInARow: Boolean = false): T? {
        val pick = best(own) ?: return null
        if (!sameArtistInARow && lastArtist != null && lastArtist == artistOf(pick)) return null
        own.remove(pick)
        return pick
    }

    private fun takeSimilar(): T? {
        val ready = similar.entries.mapNotNull { (artist, pool) -> best(pool)?.let { artist to it } }
        if (ready.isEmpty()) return null
        fun byTurn(candidates: List<Pair<String, T>>) = candidates.minByOrNull { lastUse[it.first] ?: -1L }
        val choice = byTurn(ready.filter { it.first == UNKNOWN || it.first !in recent })
            ?: byTurn(ready.filter { it.first == UNKNOWN || it.first != lastArtist })
            ?: return null
        similar[choice.first]?.remove(choice.second)
        lastUse[choice.first] = clock++
        return choice.second
    }

    private fun place(item: T) {
        emittedIds.add(idOf(item))
        emittedKeys.add(songKeyOf(item))
        val artist = artistOf(item)
        lastArtist = artist
        if (artist != null) {
            recent.addLast(artist)
            if (recent.size > WINDOW) recent.removeFirst()
        }
    }

    companion object {
        /** One slot of the artist every [PATTERN] slots: one of his, two of similar artists. */
        const val PATTERN = 3
        const val BATCH_MAX = 24
        /** A first batch shorter than this is followed by the rest of the source's first page ([takeRest]). */
        const val MIN_FIRST_BATCH = 5
        /** Pending songs kept per similar artist; its most popular / most related first. */
        const val PER_ARTIST = 5
        /** How many of the artist's popular songs decide whether he is an artist of live records. */
        const val ALT_SAMPLE = 10
        private const val WINDOW = 2
        private const val UNKNOWN = ""

        private val combiningMarks = Regex("""\p{M}+""")
        private val spaces = Regex("""\s+""")
        private val versionWords = Regex(
            """(?<![\p{L}\p{N}])(en vivo|en directo|directo|en concierto|live|unplugged|acustico|acoustic|acustic|remix|remixed)(?![\p{L}\p{N}])""",
        )
        private val altVersion = Regex(
            """(?<![\p{L}\p{N}])(en vivo|en directo|en concierto|live|unplugged|acustico|acoustic|remix|remixed)(?![\p{L}\p{N}])""",
        )

        private fun fold(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(combiningMarks, "")

        /** The primary artist as the mix compares it: [NoRepeatKey]'s artist identity («Artist - Topic», «ArtistVEVO» = «Artist»). */
        fun artistKey(name: String?): String? = NoRepeatKey.normalizeArtist(name).takeIf { it.isNotEmpty() }

        /** The same song in any version or upload: [NoRepeatKey] without its version words (live, acoustic, remix). */
        fun sameSongKey(title: String, primaryArtist: String?): String {
            val key = NoRepeatKey.of(title, primaryArtist)
            val bar = key.lastIndexOf('|')
            val song = spaces.replace(versionWords.replace(key.substring(0, bar), " "), " ").trim()
            return song + key.substring(bar)
        }

        /** A live, acoustic or remixed recording, or a processed re-upload ([VersionNoise]): by its title or its album's. */
        fun isAltVersion(title: String, album: String?): Boolean =
            listOfNotNull(title, album).any { altVersion.containsMatchIn(fold(it)) } || VersionNoise.isDerivative(title, album)
    }
}
