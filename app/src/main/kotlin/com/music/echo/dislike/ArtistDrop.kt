package iad1tya.echo.music.dislike

import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.utils.AccountPush
import iad1tya.echo.music.utils.AccountPushPolicy
import iad1tya.echo.music.utils.toggleArtistFollow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Owner 2026-12-08: «No recomendar» on a Novedades release also takes back every like of its artist — its liked songs (also
 * those where it is a guest), its saved albums — and the subscription, in Aura and on the YouTube Music account.
 *
 * The artist is matched by its id only (by name only when the card has no id): a different artist of the same name keeps its
 * likes. The account gets the songs and albums one chunk at a time, one after another ([AccountPush.sendInOrder]); a chunk that
 * cannot reach it (offline) stops the rest, which stay liked, so no more than one chunk ever waits for a retry. The
 * subscription goes through [toggleArtistFollow], the same tap as the artist page.
 */
object ArtistDrop {
    private fun nameMatch(artistId: String, artistName: String) = if (artistId.isBlank()) artistName else ""

    suspend fun likedSongCount(db: MusicDatabase, artistId: String, artistName: String): Int = withContext(Dispatchers.IO) {
        db.artistPageLibrarySongs(artistId, nameMatch(artistId, artistName)).first().size
    }

    suspend fun apply(db: MusicDatabase, artistId: String, artistName: String) = withContext(Dispatchers.IO) {
        val name = nameMatch(artistId, artistName)
        val songs = db.artistPageLibrarySongs(artistId, name).first().filter { it.song.liked }
        val albums = db.savedAlbumsOfArtist(artistId, name)
        var reached = true
        for (chunk in songs.chunked(AccountPush.BULK_CHUNK)) {
            if (!reached) break
            db.withTransaction { chunk.forEach { update(it.song.localToggleLike()) } }
            reached = AccountPush.sendInOrder(chunk.map { AccountPushPolicy.Op.SONG_UNLIKE to it.id })
        }
        for (chunk in albums.chunked(AccountPush.BULK_CHUNK)) {
            if (!reached) break
            db.withTransaction { chunk.forEach { update(it.localToggleLike()) } }
            reached = AccountPush.sendInOrder(chunk.mapNotNull { a -> a.playlistId?.let { AccountPushPolicy.Op.PLAYLIST_UNSAVE to it } })
        }
        if (artistId.isNotBlank()) db.toggleArtistFollow(artistId, fallback = null, shownFollowed = true)
    }
}
