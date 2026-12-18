package iad1tya.echo.music.reco

import android.content.Context

/**
 * Row 1676 (owner 2026-12-18, «"Después de X sueles poner Y": Aura aprende qué canciones encadenas tú y la cola se parece a ti, no a
 * la radio de YouTube»): the songs, and the artists, the user himself puts after a song.
 *
 * Learned from his own choices only ([counts]): Y counts after X when neither the infinite queue nor the style gate added Y, and Y
 * was heard to its end or for [MIN_HEARD_MS]. X is the last song he heard before Y (an early skip in between does not break the pair).
 * Two levels: song → song and artist → artist (a different artist only: the same artist again teaches nothing). Bounded: at most
 * [MAX_X] songs and [MAX_X] artists as X, [TOP_Y] Y each; a count halves every [HALF_LIFE_MS] without being seen again, so a pair
 * he stopped making stops counting. Only a pair seen [MIN_COUNT] times or more is used ([learnedFrom]).
 *
 * Read by the infinite queue's own batches ([ranks]: a lift inside the taste pull's cap) and by the lane fill (the learned artists
 * lead its neighbour pages, inside the same request budget). Every filter stays: a song heard in the last 90 days stays out by the
 * no-repeat rule, so for those it is the artist pair that keeps working. Ids and artist keys stay in this private store; nothing
 * here is logged. Guest mode keeps its own store ([iad1tya.echo.music.utils.GuestProfile.prefsName]).
 */
object SongChainMemory {
    private const val PREFS = "song_chain_memory"

    const val MIN_HEARD_MS = 30_000L
    const val MIN_COUNT = 2
    const val MAX_X = 500
    const val TOP_Y = 5

    /** Not measured: a pair not seen again for 90 days counts half (whole periods only, so a learned pair holds steady meanwhile). */
    const val HALF_LIFE_MS = 90L * 24 * 60 * 60 * 1000

    /** Ranks a learned song / artist moves earlier in a batch (same units as [iad1tya.echo.music.playback.TailRerank.CO_REL_WEIGHT]). */
    const val SONG_RANKS = 3.0
    const val ARTIST_RANKS = 2.5

    private const val SONG = "s:"
    private const val ARTIST = "a:"
    private const val FIELD = '\u001F'
    private const val ENTRY = '\u001E'

    /** One Y after an X: its song id or artist key, the artist's channel id (artist level), its count and when it was last seen. */
    data class Next(val key: String, val id: String?, val count: Int, val lastMs: Long)

    /** What the user put after the playing song: song ids, artist keys, and (key, channel id) of those artists, most first. */
    data class Learned(val songs: Set<String>, val artists: Set<String>, val artistIds: List<Pair<String, String>>) {
        companion object {
            val EMPTY = Learned(emptySet(), emptySet(), emptyList())
        }
    }

    /** One song that just ended (Y), as the service saw it. */
    data class Step(
        val heardMs: Long,
        val endedNaturally: Boolean,
        /** Neither the infinite queue nor the style gate had added it when it started. */
        val userChosen: Boolean,
        /** History not paused, not casting, not a Listen Together guest, not a «Pedir música» queue, not the app's own move. */
        val allowed: Boolean,
    )

    /** Pure: Y was heard (to its end, or [MIN_HEARD_MS]). */
    fun heard(step: Step): Boolean = step.endedNaturally || step.heardMs >= MIN_HEARD_MS

    /** Pure: Y counts after X. */
    fun counts(step: Step): Boolean = step.allowed && step.userChosen && heard(step)

    /** Lower-cased artist name, as the other memories key it. */
    fun artistKey(name: String?): String? = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /** Pure: [n]'s count at [now] — halved once per whole [HALF_LIFE_MS] since it was last seen. */
    fun effective(n: Next, now: Long): Int {
        val periods = ((now - n.lastMs).coerceAtLeast(0L) / HALF_LIFE_MS).coerceAtMost(31L).toInt()
        return n.count shr periods
    }

    /** Pure: [list] after one more [key] at [now]: its count (aged first) plus one, the [TOP_Y] strongest kept (a tie: the newer). */
    fun withNext(list: List<Next>, key: String, id: String?, now: Long): List<Next> {
        val old = list.firstOrNull { it.key == key }
        val updated = Next(key, id ?: old?.id, (old?.let { effective(it, now) } ?: 0) + 1, now)
        return (list.filter { it.key != key } + updated)
            .sortedWith(compareByDescending<Next> { effective(it, now) }.thenByDescending { it.lastMs })
            .take(TOP_Y)
    }

    /** Pure: what [songNext] (after the song) and [artistNext] (after its artist) say at [now]; only counts of [MIN_COUNT] or more. */
    fun learnedFrom(songNext: List<Next>, artistNext: List<Next>, now: Long): Learned {
        val songs = songNext.filter { effective(it, now) >= MIN_COUNT }.mapTo(HashSet()) { it.key }
        val artists = artistNext.filter { effective(it, now) >= MIN_COUNT }
            .sortedByDescending { effective(it, now) }
        if (songs.isEmpty() && artists.isEmpty()) return Learned.EMPTY
        return Learned(
            songs = songs,
            artists = artists.mapTo(HashSet()) { it.key },
            artistIds = artists.mapNotNull { n -> n.id?.takeIf { it.isNotBlank() }?.let { n.key to it } },
        )
    }

