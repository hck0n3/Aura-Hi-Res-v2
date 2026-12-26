package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.SearchSummaryPage
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.SearchHistory
import iad1tya.echo.music.reco.SearchMemory
import java.text.Normalizer
import java.util.Locale

/**
 * Buscar while typing (registry row 977, owner 2026-12-06: «mientras escribo debe comportarse como la búsqueda de la app
 * Levyra-deepsound»): the pure rules of the live search — what counts as the same query, when it is long enough to search, the
 * memo cache, the suggestion chips and how the results are laid out. Pure on purpose: `LiveSearchRulesTest` pins them.
 *
 * Adapted from LUC4N3X/Levyra-deepsound@257240b (GPL-3.0): `feature/search/SearchQueryKey.kt` ([key], [related], [chips]),
 * `feature/search/SearchMemoCache.kt` ([MemoCache]), `ui/SearchQuerySuggestions.kt` ([segments]) and the entity keys of
 * `feature/search/SearchProgressiveMerge.kt` ([shownKeys]). See THIRD-PARTY-NOTICES.md.
 */
object LiveSearchRules {
    /** Results (live search, library matches) start at this many characters, trimmed. One letter only brings suggestions. */
    const val MIN_CHARS = 2

    /** The suggestion call waits this long after a keystroke; the next keystroke cancels it. */
    const val SUGGESTION_DEBOUNCE_MS = 75L

    /** The full search starts when the suggestions arrive, or this long after the keystroke at the latest. */
    const val FULL_SEARCH_CAP_MS = 525L

    /** Suggestion chips above the results. */
    const val CHIP_LIMIT = 6

    /** Songs under an artist's top result card. */
    const val TOP_SONGS = 3

    /** Library matches shown while the network answers. */
    const val LIBRARY_LIMIT = 6

    /** How long a remembered answer stays good, and how many are remembered (memory only, never on disk). */
    const val MEMO_TTL_MS = 5 * 60_000L
    const val SUGGESTION_MEMO = 48
    const val RESULT_MEMO = 24

    private val WHITESPACE = Regex("\\s+")
    private val TOKEN = Regex("\\s+|\\S+")

    private val FOLDED_MARK_SCRIPTS = setOf(
        Character.UnicodeScript.LATIN,
        Character.UnicodeScript.GREEK,
        Character.UnicodeScript.CYRILLIC,
        Character.UnicodeScript.COMMON,
        Character.UnicodeScript.INHERITED,
    )

    /** The text sent to the network: trimmed, inner runs of spaces collapsed. */
    fun clean(raw: String): String = raw.trim().replace(WHITESPACE, " ")

    /**
     * The identity of a query: lower case, accents folded (Latin, Greek, Cyrillic), punctuation as one separator. «Beyoncé» and
     * «beyonce » are the same query; the cache and the "is this still the same search" checks use it.
     */
    fun key(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        val out = StringBuilder(decomposed.length)
        var pendingSeparator = false
        var baseScript: Character.UnicodeScript? = null
        var index = 0
        while (index < decomposed.length) {
            val codePoint = decomposed.codePointAt(index)
            index += Character.charCount(codePoint)
            when {
                isCombiningMark(codePoint) -> {
                    val script = baseScript
                    if (script != null && script !in FOLDED_MARK_SCRIPTS) out.appendCodePoint(codePoint)
                }

                Character.isLetterOrDigit(codePoint) -> {
                    if (pendingSeparator && out.isNotEmpty()) out.append(' ')
                    pendingSeparator = false
                    baseScript = Character.UnicodeScript.of(codePoint)
                    out.appendCodePoint(Character.toLowerCase(codePoint))
                }

                else -> {
                    pendingSeparator = true
                    baseScript = null
                }
            }
        }
        return out.toString()
    }

    /** Long enough for results: [MIN_CHARS] characters once trimmed, and something searchable in them. */
    fun isSearchable(raw: String): Boolean = raw.trim().length >= MIN_CHARS && key(raw).isNotEmpty()

    /** One query grew out of the other (a letter typed or deleted): what was on screen for one can stay while the other loads. */
    fun related(first: String, second: String): Boolean =
        first.isNotEmpty() && second.isNotEmpty() && (first.startsWith(second) || second.startsWith(first))

