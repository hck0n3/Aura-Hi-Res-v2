package iad1tya.echo.music.reco

import android.content.Context
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist as YtArtist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.pages.SearchSummaryPage
import com.music.innertube.utils.YouTubeUrlParser
import iad1tya.echo.music.constants.PauseSearchHistoryKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.releaseradar.dislikedArtistNames
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.getNonBlocking
import iad1tya.echo.music.viewmodels.LiveSearchRules
import kotlin.math.pow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Row 2040 (owner 2026-12-22: «Que la búsqueda aprenda de mis búsquedas recientes en base al historial ya sea que lo borré yo o no…
 * yo suelo recurrir bastantes veces a los mismos artistas»): what the user searches and what he opens from the search.
 *
 * Row 2221 (owner 2026-12-24: «Siento que la búsqueda no está [a]prendiendo de lo que busco»): one use is enough to be seen. Results
 * show while typing, so he hardly ever presses Enter: what he opens (song, album, playlist, and its artist) is what he searched for.
 *
 * Kept apart from the visible history (`search_history`): deleting one row or all of it leaves this as it is. «Olvidar lo aprendido»
 * in Ajustes ▸ Privacidad clears it, «Pausar historial de búsquedas» stops it learning, and the guest keeps their own. It lives on
 * the phone and in the user's own backup; it is never sent anywhere and nothing here is logged.
 *
 * Each query or artist has a score: one point per search or opening, halved every [HALF_LIFE_MS]. Read by the search while typing
 * ([predictions], [promote]) and by the results ([lift]).
 */
object SearchMemory {
    private const val PREFS = "search_memory"

    /** The house's half-life for what the user does ([SongChainMemory.HALF_LIFE_MS]). */
    const val HALF_LIFE_MS = SongChainMemory.HALF_LIFE_MS

    /** Not measured: an artist opened twice lately is one the user goes back to; only those move the other results of the artist. */
    const val HABIT = 1.5

    /** Used once in the last [HALF_LIFE_MS]: enough to suggest a search and to put what he opened on top. */
    const val ONCE = 0.5

    /** Up to one use, a query that is nearly something else he uses is taken as a typo of it ([typo]). */
    const val QUERY_MIN = 1.0

    /** Below this an artist is no longer suggested (opened once, some six months ago). */
    const val ARTIST_MIN = 0.25

    /** A search kept in the visible history when this memory starts counts as used twice, so it survives clearing the history. */
    const val SEED_SCORE = 2.0

    const val MAX_PER_KIND = 300

    /** The latest used of a kind are never dropped, so a new one has time to be used again when the memory is full. */
    const val RECENT_KEPT = 50

    /** Fewer than [MAX_PER_KIND]: the history it starts from leaves room for what comes next. */
    const val MAX_SEEDS = 200
    const val PREDICTION_LIMIT = 3
    private const val MAX_TEXT = 120
    private const val VIDEO_ID_LENGTH = 11

    private const val QUERY = "q:"
    private const val ARTIST = "a:"
    private const val ITEM = "i:"
    private const val SEEDED = "seeded"
    private const val FIELD = '\u001F'

    private val json = Json { ignoreUnknownKeys = true }

    /** One remembered query, artist or opened result ([opened]). [score] is its value at [lastMs]. */
    data class Entry(
        val artist: Boolean,
        val key: String,
        val text: String,
        val id: String?,
        val thumbnail: String?,
        val score: Double,
        val lastMs: Long,
        /** The song, album or playlist, for an entry that is one: [key] and [text] are then its title. */
        val opened: YTItem? = null,
    ) {
        internal val isQuery: Boolean get() = !artist && opened == null

        fun scoreAt(now: Long): Double = score * 0.5.pow((now - lastMs).coerceAtLeast(0L).toDouble() / HALF_LIFE_MS)
    }

    data class Learned(val entries: List<Entry>, val now: Long) {
        private val habits = entries.filter { it.artist && it.scoreAt(now) >= HABIT }
        internal val habitArtists: List<Entry> get() = habits
        private val habitIds = habits.mapNotNullTo(HashSet()) { it.id }
        private val habitKeys = habits.mapTo(HashSet()) { it.key }
        private val habitKeysWithoutId = habits.filter { it.id == null }.mapTo(HashSet()) { it.key }

