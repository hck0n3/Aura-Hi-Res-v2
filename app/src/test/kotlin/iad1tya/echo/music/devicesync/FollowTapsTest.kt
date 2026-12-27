package iad1tya.echo.music.devicesync

import iad1tya.echo.music.devicesync.LibrarySyncCore.FollowMeta
import iad1tya.echo.music.devicesync.LibrarySyncCore.Key
import iad1tya.echo.music.devicesync.LibrarySyncCore.Reg
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Registry row 2315: an artist followed on one device is followed on the others, without waiting for the YouTube account. */
class FollowTapsTest {
    @get:Rule val folder = TemporaryFolder()

    private val key = LibrarySyncCore.followKey("UC1")
    private val mora = FollowMeta("Mora \"M\"", "https://x/y.jpg", on = true, at = 7)
    private val on = LibrarySyncCore.encodeFollow(mora)
    private val off = LibrarySyncCore.encodeFollow(mora.copy(on = false, at = 8))

    @Test
    fun `the register is the one Aura PC writes`() {
        assertEquals("fo:UC1", key)
        assertEquals(Key.Follow("UC1"), LibrarySyncCore.parse(key))
        assertNull(LibrarySyncCore.parse("fo:"))
        assertEquals("{\"n\":\"Mora \\\"M\\\"\",\"c\":\"https://x/y.jpg\",\"on\":\"1\",\"at\":\"7\"}", on)
        assertEquals(mora, LibrarySyncCore.decodeFollow(on))
        assertFalse(LibrarySyncCore.decodeFollow(off)!!.on)
        assertNull("nobody to show", LibrarySyncCore.decodeFollow("{\"n\":\"\",\"c\":\"\",\"on\":\"1\",\"at\":\"1\"}"))
        assertNull(LibrarySyncCore.decodeFollow("0"))
    }

    @Test
    fun `only a tap says gone`() {
        val ledger = mapOf(key to Reg(key, 5, on))
        assertTrue("missing here is not an unfollow", LibrarySyncCore.localOps(emptyMap(), ledger, 10).isEmpty())
        assertTrue(JournalRules.observed(mapOf(key to on), emptyMap()).isEmpty())
        assertEquals(listOf(Reg(key, 10, off, pending = true)), LibrarySyncCore.localOps(mapOf(key to off), ledger, 10))
        assertEquals("an artist only the account knew", listOf(Reg(key, 10, off, pending = true)), LibrarySyncCore.localOps(mapOf(key to off), emptyMap(), 10))
    }

    @Test
    fun `a follow and an unfollow are planned, outside the mass-removal brake`() {
        val plan = LibrarySyncCore.plan(listOf(Reg(key, 5, on), Reg("fo:UC2", 6, off), Reg("fo:UC3", 7, "?")))
        assertEquals(listOf("UC1" to true, "UC2" to false), plan.follows.map { it.channelId to it.meta.on })
        assertEquals("kept as it came", on, plan.follows.first().value)
        assertEquals(setOf("fo:UC3"), plan.undecoded)
        assertEquals(0, plan.removalCount)
    }

    @Test
    fun `the taps are kept on disk`() {
        val taps = FollowTaps.of(folder.root)
        assertTrue(taps.load().isEmpty())
        taps.remember(mapOf(key to on, "fo:UC2" to off))
        taps.remember(mapOf(key to off))
        assertEquals(mapOf(key to off, "fo:UC2" to off), FollowTaps.of(folder.root).load())
        val before = FollowTaps.tapsHere.value
        taps.tapped("UC3", FollowMeta("A", "", true, 1))
        taps.tapped("LAabcdefgh", FollowMeta("Local", "", true, 1))
        assertEquals(setOf(key, "fo:UC2", "fo:UC3"), taps.load().keys)
        assertEquals(before + 1, FollowTaps.tapsHere.value)
    }

    private val main: File by lazy {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        File(root, "app/src/main/kotlin/com/music/echo")
    }

    @Test
    fun `every tap is told, a remote one never reaches this account, and the open page shows it`() {
        val toggle = File(main, "utils/ArtistFollowToggle.kt").readText()
        assertTrue(toggle.contains("if (toggled) CoroutineScope(Dispatchers.IO).launch { tellDevices(db, artistId, fallback) }"))
        assertTrue(File(main, "App.kt").readText().contains("FollowTaps.install(filesDir)"))
        val sync = File(main, "devicesync/LibrarySyncAndroid.kt").readText()
        assertTrue(sync.contains("FollowTaps.tapsHere.drop(1).collect { kick(true) }"))
        val adapter = File(main, "devicesync/LibrarySyncAdapter.kt").readText()
        assertTrue(adapter.contains("ytmSyncedAt = null, unfollowedByUserAt = now, unfollowConfirmedAt = now"))
        assertTrue(adapter.contains("followedByUserAt = now, bookmarkedAt = now, ytmSyncedAt = now"))
        assertFalse(adapter.contains("toggleLike"))
        assertTrue(File(main, "viewmodels/ArtistViewModel.kt").readText().contains("snapshotFlow { artistPage?.artist?.channelId }"))
    }
}