    /**
     * The suggestion chips: at most [limit], never the query itself, never a name the card on top already shows ([shownKeys]), never
     * twice the same.
     */
    fun chips(query: String, remote: List<String>, shownKeys: Set<String> = emptySet(), limit: Int = CHIP_LIMIT): List<String> {
        val currentKey = key(query)
        val seen = HashSet<String>()
        return remote.asSequence()
            .map { clean(it) }
            .filter(String::isNotEmpty)
            .filter { suggestion ->
                val k = key(suggestion)
                k.isNotEmpty() && k != currentKey && k !in shownKeys && seen.add(k)
            }
            .take(limit.coerceAtLeast(0))
            .toList()
    }

    /** A piece of a suggestion chip: [novel] = a word the user has not typed yet (drawn in bold). */
    data class Segment(val text: String, val novel: Boolean)

    fun segments(query: String, suggestion: String): List<Segment> {
        val typed = query.split(WHITESPACE).map(::token).filter { it.isNotEmpty() }.toSet()
        if (typed.isEmpty()) return listOf(Segment(suggestion, novel = true))
        val out = ArrayList<Segment>()
        TOKEN.findAll(suggestion).forEach { match ->
            val word = match.value
            val normalized = token(word)
            val novel = normalized.isNotEmpty() && normalized !in typed
            val last = out.lastOrNull()
            if (last != null && (last.novel == novel || word.isBlank())) {
                out[out.lastIndex] = last.copy(text = last.text + word)
            } else {
                out += Segment(word, novel)
            }
        }
        return out
    }

    private fun token(word: String): String = word.lowercase(Locale.ROOT).trim { !it.isLetterOrDigit() }

    private fun isCombiningMark(codePoint: Int): Boolean = when (Character.getType(codePoint)) {
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt(),
        -> true

        else -> false
    }

    /** What a type chip filters, in the order the results lay them out. */
    enum class Type { ARTISTS, ALBUMS, PLAYLISTS, SONGS, VIDEOS }

    /**
     * The «Todo» layout: the top result (and, for an artist, [TOP_SONGS] of its songs), then artists, albums, playlists, songs
     * and videos. Every result once.
     */
    data class Sections(
        val top: YTItem? = null,
        val topSongs: List<SongItem> = emptyList(),
        val artists: List<ArtistItem> = emptyList(),
        val albums: List<AlbumItem> = emptyList(),
        val playlists: List<PlaylistItem> = emptyList(),
        val songs: List<SongItem> = emptyList(),
        val videos: List<SongItem> = emptyList(),
    ) {
        val isEmpty: Boolean get() = top == null

        fun all(): List<YTItem> = listOfNotNull(top) + topSongs + artists + albums + playlists + songs + videos
    }

    /**
     * Lays out the answer's [groups] (the summary's shelves in YouTube Music's order, or the suggestion call's items as one group).
     * The first item is the top result. «Ocultar vídeos» ([hideVideos]) drops the videos here, as the results page's «Todo» does.
     */
    fun sections(groups: List<List<YTItem>>, hideVideos: Boolean): Sections {
        val seen = HashSet<String>()
        val all = groups.flatten()
            .filter { seen.add(it.id) }
            .filterNot { hideVideos && it is SongItem && it.isVideoSong }
        val top = all.firstOrNull() ?: return Sections()
        val topSongs = if (top is ArtistItem) {
            // The top card's own songs first (YouTube Music puts the artist's songs in it), then any other result by that artist.
            val candidates = (
                groups.first().filterIsInstance<SongItem>() +
                    all.filterIsInstance<SongItem>().filter { song -> song.artists.any { it.id == top.id } }
                )
                .filterNot { hideVideos && it.isVideoSong }
                .distinctBy { it.id }
            (candidates.filterNot { it.isVideoSong } + candidates.filter { it.isVideoSong }).take(TOP_SONGS)
        } else {
            emptyList()
        }
        val used = HashSet<String>().apply {
            add(top.id)
            topSongs.forEach { add(it.id) }
        }
        val rest = all.filter { it.id !in used }
        val restSongs = rest.filterIsInstance<SongItem>()
        return Sections(
            top = top,
            topSongs = topSongs,
            artists = rest.filterIsInstance<ArtistItem>(),
            albums = rest.filterIsInstance<AlbumItem>(),
            playlists = rest.filterIsInstance<PlaylistItem>(),
            songs = restSongs.filterNot { it.isVideoSong },
            videos = restSongs.filter { it.isVideoSong },
        )
    }

