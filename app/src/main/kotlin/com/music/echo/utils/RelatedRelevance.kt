package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.cloud.isCloudSongId
import java.text.Normalizer
import java.util.Locale

/**
 * Row 1205 (owner 2026-12-14): «En quisas te interese lo que está debajo de playlist álbumes ep canciones me salen recomendaciones
 * que nada que ver» and «Los álbumes tiene información genérica eso no me gusta». What the suggestion shelves at the foot of a page
 * may show: only what is tied to the page's own artists; nothing rather than something unrelated. Pure, tested on the JVM.
 */
object RelatedRelevance {
    /** A song of the page: its id and its credited artists ([Artist.id] may be null); [title]: its own words (row 1717). */
    data class PageSong(val id: String, val artists: List<Artist>, val title: String = "", val durationSeconds: Int? = null)

    /**
     * What a page's foot needs of its songs, worked out once: the song to ask about ([seed], null: none) and its [anchors].
     * Row 1717 (owner 2026-12-20: «veo que no son de acuerdo al contenido»): [seeds], the songs asked about (the first of the page's
     * [SEEDS] most credited artists, [seed] first), and [keep], the page's style filter (false: plainly another style, language or faith).
     */
    class FooterPage(
        val seed: String?,
        val anchors: Anchors,
        val seeds: List<String> = listOfNotNull(seed),
        val keep: (YTItem) -> Boolean = { true },
        /**
         * Owner 2026-12-22 (the foot of the cloud's pages): a page made only of own files, with the cloud's among them, has no song to ask about. These,
         * one per most credited artist, are first looked up on YouTube Music (CloudStreamingLink). Empty on every other page.
         */
        val ownFiles: List<PageSong> = emptyList(),
        /** The page is of the person's cloud: only own files, one at least in the cloud. */
        val cloud: Boolean = false,
        /** The page's artists, most credited first ([MAX_NAMES]). */
        val artistNames: List<String> = emptyList(),
    )

    private const val MAX_NAMES = 12

    /**
     * The page's artists: their channel ids and their [nameKeys]. [lead]: the name keys of the page's most credited artist (the one
     * [seedOf] asks about), whose own short name may stand alone in a list's title (review 2: «Feid: lo esencial» on a Feid album).
     */
    class Anchors(val ids: Set<String>, val names: Set<String>, val lead: Set<String> = emptySet()) {
        /** Review 4: worked out once, so a title costs its own words, not the page's names. */
        private val unspacedNames = names.filter { RelatedRelevance.unspaced(it) }
        private val maxWords = names.maxOfOrNull { name -> name.count { it == ' ' } + 1 } ?: 0

        /** An artist field: its id, its whole name or, for a credit line with no id of its own, one of the names it credits («A feat. B»). */
        fun matches(artist: Artist): Boolean =
            artist.id?.let { it in ids } == true || RelatedRelevance.keysOf(artist).any { it in names }

        /** The names [text] mentions: as whole words, or anywhere for a script written without spaces (Han, kana, Hangul, Thai). */
        fun mentionedNames(text: String): Set<String> = namesIn(RelatedRelevance.fold(text))

        /**
         * The names a [folded] text mentions. Review 4: every run of up to [maxWords] whole words of the text is looked up in [names]
         * (a folded name is single-spaced words, like the folded text), so the cost is the title's, whatever the page's size; only
         * the names of the scripts without spaces are searched one by one.
         */
        internal fun namesIn(folded: String): Set<String> {
            val found = HashSet<String>()
            if (folded.isEmpty() || names.isEmpty()) return found
            val words = folded.split(' ')
            for (start in words.indices) {
                val run = StringBuilder()
                for (end in start until minOf(words.size, start + maxWords)) {
                    if (end > start) run.append(' ')
                    run.append(words[end])
                    val candidate = run.toString()
                    if (candidate in names) found.add(candidate)
                }
            }
            for (name in unspacedNames) if (folded.contains(name)) found.add(name)
            return found
        }

        fun mentionedIn(text: String): Boolean = mentionedNames(text).isNotEmpty()
    }

    /** A Latin name this short never ties anything to the page («VA», «X»); other scripts need [MIN_OTHER]. */
    private const val MIN_LATIN = 3
    private const val MIN_OTHER = 2

    /**
     * A one-word name shorter than this («Love», «Queen», «Mora», «Кино») is also a common word: alone in a list's title it proves
     * nothing. Not for the scripts written without spaces, whose names are short by nature and are matched as written.
     */
    private const val WEAK_BELOW = 6