        /** By channel id when both sides have one (a namesake is another artist), else by name. */
        internal fun isHabit(id: String?, name: String): Boolean {
            val key = LiveSearchRules.key(name)
            return if (id != null) id in habitIds || key in habitKeysWithoutId else key in habitKeys
        }

        /** What he opened, by id: its score now. */
        private val openedScores = entries.filter { it.opened != null }.associate { it.opened!!.id to it.scoreAt(now) }

        internal fun openedScore(id: String): Double? = openedScores[id]?.takeIf { it >= ONCE }

        /** Without the videos, for «Ocultar vídeos». */
        fun withoutVideos(): Learned = copy(entries = entries.filterNot { (it.opened as? SongItem)?.isVideoSong == true })

        /** Without what is in «No recomendar» or «No me gusta», nor the queries that name one of those artists. */
        fun without(disliked: DislikeStore.Disliked, dislikedNames: Set<String>): Learned {
            if (disliked.isEmpty) return this
            // The library does not know every hidden artist: the names this memory has for their channels count too.
            val nameKeys = dislikedNames.mapTo(HashSet()) { LiveSearchRules.key(it) }
            entries.filter { it.artist && it.id in disliked.artists }.mapTo(nameKeys) { it.key }
            return copy(
                entries = entries.filterNot { e ->
                    val item = e.opened
                    if (item != null) {
                        DislikeMatch.byDislikedArtist(disliked, item, dislikedNames) || when (item) {
                            is SongItem -> disliked.songDisliked(item.id, item.title, item.artists.firstOrNull()?.name) ||
                                item.album?.id?.let { it in disliked.albums } == true
                            is AlbumItem -> item.id in disliked.albums
                            is PlaylistItem -> item.id in disliked.playlists
                            is ArtistItem -> false
                        }
                    } else if (e.artist) {
                        DislikeMatch.artistBlocked(disliked.artists, dislikedNames, e.id, e.text)
                    } else {
                        nameKeys.any { it.isNotEmpty() && names(e.key, it) }
                    }
                },
            )
        }

        companion object {
            val EMPTY = Learned(emptyList(), 0L)
        }
    }

    // ── What it decides (pure) ───────────────────────────────────────────────────────────────────────────────────────────

    /** [name] is in [query] as whole words («hola adele» names «adele»). Both are keys. */
    private fun names(query: String, name: String): Boolean = " $query ".contains(" $name ")

    /** [entryKey] can be what is being typed: it starts with [query], or (from 3 characters) one of its words does. */
    private fun completes(entryKey: String, query: String): Boolean =
        entryKey.startsWith(query) || (query.length >= 3 && entryKey.contains(" $query"))

    private fun ranked(query: String, now: Long) =
        compareByDescending<Entry> { it.key.startsWith(query) }.thenByDescending { it.scoreAt(now) }.thenByDescending { it.lastMs }

    /**
     * What he opened is what is being typed: its title [completes] it, or two words or more name it with its artist («barak ven»),
     * one of them only in the title (the artist's name alone is the artist).
     */
    private fun completesOpened(e: Entry, query: String): Boolean {
        if (completes(e.key, query)) return true
        val item = e.opened ?: return false
        val words = query.split(' ')
        if (words.size < 2) return false
        val title = e.key.split(' ')
        val names = artistsOf(item).flatMap { LiveSearchRules.key(it.first).split(' ') }
        return words.all { w -> (title + names).any { it.startsWith(w) } } &&
            words.any { w -> title.any { it.startsWith(w) } && names.none { it.startsWith(w) } }
    }

    /** The score from which [e] is suggested. */
    private fun suggestedFrom(e: Entry): Double = if (e.artist) ARTIST_MIN else ONCE

    /** What a suggestion for [e] says, and searches: an opened song or album with its artist, a title alone finds thousands. */
    private fun phrase(e: Entry): String = e.opened?.let { phrase(it) } ?: e.text

    internal fun phrase(item: YTItem): String {
        val title = LiveSearchRules.clean(item.title)
        val artist = if (item is ArtistItem) null else artistsOf(item).firstOrNull()?.first
        return if (artist == null || names(LiveSearchRules.key(title), LiveSearchRules.key(artist))) title else "$title $artist"
    }

