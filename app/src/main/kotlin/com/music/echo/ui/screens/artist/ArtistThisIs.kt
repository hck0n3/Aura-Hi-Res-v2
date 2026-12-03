package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.spotify.models.SpotifyPlaylist
import iad1tya.echo.music.spotify.models.SpotifyPlaylistOwner
import iad1tya.echo.music.ui.newui.appleArtistSectionRank
import iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle

/**
 * Owner 2026-12-03: «donde dice el nombre del artista y "hizo estas playlists", agrega una playlist: la que crea Spotify de cada artista,
 * "This Is" + el nombre del artista». Round 2: found on the artist's Spotify page, with or without a Spotify login
 * ([iad1tya.echo.music.spotify.SpotifyArtistInfo]). The playlist is drawn as one more tile of the artist's playlists shelf; its id carries
 * [ID_PREFIX] so a tap opens its list here ([ArtistLists], songs matched on YouTube Music like the Spotify import, no autoplay) instead of
 * as a YouTube Music playlist.
 */
object ArtistThisIs {

    const val ID_PREFIX = "spotify_this_is:"

    /** Songs read and matched per opening: a «This Is» list has ~50, and every one costs a YouTube Music search. */
    const val MAX_TRACKS = 50

    private fun ownedBySpotify(owner: SpotifyPlaylistOwner?): Boolean =
        owner != null &&
            (owner.id.equals("spotify", ignoreCase = true) || owner.uri.equals("spotify:user:spotify", ignoreCase = true) ||
                owner.displayName.equals("Spotify", ignoreCase = true))

    /** The playlist named exactly «This Is [artistName]» (accents and case aside) that Spotify itself made; never a user's copy. */
    fun pick(playlists: List<SpotifyPlaylist>, artistName: String): SpotifyPlaylist? {
        if (artistName.isBlank()) return null
        val wanted = ArtistDiscography.fold("This Is $artistName")
        return playlists.firstOrNull { it.id.isNotBlank() && ArtistDiscography.fold(it.name) == wanted && ownedBySpotify(it.owner) }
    }

    fun tileOf(playlist: SpotifyPlaylist): PlaylistItem = PlaylistItem(
        id = ID_PREFIX + playlist.id,
        title = playlist.name,
        author = Artist(name = "Spotify", id = null),
        songCountText = null,
        thumbnail = playlist.images.filter { it.url.isNotBlank() }.maxByOrNull { it.width ?: 0 }?.url,
        playEndpoint = null,
        shuffleEndpoint = null,
        radioEndpoint = null,
    )

    /** The Spotify id behind a «This Is» tile; null for every other item. */
    fun spotifyIdOf(item: YTItem): String? =
        (item as? PlaylistItem)?.id?.takeIf { it.startsWith(ID_PREFIX) }?.removePrefix(ID_PREFIX)?.takeIf { it.isNotBlank() }

    /**
     * [sections] with [tile] first in the artist's own playlists shelf: the playlists shelf that names the artist, else the one titled as
     * playlists (never a guest shelf). Without one, a new [playlistsTitle] shelf holds it alone.
     */
    fun withTile(sections: List<ArtistSection>, tile: PlaylistItem?, artistName: String?, playlistsTitle: String): List<ArtistSection> {
        if (tile == null) return sections
        val name = artistName?.let(ArtistDiscography::fold).orEmpty()
        fun isPlaylists(section: ArtistSection) =
            section.items.isNotEmpty() && section.items.all { it is PlaylistItem } && !isArtistGuestSectionTitle(section.title)
        val named = if (name.isEmpty()) -1 else sections.indexOfFirst { isPlaylists(it) && ArtistDiscography.fold(it.title).contains(name) }
        val at = if (named >= 0) named else sections.indexOfFirst { isPlaylists(it) && appleArtistSectionRank(it.title) == 6 }
        if (at < 0) return sections + ArtistSection(title = playlistsTitle, items = listOf(tile), moreEndpoint = null)
        val target = sections[at]
        if (target.items.any { it.id == tile.id }) return sections
        return sections.toMutableList().apply { this[at] = target.copy(items = listOf(tile) + target.items) }
    }
}