    /** A YouTube video id: a song of this device (local file) has none to ask about. */
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
    /** What is not a letter, a digit or a mark (a vowel sign of Thai or Devanagari is part of its word). */
    private val NON_WORD = Regex("[^\\p{L}\\p{N}\\p{M}]+")

    /** Where one credit line names several artists: «,», «&», «+», « x », «feat.», «ft.», «featuring». */
    private val CREDIT_SPLIT = Regex("\\s*(?:,|&|\\+|\\s[x×]\\s|\\b(?:feat|ft|featuring)\\b\\.?)\\s*", RegexOption.IGNORE_CASE)

    private val UNSPACED_SCRIPTS = setOf(
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HANGUL,
        Character.UnicodeScript.THAI,
    )

    /**
     * The scripts whose marks are dropped: accents («Rosalía» = «Rosalia», «Ёлка» = «Елка»), Arabic harakat and Hebrew niqqud (review 3:
     * «فَيْرُوز» = «فيروز»), and any mark on a symbol or a digit (COMMON, INHERITED). Other marks stay with their letter: a kana keeps its
     * voicing, a Thai or Devanagari vowel sign stays in its word.
     */
    private val UNMARKED_SCRIPTS = setOf(
        Character.UnicodeScript.LATIN,
        Character.UnicodeScript.GREEK,
        Character.UnicodeScript.CYRILLIC,
        Character.UnicodeScript.ARABIC,
        Character.UnicodeScript.HEBREW,
        Character.UnicodeScript.COMMON,
        Character.UnicodeScript.INHERITED,
    )

    /** Emoji and glyph variation selectors (U+FE00–FE0F, U+E0100–E01EF): never part of a name (review 3: «Feid ❤️» is «feid»). */
    private fun variationSelector(cp: Int): Boolean = cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF

