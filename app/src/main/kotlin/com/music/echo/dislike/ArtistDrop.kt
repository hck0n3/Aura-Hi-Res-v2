package iad1tya.echo.music.dislike

import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.utils.AccountPush
import iad1tya.echo.music.utils.AccountPushPolicy
import iad1tya.echo.music.utils.ArtistSyncPolicy
import iad1tya.echo.music.utils.toggleArtistFollow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
 * likes. The account gets the songs and albums one chunk at a time, one after another ([AccountPush.sendQueued]); a chunk that
 * cannot reach it (offline) stops the rest, which stay liked, so no more than one chunk ever waits for a retry. The
 * subscription goes through [toggleArtistFollow], the same tap as the artist page.
 *
 * Row 2010 (owner 2026-12-22): [apply] writes down what it is about to take BEFORE taking it, and [undo] gives it back, step by
 * step ([ArtistDropRecord.Step]), so [resume] can finish one that was cut short. [lock] covers the local steps, never the
 * network: an undo tapped while a drop is still being sent gives everything back at once and the drop stops.
 */
object ArtistDrop {
    private const val READ_CHUNK = 400
    private const val ACCOUNT_WAIT_STEP_MS = 500L
    private const val ACCOUNT_WAIT_STEPS = 60

    private val lock = Mutex()

    /** How many undos each artist has had: a drop that sees it change stops. */
    private val undos = ConcurrentHashMap<String, Int>()

    private fun nameMatch(artistId: String, artistName: String) = if (artistId.isBlank()) artistName else ""

    suspend fun likedSongCount(db: MusicDatabase, artistId: String, artistName: String): Int = withContext(Dispatchers.IO) {
        db.artistPageLibrarySongs(artistId, nameMatch(artistId, artistName)).first().size
    }

    /** With [store] what is taken is saved for [undo]; without it (a Novedades release, where the artist is not hidden) it is not. */
    suspend fun apply(
        db: MusicDatabase,
        artistId: String,
        artistName: String,
        store: () -> DislikeStore? = { null },
    ) = withContext(Dispatchers.IO) {
        val undosBefore = undos[artistId]
        val name = nameMatch(artistId, artistName)
        val (songs, albums) = lock.withLock {
            // An undo that got here first: there is nothing to take any more.
            if (store()?.snapshot()?.artists?.contains(artistId) == false) return@withContext
            val songs = db.artistPageLibrarySongs(artistId, name).first().filter { it.song.liked }
            val albums = db.savedAlbumsOfArtist(artistId, name)
            store()?.let { s ->
                val taking = ArtistDropRecord(
                    songs = songs.associate { it.id to it.song.likedDate },
                    albums = albums.associate { it.id to it.bookmarkedAt },
                    followed = db.isAnyArtistFollowed(ArtistSyncPolicy.aliasIds(artistId)).first(),
                    localOnly = !AccountPush.isSignedIn(),
                )
                s.editArtistDrop(artistId) { (it ?: ArtistDropRecord()) + taking }
            }
            songs to albums
        }
        // One local step and its account actions, recorded together; null once an undo was tapped.
        suspend fun step(take: suspend () -> List<Pair<AccountPushPolicy.Op, String>>): List<String>? = lock.withLock {
            if (undos[artistId] != undosBefore) null else AccountPush.queueInOrder(take())
        }
        var reached = true
        for (chunk in songs.chunked(AccountPush.BULK_CHUNK)) {
            if (!reached) break
            val keys = step {
                db.withTransaction { chunk.forEach { update(it.song.localToggleLike()) } }
                chunk.map { AccountPushPolicy.Op.SONG_UNLIKE to it.id }
            } ?: return@withContext
            reached = AccountPush.sendQueued(keys)
        }
        for (chunk in albums.chunked(AccountPush.BULK_CHUNK)) {
            if (!reached) break
            val keys = step {
                db.withTransaction { chunk.forEach { update(it.localToggleLike()) } }
                chunk.mapNotNull { a -> a.playlistId?.let { AccountPushPolicy.Op.PLAYLIST_UNSAVE to it } }
            } ?: return@withContext
            reached = AccountPush.sendQueued(keys)
        }
        if (artistId.isNotBlank()) {
            step {
                db.toggleArtistFollow(artistId, fallback = null, shownFollowed = true)
                emptyList()
            }
        }
    }

    /**
     * The artist is recommended again at once; then its likes and saved albums come back with their own dates, and the follow,
     * in Aura first and then on the account. An artist hidden without a record (the menus only hide) is just shown again.
     */
    suspend fun undo(store: DislikeStore, db: MusicDatabase, artistId: String) = withContext(Dispatchers.IO) {
        undos.merge(artistId, 1, Int::plus)
        store.startArtistUndo(artistId)
        giveBack(store, db, artistId)
        sendBack(store, db, artistId)
    }

