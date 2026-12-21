package iad1tya.echo.music.lockscreen

import iad1tya.echo.music.lyrics.LyricsEntry
import iad1tya.echo.music.lyrics.LyricsHelper
import iad1tya.echo.music.lyrics.LyricsUtils

/** Owner 2026-12-21: the lock screen shows synced lyrics only («solo la letra que está sincronizada»). */
object LockScreenLyricsRules {

    /** Whether [lyrics] (the stored text) is synced: its first line is a real LRC timestamp, the rule the lyrics race uses. */
    fun isSynced(lyrics: String?): Boolean =
        lyrics != null && LyricsHelper.SYNCED_LINE.containsMatchIn(lyrics.trimStart().take(24))

    /** The lines of synced [lyrics] with text, in time order; empty for plain or missing lyrics. */
    fun syncedLines(lyrics: String?): List<LyricsEntry> {
        if (!isSynced(lyrics)) return emptyList()
        return runCatching { LyricsUtils.parseLyrics(lyrics!!) }.getOrDefault(emptyList())
            .filter { it.text.isNotBlank() }
            .sortedBy { it.time }
    }

    /** Whether the lyrics page opens as the screen goes off. */
    fun opens(switchOn: Boolean, canShowOverLockScreen: Boolean, isPlaying: Boolean, synced: Boolean): Boolean =
        switchOn && canShowOverLockScreen && isPlaying && synced
}
