package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography

/**
 * Owner 2026-12-03 («Más de este artista» at the end of every album page, like Spotify): what that shelf shows, read from the album
 * artist's page. Pure: no network, no Android.
 */
object AlbumMoreFromArtist {
    /** Cards on the shelf: the count the album page's artist shelves already used (`take(12)`). */
    const val LIMIT = 12

    /**
     * The artist's own albums, EPs and singles of [sections], newest first (the page's order kept inside a year, a release with no
     * year last), the current album ([currentId], or the same title and year as [current]) left out, each release once
     * ([ArtistDiscography.dedupe], row 612), at most [limit]. A guest shelf ([isGuestSection]) and an album credited first to someone
     * else are not the artist's releases; YouTube's own album and single shelves carry no artists, so they are. Row 1039 (review): an
     * album [better] has a better edition for (Lauren Daigle's 8-clip bundle) is that edition — row 1262: with its own explicit mark
     * kept (row 486), as [AlbumEditions.withBetter] keeps it on the artist page.
     */
    fun releases(
        sections: List<ArtistSection>,
        artistId: String,
        currentId: String,
        current: AlbumItem?,
        isGuestSection: (String) -> Boolean,
        limit: Int = LIMIT,
        better: Map<String, AlbumItem> = emptyMap(),
    ): List<AlbumItem> {
        val currentTitle = current?.let { ArtistDiscography.fold(it.title) }
        val own = sections.asSequence()
            .filterNot { isGuestSection(it.title) }
            .flatMap { it.items.asSequence() }
            .filterIsInstance<AlbumItem>()
            .filter { album -> album.artists.isNullOrEmpty() || album.artists?.firstOrNull()?.id == artistId }
            .map { album -> better[album.browseId]?.let { it.copy(explicit = album.explicit || it.explicit) } ?: album }
            .filterNot { album ->
                album.id == currentId || album.browseId == currentId ||
                    (currentTitle != null && ArtistDiscography.fold(album.title) == currentTitle && album.year == current?.year)
            }
            .toList()
        return ArtistDiscography.dedupe(own).filterIsInstance<AlbumItem>()
            .withIndex()
            .sortedWith(compareByDescending<IndexedValue<AlbumItem>> { it.value.year ?: Int.MIN_VALUE }.thenBy { it.index })
            .map { it.value }
            .take(limit)
    }

    /**
     * The shelf whose «Ver todos» is the artist's discography: the first one of the artist page made only of albums (YouTube lists the
     * albums before the singles) that is not a guest shelf; null when the page has none. Its index is in [sections] as YouTube gave
     * them, NOT the artist page's reordered shelves, so it must never share that page's buffered-discography key.
     */
    fun discographySection(sections: List<ArtistSection>, isGuestSection: (String) -> Boolean): IndexedValue<ArtistSection>? =
        sections.withIndex().firstOrNull { (_, section) ->
            !isGuestSection(section.title) && section.items.isNotEmpty() && section.items.all { it is AlbumItem }
        }
}
