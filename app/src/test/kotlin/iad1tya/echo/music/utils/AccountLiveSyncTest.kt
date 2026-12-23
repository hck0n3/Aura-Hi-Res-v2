package iad1tya.echo.music.utils

import iad1tya.echo.music.db.entities.ArtistEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

/**
 * Row 2102, owner 2026-12-22: «Yo me suscribo a un cantante y al rato, si me meto en otro dispositivo, no está suscrito, o en el mismo
 * dispositivo, si vuelvo a los días, me aparece que no estoy suscrito. Necesito que las suscripciones, me gusta, no me gusta, todo eso
 * se sincroniza en tiempo real con la cuenta de YouTube».
 */
class AccountLiveSyncTest {
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 22, 12, 0)
    private val page = "UCpagepagepagepagepage01"
    private val channel = "UCchannelchannelchann01"

    private fun row(id: String, channelId: String? = null, followed: Boolean = false, unfollowedAt: LocalDateTime? = null) = ArtistEntity(
        id = id, name = "n", channelId = channelId,
        followedByUserAt = if (followed) now.minusDays(3) else null,
        unfollowedByUserAt = unfollowedAt,
    )

    @Test
    fun `the page id and the channel id of an artist are one subscription`() {
        assertEquals(ArtistSyncPolicy.subscriptionKey(row(page, channel)), ArtistSyncPolicy.subscriptionKey(row(channel)))
        assertEquals(channel, ArtistSyncPolicy.subscriptionKey("MPLA$channel", null))
        assertEquals(page, ArtistSyncPolicy.subscriptionKey(page, ""))
    }

    @Test
    fun `a follow stored under the page id is seen on the account through its channel`() {
        val seen = ArtistSyncPolicy.rowsSeenOnAccount(setOf(channel), listOf(row(page, channel, followed = true), row(channel)), now)
        assertEquals(setOf(channel, page), seen)
    }

    @Test
    fun `an unfollow made under the page id is not undone by the channel still listed`() {
        val rows = listOf(row(page, channel, unfollowedAt = now.minusMinutes(5)))
        assertEquals(setOf(channel), ArtistSyncPolicy.unfollowedSubscriptions(rows, now))
        assertFalse(channel in ArtistSyncPolicy.rowsSeenOnAccount(setOf(channel), rows, now))
    }

    @Test
    fun `following again under either id ends the unfollow`() {
        val rows = listOf(row(page, channel, unfollowedAt = now.minusMinutes(5)), row(channel, followed = true))
        assertTrue(ArtistSyncPolicy.unfollowedSubscriptions(rows, now).isEmpty())
    }

    @Test
    fun `likes compare with what the account had, not with the phone`() {
        val c = AccountLiveSync.changes(before = setOf("a", "b", "c"), now = setOf("b", "c", "d"), whole = true)
        assertEquals(setOf("d"), c.added)
        assertEquals(setOf("a"), c.removed)
    }

    @Test
    fun `a partial or halved list removes nothing`() {
        val before = (1..100).map { "s$it" }.toSet()
        assertTrue(AccountLiveSync.changes(before, setOf("s1"), whole = false).removed.isEmpty())
        assertTrue(AccountLiveSync.changes(before, setOf("s1"), whole = true).removed.isEmpty())
        assertTrue(AccountLiveSync.changes(before, emptySet(), whole = true).removed.isEmpty())
    }

    @Test
    fun `the whole likes list is read only when something else changed`() {
        val t = 100L * 24 * 60 * 60_000L
        fun needs(count: Int?, expected: Int?, allNew: Boolean = false, last: Long = t - 60L * 60_000L) =
            AccountLiveSync.needsWholeLikes(count, expected, allNew, hasMore = true, lastMs = last, nowMs = t)
        assertFalse(needs(10, 10))
        assertTrue(needs(9, 10))
        assertTrue(needs(10, null))
        assertTrue(needs(10, 10, allNew = true))
        assertFalse("at most every 30 minutes", needs(9, 10, last = t - 60_000L))
        assertTrue("once a day anyway", needs(null, 10, last = t - 25L * 60 * 60_000L))
        assertTrue("a clock set back does not block it", AccountLiveSync.due(t + 1, t, 1000L))
    }

    @Test
    fun `the count is read whatever its separators`() {
        assertEquals(6235, AccountLiveSync.countOf("6,235 songs"))
        assertEquals(6235, AccountLiveSync.countOf("6.235 canciones"))
        assertEquals(null, AccountLiveSync.countOf(null))
    }

    @Test
    fun `one long read that skips a like does not remove it`() {
        assertTrue(AccountLiveSync.goneLikes(setOf("a"), emptySet(), countAgrees = false).isEmpty())
        assertEquals(setOf("a"), AccountLiveSync.goneLikes(setOf("a", "b"), setOf("a"), countAgrees = false))
        assertEquals(setOf("a"), AccountLiveSync.goneLikes(setOf("a"), emptySet(), countAgrees = true))
    }

    @Test
    fun `a like further down than the first page still gets its second sighting`() {
        val afterWhole = AccountLiveSync.stillInDoubt(setOf("deep"), emptySet(), seen = setOf("top", "deep"), whole = true)
        val afterFirstPage = AccountLiveSync.stillInDoubt(emptySet(), afterWhole, seen = setOf("top"), whole = false)
        assertEquals(setOf("deep"), afterFirstPage)
        assertTrue(AccountLiveSync.stillInDoubt(emptySet(), afterFirstPage, seen = setOf("top", "deep"), whole = true).isEmpty())
    }

    @Test
    fun `a row created from a song carries its page id as channel, which is not a known channel`() {
        assertEquals(null, ArtistSyncPolicy.knownChannel(page, page))
        assertEquals(null, ArtistSyncPolicy.knownChannel("MPLA$page", page))
        assertEquals(null, ArtistSyncPolicy.knownChannel(page, ""))
        assertEquals(channel, ArtistSyncPolicy.knownChannel(page, channel))
        assertTrue(src("utils/ArtistChannels.kt").contains("ArtistSyncPolicy.knownChannel(artistId, row?.channelId) != null"))
        assertTrue(src("db/entities/ArtistEntity.kt").contains("ArtistSyncPolicy.knownChannel(call.artist.id, call.artist.channelId)"))
        assertTrue(src("db/DatabaseDao.kt").contains("OR id = :id AND (channelId = id OR 'MPLA' || channelId = id)"))
    }

    @Test
    fun `an old unfollow next to a newer follow of the same channel is not turned into an unsubscribe`() {
        val rows = listOf(row(page, channel, unfollowedAt = now.minusDays(5)), row(channel, followed = true))
        assertEquals(setOf(channel), ArtistSyncPolicy.rowsSeenOnAccount(setOf(channel), rows, now))
        assertTrue(src("utils/LibraryUploadSync.kt").contains("database.artistRowsOfChannelInTransaction("))
    }

    @Test
    fun `nothing read with one account is written for another, nor the guest's for the owner`() {
        val sync = src("utils/SyncUtils.kt")
        assertTrue(body(sync, "private suspend fun refreshLikes()").contains("if (AccountPush.accountTag() != account) return"))
        assertTrue(body(sync, "private suspend fun refreshSubscriptions(").contains("if (AccountPush.accountTag() != account) return"))
        assertTrue(sync.contains("GuestProfile.prefsName(\"app_prefs\")"))
    }

    // ---- wiring ----

    private fun src(path: String): String {
        val roots = listOf("src/main/kotlin/com/music/echo", "app/src/main/kotlin/com/music/echo")
        return roots.map { File(it, path) }.first { it.exists() }.readText()
    }

    private fun body(source: String, start: String): String {
        val from = source.indexOf(start)
        assertTrue("missing: $start", from >= 0)
        val next = Regex("\n    (?:/\\*\\*|(?:private |internal |override )*(?:suspend )?fun )").find(source, from + start.length)?.range?.first
        return source.substring(from, next ?: source.length)
    }

    @Test
    fun `the refresh runs on every return and while the app is on screen, and stops with it`() {
        val main = src("MainActivity.kt")
        assertTrue(body(main, "override fun onStart()").contains("syncUtils.refreshAccountState()"))
        assertTrue(body(main, "override fun onStop()").contains("accountRefreshJob?.cancel()"))
    }

    @Test
    fun `a follow is dropped only when the account itself says so`() {
        val sync = src("utils/SyncUtils.kt")
        val gone = body(sync, "private suspend fun dropFollowsGoneFromAccount(")
        assertTrue(gone.contains("subscribed == false || (subscribed == null && id in missingBefore)"))
        assertFalse(gone.contains("clearFollowsGoneFromAccount(missing"))
        assertTrue(body(sync, "private suspend fun askAccount(").contains("takeIf { it.signedIn }"))
    }

    @Test
    fun `likes made on YouTube arrive also with paired devices`() {
        val likes = body(src("utils/SyncUtils.kt"), "private suspend fun refreshLikes()")
        assertFalse(likes.contains("libraryOwnedByDevices(\"likedSongs\")"))
        assertTrue(likes.contains("AccountLiveSync.changes(known, ids, whole = complete, countAgrees = exact)"))
        assertTrue(likes.contains("AccountPush.currentSongRatingOp(it.id) != AccountPushPolicy.Op.SONG_LIKE"))
    }

    @Test
    fun `a follow that did not reach the account is retried and an unfollow cancels it`() {
        val entity = src("db/entities/ArtistEntity.kt")
        assertTrue(entity.contains("AccountPush.onLiveArtistSubscribe(confirmedByAccount, call.artist.id)"))
        assertTrue(entity.indexOf("AccountPush.dropArtistSubscribe(") in 0 until entity.indexOf("YouTube.subscribeChannel("))
        assertTrue(body(src("utils/AccountPush.kt"), "fun onLiveArtistSubscribe(").contains("scheduleWorker()"))
    }

    @Test
    fun `an opened artist asks the account but never writes the follow`() {
        val check = body(src("utils/SyncUtils.kt"), "suspend fun checkArtistOnAccount(")
        assertTrue(check.contains("refreshAccountState(subscriptionsNow = true)"))
        assertFalse(check.contains("markArtistsSubscribedOnYtm") || check.contains("followedByUserAt ="))
        assertFalse(src("utils/ArtistChannels.kt").contains("followedByUserAt ="))
        assertTrue(src("viewmodels/ArtistViewModel.kt").contains("syncUtils.checkArtistOnAccount(artistId)"))
    }

    @Test
    fun `signing out forgets what the account's lists held`() {
        assertTrue(src("App.kt").contains("SyncUtils.forgetAccountLists(context)"))
    }
}