    /** The types the answer has (the chips shown besides «Todo»). Videos count even with «Ocultar vídeos»: that chip ignores it. */
    fun types(groups: List<List<YTItem>>): Set<Type> = groups.flatten().mapTo(HashSet()) { item ->
        when (item) {
            is ArtistItem -> Type.ARTISTS
            is AlbumItem -> Type.ALBUMS
            is PlaylistItem -> Type.PLAYLISTS
            is SongItem -> if (item.isVideoSong) Type.VIDEOS else Type.SONGS
        }
    }

    /** The names [sections] show: a chip that only repeats one of the card on top is dropped. */
    fun shownKeys(sections: Sections): Set<String> = buildSet {
        sections.top?.let { top -> key(top.title).takeIf(String::isNotEmpty)?.let(::add) }
        (listOfNotNull(sections.top as? SongItem) + sections.topSongs + sections.songs + sections.videos).forEach { song ->
            val title = key(song.title)
            if (title.isEmpty()) return@forEach
            add(title)
            val artist = song.artists.firstOrNull()?.name?.let(::key).orEmpty()
            if (artist.isNotEmpty()) {
                add("$title $artist")
                add("$artist $title")
            }
        }
        sections.artists.forEach { key(it.title).takeIf(String::isNotEmpty)?.let(::add) }
        sections.albums.forEach { key(it.title).takeIf(String::isNotEmpty)?.let(::add) }
    }

    /** What was suggested, his artists' first and what he opened before on top. */
    private fun suggested(state: LiveSearchState): List<YTItem> =
        state.suggestions?.items?.takeIf { it.isNotEmpty() }
            ?.let { SearchMemory.lift(state.text, it, state.learned) }
            ?.let { SearchMemory.promote(state.text, listOf(it), state.learned) }.orEmpty().flatten()

    /** Whose page completes what was suggested for [state]. */
    fun pageArtist(state: LiveSearchState): String? =
        if (state.suggestions?.key != state.key) null else SearchPrediction.artistOf(suggested(state))

    /**
     * What the panel draws for [state]. The results are this query's suggestion items ([SearchPrediction]; provisional while the
     * full search runs) and then its full search; until either is in, an earlier [related] query's ([LiveSearchView.stale], kept on
     * screen with a small progress indicator instead of a blank list). Nothing for one letter.
     */
    fun view(state: LiveSearchState, hideVideos: Boolean): LiveSearchView {
        if (state.key.isEmpty()) return LiveSearchView()
        val suggestions = state.suggestions
        // Row 2287: the suggestions lead, as on the PC, and the full search follows them.
        val predictedGroups = SearchPrediction.groups(suggested(state), state.page).ifEmpty { null }
        val summaryGroups = state.summary?.summaries?.map { it.items }
        var stale = false
        var provisional = false
        val answered: List<List<YTItem>>? = if (!isSearchable(state.text)) null else {
            val predicted = predictedGroups?.takeIf { suggestions?.key == state.key }
            val full = summaryGroups?.takeIf { state.summaryKey == state.key }
            if (predicted != null || full != null) {
                provisional = full == null
                predicted.orEmpty() + full.orEmpty()
            } else if (state.failed) {
                // Only while this query's full search runs: once it failed, an earlier query's results are not shown as its own.
                null
            } else {
                val earlier = predictedGroups?.takeIf { related(suggestions?.key.orEmpty(), state.key) }.orEmpty() +
                    summaryGroups?.takeIf { related(state.summaryKey, state.key) }.orEmpty()
                stale = earlier.isNotEmpty()
                earlier.ifEmpty { null }
            }
        }
        // Rows 2040, 2221: what he opened before on top, and his results first in each list.
        val groups = SearchMemory.promote(state.text, answered, state.learned)
        val sections = groups?.let { SearchMemory.lift(state.text, sections(it, hideVideos), state.learned) } ?: Sections()
        val queries = when {
            suggestions == null -> emptyList()
            suggestions.key == state.key -> suggestions.queries
            // An earlier query's suggestions, narrowed to the ones that still start like this one.
            related(suggestions.key, state.key) -> suggestions.queries.filter { key(it).startsWith(state.key) }
            else -> emptyList()
        }
        // The history rows above already offer those searches.
        // Rows 2221, 2287: a suggestion keeps its chip although a result further down has the same name; under the top card it is not needed.
        val predicted = SearchMemory.predictions(state.text, state.learned)
        val onTop = shownKeys(Sections(top = sections.top, topSongs = sections.topSongs)) +
            setOfNotNull(sections.top?.let { key(SearchMemory.phrase(it)) })
        val shown = onTop + state.history.map { key(it.query) }
        return LiveSearchView(
            sections = sections,
            stale = stale,
            provisional = provisional,
            chips = chips(state.text, SearchMemory.suggestions(state.text, queries, state.learned, predicted), shown),
            types = groups?.let(::types).orEmpty(),
        )
    }

