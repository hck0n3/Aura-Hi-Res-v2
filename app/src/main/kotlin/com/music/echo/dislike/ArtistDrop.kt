package iad1tya.echo.music.dislike

import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.utils.toggleArtistFollow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Owner 2026-12-08: «No recomendar» on a Novedades release also takes back every like of its artist — its liked songs (also
 * those where it is a guest), its saved albums — and the subscription, in Aura and on the YouTube Music account. Each one goes
 * through the same path as the user's own tap (song and album `toggleLike`, [toggleArtistFollow]), so it reaches the account
 * and is retried the same way.
 */
object ArtistDrop {
    suspend fun likedSongCount(db: MusicDatabase, artistId: String, artistName: String): Int = withContext(Dispatchers.IO) {
        db.artistPageLibrarySongs(artistId, artistName).first().size
    }

    suspend fun apply(db: MusicDatabase, artistId: String, artistName: String) = withContext(Dispatchers.IO) {
        val songs = db.artistPageLibrarySongs(artistId, artistName).first()
        val albums = db.savedAlbumsOfArtist(artistId, artistName)
        db.withTransaction {
            songs.forEach { if (it.song.liked) update(it.song.toggleLike()) }
            albums.forEach { update(it.toggleLike()) }
        }
        db.toggleArtistFollow(artistId, fallback = null, shownFollowed = true)
    }
}
