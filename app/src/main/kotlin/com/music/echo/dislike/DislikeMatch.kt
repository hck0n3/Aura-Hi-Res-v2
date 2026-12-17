package iad1tya.echo.music.dislike

/**
 * The «No me gusta» check for one candidate song: the song itself, any of its artists or its album — the same three-way
 * check as `AutoRecoPlaylistWorker.isDisliked`. Pure, so every suggestion surface can share it and a test can pin it.
 */
object DislikeMatch {
    fun isDisliked(
        d: DislikeStore.Disliked,
        songId: String,
        artistIds: List<String?>,
        albumId: String?,
        title: String? = null,
        artist: String? = null,
    ): Boolean =
        d.songDisliked(songId, title, artist) ||
            artistIds.any { it != null && it in d.artists } ||
            (albumId != null && albumId in d.albums)

    /**
     * A stored song: its album is the album relation when there is one, else the song row's own `albumId` — most rows have no
     * `song_album_map` entry, so reading only the relation let a disliked album through.
     */
    fun isDisliked(d: DislikeStore.Disliked, song: iad1tya.echo.music.db.entities.Song): Boolean =
        isDisliked(d, song.id, song.artists.map { it.id }, song.album?.id ?: song.song.albumId, song.song.title, song.artists.firstOrNull()?.name)

    /**
     * Row 966: a Release Radar row (Novedades, the classic radar screen, Inicio's «Novedades de tus artistas»). «No recomendar»
     * on its card stores the album card's id, which is the row's `playId` (the album browseId), not the row's own `id`.
     */
    fun isDisliked(d: DislikeStore.Disliked, release: iad1tya.echo.music.db.entities.ReleaseRadarItem): Boolean =
        release.id in d.albums || release.playId in d.albums ||
            release.id in d.songs || release.playId in d.songs ||
            release.artistId in d.artists

    /**
     * Row 968: the same, and a row whose artist matched no subscribed artist by name (empty `artistId`) is matched to a hidden
     * artist by name ([dislikedArtistNames], lowercased).
     */
    fun isDisliked(
        d: DislikeStore.Disliked,
        release: iad1tya.echo.music.db.entities.ReleaseRadarItem,
        dislikedArtistNames: Set<String>,
    ): Boolean = isDisliked(d, release) ||
        (release.artistId.isBlank() && release.artist.trim().lowercase() in dislikedArtistNames)

    /**
     * One artist of a queued song is in «No recomendar»: by its id, or — when it came without one — by its name
     * ([dislikedArtistNames], lowercased), as [byDislikedArtist] does for a suggestion.
     */
    fun artistBlocked(artistIds: Set<String>, dislikedArtistNames: Set<String>, id: String?, name: String?): Boolean =
        if (!id.isNullOrBlank()) id in artistIds else name != null && name.trim().lowercase() in dislikedArtistNames

    /**
     * Owner 2026-12-17 (an artist with «No recomendar» never comes back «ni en cola ni en sugerencia»): a suggested YouTube item
     * by a hidden artist — the artist card itself, or a song or album with that artist among its artists. An artist without a
     * channel id is matched by name ([dislikedArtistNames], lowercased).
     */
    fun byDislikedArtist(
        d: DislikeStore.Disliked,
        item: com.music.innertube.models.YTItem,
        dislikedArtistNames: Set<String> = emptySet(),
    ): Boolean {
        if (d.artists.isEmpty()) return false
        fun hit(id: String?, name: String?): Boolean =
            if (id != null) id in d.artists else name != null && name.trim().lowercase() in dislikedArtistNames
        return when (item) {
            is com.music.innertube.models.ArtistItem -> hit(item.id, item.title)
            is com.music.innertube.models.SongItem -> item.artists.any { hit(it.id, it.name) }
            is com.music.innertube.models.AlbumItem -> item.artists.orEmpty().any { hit(it.id, it.name) }
            else -> false
        }
    }
}