    /**
     * Marks off ([UNMARKED_SCRIPTS], variation selectors), lower case, every run of what is not a letter or a digit (any script) one space. Recomposed
     * (NFC) after the accents go, so a Hangul syllable is one character again, never its jamo (review 2: «비» must not match «빈»), and
     * a kana keeps its voicing mark.
     */
    internal fun fold(raw: String): String {
        val split = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val kept = StringBuilder(split.length)
        var baseScript: Character.UnicodeScript? = null
        var i = 0
        while (i < split.length) {
            val cp = split.codePointAt(i)
            when {
                variationSelector(cp) -> Unit // dropped, whatever it follows
                Character.getType(cp) == Character.NON_SPACING_MARK.toInt() ->
                    if (baseScript != null && baseScript !in UNMARKED_SCRIPTS) kept.appendCodePoint(cp)
                else -> {
                    baseScript = Character.UnicodeScript.of(cp)
                    kept.appendCodePoint(cp)
                }
            }
            i += Character.charCount(cp)
        }
        return Normalizer.normalize(kept, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace(NON_WORD, " ").trim()
    }

    internal fun unspaced(key: String): Boolean = key.codePoints().anyMatch { Character.UnicodeScript.of(it) in UNSPACED_SCRIPTS }

    private fun latinOnly(key: String): Boolean = key.all { it.code <= 0x24F }

    internal fun weak(key: String): Boolean = ' ' !in key && key.length < WEAK_BELOW && !unspaced(key)

    /**
     * The keys of one artist line: the whole line and, when [split], each artist it credits; a placeholder («Various Artists») or a
     * too-short name gives none.
     */
    internal fun nameKeys(raw: String, split: Boolean = true): List<String> {
        if (ArtistPhotoByName.isPlaceholderName(raw)) return emptyList()
        val parts = if (split) raw.split(CREDIT_SPLIT).filter { it.isNotBlank() } else emptyList()
        val lines = if (parts.size > 1) listOf(raw) + parts else listOf(raw)
        return lines.asSequence()
            .filterNot { ArtistPhotoByName.isPlaceholderName(it) }
            .map { fold(it) }
            .filter { it.length >= if (latinOnly(it)) MIN_LATIN else MIN_OTHER }
            .distinct()
            .toList()
    }

    /**
     * The keys of one credited [artist]. Review 2: one that comes with its own YouTube channel id («UC…») is ONE artist, its name never
     * split («Florence + The Machine», «Belle & Sebastian», «Earth, Wind & Fire»); a credit line without one may name several
     * («A feat. B»). Review 3: an id the library made up for a name with no channel («LA…», `ArtistEntity.generateArtistId`) proves
     * nothing, so «Bad Bunny, Jhay Cortez» saved that way is still split.
     */
    internal fun keysOf(artist: Artist): List<String> =
        nameKeys(artist.name, split = artist.id?.let { ArtistSyncPolicy.channelKey(it).startsWith("UC") } != true)

    /** The artists credited on the page's [songs] («Various Artists» and the like are no artist), and its [Anchors.lead]. */
    fun anchorsOf(songs: List<PageSong>, ownFiles: Boolean = false): Anchors {
        val ids = HashSet<String>()
        val names = HashSet<String>()
        for (song in songs) for (artist in song.artists) {
            artist.id?.takeIf(String::isNotBlank)?.let(ids::add)
            names.addAll(keysOf(artist))
        }
        val top = leadKey(songs, ownFiles)
        val lead: Set<String> = if (top == null) emptySet() else songs.asSequence().flatMap { it.artists.asSequence() }
            .filter { artistKey(it) == top }.flatMap { keysOf(it).asSequence() }.toHashSet()
        return Anchors(ids, names, lead)
    }

    /** [seedOf] and [anchorsOf] at once (off the main thread: a long list costs a pass over all its artists). Row 1717: [seedsOf], [keep]. */
    fun footerPage(songs: List<PageSong>, keep: (YTItem) -> Boolean = { true }): FooterPage {
        val seeds = seedsOf(songs)
        val cloud = seeds.isEmpty() && songs.any { it.id.isCloudSongId() }
        return FooterPage(
            seed = seedOf(songs),
            anchors = anchorsOf(if (cloud) songs.map(::withoutPlaceholders) else songs, ownFiles = cloud),
            seeds = seeds,
            keep = keep,
            ownFiles = if (cloud) firstOfTopArtists(songs.map(::withoutPlaceholders).filter { it.artists.isNotEmpty() }, SEEDS) else emptyList(),
            cloud = cloud,
            artistNames = if (cloud) topArtistNames(songs) else emptyList(),
        )
    }

    /** «Artista desconocido» is nobody: it is not what a page of untagged files is about. */
    private fun withoutPlaceholders(song: PageSong): PageSong =
        if (song.artists.none { ArtistPhotoByName.isPlaceholderName(it.name) }) song
        else song.copy(artists = song.artists.filterNot { ArtistPhotoByName.isPlaceholderName(it.name) })

    private fun topArtistNames(songs: List<PageSong>): List<String> =
        songs.flatMap { it.artists }.map { it.name.trim() }.filterNot { it.isEmpty() || ArtistPhotoByName.isPlaceholderName(it) }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(MAX_NAMES).map { it.key }

    /** Row 1717: how many of the page's most credited artists the foot asks about. */
    const val SEEDS = 3

    /**
     * Row 1717 (owner chose «Canciones parecidas»): the songs whose «related» stand for the page: the first song (in page order) of each
     * of its [max] most credited artists, most credited first (so the first is [seedOf]'s), each song once. Empty: none can be asked about.
     */
    fun seedsOf(songs: List<PageSong>, max: Int = SEEDS): List<String> {
        val asked = songs.filter { VIDEO_ID.matches(it.id) }
        if (asked.isEmpty()) return emptyList()
        return firstOfTopArtists(asked, max).map { it.id }
    }

    private fun firstOfTopArtists(asked: List<PageSong>, max: Int): List<PageSong> {
        val credits = LinkedHashMap<String, Int>()
        for (song in asked) for (key in song.artists.mapNotNull(::artistKey).distinct()) credits[key] = (credits[key] ?: 0) + 1
        if (credits.isEmpty()) return asked.take(1)
        val chosen = LinkedHashMap<String, PageSong>()
        // sortedByDescending is stable: a tie keeps the first credited artist ahead, as [leadKey] does.
        for (key in credits.entries.sortedByDescending { it.value }.take(max).map { it.key }) {
            asked.firstOrNull { song -> song.id !in chosen && song.artists.any { artistKey(it) == key } }?.let { chosen[it.id] = it }
        }
        return chosen.values.toList()
    }

    /**
     * Row 1717: the «related» answers of several seeds as one: taken in turn (the first item of each, then the second…), so no seed
     * fills the shelf alone, each item once.
     */
    fun mergeAnswers(answers: List<List<YTItem>>): List<YTItem> {
        val merged = LinkedHashMap<String, YTItem>()
        val longest = answers.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) for (answer in answers) answer.getOrNull(i)?.let { merged.putIfAbsent(it.id, it) }
        return merged.values.toList()
    }

