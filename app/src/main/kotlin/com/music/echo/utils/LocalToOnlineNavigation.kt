package iad1tya.echo.music.utils

import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.cloud.CloudStreamingLink
import iad1tya.echo.music.models.MediaMetadata

/** True when [id] is missing or a synthetic local browse id that cannot open an online page. */
fun needsOnlineBrowseResolution(id: String?): Boolean =
    id.isNullOrBlank() || id.startsWith("LOCAL_")

/**
 * Resolve a YouTube Music artist browse id from a display name (e.g. local library artist).
 * Returns the first [ArtistItem.id], or null if search fails / is empty.
 *
 * Owner 2026-12-22 («ir al artista» from the cloud): with the library's own [localId] (a file of the cloud or the phone), only an
 * artist of that very name, and with none (or no network) the library's page of that artist, never someone else's nor a search.
 */
suspend fun resolveOnlineArtistBrowseId(artistName: String, localId: String? = null): String? {
    if (!localId.isNullOrBlank()) return CloudStreamingLink.artistId(artistName) ?: localId
    val query = artistName.trim()
    if (query.isEmpty()) return null
    val result = YouTube.search(query, YouTube.SearchFilter.FILTER_ARTIST).getOrNull() ?: return null
    return result.items.filterIsInstance<ArtistItem>().firstOrNull()?.id
}

/**
 * Resolve a YouTube Music album browse id from a search query (typically "album artist").
 * Returns the first [AlbumItem]'s browse/id, or null if search fails / is empty.
 *
 * Row 2320: for the [cloudAlbum] of a cloud song, only the album of that very name by one of its [artists], and with none (or no
 * network) the library's page of that album, never someone else's nor a search.
 */
suspend fun resolveOnlineAlbumBrowseId(query: String, cloudAlbum: MediaMetadata.Album? = null, artists: List<String> = emptyList()): String? {
    if (cloudAlbum != null && cloudAlbum.id.isNotBlank()) return CloudStreamingLink.albumId(cloudAlbum.title, artists) ?: cloudAlbum.id
    val q = query.trim()
    if (q.isEmpty()) return null
    val result = YouTube.search(q, YouTube.SearchFilter.FILTER_ALBUM).getOrNull() ?: return null
    val album = result.items.filterIsInstance<AlbumItem>().firstOrNull() ?: return null
    return album.browseId.ifBlank { album.id }.takeIf { it.isNotBlank() }
}