    /**
     * A small in-memory LRU with an expiry: going back to a query typed a moment ago shows its answer at once. [clock] in ms;
     * the default is monotonic.
     */
    class MemoCache<V : Any>(
        private val maxEntries: Int,
        private val ttlMs: Long,
        private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    ) {
        private class Entry<V>(val value: V, val storedAtMs: Long)

        private val lock = Any()
        private val entries = object : LinkedHashMap<String, Entry<V>>(maxEntries.coerceAtLeast(1) + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry<V>>?): Boolean =
                size > maxEntries.coerceAtLeast(1)
        }

        val size: Int get() = synchronized(lock) { entries.size }

        fun get(key: String): V? = synchronized(lock) {
            val entry = entries[key] ?: return null
            if (clock() - entry.storedAtMs >= ttlMs) {
                entries.remove(key)
                null
            } else {
                entry.value
            }
        }

        fun put(key: String, value: V) {
            if (key.isEmpty()) return
            synchronized(lock) { entries[key] = Entry(value, clock()) }
        }
    }
}

/** The suggestion call's answer for the query [key]: the query suggestions and the items it already names. */
data class LiveSuggestions(
    val key: String,
    val queries: List<String>,
    val items: List<YTItem>,
)

/**
 * Everything the live panel shows, for the query [text] ([key] = [LiveSearchRules.key]). Each answer remembers the query it
 * belongs to, so a late one is told apart from the current one; [view] is derived from the rest on every change.
 */
data class LiveSearchState(
    val text: String = "",
    val key: String = "",
    /** The 3 latest searches that start like [text] (each with its ✕ and ↖), live from the database. */
    val history: List<SearchHistory> = emptyList(),
    val suggestions: LiveSuggestions? = null,
    /** What the page of the best match's artist adds to [suggestions]. */
    val page: SearchPrediction.Page? = null,
    val summary: SearchSummaryPage? = null,
    val summaryKey: String = "",
    /** Library matches (songs, artists, albums, playlists) for [libraryKey]. */
    val library: List<LocalItem> = emptyList(),
    val libraryKey: String = "",
    /** The full search for [key] is still running. */
    val loading: Boolean = false,
    /** The full search for [key] failed (the retry asks again). */
    val failed: Boolean = false,
    /** The cover of what a suggestion chip names, by its text, once known. */
    val art: Map<String, YTItem> = emptyMap(),
    /** Row 2040: what he searches and opens, as it stood when [text] was typed. */
    val learned: SearchMemory.Learned = SearchMemory.Learned.EMPTY,
    val view: LiveSearchView = LiveSearchView(),
)

data class LiveSearchView(
    val sections: LiveSearchRules.Sections = LiveSearchRules.Sections(),
    /** The results on screen belong to an earlier query; the new ones are loading. */
    val stale: Boolean = false,
    /** The results on screen are the suggestion call's items; the full search is still running. */
    val provisional: Boolean = false,
    val chips: List<String> = emptyList(),
    val types: Set<LiveSearchRules.Type> = emptySet(),
)