    /**
     * The song whose YouTube Music «related» stands for the page: the first song (in page order) of its most credited artist, so a
     * list of many artists is not described by whichever song happens to be first. Null: no song of the page can be asked about.
     */
    fun seedOf(songs: List<PageSong>): String? {
        val asked = songs.filter { VIDEO_ID.matches(it.id) }
        if (asked.isEmpty()) return null
        val top = leadKey(songs) ?: return asked.first().id
        return asked.first { song -> song.artists.any { artistKey(it) == top } }.id
    }

    /** The most credited artist among the songs that can be asked about (first credited wins a tie); null: none. */
    private fun leadKey(songs: List<PageSong>, ownFiles: Boolean = false): String? {
        val credits = LinkedHashMap<String, Int>()
        for (song in songs) {
            if (!ownFiles && !VIDEO_ID.matches(song.id)) continue
            for (key in song.artists.mapNotNull(::artistKey).distinct()) credits[key] = (credits[key] ?: 0) + 1
        }
        return credits.maxByOrNull { it.value }?.key
    }

    private fun artistKey(artist: Artist): String? = artist.id?.takeIf(String::isNotBlank) ?: keysOf(artist).firstOrNull()?.let { "name:$it" }

    /**
     * What a «related» answer ([related]: lists, albums, artists, songs) may show on a page with these [anchors]: the similar artists it
     * brings; albums and songs by the page's artists or by those similar artists; lists whose author is one of them, or whose title
     * names one of them — a one-word common name («Love», «Queen») only together with a second one, unless it is the page's lead
     * artist ([Anchors.lead]). Generic lists («Éxitos de hoy», mixes of other genres) are dropped. Row 1717: and only what [keep]
     * (the page's style filter) keeps.
     */
    fun footerItems(related: List<YTItem>, anchors: Anchors, max: Int, keep: (YTItem) -> Boolean = { true }): List<YTItem> {
        // Review 4: the similar artists are anchors of their own; the page's set is never copied.
        val similar = related.filterIsInstance<ArtistItem>()
        val near = Anchors(
            ids = similar.mapTo(HashSet()) { it.id },
            names = similar.flatMapTo(HashSet()) { nameKeys(it.title, split = false) },
        )
        fun tied(artist: Artist): Boolean = anchors.matches(artist) || near.matches(artist)
        return related.filter { item ->
            when (item) {
                is ArtistItem -> true
                is AlbumItem -> item.artists.orEmpty().any(::tied)
                is SongItem -> item.artists.any(::tied)
                is PlaylistItem -> item.author?.let(::tied) == true || fold(item.title).let { title ->
                    val found = anchors.namesIn(title) + near.namesIn(title)
                    found.any { !weak(it) || it in anchors.lead } || found.size >= 2
                }
                else -> false
            } && (item is PlaylistItem && namesPageArtist(item, anchors) || keep(item)) // review: naming the page's artist is enough
        }.distinctBy { it.id }.take(max)
    }

    /**
     * Row 1717 (owner 2026-12-20): a list that names one of the page's artists: its author is one of them, or its title names one —
     * a one-word common name only together with a second one, unless it is the page's lead artist (the same rule as [footerItems]).
     */
    fun namesPageArtist(list: PlaylistItem, anchors: Anchors): Boolean =
        list.author?.let(anchors::matches) == true || anchors.namesIn(fold(list.title)).let { found ->
            found.any { !weak(it) || it in anchors.lead } || found.size >= 2
        }

    /**
     * An album page's «Más para escuchar»: only the releases of the album's own [albumArtists]. YouTube Music's «Releases for you»
     * shelf is new music picked for the account, not for this album, and was shown as if it were about it.
     */
    fun ownArtistReleases(releases: List<AlbumItem>, albumArtists: List<Artist>?): List<AlbumItem> {
        val anchors = anchorsOf(listOf(PageSong("", albumArtists.orEmpty())))
        return releases.filter { release -> release.artists.orEmpty().any(anchors::matches) }
    }

    /**
     * A YouTube Music list's author's other lists belong in its «Quizá te interese» only when the author is an artist of the list
     * (an artist's own list), like the artist's lists at the foot of a Spotify or Apple list (row 975). YouTube Music's own channel
     * or a listener's channel would bring lists about anything.
     */
    fun creatorIsListArtist(creatorId: String, songs: List<SongItem>): Boolean =
        songs.any { song -> song.artists.any { it.id == creatorId } }
}