    /** Pure: [query], used once at most, is a slip of the finger away from something else he uses («bad buny» of «bad bunny»). */
    internal fun typo(query: Entry, entries: List<Entry>, now: Long): Boolean {
        if (query.scoreAt(now) > QUERY_MIN || query.key.length < 4) return false
        val allowed = if (query.key.length >= 8) 2 else 1
        return entries.any { other ->
            other.key != query.key && (if (other.isQuery) other.scoreAt(now) > QUERY_MIN else other.scoreAt(now) >= suggestedFrom(other)) &&
                distance(query.key, other.key, allowed) <= allowed
        }
    }

    /** Letters to change, add or drop from [a] to [b]; over [max] when it is more than [max]. */
    private fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val row = IntArray(b.length + 1)
            row[0] = i
            for (j in 1..b.length) {
                row[j] = minOf(previous[j] + 1, row[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            previous = row
        }
        return previous[b.length]
    }

    /** What the user is probably typing, the most used first: artists and results he opens, and his searches. */
    fun predictions(query: String, learned: Learned, limit: Int = PREDICTION_LIMIT): List<Entry> {
        val q = LiveSearchRules.key(query)
        if (q.isEmpty()) return emptyList()
        return learned.entries.asSequence()
            .filter { completesOpened(it, q) }
            .filter { it.scoreAt(learned.now) >= suggestedFrom(it) }
            .filterNot { it.isQuery && typo(it, learned.entries, learned.now) }
            .map { if (it.opened == null) it else it.copy(text = phrase(it), key = LiveSearchRules.key(phrase(it))) }
            .filter { it.key != q }
            .groupBy { it.key }
            // Searched and opened under one name: one suggestion, the one with a photo, with both scores.
            .map { (_, same) ->
                (same.filterNot { it.isQuery }.maxByOrNull { it.scoreAt(learned.now) } ?: same.first())
                    .copy(score = same.sumOf { it.scoreAt(learned.now) }, lastMs = learned.now)
            }
            .sortedWith(ranked(q, learned.now))
            .take(limit)
    }

    /** [predictions] first, then YouTube's own [remote] suggestions, those that name an artist he goes back to before the rest. */
    fun suggestions(
        query: String,
        remote: List<String>,
        learned: Learned,
        predicted: List<Entry> = predictions(query, learned),
    ): List<String> {
        val own = predicted.map { it.text }
        val ownKeys = own.mapTo(HashSet()) { LiveSearchRules.key(it) }
        val habits = learned.habitArtists.map { it.key }
        val (his, rest) = remote.filter { LiveSearchRules.key(it) !in ownKeys }
            .partition { text -> LiveSearchRules.key(text).let { k -> habits.any { names(k, it) } } }
        return own + his + rest
    }

    /** The photo of a predicted artist or result, by the suggestion's text, when one is known. */
    fun art(query: String, learned: Learned): Map<String, YTItem> =
        predictions(query, learned).mapNotNull { e -> item(e)?.takeIf { !it.thumbnail.isNullOrBlank() }?.let { e.text to it } }.toMap()

    private fun item(e: Entry): YTItem? = e.opened ?:
        if (!e.artist || e.id == null) null
        else ArtistItem(id = e.id, title = e.text, thumbnail = e.thumbnail, shuffleEndpoint = null, radioEndpoint = null)

    /**
     * The results while typing, with the artist, song, album or playlist he opened before on top when what is typed is the start of
     * its name; inside the name it has to be one he goes back to ([HABIT]). YouTube's own card is used when the answer has it. An
     * answer that is exactly what was typed keeps the top.
     */
    fun promote(query: String, groups: List<List<YTItem>>?, learned: Learned): List<List<YTItem>>? {
        val q = LiveSearchRules.key(query)
        if (!LiveSearchRules.isSearchable(query)) return groups
        val best = learned.entries.filter { e ->
            val score = e.scoreAt(learned.now)
            item(e) != null && completesOpened(e, q) &&
                score >= if (completes(e.key, q) && !e.key.startsWith(q)) HABIT else ONCE
        }.sortedWith(ranked(q, learned.now)).firstOrNull() ?: return groups
        val bestId = item(best)?.id
        val all = groups.orEmpty().flatten()
        // A song, album or list he opened never takes the place of the artist whose name is exactly what was typed.
        if (best.opened != null && all.any { it is ArtistItem && LiveSearchRules.key(it.title) == q }) return groups
        if (best.key != q) {
            if (all.firstOrNull()?.let { LiveSearchRules.key(it.title) } == q) return groups
            if (all.any { it is ArtistItem && LiveSearchRules.key(it.title) == q }) return groups
        }
        if (all.firstOrNull()?.id == bestId) return groups
        val top = all.firstOrNull { it.id == bestId } ?: item(best) ?: return groups
        return listOf(listOf(top)) + groups.orEmpty().map { group -> group.filter { it.id != top.id } }
    }

    /**
     * One list of results: what he opened before first, the most used ahead, then what is by an artist he goes back to, each side in
     * YouTube's order. His artists move nothing when the query already names an artist, and only results that contain every typed
     * word are moved. A result titled exactly as typed that YouTube put before his stays ahead of them, except of one of his titled
     * the same.
     */
    fun <T : YTItem> lift(query: String, items: List<T>, learned: Learned): List<T> =
        LiveSearchRules.key(query).let { q -> ordered(q, items, learned, byArtist = !namesAnArtist(q, items, learned)) }

    private fun <T : YTItem> ordered(q: String, items: List<T>, learned: Learned, byArtist: Boolean): List<T> {
        if (q.isEmpty() || items.size < 2 || learned.entries.isEmpty()) return items
        val words = q.split(' ')
        fun matches(item: T) = LiveSearchRules.key((listOf(item.title) + artistsOf(item).map { it.first }).joinToString(" "))
            .split(' ').let { have -> words.all { w -> have.any { it.startsWith(w) } } }
        val byHisArtists = if (byArtist && learned.habitArtists.isNotEmpty()) front(q, items, items.filter { byHabit(it, learned) && matches(it) }) else items
        val opened = byHisArtists.filter { learned.openedScore(it.id) != null && matches(it) }
            .sortedByDescending { learned.openedScore(it.id) }
        return front(q, byHisArtists, opened)
    }

    /** [items] with [his] first, behind the exact titles that were already ahead of all of them. */
    private fun <T : YTItem> front(q: String, items: List<T>, his: List<T>): List<T> {
        if (his.isEmpty()) return items
        fun exact(item: T) = LiveSearchRules.key(item.title) == q
        // Only the exact ones already before the first of his: one further down stays where it was.
        val leading = items.takeWhile { item -> his.none { it === item } }.filter(::exact)
        val moved = his.filter(::exact) + leading + his.filterNot(::exact)
        return moved + items.filter { item -> moved.none { it === item } }
    }

    /** The full results' shelves after the first (YouTube's top result stays), each one put in his order. */
    fun lift(query: String, page: SearchSummaryPage, learned: Learned): SearchSummaryPage {
        val q = LiveSearchRules.key(query)
        val byArtist = !namesAnArtist(q, page.summaries.flatMap { it.items }, learned)
        return page.copy(
            summaries = page.summaries.mapIndexed { i, s -> if (i == 0) s else s.copy(items = ordered(q, s.items, learned, byArtist)) },
        )
    }

    /** The «Todo» lists of the search while typing; the top result and its songs stay. */
    fun lift(query: String, sections: LiveSearchRules.Sections, learned: Learned): LiveSearchRules.Sections {
        val q = LiveSearchRules.key(query)
        val byArtist = !namesAnArtist(q, sections.all(), learned)
        return sections.copy(
            artists = ordered(q, sections.artists, learned, byArtist),
            albums = ordered(q, sections.albums, learned, byArtist),
            playlists = ordered(q, sections.playlists, learned, byArtist),
            songs = ordered(q, sections.songs, learned, byArtist),
            videos = ordered(q, sections.videos, learned, byArtist),
        )
    }

    private fun namesAnArtist(q: String, items: List<YTItem>, learned: Learned): Boolean =
        learned.habitArtists.any { names(q, it.key) } ||
            items.any { item -> artistsOf(item).any { (name, _) -> LiveSearchRules.key(name).let { it.isNotEmpty() && names(q, it) } } }

    private fun byHabit(item: YTItem, learned: Learned): Boolean = artistsOf(item).any { (name, id) -> learned.isHabit(id, name) }

    /** The artists of a result: name and channel id. */
    private fun artistsOf(item: YTItem): List<Pair<String, String?>> = when (item) {
        is ArtistItem -> listOf(item.title to item.id)
        is SongItem -> item.artists.map { it.name to it.id }
        is AlbumItem -> item.artists.orEmpty().map { it.name to it.id }
        else -> emptyList()
    }

    // ── What it keeps ────────────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Pure: the remembered artist that [key] and [id] name. A namesake on another channel is another artist; a result without a
     * channel is the one he opens most by that name.
     */
    fun artistEntry(entries: List<Entry>, key: String, id: String?, now: Long): Entry? {
        val same = entries.filter { it.artist && it.key == key }
        return if (id == null) same.maxByOrNull { it.scoreAt(now) } else same.firstOrNull { it.id == id } ?: same.firstOrNull { it.id == null }
    }

    /** Pure: [old] after one more use at [now]. A new photo or spelling replaces the old one; a missing one never does. */
    fun used(old: Entry?, artist: Boolean, text: String, id: String?, thumbnail: String?, now: Long): Entry = Entry(
        artist = artist,
        key = LiveSearchRules.key(text),
        text = LiveSearchRules.clean(text),
        id = id ?: old?.id,
        thumbnail = thumbnail ?: old?.thumbnail,
        score = (old?.scoreAt(now) ?: 0.0) + 1.0,
        lastMs = now,
    )

    /**
     * Pure: [old] (the same result, opened before) after one more opening at [now]. Kept without tokens (a list plays by its id); null for what
     * is not kept (an artist has their own entry, a list of shorts is not music).
     */
    fun usedItem(old: Entry?, item: YTItem, now: Long): Entry? {
        val kept = when (item) {
            is SongItem -> SongItem(
                id = item.id, title = item.title, artists = item.artists, album = item.album, duration = item.duration,
                musicVideoType = item.musicVideoType, thumbnail = item.thumbnail, explicit = item.explicit,
            )
            is AlbumItem -> item.copy(description = null)
            is PlaylistItem -> PlaylistItem(
                item.id, item.title, item.author, item.songCountText, item.thumbnail,
                // A podcast show has none: it opens, it does not play as a list.
                playEndpoint = item.playEndpoint?.let { WatchEndpoint(playlistId = item.id) }, shuffleEndpoint = null, radioEndpoint = null,
            )
            is ArtistItem -> return null
        }
        val key = LiveSearchRules.key(item.title)
        if (item.id.isBlank() || item.id.startsWith("SS") || key.isEmpty() || item.title.length > MAX_TEXT) return null
        return Entry(
            artist = false, key = key, text = LiveSearchRules.clean(item.title), id = null, thumbnail = null,
            score = (old?.scoreAt(now) ?: 0.0) + 1.0, lastMs = now, opened = kept,
        )
    }

    /** Pure: the entries over [cap] of one kind, the lowest score first, never one of the [RECENT_KEPT] latest used. */
    fun evicted(entries: List<Entry>, now: Long, cap: Int = MAX_PER_KIND): List<Entry> =
        if (entries.size <= cap) emptyList()
        else entries.sortedByDescending { it.lastMs }.drop(RECENT_KEPT).sortedBy { it.scoreAt(now) }.take(entries.size - cap)

    fun encode(e: Entry): String =
        if (e.opened != null) {
            // The JSON escapes the separator.
            listOf(e.text.clean(), "", json.encodeToString(YTItem.serializer(), e.opened), e.score, e.lastMs).joinToString(FIELD.toString())
        } else listOf(e.text.clean(), e.id.orEmpty().clean(), e.thumbnail.orEmpty().clean(), e.score, e.lastMs).joinToString(FIELD.toString())

    fun decode(storeKey: String, value: String?): Entry? {
        val artist = storeKey.startsWith(ARTIST)
        val opened = storeKey.startsWith(ITEM)
        if (!artist && !opened && !storeKey.startsWith(QUERY)) return null
        val key = storeKey.substring(QUERY.length).substringBefore(FIELD)
        val p = value?.split(FIELD) ?: return null
        if (p.size != 5 || key.isEmpty() || p[0].isEmpty()) return null
        val score = p[3].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
        if (opened) {
            val item = runCatching { json.decodeFromString(YTItem.serializer(), p[2]) }.getOrNull() ?: return null
            return usedItem(null, item, p[4].toLongOrNull() ?: return null)?.copy(score = score)
        }
        return Entry(artist, key, p[0], p[1].ifEmpty { null }, p[2].ifEmpty { null }, score, p[4].toLongOrNull() ?: return null)
    }

    private fun String.clean() = filterNot { it == FIELD }

    /** One artist per name and channel, one result per id. */
    private fun storeKey(e: Entry) = if (e.opened != null) ITEM + e.opened.id else if (!e.artist) QUERY + e.key else ARTIST + e.key + (e.id?.let { FIELD + it.clean() } ?: "")

    private val lock = Any()
    // One at a time, in order: what was used before «Olvidar» is never written after it.
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    @Volatile private var decoded: Pair<Map<String, *>, List<Entry>> = emptyMap<String, Any>() to emptyList()

    /** Read on every keystroke: decoded again only when the store changed. */
    private fun entries(context: Context): List<Entry> {
        val stored = prefs(context).all
        decoded.let { (from, entries) -> if (from == stored) return entries }
        return stored.mapNotNull { (k, v) -> decode(k, v as? String) }.also { decoded = stored to it }
    }

    private fun paused(context: Context) = context.dataStore.getNonBlocking(PauseSearchHistoryKey, false)

    /** A search the user ran (Enter, a suggestion, a history row, his voice). A pasted link is no search. */
    fun searched(context: Context, query: String) {
        val text = LiveSearchRules.clean(query)
        if (text.length > MAX_TEXT || LiveSearchRules.key(text).isEmpty() || YouTubeUrlParser.parse(query) != null) return
        val key = LiveSearchRules.key(text)
        record(context) { entries, now -> entries.firstOrNull { it.isQuery && it.key == key } to { old: Entry? -> used(old, artist = false, text, null, null, now) } }
    }

    /** A result the user opened or played from the search, and its first artist. Pausing or resuming the song that plays is neither. */
    fun opened(context: Context, item: YTItem, playingId: String?) {
        if (item.id == playingId) return
        openedItem(context, item)
        val (name, id) = artistsOf(item).firstOrNull() ?: return
        openedArtist(context, name, id, (item as? ArtistItem)?.thumbnail)
    }

    private fun openedItem(context: Context, item: YTItem) {
        if (usedItem(null, item, 0L) == null) return
        record(context) { entries, now ->
            entries.firstOrNull { it.opened?.id == item.id } to { old: Entry? -> usedItem(old, item, now)!! }
        }
    }

    /** A library song as a result; null for a file of the phone or the cloud, which YouTube does not have. */
    private fun result(song: Song): SongItem? = if (song.song.isLocal || song.id.length != VIDEO_ID_LENGTH) null else SongItem(
        id = song.id,
        title = song.song.title,
        artists = song.artists.map { a -> YtArtist(a.name, a.id.takeIf { it.startsWith("UC") }) },
        duration = song.song.duration.takeIf { it > 0 },
        musicVideoType = if (song.song.isVideo) "MUSIC_VIDEO_TYPE_OMV" else null,
        thumbnail = song.song.thumbnailUrl.orEmpty(),
        explicit = song.song.explicit,
    )

    /** The same for a library match. A playlist, or an album with no artist, teaches nothing. */
    fun opened(context: Context, item: LocalItem, playingId: String?) {
        if (item.id == playingId) return
        (item as? Song)?.let(::result)?.let { openedItem(context, it) }
        val artist = when (item) {
            is Song -> item.artists.firstOrNull()
            is Album -> item.artists.firstOrNull()
            is Artist -> item.artist
            is Playlist -> null
        } ?: return
        openedArtist(context, artist.name, artist.id, if (item is Artist) artist.thumbnailUrl else null)
    }

    /** [id] is no YouTube channel when the artist is only in the library. */
    fun openedArtist(context: Context, name: String, id: String?, thumbnail: String?) {
        if (LiveSearchRules.key(name).isEmpty() || name.length > MAX_TEXT) return
        val channel = id?.takeIf { it.startsWith("UC") }
        val key = LiveSearchRules.key(name)
        record(context) { entries, now ->
            artistEntry(entries, key, channel, now) to { old: Entry? -> used(old, artist = true, name, channel, thumbnail?.takeIf { url -> url.isNotBlank() }, now) }
        }
    }

    /** [change] picks the remembered entry this use belongs to (none = a new one) and what it becomes. */
    private fun record(context: Context, change: (entries: List<Entry>, now: Long) -> Pair<Entry?, (Entry?) -> Entry>) {
        val app = context.applicationContext
        if (paused(app)) return
        writer.launch {
            runCatching {
                synchronized(lock) {
                    val (old, next) = change(entries(app), System.currentTimeMillis())
                    write(app, listOf(next(old)), replaced = old)
                }
            }
        }
    }

    /** Under [lock]. */
    private fun write(context: Context, changed: List<Entry>, replaced: Entry? = null, seeded: Boolean = false) {
        val now = System.currentTimeMillis()
        val editor = prefs(context).edit()
        val all = (entries(context).filter { it != replaced }.associateBy(::storeKey) + changed.associateBy(::storeKey)).values
        // An artist whose channel is known now moves to its own key.
        replaced?.let { editor.remove(storeKey(it)) }
        changed.forEach { editor.putString(storeKey(it), encode(it)) }
        all.groupBy { it.artist to (it.opened != null) }.values.forEach { kind -> evicted(kind, now).forEach { editor.remove(storeKey(it)) } }
        if (seeded) editor.putBoolean(SEEDED, true)
        editor.apply()
    }

    /** What was learned, as it stands now. Off the main thread (memory only, once the store is loaded). */
    suspend fun learned(context: Context): Learned = withContext(Dispatchers.IO) {
        runCatching {
            Learned(entries(context).filterNot { it.opened is SongItem && UnavailableSongs.isUnavailable(it.opened.id) }, System.currentTimeMillis())
        }.getOrDefault(Learned.EMPTY)
    }

    /** [learned] without what is hidden, for the search while typing: read on every keystroke, all of it off the main thread. */
    suspend fun learned(context: Context, disliked: DislikeStore.Disliked, dislikedNames: Set<String>, hideVideos: Boolean): Learned =
        withContext(Dispatchers.IO) {
            learned(context).without(disliked, dislikedNames).let { if (hideVideos) it.withoutVideos() else it }
        }

    /** [learned] without the artists in «No recomendar», for an answer asked once (the results page). */
    suspend fun learned(context: Context, database: MusicDatabase, dislikes: DislikeStore): Learned = runCatching {
        val disliked = dislikes.disliked.first()
        learned(context, disliked, if (disliked.artists.isEmpty()) emptySet() else dislikedArtistNames(database, disliked), hideVideos = false)
    }.getOrElse { if (it is CancellationException) throw it else Learned.EMPTY }

    /** Once: the searches the visible history already has, so the memory does not start empty. */
    suspend fun seedOnce(context: Context, database: MusicDatabase) = withContext(Dispatchers.IO) {
        if (prefs(context).getBoolean(SEEDED, false)) return@withContext
        val rows = runCatching { database.searchHistory().first() }.getOrNull() ?: return@withContext
        synchronized(lock) {
            if (prefs(context).getBoolean(SEEDED, false)) return@synchronized
            val known = entries(context).mapTo(HashSet(), ::storeKey)
            write(context, seeds(rows.map { it.query }, System.currentTimeMillis()).filter { storeKey(it) !in known }, seeded = true)
        }
    }

    /** Pure: the entries for the history's [queries], newest first; the order is kept in [Entry.lastMs]. */
    fun seeds(queries: List<String>, now: Long): List<Entry> = queries.asSequence()
        .filter { it.length <= MAX_TEXT && LiveSearchRules.key(it).isNotEmpty() && YouTubeUrlParser.parse(it) == null }
        .distinctBy { LiveSearchRules.key(it) }
        .take(MAX_SEEDS)
        .mapIndexed { i, q -> Entry(false, LiveSearchRules.key(q), LiveSearchRules.clean(q), null, null, SEED_SCORE, now - i) }
        .toList()

    /** «Olvidar» in «Mi gusto»: the artist, what he opened by them, and the searches that name them. */
    fun forgetArtist(context: Context, artistName: String?) {
        val key = LiveSearchRules.key(artistName.orEmpty())
        if (key.isEmpty()) return
        val app = context.applicationContext
        writer.launch {
            runCatching {
                synchronized(lock) {
                    val editor = prefs(app).edit()
                    entries(app).filter { e ->
                        when {
                            e.artist -> e.key == key
                            e.opened != null -> artistsOf(e.opened).any { LiveSearchRules.key(it.first) == key } || names(e.key, key)
                            else -> names(e.key, key)
                        }
                    }.forEach { editor.remove(storeKey(it)) }
                    editor.apply()
                }
            }
        }
    }

    /** «Olvidar lo aprendido de mis búsquedas»: all of it; the visible history is not read into it again. */
    fun clear(context: Context) {
        val app = context.applicationContext
        writer.launch { runCatching { synchronized(lock) { prefs(app).edit().clear().putBoolean(SEEDED, true).apply() } } }
    }
}
