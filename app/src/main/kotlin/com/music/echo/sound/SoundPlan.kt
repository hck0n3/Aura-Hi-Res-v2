package iad1tya.echo.music.sound

/** Row 1691 («Similitud por sonido»): what one run of [SoundAnalysisWorker] analyses and how much of each song it fetches. Pure. */
object SoundPlan {
    /** The part of the song analysed (the owner's «varios trozos»: windows at ~10 s, ~25 s and the end of it). */
    const val CLIP_SECONDS = 50

    /** Container headers before the audio (WebM SeekHead/Cues, MP4 moov), as the ringtone's prefix fetch allows. */
    const val HEADER_SLACK_BYTES = 256L * 1024L

    /** When nothing says how big the clip is: at most this much is fetched. Chosen, not measured (≈ 50 s at 256 kbps). */
    const val FALLBACK_BYTES = 1_600_000L

    /** Heard to the end (newest first), then liked, then the queue's candidates (newest first); never one already stored. */
    fun plan(tasteNewestFirst: List<String>, liked: List<String>, pending: List<String>, known: Set<String>, max: Int): List<String> =
        (tasteNewestFirst + liked + pending).asSequence().filter { it.isNotBlank() && it !in known }.distinct().take(max).toList()

    /**
     * The bytes that hold the first [seconds] of a stream of [length] bytes, from its [bitrate] (bits/s) or else its [durationSec],
     * with a quarter more for a variable bitrate (the ringtone's prefix rule); never more than [length]. Null when nothing is known.
     */
    fun prefixBytes(length: Long?, durationSec: Int?, bitrate: Int?, seconds: Int = CLIP_SECONDS): Long? {
        val byRate = if (bitrate != null && bitrate > 0) HEADER_SLACK_BYTES + (seconds * bitrate / 8.0 * 1.25).toLong() else null
        val byLength = if (length != null && length > 0 && durationSec != null && durationSec > 0) {
            HEADER_SLACK_BYTES + (length.toDouble() * seconds / durationSec * 1.25).toLong()
        } else null
        val want = byRate ?: byLength ?: return length?.takeIf { it > 0 }?.coerceAtMost(FALLBACK_BYTES)
        return if (length != null && length > 0) minOf(length, want) else want
    }
}
