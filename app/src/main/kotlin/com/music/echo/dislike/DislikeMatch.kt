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
}
