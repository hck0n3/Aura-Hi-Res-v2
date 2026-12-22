package iad1tya.echo.music.dislike

import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.utils.AccountPush
import iad1tya.echo.music.utils.AccountPushPolicy
import iad1tya.echo.music.utils.ArtistSyncPolicy
import iad1tya.echo.music.utils.toggleArtistFollow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * Owner 2026-12-08: «No recomendar» on a Novedades release also takes back every like of its artist — its liked songs (also
 * those where it is a guest), its saved albums — and the subscription, in Aura and on the YouTube Music account.
 *
 * The artist is matched by its id only (by name only when the card has no id): a different artist of the same name keeps its
 * likes. The account gets the songs and albums one chunk at a time, one after another ([AccountPush.sendInOrder]); a chunk that
 * cannot reach it (offline) stops the rest, which stay liked, so no more than one chunk ever waits for a retry. The
 * subscription goes through [toggleArtistFollow], the same tap as the artist page.
 *
 * Row 2010 (owner 2026-12-22): [remembering] writes down what is about to be taken BEFORE [apply] takes it, and [undo] gives it
 * back. One drop or undo at a time; an undo tapped while a drop is still going stops it at its next step.
 */
object ArtistDrop {
    private const val READ_CHUNK = 400

    private val lock = Mutex()
    private val undoing: MutableSet<String> = ConcurrentHashMap.newKeySet()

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
            if (!reached || artistId in undoing) break
            db.withTransaction { chunk.forEach { update(it.song.localToggleLike()) } }
            reached = AccountPush.sendInOrder(chunk.map { AccountPushPolicy.Op.SONG_UNLIKE to it.id })
        }
        for (chunk in albums.chunked(AccountPush.BULK_CHUNK)) {
            if (!reached || artistId in undoing) break
            db.withTransaction { chunk.forEach { update(it.localToggleLike()) } }
            reached = AccountPush.sendInOrder(chunk.mapNotNull { a -> a.playlistId?.let { AccountPushPolicy.Op.PLAYLIST_UNSAVE to it } })
        }
        if (artistId.isNotBlank() && artistId !in undoing) db.toggleArtistFollow(artistId, fallback = null, shownFollowed = true)
    }

    /** Runs [drop] (the [apply] of this artist) once what it will take is saved in [store] for [undo]. */
    suspend fun remembering(store: DislikeStore, db: MusicDatabase, artistId: String, artistName: String, drop: suspend () -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val name = nameMatch(artistId, artistName)
                store.rememberArtistDrop(
                    artistId,
                    ArtistDropRecord(
                        songs = db.artistPageLibrarySongs(artistId, name).first().associate { it.id to it.song.likedDate },
                        albums = db.savedAlbumsOfArtist(artistId, name).associate { it.id to it.bookmarkedAt },
                        followed = db.isAnyArtistFollowed(ArtistSyncPolicy.aliasIds(artistId)).first(),
                    ),
                )
                drop()
            }
        }

    /**
     * The artist is recommended again at once; then its likes and saved albums come back with their own dates, and the follow,
     * in Aura first and then on the account. An artist hidden without a record (the menus only hide) is just shown again.
     */
    suspend fun undo(store: DislikeStore, db: MusicDatabase, artistId: String) = withContext(Dispatchers.IO) {
        undoing += artistId
        try {
            store.undislikeArtist(artistId)
            lock.withLock {
                undoing -= artistId
                val record = store.artistDrop(artistId)?.restorable(store.snapshot()) ?: return@withLock
                val push = ArrayList<Pair<AccountPushPolicy.Op, String>>()
                for (ids in record.songs.keys.chunked(READ_CHUNK)) {
                    val songs = db.getSongsByIds(ids).map { it.song }.filter { !it.liked }
                    db.withTransaction {
                        songs.forEach { update(it.copy(liked = true, likedDate = record.songs[it.id] ?: LocalDateTime.now())) }
                    }
                    songs.mapTo(push) { AccountPushPolicy.Op.SONG_LIKE to it.id }
                }
                for (ids in record.albums.keys.chunked(READ_CHUNK)) {
                    val albums = db.getAlbumEntitiesByIds(ids).filter { it.bookmarkedAt == null }
                    db.withTransaction {
                        albums.forEach { update(it.copy(bookmarkedAt = record.albums[it.id] ?: LocalDateTime.now())) }
                    }
                    albums.mapNotNullTo(push) { a -> a.playlistId?.let { AccountPushPolicy.Op.PLAYLIST_SAVE to it } }
                }
                if (record.followed) db.toggleArtistFollow(artistId, fallback = null, shownFollowed = false)
                store.forgetArtistDrop(artistId)
                for (chunk in push.chunked(AccountPush.BULK_CHUNK)) AccountPush.sendInOrder(chunk)
            }
        } finally {
            undoing -= artistId
        }
    }
}