    /** Pure: how many ranks earlier [candidateId] (by [candidateArtists]) comes: [SONG_RANKS] for the song, [ARTIST_RANKS] for its artist. */
    fun ranks(learned: Learned, candidateId: String, candidateArtists: List<String>): Double {
        if (learned === Learned.EMPTY) return 0.0
        var r = 0.0
        if (candidateId in learned.songs) r += SONG_RANKS
        if (candidateArtists.any { artistKey(it)?.let { k -> k in learned.artists } == true }) r += ARTIST_RANKS
        return r
    }

    /** Pure: the X keys to drop so that at most [cap] remain, the least recently seen first. */
    fun evicted(lastSeen: Map<String, Long>, cap: Int): Set<String> =
        if (lastSeen.size <= cap) emptySet()
        else lastSeen.entries.sortedBy { it.value }.take(lastSeen.size - cap).mapTo(HashSet()) { it.key }

    fun encode(list: List<Next>): String = list.joinToString(ENTRY.toString()) {
        listOf(it.key.clean(), it.id.orEmpty().clean(), it.count, it.lastMs).joinToString(FIELD.toString())
    }

    fun decode(value: String?): List<Next> {
        if (value.isNullOrEmpty()) return emptyList()
        return value.split(ENTRY).mapNotNull { e ->
            val p = e.split(FIELD)
            if (p.size != 4 || p[0].isEmpty()) return@mapNotNull null
            Next(p[0], p[1].ifEmpty { null }, p[2].toIntOrNull() ?: return@mapNotNull null, p[3].toLongOrNull() ?: return@mapNotNull null)
        }
    }

    private fun String.clean() = filterNot { it == FIELD || it == ENTRY }

    private val lock = Any()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    /** Y ([ySongId], by [yArtistName] / [yArtistId]) after X. Off the main thread; one small write, once per song change at most. */
    fun record(
        context: Context,
        xSongId: String,
        xArtistName: String?,
        ySongId: String,
        yArtistName: String?,
        yArtistId: String?,
        now: Long = System.currentTimeMillis(),
    ) {
        if (xSongId.isBlank() || ySongId.isBlank() || xSongId == ySongId) return
        synchronized(lock) {
            val p = prefs(context)
            val writes = HashMap<String, String>()
            fun add(xKey: String, yKey: String, yId: String?) {
                writes[xKey] = encode(withNext(decode(p.getString(xKey, null)), yKey, yId, now))
            }
            add(SONG + xSongId, ySongId, null)
            val xArtist = artistKey(xArtistName)
            val yArtist = artistKey(yArtistName)
            if (xArtist != null && yArtist != null && xArtist != yArtist) add(ARTIST + xArtist, yArtist, yArtistId)
            val editor = p.edit()
            writes.forEach { (k, v) -> editor.putString(k, v) }
            val keys = p.all.keys + writes.keys
            for (prefix in listOf(SONG, ARTIST)) {
                val mine = keys.filter { it.startsWith(prefix) }
                if (mine.size <= MAX_X) continue
                val lastSeen = mine.associateWith { k ->
                    (if (k in writes) now else decode(p.getString(k, null)).maxOfOrNull { it.lastMs }) ?: 0L
                }
                evicted(lastSeen, MAX_X).forEach { editor.remove(it) }
            }
            editor.apply()
        }
    }

    /** What the user put after [xSongId] and after its artist [xArtistName]. Off the main thread (two key reads). */
    fun learnedAfter(context: Context, xSongId: String?, xArtistName: String?, now: Long = System.currentTimeMillis()): Learned {
        if (xSongId.isNullOrBlank()) return Learned.EMPTY
        val p = prefs(context)
        val artist = artistKey(xArtistName)
        return learnedFrom(
            decode(p.getString(SONG + xSongId, null)),
            if (artist == null) emptyList() else decode(p.getString(ARTIST + artist, null)),
            now,
        )
    }

    /**
     * Row 1684 review («Olvidar» in «Mi gusto»): what was learned after [artistName] and what put him after another artist. The
     * song-level pairs stay (they are songs, not the artist). Off the main thread; one write.
     */
    fun forgetArtist(context: Context, artistName: String?) {
        val artist = artistKey(artistName) ?: return
        synchronized(lock) {
            val p = prefs(context)
            val editor = p.edit()
            for ((k, v) in p.all) {
                if (!k.startsWith(ARTIST)) continue
                if (k == ARTIST + artist) { editor.remove(k); continue }
                val list = decode(v as? String)
                val kept = list.filterNot { it.key == artist }
                if (kept.size == list.size) continue
                if (kept.isEmpty()) editor.remove(k) else editor.putString(k, encode(kept))
            }
            editor.apply()
        }
    }

    /** «Borrar historial de escucha» forgets these too: they are listening history. */
    fun clear(context: Context) {
        synchronized(lock) { prefs(context).edit().clear().apply() }
    }
}
