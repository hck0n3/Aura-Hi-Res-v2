package iad1tya.echo.music.lockscreen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-21: the lock-screen lyrics page, synced lyrics only, opened only when everything it needs is there. */
class LockScreenLyricsRulesTest {

    @Test
    fun `only lrc timestamps count as synced`() {
        assertTrue(LockScreenLyricsRules.isSynced("[00:12.30] Hola\n[00:15.00] mundo"))
        assertTrue(LockScreenLyricsRules.isSynced("  [1:02.5] línea"))
        assertFalse(LockScreenLyricsRules.isSynced("[Verse 1]\nHola mundo"))
        assertFalse(LockScreenLyricsRules.isSynced("Hola mundo"))
        assertFalse(LockScreenLyricsRules.isSynced(null))
    }

    @Test
    fun `opens only with the switch, the permission, music playing and synced lyrics`() {
        assertTrue(LockScreenLyricsRules.opens(switchOn = true, canShowOverLockScreen = true, isPlaying = true, synced = true))
        assertFalse(LockScreenLyricsRules.opens(switchOn = false, canShowOverLockScreen = true, isPlaying = true, synced = true))
        assertFalse(LockScreenLyricsRules.opens(switchOn = true, canShowOverLockScreen = false, isPlaying = true, synced = true))
        assertFalse(LockScreenLyricsRules.opens(switchOn = true, canShowOverLockScreen = true, isPlaying = false, synced = true))
        assertFalse(LockScreenLyricsRules.opens(switchOn = true, canShowOverLockScreen = true, isPlaying = true, synced = false))
    }
}
