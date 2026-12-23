package iad1tya.echo.music.playback

/**
 * Row 2210: a song that failed without YouTube saying it cannot be played (no answer, a network just changed) gets a new try
 * before it is skipped, and one more a moment later if the first failed quickly. At most twice per song in [WINDOW_MS], also when
 * it sounded in between, so a song that keeps breaking never loops. A song given up on that he starts again begins anew. Pure.
 */
class SecondLook {
    private class Look(val firstAt: Long, var count: Int)

    private val looks = HashMap<String, Look>()
    private val givenUp = HashSet<String>()

    /** Milliseconds to wait before trying [id] again, or null when it had its tries. */
    @Synchronized
    fun take(id: String, nowMs: Long): Long? {
        looks.values.removeAll { nowMs - it.firstAt >= WINDOW_MS }
        val look = looks[id]
        if (look == null) {
            looks[id] = Look(nowMs, 1)
            return 0L
        }
        if (look.count >= MAX || nowMs - look.firstAt >= QUICK_MS) return null
        look.count++
        return WAIT_MS
    }

    @Synchronized
    fun gaveUp(id: String) {
        givenUp += id
    }

    /** He started [id] himself: true when Aura had given it up, and then it starts from zero. */
    @Synchronized
    fun startedByHim(id: String): Boolean {
        if (!givenUp.remove(id)) return false
        looks.remove(id)
        return true
    }

    companion object {
        const val MAX = 2
        const val WAIT_MS = 1_500L
        const val QUICK_MS = 15_000L
        const val WINDOW_MS = 10 * 60_000L
    }
}
