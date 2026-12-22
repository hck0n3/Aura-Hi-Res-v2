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
            songs to db.savedAlbumsOfArtist(artistId, name)
        }
        // Saved step by step, right before each is taken: what a cut short drop left in place is never in the record.
        suspend fun remember(taking: ArtistDropRecord) {
            val account = AccountPush.accountTag()
            store()?.editArtistDrop(artistId) { (it ?: ArtistDropRecord(account = account)) + taking.copy(account = account) }
        }
        // One local step and its account actions, recorded together; null once an undo was tapped.
        suspend fun step(take: suspend () -> List<Pair<AccountPushPolicy.Op, String>>): List<String>? = lock.withLock {
            if (undos[artistId] != undosBefore) null else AccountPush.queueInOrder(take())
        }
        var reached = true
        for (chunk in songs.chunked(AccountPush.BULK_CHUNK)) {
            if (!reached) break
            val keys = step {
                // As they are now: the batches before this one took their time.
                val now = db.getSongsByIds(chunk.map { it.id }).filter { it.song.liked }
                remember(ArtistDropRecord(songs = now.associate { it.id to it.song.likedDate }))
                db.withTransaction { now.forEach { update(it.song.localToggleLike()) } }
                now.map { AccountPushPolicy.Op.SONG_UNLIKE to it.id }
            } ?: return@withContext
            reached = AccountPush.sendQueued(keys)
        }
        for (chunk in albums.chunked(AccountPush.BULK_CHUNK)) {
            if (!reached) break
            val keys = step {
                val now = db.getAlbumEntitiesByIds(chunk.map { it.id }).filter { it.bookmarkedAt != null }
                remember(ArtistDropRecord(albums = now.associate { it.id to it.bookmarkedAt }))
                db.withTransaction { now.forEach { update(it.localToggleLike()) } }
                now.mapNotNull { a -> a.playlistId?.let { AccountPushPolicy.Op.PLAYLIST_UNSAVE to it } }
            } ?: return@withContext
            reached = AccountPush.sendQueued(keys)
        }
        if (artistId.isNotBlank()) {
            step {
                if (db.isAnyArtistFollowed(ArtistSyncPolicy.aliasIds(artistId)).first()) remember(ArtistDropRecord(followed = true))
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
        awaitAccount(store)
        giveBack(store, db, artistId)
        sendBack(store, db, artistId)
    }

    /**
     * At app start, and when the account queue empties after a failure: the undos a closed app or a lost connection cut short.
     */
    suspend fun resume(store: DislikeStore, db: MusicDatabase) = withContext(Dispatchers.IO) {
        val pending = store.artistDrops().filterValues { it.step != ArtistDropRecord.Step.TAKEN }.keys
        if (pending.isEmpty()) return@withContext
        if (!awaitAccount(store)) return@withContext
        pending.forEach { giveBack(store, db, it) }
        pending.forEach { sendBack(store, db, it) }
    }

    /**
     * The account decides what may be sent back to it, and right after the app opens its sign-in and its own id are still being
     * loaded, each on its own: wait until all that is stored is loaded. False when it did not get there in time.
     */
    private suspend fun awaitAccount(store: DislikeStore): Boolean {
        repeat(ACCOUNT_WAIT_STEPS) {
            if (ArtistDropRecord.accountLoaded(AccountPush.accountTag(), store.hasStoredSignIn(), store.hasStoredAccountId())) return true
            delay(ACCOUNT_WAIT_STEP_MS)
        }
        return false
    }

    /** Everything in the record, back in Aura. Each step is saved before it is done, so doing it twice changes nothing. */
    private suspend fun giveBack(store: DislikeStore, db: MusicDatabase, artistId: String) = lock.withLock {
        var record = store.artistDrops()[artistId] ?: return@withLock
        if (record.step == ArtistDropRecord.Step.UNDOING) {
            // Only what is really gone: a drop stopped half way (or offline) left the rest where it was.
            val wanted = record.restorable(store.snapshot())
            val owed = record.owed
            val songs = (wanted.songs.keys + owed).chunked(READ_CHUNK).flatMap { db.getSongsByIds(it) }
                .filter { if (it.song.liked) it.id in owed else it.id in wanted.songs }
                .associate { it.id to (wanted.songs[it.id] ?: it.song.likedDate) }
            val albums = (wanted.albums.keys + owed).chunked(READ_CHUNK).flatMap { db.getAlbumEntitiesByIds(it) }
                .filter { if (it.bookmarkedAt != null) it.id in owed else it.id in wanted.albums }
                .associate { it.id to (wanted.albums[it.id] ?: it.bookmarkedAt) }
            record = wanted.copy(songs = songs, albums = albums, step = ArtistDropRecord.Step.RESTORING, owed = emptySet())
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
        // Row 835: only what was taken from the account signed in now goes back to it; the rest, only in Aura.
        val toSend = record.sendableTo(AccountPush.accountTag())
        if (record.followed) db.toggleArtistFollow(artistId, fallback = null, shownFollowed = false, localOnly = !toSend.followed)
        store.editArtistDrop(artistId) { toSend.copy(followed = false, step = ArtistDropRecord.Step.SENDING).takeIf { !it.isEmpty } }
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
                val account = AccountPush.accountTag() ?: return
                if (!ArtistDropRecord.sameAccount(record.account, account)) {
                    // Another account for sure only once its own id is known (it is loaded apart from the sign-in); until then, wait.
                    if (account.substringAfter('|').isNotEmpty()) store.editArtistDrop(artistId) { null }
                    return
                }
                val songIds = record.songs.keys.take(AccountPush.BULK_CHUNK)
                val albumIds = record.albums.keys.take(AccountPush.BULK_CHUNK - songIds.size)
                // As they are now: one the user took out again since then is not sent.
                val songs = db.getSongsByIds(songIds).filter { it.song.liked }.map { AccountPushPolicy.Op.SONG_LIKE to it.id }
                val albums = db.getAlbumEntitiesByIds(albumIds).filter { it.bookmarkedAt != null }
                    .mapNotNull { a -> a.playlistId?.let { AccountPushPolicy.Op.PLAYLIST_SAVE to it } }
                val queued = AccountPush.queueInOrder(songs + albums)
                val left = record.copy(songs = record.songs - songIds.toSet(), albums = record.albums - albumIds.toSet())
                store.editArtistDrop(artistId) { left.takeIf { !it.isEmpty } }
                queued
            }
            if (!AccountPush.sendQueued(keys)) return
        }
    }
}
