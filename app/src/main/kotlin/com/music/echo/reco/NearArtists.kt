package iad1tya.echo.music.reco

/**
 * Owner 2026-12-14 («después de casi 10 canciones cambia a otro género»; his log: an album whose style nobody could name was
 * continued with the whole «tropical» family). The artists Deezer / ListenBrainz list next to the queue's seed are the closest
 * thing to its exact style when no label names it. Pure: the style gate says who is near, this decides what stays.
 */
object NearArtists {
    /** Only the near candidates when at least [minSurvivors] of them are; otherwise [kept] untouched, so a queue never runs dry. */
    fun <T> narrow(kept: List<T>, minSurvivors: Int, isNear: (T) -> Boolean): List<T> {
        val near = kept.filter(isNear)
        return if (near.size >= minSurvivors) near else kept
    }

    /**
     * [kept] with each style-unproven song ([isFiller]) that is not near replaced, in order, by a near one from [spare] while
     * there are any: the same number of songs, nearer ones.
     */
    fun <T> preferNearFiller(kept: List<T>, spare: List<T>, isFiller: (T) -> Boolean, isNear: (T) -> Boolean): List<T> {
        val replacements = spare.iterator()
        return kept.map { item ->
            if (isFiller(item) && !isNear(item) && replacements.hasNext()) replacements.next() else item
        }
    }
}
