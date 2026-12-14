package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.spotifyimport.ArtistNameMatching

/**
 * Row 1205 (owner 2026-12-14): «En quisas te interese lo que está debajo de playlist álbumes ep canciones me salen recomendaciones
 * que nada que ver» and «Los álbumes tiene información genérica eso no me gusta». What the suggestion shelves at the foot of a page
 * may show: only what is tied to the page's own artists; nothing rather than something unrelated. Pure, tested on the JVM.
 */
object RelatedRelevance {
    /** A song of the page: its id and its credited artists ([Artist.id] may be null). */
    data class PageSong(val id: String, val artists: List<Artist>)

    /** The page's artists: their channel ids and their [ArtistNameMatching.normalize]d names. */
    class Anchors(val ids: Set<String>, val names: Set<String>) {
        fun matches(artist: Artist): Boolean =
            artist.id?.let { it in ids } == true || RelatedRelevance.nameKey(artist.name)?.let { it in names } == true

        /** [text] names one of the page's artists as whole words («This Is Bad Bunny» names «Bad Bunny»; «Reggaeton Hits» none). */
        fun mentionedIn(text: String): Boolean {
            val folded = " " + ArtistNameMatching.normalize(text) + " "
            return names.any { folded.contains(" $it ") }
        }
    }

    /** A name this short never ties anything to the page («VA», «X» would match everything). */
    private const val MIN_NAME = 3

    /** A YouTube video id: a song of this device (local file) has none to ask about. */
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")

    private fun nameKey(raw: String): String? =
        raw.takeUnless { ArtistPhotoByName.isPlaceholderName(it) }
            ?.let(ArtistNameMatching::normalize)
            ?.takeIf { it.length >= MIN_NAME }

    /** The artists credited on the page's [songs] («Various Artists» and the like are no artist). */
    fun anchorsOf(songs: List<PageSong>): Anchors {
        val artists = songs.asSequence().flatMap { it.artists.asSequence() }
        return Anchors(
            ids = artists.mapNotNull { it.id?.takeIf(String::isNotBlank) }.toHashSet(),
            names = artists.mapNotNull { nameKey(it.name) }.toHashSet(),
        )
    }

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

    private fun artistKey(artist: Artist): String? = artist.id?.takeIf(String::isNotBlank) ?: nameKey(artist.name)?.let { "name:$it" }

    /**
     * What a song's «related» page ([related]: its playlists, albums and artists) may show at the foot of a page with these
     * [anchors]: the similar artists YouTube Music gives for it; albums by the page's artists or by those similar artists; playlists
     * only when their title or author names one of them. Generic lists («Éxitos de hoy», mixes of other genres) are dropped.
     */
    fun footerItems(related: List<YTItem>, anchors: Anchors, max: Int): List<YTItem> {
        val similar = related.filterIsInstance<ArtistItem>()
        val all = Anchors(
            ids = anchors.ids + similar.map { it.id },
            names = anchors.names + similar.mapNotNull { nameKey(it.title) },
        )
        return related.filter { item ->
            when (item) {
                is ArtistItem -> true
                is AlbumItem -> item.artists.orEmpty().any(all::matches)
                is PlaylistItem -> all.mentionedIn(item.title) || item.author?.let(all::matches) == true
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
