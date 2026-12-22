package iad1tya.echo.music.reco

import android.content.Context
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.SearchSummaryPage
import com.music.innertube.utils.YouTubeUrlParser
import iad1tya.echo.music.constants.PauseSearchHistoryKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.releaseradar.dislikedArtistNames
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

/**
 * Row 2040 (owner 2026-12-22: «Que la búsqueda aprenda de mis búsquedas recientes en base al historial ya sea que lo borré yo o no…
 * yo suelo recurrir bastantes veces a los mismos artistas»): what the user searches and which artists he opens from the search.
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

    /** Not measured: an artist opened twice lately is one the user goes back to; only those move the results. */
    const val HABIT = 1.5

    /** A query needs more than one use: one with a typo, searched once, never comes back as a suggestion. */
    const val QUERY_MIN = 1.0

    /** Below this an artist is no longer suggested (opened once, some six months ago). */
    const val ARTIST_MIN = 0.25

    /** A search kept in the visible history when this memory starts counts as used twice, so it survives clearing the history. */
    const val SEED_SCORE = 2.0

    const val MAX_PER_KIND = 300
    const val PREDICTION_LIMIT = 3
    private const val MAX_TEXT = 120

    private const val QUERY = "q:"
    private const val ARTIST = "a:"
    private const val SEEDED = "seeded"
    private const val FIELD = '\u001F'

    /** One remembered query or artist. [score] is its value at [lastMs]. */
    data class Entry(
        val artist: Boolean,
        val key: String,
        val text: String,
        val id: String?,
        val thumbnail: String?,
        val score: Double,
        val lastMs: Long,
    ) {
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

        /** Without the artists in «No recomendar», nor the queries that are their names. */
        fun without(disliked: DislikeStore.Disliked, dislikedNames: Set<String>): Learned {
            if (disliked.artists.isEmpty()) return this
            val nameKeys = dislikedNames.mapTo(HashSet()) { LiveSearchRules.key(it) }
            return copy(
                entries = entries.filterNot { e ->
                    if (e.artist) {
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

    /** What the user is probably typing, the most used first: artists he opens and searches he repeats. */
    fun predictions(query: String, learned: Learned, limit: Int = PREDICTION_LIMIT): List<Entry> {
        val q = LiveSearchRules.key(query)
        if (q.isEmpty()) return emptyList()
        return learned.entries.asSequence()
            .filter { completes(it.key, q) && it.key != q }
            .filter { if (it.artist) it.scoreAt(learned.now) >= ARTIST_MIN else it.scoreAt(learned.now) > QUERY_MIN }
            .groupBy { it.key }
            // Searched and opened under one name: one suggestion, the artist's (it has the photo), with both scores.
            .map { (_, same) ->
                (same.firstOrNull { it.artist } ?: same.first())
                    .copy(score = same.sumOf { it.scoreAt(learned.now) }, lastMs = learned.now)
            }
            .sortedWith(ranked(q, learned.now))
            .take(limit)
    }

    /** [predictions] first, then YouTube's own [remote] suggestions, those that name an artist he goes back to before the rest. */
    fun suggestions(query: String, remote: List<String>, learned: Learned): List<String> {
        val own = predictions(query, learned).map { it.text }
        val ownKeys = own.mapTo(HashSet()) { LiveSearchRules.key(it) }
        val habits = learned.habitArtists.map { it.key }
        val (his, rest) = remote.filter { LiveSearchRules.key(it) !in ownKeys }
            .partition { text -> LiveSearchRules.key(text).let { k -> habits.any { names(k, it) } } }
        return own + his + rest
    }

    /** The photo of a predicted artist, by the suggestion's text, when one is known. */
    fun art(query: String, learned: Learned): Map<String, YTItem> =
        predictions(query, learned).mapNotNull { e -> item(e)?.takeIf { it.thumbnail != null }?.let { e.text to it } }.toMap()

    private fun item(e: Entry): ArtistItem? =
        if (!e.artist || e.id == null) null
        else ArtistItem(id = e.id, title = e.text, thumbnail = e.thumbnail, shuffleEndpoint = null, radioEndpoint = null)

    /**
     * The results while typing, with the artist he goes back to on top when what is typed is the start of the name. YouTube's own
     * card is used when the answer has it. An answer that is exactly what was typed keeps the top.
     */
    fun promote(query: String, groups: List<List<YTItem>>?, learned: Learned): List<List<YTItem>>? {
        val q = LiveSearchRules.key(query)
        if (!LiveSearchRules.isSearchable(query)) return groups
        val best = learned.habitArtists.filter { it.id != null && completes(it.key, q) }
            .sortedWith(ranked(q, learned.now)).firstOrNull() ?: return groups
        val all = groups.orEmpty().flatten()
        if (best.key != q) {
            if (all.firstOrNull()?.let { LiveSearchRules.key(it.title) } == q) return groups
            if (all.any { it is ArtistItem && LiveSearchRules.key(it.title) == q }) return groups
        }
        if (all.firstOrNull()?.id == best.id) return groups
        val top = all.firstOrNull { it.id == best.id } ?: item(best) ?: return groups
        return listOf(listOf(top)) + groups.orEmpty().map { group -> group.filter { it.id != top.id } }
    }

    /**
     * One list of results: what is by an artist he goes back to first, each side in YouTube's order. Nothing moves when the query
     * already names an artist, and only results that contain every typed word are moved.
     */
    fun <T : YTItem> lift(query: String, items: List<T>, learned: Learned): List<T> {
        if (learned.habitArtists.isEmpty() || items.size < 2) return items
        val q = LiveSearchRules.key(query)
        if (q.isEmpty() || namesAnArtist(q, items, learned)) return items
        val words = q.split(' ')
        val (his, rest) = items.partition { item ->
            byHabit(item, learned) && LiveSearchRules.key((listOf(item.title) + artistsOf(item).map { it.first }).joinToString(" "))
                .split(' ').let { have -> words.all { w -> have.any { it.startsWith(w) } } }
        }
        return if (his.isEmpty()) items else his + rest
    }

    /** The full results' shelves after the first (YouTube's top result stays), each one [lift]ed. */
    fun lift(query: String, page: SearchSummaryPage, learned: Learned): SearchSummaryPage {
        if (learned.habitArtists.isEmpty()) return page
        val q = LiveSearchRules.key(query)
        if (namesAnArtist(q, page.summaries.flatMap { it.items }, learned)) return page
        return page.copy(
            summaries = page.summaries.mapIndexed { i, s -> if (i == 0) s else s.copy(items = lift(query, s.items, learned)) },
        )
    }

    /** The «Todo» lists of the search while typing; the top result and its songs stay. */
    fun lift(query: String, sections: LiveSearchRules.Sections, learned: Learned): LiveSearchRules.Sections {
        if (learned.habitArtists.isEmpty() || namesAnArtist(LiveSearchRules.key(query), sections.all(), learned)) return sections
        return sections.copy(
            artists = lift(query, sections.artists, learned),
            albums = lift(query, sections.albums, learned),
            songs = lift(query, sections.songs, learned),
            videos = lift(query, sections.videos, learned),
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

    /** Pure: [old] after one more use at [now]. A new id, photo or spelling replaces the old one; a missing one never does. */
    fun used(old: Entry?, artist: Boolean, text: String, id: String?, thumbnail: String?, now: Long): Entry = Entry(
        artist = artist,
        key = LiveSearchRules.key(text),
        text = LiveSearchRules.clean(text),
        id = id ?: old?.id,
        // Another channel of the same name does not keep the previous one's photo.
        thumbnail = thumbnail ?: old?.thumbnail?.takeIf { id == null || old.id == null || id == old.id },
        score = (old?.scoreAt(now) ?: 0.0) + 1.0,
        lastMs = now,
    )

    /** Pure: the entries over [cap] of one kind, the lowest score first. */
    fun evicted(entries: List<Entry>, now: Long, cap: Int = MAX_PER_KIND): List<Entry> =
        if (entries.size <= cap) emptyList() else entries.sortedBy { it.scoreAt(now) }.take(entries.size - cap)

    fun encode(e: Entry): String =
        listOf(e.text.clean(), e.id.orEmpty().clean(), e.thumbnail.orEmpty().clean(), e.score, e.lastMs).joinToString(FIELD.toString())

    fun decode(storeKey: String, value: String?): Entry? {
        val artist = storeKey.startsWith(ARTIST)
        if (!artist && !storeKey.startsWith(QUERY)) return null
        val key = storeKey.substring(QUERY.length)
        val p = value?.split(FIELD) ?: return null
        if (p.size != 5 || key.isEmpty() || p[0].isEmpty()) return null
        val score = p[3].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
        return Entry(artist, key, p[0], p[1].ifEmpty { null }, p[2].ifEmpty { null }, score, p[4].toLongOrNull() ?: return null)
    }

    private fun String.clean() = filterNot { it == FIELD }

    private fun storeKey(e: Entry) = (if (e.artist) ARTIST else QUERY) + e.key

    private val lock = Any()
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    private fun entries(context: Context): List<Entry> = prefs(context).all.mapNotNull { (k, v) -> decode(k, v as? String) }

    private fun paused(context: Context) = context.dataStore.getNonBlocking(PauseSearchHistoryKey, false)

    /** A search the user ran (Enter, a suggestion, a history row, his voice). A pasted link is no search. */
    fun searched(context: Context, query: String) {
        val text = LiveSearchRules.clean(query)
        if (text.length > MAX_TEXT || LiveSearchRules.key(text).isEmpty() || YouTubeUrlParser.parse(query) != null) return
        record(context) { of -> listOf(used(of(QUERY + LiveSearchRules.key(text)), artist = false, text, null, null, System.currentTimeMillis())) }
    }

    /** A result the user opened or played from the search: its first artist. [query], when it is a search he ran, was a useful one. */
    fun opened(context: Context, item: YTItem, query: String?) {
        val (name, id) = artistsOf(item).firstOrNull() ?: return
        openedArtist(context, name, id, (item as? ArtistItem)?.thumbnail, query)
    }

    /** The same for a library match, whose artist has no YouTube channel when [id] is a local one. */
    fun openedArtist(context: Context, name: String, id: String?, thumbnail: String?, query: String?) {
        if (LiveSearchRules.key(name).isEmpty() || name.length > MAX_TEXT) return
        val channel = id?.takeIf { it.startsWith("UC") }
        val now = System.currentTimeMillis()
        record(context) { of ->
            val typed = query?.let { of(QUERY + LiveSearchRules.key(it)) }
            listOfNotNull(
                used(of(ARTIST + LiveSearchRules.key(name)), artist = true, name, channel, thumbnail?.takeIf { it.isNotBlank() }, now),
                typed?.let { used(it, artist = false, it.text, null, null, now) },
            )
        }
    }

    private fun record(context: Context, change: (of: (String) -> Entry?) -> List<Entry>) {
        val app = context.applicationContext
        if (paused(app)) return
        writer.launch {
            runCatching {
                synchronized(lock) {
                    val p = prefs(app)
                    write(app, change { k -> decode(k, p.getString(k, null)) })
                }
            }
        }
    }

    /** Under [lock]. */
    private fun write(context: Context, changed: List<Entry>, seeded: Boolean = false) {
        val now = System.currentTimeMillis()
        val editor = prefs(context).edit()
        val all = (entries(context).associateBy(::storeKey) + changed.associateBy(::storeKey)).values
        changed.forEach { editor.putString(storeKey(it), encode(it)) }
        all.groupBy { it.artist }.values.forEach { kind -> evicted(kind, now).forEach { editor.remove(storeKey(it)) } }
        if (seeded) editor.putBoolean(SEEDED, true)
        editor.apply()
    }

    /** What was learned, as it stands now. Off the main thread (memory only, once the store is loaded). */
    suspend fun learned(context: Context): Learned = withContext(Dispatchers.IO) {
        runCatching { Learned(entries(context), System.currentTimeMillis()) }.getOrDefault(Learned.EMPTY)
    }

    /** [learned] without the artists in «No recomendar», for an answer asked once (the results page). */
    suspend fun learned(context: Context, database: MusicDatabase, dislikes: DislikeStore): Learned = runCatching {
        val disliked = dislikes.disliked.first()
        learned(context).without(disliked, if (disliked.artists.isEmpty()) emptySet() else dislikedArtistNames(database, disliked))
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
        .take(MAX_PER_KIND)
        .mapIndexed { i, q -> Entry(false, LiveSearchRules.key(q), LiveSearchRules.clean(q), null, null, SEED_SCORE, now - i) }
        .toList()

    /** «Olvidar» in «Mi gusto»: the artist, and the searches that name him. Off the main thread. */
    fun forgetArtist(context: Context, artistName: String?) {
        val key = LiveSearchRules.key(artistName.orEmpty())
        if (key.isEmpty()) return
        synchronized(lock) {
            val editor = prefs(context).edit()
            entries(context).filter { if (it.artist) it.key == key else names(it.key, key) }.forEach { editor.remove(storeKey(it)) }
            editor.apply()
        }
    }

    /** «Olvidar lo aprendido de mis búsquedas»: all of it; the visible history is not read into it again. */
    fun clear(context: Context) {
        synchronized(lock) { prefs(context).edit().clear().putBoolean(SEEDED, true).apply() }
    }
}
