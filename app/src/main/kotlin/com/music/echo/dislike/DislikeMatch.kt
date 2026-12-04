package iad1tya.echo.music.dislike

/**
 * The «No me gusta» check for one candidate song: the song itself, any of its artists or its album — the same three-way
 * check as `AutoRecoPlaylistWorker.isDisliked`. Pure, so every suggestion surface can share it and a test can pin it.
 */
object DislikeMatch {
    fun isDisliked(d: DislikeStore.Disliked, songId: String, artistIds: List<String?>, albumId: String?): Boolean =
        songId in d.songs ||
            artistIds.any { it != null && it in d.artists } ||
            (albumId != null && albumId in d.albums)

    /**
     * A stored song: its album is the album relation when there is one, else the song row's own `albumId` — most rows have no
     * `song_album_map` entry, so reading only the relation let a disliked album through.
     */
    fun isDisliked(d: DislikeStore.Disliked, song: iad1tya.echo.music.db.entities.Song): Boolean =
        isDisliked(d, song.id, song.artists.map { it.id }, song.album?.id ?: song.song.albumId)
}
