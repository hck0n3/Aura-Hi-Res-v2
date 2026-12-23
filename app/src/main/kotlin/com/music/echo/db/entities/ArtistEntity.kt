

package iad1tya.echo.music.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.music.innertube.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.apache.commons.lang3.RandomStringUtils
import java.time.LocalDateTime

@Immutable
@Entity(tableName = "artist")
data class ArtistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    val channelId: String? = null,
    val lastUpdateTime: LocalDateTime = LocalDateTime.now(),
    val bookmarkedAt: LocalDateTime? = null,
    @ColumnInfo(name = "isLocal", defaultValue = false.toString())
    val isLocal: Boolean = false,
    /**
     * The ONLY column that means "the user follows / is subscribed to this artist". Set ONLY when the
     * user deliberately followed this artist — they tapped "Seguir", or the artist came from a source
     * that represents their real follows (the onboarding picker, the followed-artists list of a
     * migrated Spotify/Tidal/Deezer account, or an actual YouTube channel subscription read back from
     * their account via `DatabaseDao.markArtistsSubscribedOnYtm`).
     *
     * Every follow/subscription display (follow buttons, badges, "tus artistas", release radar, home
     * shelves) and every account write MUST key off this column — never off [bookmarkedAt]. A removed
     * bulk statement (`DatabaseDao.followArtistsWithContent`) used to stamp [bookmarkedAt] on every
     * artist with any content in the library, and the UI read that as "Suscrito": playing or liking a
     * song auto-subscribed the artist everywhere (owner report, 0.6.231). [bookmarkedAt] is now a
     * legacy/library flag only.
     */
    val followedByUserAt: LocalDateTime? = null,
    /**
     * Last time this artist's subscription state was successfully reconciled with the YouTube account.
     * Non-null means "YouTube currently has a subscription for this artist" (either we subscribed it,
     * or we read it back from the account's subscription list).
     */
    val ytmSyncedAt: LocalDateTime? = null,
    /**
     * POSITIVE evidence that the user removed a follow they had actually made: they tapped "Dejar de
     * seguir" on an artist whose [followedByUserAt] was set. This is the ONLY thing that can ever
     * authorise removing a subscription from the real YouTube account.
     *
     * It exists because the old two-column machine inferred the unsubscribe from an ABSENCE
     * (`followedByUserAt == null && ytmSyncedAt != null`), and absence is exactly what a logout, a
     * "borrar contenido sincronizado", a restore from an old backup, a half-finished migration or a
     * partially-written down-sync all produce. A local clear must never be readable as "the user
     * unsubscribed from all of these": that is irreversible for the customer and invisible until they
     * open YouTube. Anything that merely LOSES local state leaves this column null, and a null here
     * means the reconciler does nothing upstream, in either direction.
     *
     * The full state machine (see [iad1tya.echo.music.utils.ArtistSyncPolicy], which is what both the
     * DAO queries and the uploader implement):
     *  - followedByUserAt != null, ytmSyncedAt == null                             -> pending SUBSCRIBE
     *  - unfollowedByUserAt != null, followedByUserAt == null, ytmSyncedAt != null -> pending UNSUBSCRIBE
     *  - followedByUserAt == null, unfollowedByUserAt == null                      -> incidental, NEVER touched
     *  - followedByUserAt != null, ytmSyncedAt != null                             -> in sync, nothing to do
     */
    val unfollowedByUserAt: LocalDateTime? = null,
    /**
     * Row 798 (owner decision H15, 2026-11-24): YouTube CONFIRMED the unsubscribe asked for by the unfollow in
     * [unfollowedByUserAt]. Holds that unfollow's own timestamp, so it only counts while it equals (or is newer
     * than) the marker — a later unfollow tap is unconfirmed until its own call succeeds. Written ONLY after a
     * successful unsubscribe call (`DatabaseDao.confirmArtistUnsubscribed`, from the live tap and from the upload
     * pass, keyed on the marker that call delivered); a failed call leaves it null, and the marker keeps being the
     * retry.
     *
     * Without it a confirmed unsubscribe and a failed one looked the same (marker kept, `ytmSyncedAt` null,
     * row 150(d)), so when the user re-subscribed on YouTube itself within 30 days the read-back re-armed the
     * marker and the upload pass undid his subscription (row 716). A confirmed one is never retried; see
     * [iad1tya.echo.music.utils.ArtistSyncPolicy.isConfirmedUnfollow].
     */
    val unfollowConfirmedAt: LocalDateTime? = null,
) {
    val isYouTubeArtist: Boolean
        get() = id.startsWith("UC") || id.startsWith("FEmusic_library_privately_owned_artist")

    val isPrivatelyOwnedArtist: Boolean
        get() = id.startsWith("FEmusic_library_privately_owned_artist")

    /**
     * Toggle a DELIBERATE follow locally, without touching the network.
     *
     * Unfollowing stamps [unfollowedByUserAt] — the positive record of the intent — for every artist
     * that could possibly correspond to a real YouTube channel (i.e. everything except [isLocal]).
     *
     * ### Why this is NOT gated on `followedByUserAt != null`
     * It used to be, and that was a shipped regression. `MIGRATION_39_40` adds all three markers as
     * NULL and deliberately does not backfill, so for the whole window between updating and the first
     * artist down-sync EVERY row reads (null, null, null) — including artists the user really is
     * subscribed to on YouTube. Gating the stamp on `followedByUserAt` meant that, in exactly that
     * window, tapping "dejar de seguir" recorded NOTHING: no marker, therefore no queue entry,
     * therefore no retry, and (with the matching guard that used to sit in [toggleLike]) not even the
     * live call. The unfollow evaporated, and the next down-sync re-bookmarked the artist and stamped
     * it as an in-sync follow — the user unfollowed and Aura silently re-followed.
     *
     * ### Why stamping it more widely is still safe
     * The marker on its own authorises nothing. `DatabaseDao.artistsPendingUnsubscribe` and
     * [iad1tya.echo.music.utils.ArtistSyncPolicy.refuseUnsubscribe] BOTH additionally require
     * `ytmSyncedAt IS NOT NULL` — a claim that the currently attached account really holds this
     * subscription, written only by the subscription read-back. On an artist the account is not
     * subscribed to, this marker is inert forever. And it is written ONLY from here, i.e. only by a
     * user tapping the follow button: no importer, no migration, no wipe and no down-sync can produce
     * it, which is the property the whole unsubscribe path is built on.
     */
    fun localToggleLike() = if (followedByUserAt != null) {
        copy(
            bookmarkedAt = null,
            followedByUserAt = null,
            unfollowedByUserAt = if (isLocal) unfollowedByUserAt else LocalDateTime.now(),
            // Row 798: a new unfollow is unconfirmed until its own call succeeds.
            unfollowConfirmedAt = if (isLocal) unfollowConfirmedAt else null,
        )
    } else {
        // Re-following cancels any queued unsubscribe: the newest deliberate action wins.
        //
        // `ytmSyncedAt` is dropped along with it, which is what makes a lost race REPAIRABLE. Calls now
        // go out in tap order ([toggleLike], row 711), but before that a fast unfollow/re-follow could
        // land `subscribeChannel(false)` AFTER `subscribeChannel(true)`: YouTube ends up unsubscribed
        // while the row says followed. Keeping `ytmSyncedAt` would leave that row reading "in sync" —
        // `maySubscribe` false, `mayUnsubscribe` false — so nothing would ever notice, let alone fix
        // it, and the user's follow would simply never exist on their account. Clearing it makes the
        // row a pending SUBSCRIBE instead: if YouTube really did lose the subscription the uploader
        // restores it, and if it did not, the subscription read-back stamps `ytmSyncedAt` straight
        // back and the row costs one comparison. Self-healing in both directions.
        LocalDateTime.now().let {
            copy(bookmarkedAt = it, followedByUserAt = it, ytmSyncedAt = null, unfollowedByUserAt = null, unfollowConfirmedAt = null)
        }
    }

    /**
     * Toggle the follow AND tell YouTube about it right now.
     *
     * ### This call is UNCONDITIONAL, and must stay that way
     * The owner's standing requirement: *"mientras estés con la sesión iniciada, si yo me suscribo, me
     * desuscribo, o doy like o quito like, eso se tiene que sincronizar con mi cuenta de YouTube"*.
     * Every caller of this function is a user tapping the follow button on a screen or menu (see the
     * call sites in ui/menu and ui/screens) — never an importer, never a migration, never a wipe. A
     * tap is unambiguous intent, expressed against the account that is signed in AT THAT MOMENT, so
     * there is nothing here to second-guess.
     *
     * A version of this method briefly carried a guard that skipped the call when the row had no local
     * follow markers. It was wrong twice over: post-`MIGRATION_39_40` every row has no markers, so it
     * silenced the unfollow of genuinely-subscribed artists; and the risk it was aimed at (a LOCAL
     * state change being read as "unsubscribe me") belongs to the bulk reconciler, which infers intent
     * from stored rows, not to a live tap. The bulk side keeps its three-layer guard
     * ([iad1tya.echo.music.utils.ArtistSyncPolicy], the DAO predicates, and the in-Kotlin re-check);
     * this side just does what the user asked.
     *
     * ### Why the write-back parameter is REQUIRED and not defaulted
     * The call used to be fire-and-forget, and that left an unfollow it had already DELIVERED sitting
     * on the row as a queued instruction forever — see
     * [iad1tya.echo.music.utils.ArtistSyncPolicy.liveCallHonouredTheUnfollow] for how that ended up
     * reversing a subscription the user made on YouTube itself. A default value would let the next
     * call site re-introduce the bug by saying nothing at all, so the compiler asks instead. Pass
     * `database::confirmArtistUnsubscribed`.
     *
     * @param onLiveUnsubscribeConfirmed invoked with `(artistId, unfollowedByUserAt)` ONLY after
     *   YouTube has accepted an unsubscribe, so the honoured intent can be retired. Never called for
     *   a follow, and never called when the call failed — a failure must leave the marker in place,
     *   because it is the retry.
     */
    fun toggleLike(
        onLiveUnsubscribeConfirmed: suspend (artistId: String, unfollowedAt: LocalDateTime) -> Unit,
    ) = localToggleLike().also { toggled ->
        CoroutineScope(Dispatchers.IO).launch {
            if (followedByUserAt == null) iad1tya.echo.music.utils.AccountPush.onUserFollowedArtist(id)
        }
        // Single source of truth for "does this tap reach the account?" — see the doc there. A
        // local-only artist has no YouTube channel behind it; everything else does.
        if (!iad1tya.echo.music.utils.ArtistSyncPolicy.mustCallAccountLive(this)) return@also
        // `followedByUserAt` here is still the value BEFORE the toggle: null means the user just
        // followed (subscribe = true), non-null means they just unfollowed (subscribe = false).
        // It is the ONLY valid discriminator — `bookmarkedAt` used to be stamped wholesale by a
        // removed bulk statement, which made this call fire in the wrong direction for artists the
        // user had never deliberately followed.
        val subscribing = followedByUserAt == null
        // Row 711: submitted HERE, synchronously, so two opposite taps reach the queue in tap order and
        // the account ends with the last one (an unordered pair could leave it subscribed after an
        // unfollow). `toggled` is the row we are about to persist, so its `unfollowedByUserAt` is the
        // exact timestamp the write-back must not overshoot.
        val queued = accountCalls.submit(
            iad1tya.echo.music.utils.ArtistSyncPolicy.accountCallKey(id, channelId),
            AccountCall(this, subscribing, toggled.unfollowedByUserAt, onLiveUnsubscribeConfirmed),
        )
        // Row 716: every tap reaches app.log, even one the queue coalesces away (no names or ids, regla 4).
        timber.log.Timber.i("ARTIST_FOLLOW_TAP intent=%s queued=%d", if (subscribing) "follow" else "unfollow", queued)
    }

    /** One follow/unfollow tap on its way to the account ([toggleLike], row 711). */
    private class AccountCall(
        val artist: ArtistEntity,
        val subscribing: Boolean,
        val queuedAt: LocalDateTime?,
        val onLiveUnsubscribeConfirmed: suspend (artistId: String, unfollowedAt: LocalDateTime) -> Unit,
    )

    /**
     * Mark this artist as a deliberate follow without toggling anything. No production caller today; the
     * follow-intent tests (ArtistSyncPolicyTest, ArtistUnfollowReachesAccountTest) pin its semantics.
     */
    fun markFollowedByUser(now: LocalDateTime = LocalDateTime.now()) = copy(
        bookmarkedAt = bookmarkedAt ?: now,
        followedByUserAt = followedByUserAt ?: now,
        // A follow supersedes a queued unsubscribe; leaving the marker would make the reconciler
        // undo the follow that just happened.
        unfollowedByUserAt = null,
        unfollowConfirmedAt = null,
    )

    companion object {
        fun generateArtistId() = "LA" + RandomStringUtils.insecure().next(8, true, false)

        /** Row 711: one account call per channel at a time; the last tap wins ([LatestIntentQueue]). */
        private val accountCalls = iad1tya.echo.music.utils.LatestIntentQueue<AccountCall>(
            scope = CoroutineScope(Dispatchers.IO),
            effectOf = { it.subscribing },
            send = ::sendToAccount,
            settle = ::retireHonouredUnfollow,
        )

        /**
         * Row 716 (rows 106/646): drop every follow/unfollow still waiting to reach the account. `App.forgetAccount`
         * calls it — the one choke point for both sign-outs and every account switch — so an intent tapped for one
         * account is never sent to the next.
         */
        fun dropPendingAccountCalls() = accountCalls.clear()

        /**
         * The live call for one tap. True only when YouTube accepted it. [stillCurrent] is false once the account
         * was signed out or switched ([dropPendingAccountCalls]): asked again after the channel lookup, right
         * before the account is written, so the intent never goes out with another account's cookie (row 716).
         */
        private suspend fun sendToAccount(call: AccountCall, stillCurrent: () -> Boolean): Boolean {
            val subscribing = call.subscribing
            // Row 2102: an older follow of this artist still waiting for its retry must not land after this unfollow.
            if (!subscribing) iad1tya.echo.music.utils.AccountPush.dropArtistSubscribe(call.artist.id)
            // Row 2102: the stored channel is often the page's own id (rows created from a song); the button's real channel is asked.
            val targetChannelId = iad1tya.echo.music.utils.ArtistSyncPolicy.knownChannel(call.artist.id, call.artist.channelId)
                ?: YouTube.getChannelId(call.artist.id).ifEmpty { call.artist.channelId.orEmpty() }
            if (!stillCurrent()) return false
            if (targetChannelId.isEmpty()) {
                // The channel could not be resolved (typically offline): the unfollow is still queued on the
                // row, but nothing would carry it out soon. Arm the network-constrained retry.
                if (!subscribing) iad1tya.echo.music.utils.AccountPush.onLiveArtistUnsubscribe(confirmed = false)
                else iad1tya.echo.music.utils.AccountPush.onLiveArtistSubscribe(confirmed = false, artistId = call.artist.id)
                return false
            }
            // Owner report 2026-09-22 (unconfirmed by static reading): liking/disliking a SONG
            // appears to also subscribe its artist. This call site is the explicit follow button and
            // is meant to reach the account — timestamp only (regla 4), so a like/dislike log line at
            // the same moment in app.log would be the real evidence a static read alone can't give.
            timber.log.Timber.i("ARTIST_SUBSCRIBE_CALL subscribing=%b", subscribing)
            val confirmedByAccount = YouTube.subscribeChannel(targetChannelId, subscribing).isSuccess
            // SYNC_PUSH log line + (on a failed unsubscribe) the retry that does not wait for a manual sync.
            if (subscribing) {
                iad1tya.echo.music.utils.AccountPush.onLiveArtistSubscribe(confirmedByAccount, call.artist.id)
            } else {
                iad1tya.echo.music.utils.AccountPush.onLiveArtistUnsubscribe(confirmedByAccount)
            }
            return confirmedByAccount
        }

        /**
         * The account is confirmed to hold this tap's effect, so the instruction stops being an instruction
         * (row 107). Called by the queue ONLY after a confirmed call: a failure must leave the marker in place,
         * because it is the retry: a call that never reached YouTube (offline, expired cookie, unknown
         * channelId) leaves the row with its pending state, which LibraryUploadSync retries.
         */
        private suspend fun retireHonouredUnfollow(call: AccountCall) {
            val queuedAt = call.queuedAt ?: return
            if (iad1tya.echo.music.utils.ArtistSyncPolicy
                    .liveCallHonouredTheUnfollow(call.subscribing, confirmedByAccount = true)
            ) {
                // Never let a database problem escape into this unsupervised coroutine.
                runCatching { call.onLiveUnsubscribeConfirmed(call.artist.id, queuedAt) }
            }
        }
    }
}
