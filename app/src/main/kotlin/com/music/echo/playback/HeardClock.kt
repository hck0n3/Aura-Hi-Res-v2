package iad1tya.echo.music.playback

/**
 * Row 2250 (registro of 2026-12-24): how long the music has really sounded. The learners timed a song by the wall clock, so a pause
 * counted as listening: a song heard 3 s, paused 8 minutes and skipped was learned as heard. It only runs while the player plays;
 * read at each song change and at each play/pause, never polled. Player (main) thread only.
 */
internal class HeardClock {
    private var total = 0L
    private var runningSince = -1L

    /** The music heard so far, in ms; from [nowMs] on it runs only if [playing]. */
    fun read(nowMs: Long, playing: Boolean): Long {
        if (runningSince >= 0L) total += (nowMs - runningSince).coerceAtLeast(0L)
        runningSince = if (playing) nowMs else -1L
        return total
    }
}

/**
 * Row 2250: the music heard so far by this service ([HeardClock]); a song's time is the difference between two readings. What sounds
 * on a Cast device counts too: the phone's own player is paused meanwhile.
 */
internal fun MusicService.heardSoFarMs(): Long {
    val cast = castConnectionHandler
    val onCast = cast?.isCasting?.value == true && cast.castIsPlaying.value
    return heardClock.read(android.os.SystemClock.elapsedRealtime(), player.isPlaying || onCast)
}