    /**
     * At app start, and when the account queue empties after a failure: the undos a closed app or a lost connection cut short.
     * [signedIn]: the account is stored, maybe not loaded yet.
     */
    suspend fun resume(store: DislikeStore, db: MusicDatabase, signedIn: Boolean) = withContext(Dispatchers.IO) {
        val pending = store.artistDrops().filterValues { it.step != ArtistDropRecord.Step.TAKEN }.keys
        if (pending.isEmpty()) return@withContext
        pending.forEach { giveBack(store, db, it) }
        var waits = 0
        while (signedIn && !AccountPush.isSignedIn() && waits++ < ACCOUNT_WAIT_STEPS) delay(ACCOUNT_WAIT_STEP_MS)
        if (signedIn && !AccountPush.isSignedIn()) return@withContext
        pending.forEach { sendBack(store, db, it) }
    }

    /** Row 835: before the account is detached. What was asked for is finished in Aura; nothing of it goes to the next account. */
    suspend fun forgetAccount(store: DislikeStore, db: MusicDatabase) = withContext(Dispatchers.IO) {
        for (artistId in store.artistDrops().keys) {
            giveBack(store, db, artistId)
            lock.withLock {
                store.editArtistDrop(artistId) { r -> r?.takeIf { it.step != ArtistDropRecord.Step.SENDING }?.copy(owed = emptySet(), localOnly = true) }
            }
        }
    }

    /** Everything in the record, back in Aura. Each step is saved before it is done, so doing it twice changes nothing. */
    private suspend fun giveBack(store: DislikeStore, db: MusicDatabase, artistId: String) = lock.withLock {
        var record = store.artistDrops()[artistId] ?: return@withLock
        if (record.step == ArtistDropRecord.Step.UNDOING) {
            // Only what is really gone: a drop stopped half way (or offline) left the rest where it was.
            val wanted = record.restorable(store.snapshot())
            val songs = wanted.songs.keys.chunked(READ_CHUNK).flatMap { db.getSongsByIds(it) }.filter { !it.song.liked || it.id in record.owed }.map { it.id }.toSet()
            val albums = wanted.albums.keys.chunked(READ_CHUNK).flatMap { db.getAlbumEntitiesByIds(it) }.filter { it.bookmarkedAt == null || it.id in record.owed }.map { it.id }.toSet()
            record = wanted.copy(
                songs = wanted.songs.filterKeys { it in songs },
                albums = wanted.albums.filterKeys { it in albums },
                step = ArtistDropRecord.Step.RESTORING,
                owed = emptySet(),
            )
            store.editArtistDrop(artistId) { record }
        }
        if (record.step != ArtistDropRecord.Step.RESTORING) return@withLock
        for (ids in record.songs.keys.chunked(READ_CHUNK)) {
            val songs = db.getSongsByIds(ids).map { it.song }.filter { !it.liked }
            db.withTransaction { songs.forEach { update(it.copy(liked = true, likedDate = record.songs[it.id] ?: LocalDateTime.now())) } }
        }
        for (ids in record.albums.keys.chunked(READ_CHUNK)) {
            val albums = db.getAlbumEntitiesByIds(ids).filter { it.bookmarkedAt == null }
            db.withTransaction { albums.forEach { update(it.copy(bookmarkedAt = record.albums[it.id] ?: LocalDateTime.now())) } }
        }
        // The account may have been told to unlike them: until it lists them again, their absence there is not the user's doing.
        store.forgetLikedOnAccount(record.songs.keys)
        if (record.followed) db.toggleArtistFollow(artistId, fallback = null, shownFollowed = false)
        store.editArtistDrop(artistId) {
            if (record.localOnly) null else record.copy(followed = false, step = ArtistDropRecord.Step.SENDING)
        }
    }

    /**
     * What is left in the record, to the account a chunk at a time. A chunk leaves the record only once the account queue holds
     * it; one that does not get through (offline) stops the rest, which wait in the record for [resume].
     */
    private suspend fun sendBack(store: DislikeStore, db: MusicDatabase, artistId: String) {
        while (true) {
            // Something is waiting for the network already: its retry ([AccountPushWorker]) calls [resume] when it is through.
            if (AccountPush.hasFailedPending()) return
            val keys = lock.withLock {
                val record = store.artistDrops()[artistId]?.takeIf { it.step == ArtistDropRecord.Step.SENDING } ?: return
                val songIds = record.songs.keys.take(AccountPush.BULK_CHUNK)
                val albumIds = record.albums.keys.take(AccountPush.BULK_CHUNK - songIds.size)
                // As they are now: one the user took out again since then is not sent.
                val songs = db.getSongsByIds(songIds).filter { it.song.liked }.map { AccountPushPolicy.Op.SONG_LIKE to it.id }
                val albums = db.getAlbumEntitiesByIds(albumIds).filter { it.bookmarkedAt != null }
                    .mapNotNull { a -> a.playlistId?.let { AccountPushPolicy.Op.PLAYLIST_SAVE to it } }
                val queued = AccountPush.queueInOrder(songs + albums)
                val left = record.copy(songs = record.songs - songIds.toSet(), albums = record.albums - albumIds.toSet())
                store.editArtistDrop(artistId) { left.takeIf { it.songs.isNotEmpty() || it.albums.isNotEmpty() } }
                queued
            }
            if (!AccountPush.sendQueued(keys)) return
        }
    }
}
