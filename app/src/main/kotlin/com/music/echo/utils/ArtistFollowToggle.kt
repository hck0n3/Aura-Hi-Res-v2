package iad1tya.echo.music.utils

import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import com.music.innertube.YouTube
import iad1tya.echo.music.devicesync.FollowTaps
import iad1tya.echo.music.devicesync.LibrarySyncCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * The ONE follow/unfollow tap for an artist, shared by the artist page ([iad1tya.echo.music.viewmodels.ArtistViewModel])
 * and the artist menus, so they can never disagree about what the button means.
 *
 * "Subscribed" is read under EVERY spelling of the channel id ([ArtistSyncPolicy.aliasIds], the same set
 * `DatabaseDao.isAnyArtistFollowed` uses for the label). So:
 *  - subscribed under any spelling -> unfollow EVERY row that carries the follow (the button cannot get stuck on
 *    "Suscrito"), each through `ArtistEntity.toggleLike`, i.e. the live `subscribeChannel(id, false)` at the
 *    tap, the `unfollowedByUserAt` marker as the durable instruction, `confirmArtistUnsubscribed` once the
 *    account accepted it, and the `AccountPush` retry when it did not;
 *  - otherwise -> follow EVERY stored spelling too (row 716: one channel, one state — a re-follow that left an
 *    alias row with its unfollow marker let the next upload pass unsubscribe the account while Aura showed
 *    «Suscrito»), plus the row of this id built from [fallback] when it does not exist yet.
 *
 * Row 716: it SUSPENDS until the write is committed (the old `transaction {}` only queued it), and reads the
 * rows inside the same transaction, so a caller's one-tap-at-a-time guard really covers the write and a quick
 * second tap sees the first one. With [shownFollowed], the tap applies only if the stored state is still the one
 * the button showed. Returns whether it toggled. A database failure is logged (class only) and reads as "not
 * toggled", as the old fire-and-forget `transaction {}` swallowed it — callers launch this unsupervised.
 */
suspend fun MusicDatabase.toggleArtistFollow(
    artistId: String,
    fallback: ArtistEntity?,
    shownFollowed: Boolean? = null,
    /** Row 2010: change it in Aura without telling the account. */
    localOnly: Boolean = false,
): Boolean {
    val db = this
    var toggled = false
    try {
        // Row 2102: the link the button reads too, so what it shows and what this tap finds are the same rows.
        fallback?.channelId?.let { ArtistSyncPolicy.knownChannel(artistId, it) }?.let { setArtistChannelIdIfMissing(artistId, it) }
        db.withTransaction {
            val rows = artistEntitiesByIdsInTransaction(ArtistSyncPolicy.aliasIds(artistId))
                // Row 2102: and the rows stored under the channel this artist's button subscribes, or under its page id.
                .plus(artistRowsOfChannelInTransaction(channelIds(artistId, fallback?.channelId))).distinctBy { it.id }
            val plan = ArtistSyncPolicy.followTapPlan(rows, artistId, shownFollowed, hasFallback = fallback != null)
            if (plan == null) {
                // Row 716: a tap dropped because the stored state is no longer what the button showed still reaches
                // app.log (no names or ids, regla 4).
                Timber.i("ARTIST_FOLLOW_TAP intent=%s outcome=ignored", if (shownFollowed == true) "unfollow" else "follow")
                return@withTransaction
            }
            plan.toggle.forEach { update(if (localOnly) it.localToggleLike() else it.toggleLike(db::confirmArtistUnsubscribed)) }
            if (plan.insertFallback && fallback != null) {
                insert(if (localOnly) fallback.localToggleLike() else fallback.toggleLike(db::confirmArtistUnsubscribed))
            }
            toggled = true
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w("ARTIST_FOLLOW_TAP failed: %s", e.javaClass.simpleName)
        return false
    }
    if (toggled) CoroutineScope(Dispatchers.IO).launch { tellDevices(db, artistId, fallback) }
    return toggled
}

private val telling = Mutex()

/** Row 2315: what the tap left goes to the user's other devices, under the channel the button subscribes. */
private suspend fun tellDevices(db: MusicDatabase, artistId: String, fallback: ArtistEntity?) {
    try {
        val stored = db.artistRowsOfChannelInTransaction(ArtistSyncPolicy.aliasIds(artistId))
        val channel = (listOfNotNull(fallback?.channelId) + stored.mapNotNull { it.channelId })
            .firstNotNullOfOrNull { ArtistSyncPolicy.knownChannel(artistId, it) }?.let(ArtistSyncPolicy::channelKey)
            ?: YouTube.getChannelId(ArtistSyncPolicy.channelKey(artistId))
        if (!channel.startsWith("UC")) return
        telling.withLock {
            // As it is now, not as this tap left it: another tap may have come while the channel was asked.
            db.setArtistChannelIdIfMissing(artistId, channel)
            val followed = db.isAnyArtistFollowed(channelIds(artistId, channel)).first()
            val row = fallback ?: stored.firstOrNull()
            FollowTaps.here?.tapped(
                channel,
                if (followed) LibrarySyncCore.FollowMeta(row?.name.orEmpty().ifBlank { return }, row?.thumbnailUrl.orEmpty()) else null,
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w("ARTIST_FOLLOW_TAP not told to devices: %s", e.javaClass.simpleName)
    }
}

/** Every id [artistId]'s subscription can be stored under: both spellings of the page id and of its [channelId] when known. */
private fun channelIds(artistId: String, channelId: String?): List<String> =
    (ArtistSyncPolicy.aliasIds(artistId) + channelId?.takeIf { it.isNotBlank() }?.let(ArtistSyncPolicy::aliasIds).orEmpty()).distinct()
