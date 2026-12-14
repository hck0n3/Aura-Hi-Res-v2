package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import java.text.Normalizer
import java.util.Locale

/**
 * Row 1205 (owner 2026-12-14): «En quisas te interese lo que está debajo de playlist álbumes ep canciones me salen recomendaciones
 * que nada que ver» and «Los álbumes tiene información genérica eso no me gusta». What the suggestion shelves at the foot of a page
 * may show: only what is tied to the page's own artists; nothing rather than something unrelated. Pure, tested on the JVM.
 */
object RelatedRelevance {
    /** A song of the page: its id and its credited artists ([Artist.id] may be null). */
    data class PageSong(val id: String, val artists: List<Artist>)

    /** What a page's foot needs of its songs, worked out once: the song to ask about ([seed], null: none) and its [anchors]. */
    class FooterPage(val seed: String?, val anchors: Anchors)

    /** The page's artists: their channel ids and their [nameKeys]. */
    class Anchors(val ids: Set<String>, val names: Set<String>) {
        /** An artist field: its id, its whole name or one of the names it credits («A feat. B»). */
        fun matches(artist: Artist): Boolean =
            artist.id?.let { it in ids } == true || RelatedRelevance.nameKeys(artist.name).any { it in names }

        /** The names [text] mentions: as whole words, or anywhere for a script written without spaces (Han, kana, Hangul, Thai). */
        fun mentionedNames(text: String): Set<String> {
            val folded = " " + RelatedRelevance.fold(text) + " "
            return names.filterTo(HashSet()) { name -> if (RelatedRelevance.unspaced(name)) folded.contains(name) else folded.contains(" $name ") }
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
    private val MARKS = Regex("\\p{Mn}+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    /** Where one credit line names several artists: «,», «&», «+», « x », «feat.», «ft.», «featuring». */
    private val CREDIT_SPLIT = Regex("\\s*(?:,|&|\\+|\\s[x×]\\s|\\b(?:feat|ft|featuring)\\b\\.?)\\s*", RegexOption.IGNORE_CASE)

    private val UNSPACED_SCRIPTS = setOf(
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.HANGUL,
        Character.UnicodeScript.THAI,
    )

    /** Accents off, lower case, every run of what is not a letter or a digit (any script) one space. */
    internal fun fold(raw: String): String =
        MARKS.replace(Normalizer.normalize(raw, Normalizer.Form.NFD), "").lowercase(Locale.ROOT).replace(NON_WORD, " ").trim()

    internal fun unspaced(key: String): Boolean = key.codePoints().anyMatch { Character.UnicodeScript.of(it) in UNSPACED_SCRIPTS }

    private fun latinOnly(key: String): Boolean = key.all { it.code <= 0x24F }

    internal fun weak(key: String): Boolean = ' ' !in key && key.length < WEAK_BELOW && !unspaced(key)

    /** The keys of one artist line: the whole line and each artist it credits; a placeholder («Various Artists») or a too-short name gives none. */
    internal fun nameKeys(raw: String): List<String> {
        if (ArtistPhotoByName.isPlaceholderName(raw)) return emptyList()
        val parts = raw.split(CREDIT_SPLIT).filter { it.isNotBlank() }
        val lines = if (parts.size > 1) listOf(raw) + parts else listOf(raw)
        return lines.asSequence()
            .filterNot { ArtistPhotoByName.isPlaceholderName(it) }
            .map { fold(it) }
            .filter { it.length >= if (latinOnly(it)) MIN_LATIN else MIN_OTHER }
            .distinct()
            .toList()
    }

    /** The artists credited on the page's [songs] («Various Artists» and the like are no artist). */
    fun anchorsOf(songs: List<PageSong>): Anchors {
        val ids = HashSet<String>()
        val names = HashSet<String>()
        for (song in songs) for (artist in song.artists) {
            artist.id?.takeIf(String::isNotBlank)?.let(ids::add)
            names.addAll(nameKeys(artist.name))
        }
        return Anchors(ids, names)
    }

    /** [seedOf] and [anchorsOf] at once (off the main thread: a long list costs a pass over all its artists). */
    fun footerPage(songs: List<PageSong>): FooterPage = FooterPage(seedOf(songs), anchorsOf(songs))

    /**
     * The song whose YouTube Music «related» stands for the page: the first song (in page order) of its most credited artist, so a
     * list of many artists is not described by whichever song happens to be first. Null: no song of the page can be asked about.
     */
    fun seedOf(songs: List<PageSong>): String? {
        val asked = songs.filter { VIDEO_ID.matches(it.id) }
        if (asked.isEmpty()) return null
        val credits = LinkedHashMap<String, Int>()
        for (song in asked) for (key in song.artists.mapNotNull(::artistKey).distinct()) credits[key] = (credits[key] ?: 0) + 1
        val top = credits.maxByOrNull { it.value }?.key ?: return asked.first().id
        return asked.first { song -> song.artists.any { artistKey(it) == top } }.id
    }

    private fun artistKey(artist: Artist): String? = artist.id?.takeIf(String::isNotBlank) ?: nameKeys(artist.name).firstOrNull()?.let { "name:$it" }

    /**
     * What a «related» answer ([related]: lists, albums, artists, songs) may show on a page with these [anchors]: the similar artists it
     * brings; albums and songs by the page's artists or by those similar artists; lists whose author is one of them, or whose title
     * names one of them — a one-word common name («Love», «Queen») only together with a second one. Generic lists («Éxitos de hoy»,
     * mixes of other genres) are dropped.
     */
    fun footerItems(related: List<YTItem>, anchors: Anchors, max: Int): List<YTItem> {
        val similar = related.filterIsInstance<ArtistItem>()
        val all = Anchors(
            ids = anchors.ids + similar.map { it.id },
            names = anchors.names + similar.flatMap { nameKeys(it.title) },
        )
        return related.filter { item ->
            when (item) {
                is ArtistItem -> true
                is AlbumItem -> item.artists.orEmpty().any(all::matches)
                is SongItem -> item.artists.any(all::matches)
                is PlaylistItem -> item.author?.let(all::matches) == true ||
                    all.mentionedNames(item.title).let { found -> found.any { !weak(it) } || found.size >= 2 }
                else -> false
            }
        }.distinctBy { it.id }.take(max)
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
