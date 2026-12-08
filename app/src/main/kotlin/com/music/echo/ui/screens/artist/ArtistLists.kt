package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection

/**
 * Owner 2026-12-03, round 2: the lists of the artist page that are not YouTube Music's own — Spotify's «This Is» and «Se incluye en»
 * playlists, Apple's editorial playlists («Esenciales», «Set list»…) and an Apple release YouTube Music has no album for. Each is drawn
 * as a playlist tile whose id names where its songs come from ([Key]); a tap OPENS its song list (matched on YouTube Music) and never
 * starts playback. The Spotify «This Is» tile keeps its own id ([ArtistThisIs.ID_PREFIX]).
 */
object ArtistLists {

    const val ID_PREFIX = "aura_list~"

    enum class Kind(val tag: String) { SPOTIFY_PLAYLIST("sp"), APPLE_PLAYLIST("ap"), APPLE_RELEASE("ar"), SPOTIFY_RELEASE("sr"), DEEZER_RELEASE("dz") }

    /** Where a list's songs come from: [store] is the Apple store (`-` for Spotify), [id] the Spotify or Apple id. */
    data class Key(val kind: Kind, val store: String, val id: String) {
        /** `sp~-~37i9dQZF1DZ06evO4tYhX2`: only letters, digits, `.`, `-` and `~`, so it travels in a route as it is. */
        val value: String get() = "${kind.tag}~$store~$id"
    }

    private val SAFE = Regex("[A-Za-z0-9.\\-]+")

    fun parseKey(value: String?): Key? {
        val parts = value?.split('~') ?: return null
        if (parts.size != 3) return null
        val kind = Kind.entries.firstOrNull { it.tag == parts[0] } ?: return null
        val (store, id) = parts[1] to parts[2]
        if (!SAFE.matches(store) || !SAFE.matches(id)) return null
        return Key(kind, store, id)
    }

    fun spotifyKey(spotifyId: String): Key? = parseKey("${Kind.SPOTIFY_PLAYLIST.tag}~-~$spotifyId")

    /** Round 3: a Spotify release YouTube Music has no album for (the «Último lanzamiento» candidate built from its songs). */
    fun spotifyReleaseKey(spotifyAlbumId: String): Key? = parseKey("${Kind.SPOTIFY_RELEASE.tag}~-~$spotifyAlbumId")

    /** Owner 2026-12-08: a release only Deezer lists ([ArtistExtraSources.DEEZER_ID_PREFIX]), built from its songs as a Spotify one. */
    fun deezerReleaseKey(deezerAlbumId: String): Key? = parseKey("${Kind.DEEZER_RELEASE.tag}~-~$deezerAlbumId")

    /** An Apple list ([Kind.APPLE_PLAYLIST] or [Kind.APPLE_RELEASE]) of the [store] store; null for an id that is not route-safe. */
    fun appleKey(kind: Kind, store: String, appleId: String): Key? = parseKey("${kind.tag}~$store~$appleId")

    /** The list behind a tile of the artist page; null for every YouTube Music item. */
    fun keyOf(item: YTItem): Key? {
        if (item !is PlaylistItem) return null
        ArtistThisIs.spotifyIdOf(item)?.let { return spotifyKey(it) }
        return item.id.takeIf { it.startsWith(ID_PREFIX) }?.let { parseKey(it.removePrefix(ID_PREFIX)) }
    }

    fun isListTile(item: YTItem): Boolean = keyOf(item) != null

    fun tile(key: Key, title: String, author: String?, thumbnail: String?, subtitle: String? = null): PlaylistItem = PlaylistItem(
        id = ID_PREFIX + key.value,
        title = title,
        author = author?.let { Artist(name = it, id = null) },
        songCountText = subtitle,
        thumbnail = thumbnail,
        playEndpoint = null,
        shuffleEndpoint = null,
        radioEndpoint = null,
    )

    /** [sections] with [tiles] first in the artist's playlists shelf, in this order ([ArtistThisIs.withTile] for each). */
    fun withPlaylistTiles(sections: List<ArtistSection>, tiles: List<PlaylistItem>, artistName: String?, playlistsTitle: String) =
        tiles.asReversed().fold(sections) { acc, tile -> ArtistThisIs.withTile(acc, tile, artistName, playlistsTitle) }
}
