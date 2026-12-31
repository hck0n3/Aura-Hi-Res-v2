package iad1tya.echo.music.ui.newui

/**
 * Row 1003: the pictures [AuraStableCoverImage] may ask for one cover, in order, as the REQUESTS Coil gets ([request] = the size
 * rewrite of the caller): the original's steps (YouTube thumbnails step down a size), then the caller's [fallbackUrl]'s. Two steps
 * that end up as the same request are one step (`resize` maps every i.ytimg.com size back to hqdefault): Coil would see an equal
 * request, never answer again, and the chain would stop there. Pure.
 */
internal class AuraCoverChain private constructor(
    val steps: List<String>,
    /** How many of [steps] are the original's; the rest are stand-ins (the original as stored, then the fallback's). */
    val originalCount: Int,
) {
    /**
     * The step to ask after [failed] failed, or null when none is left. The fallback's steps only while no valid cover of this item is
     * [painted] (a cover already on screen is never swapped for the fallback).
     */
    fun after(failed: Int, painted: Boolean): Int? {
        val next = failed + 1
        if (next >= steps.size) return null
        if (next >= originalCount && painted) return null
        return next
    }

    /** [failed] was the original's last chance in this pass: from here on, only the one retry can bring it back. */
    fun originalExhaustedAt(failed: Int): Boolean = failed < originalCount && failed + 1 >= originalCount

    companion object {
        fun of(url: String?, fallbackUrl: String?, request: (String) -> String): AuraCoverChain = of(url, fallbackUrl, request, asIs = null)

        /**
         * [asIs]: the original asked exactly as given, the first step after the original's own (row 1236: a list's stored picture).
         * It is a stand-in, not part of the original (third review): the original failing still schedules its one retry (row 1003),
         * so the whole picture comes back once the network does even when the stored one was drawn meanwhile.
         * [largeFrame] (row 2380): a video's frame is asked at 1280×720 first (hqdefault is 480×270 between two black bars).
         */
        fun of(url: String?, fallbackUrl: String?, request: (String) -> String, asIs: String?, largeFrame: Boolean = false): AuraCoverChain {
            val original = listOfNotNull(url?.takeIf { largeFrame }?.let(::auraLargeFrame)) + stepsOf(url, request)
            val stored = listOfNotNull(asIs?.takeIf { it.isNotBlank() && it !in original })
            val fallback = stepsOf(fallbackUrl, request).filter { it !in original && it !in stored }
            return AuraCoverChain(original + stored + fallback, original.size)
        }

        private fun stepsOf(raw: String?, request: (String) -> String): List<String> {
            var current = raw?.takeIf { it.isNotBlank() }?.let(::upgradeAuraYoutubeCover) ?: return emptyList()
            val steps = LinkedHashSet<String>()
            while (true) {
                steps += request(current)
                current = downgradeAuraYoutubeCover(current) ?: break
            }
            return steps.toList()
        }

        /** The one retry of the original is due: the network changed since the failure, or [waitMs] went by. */
        fun retryDue(failedAtMs: Long, failedEpoch: Long, nowMs: Long, epochNow: Long, waitMs: Long): Boolean =
            epochNow != failedEpoch || nowMs - failedAtMs >= waitMs
    }
}
