package iad1tya.echo.music.reco

/**
 * Row 2191 (owner 2026-12-23: «que la cola sea exacta… del cantante que pongo… lo que él quiere escuchar, eso va a estar sonando hasta que
 * él lo decida cambiar»; with Marcos Witt it gave «unas tres o cuatro» of his songs and then changed). A queue started from ONE song
 * goes on with that singer's own songs, and only when they run out with the closest music (the exact gate's rules). Which of the
 * singer's songs, and in what order. Pure.
 */
object SeedArtistFirst {
    /** A «pistas» album or a «(Pista)» is the song without the singer; karaoke and the rest are [VersionNoise]'s. */
    private val TRACK_ONLY = Regex("(?<![\\p{L}\\p{N}])(pistas?|playback|play back|minus one|accompaniment)(?![\\p{L}\\p{N}])")

    fun isBackingTrack(title: String?, album: String?): Boolean =
        VersionNoise.isDerivative(title, album) || TRACK_ONLY.containsMatchIn(MusicStyle.fold(listOfNotNull(title, album).joinToString(" ")))

    /**
     * The style a song of the singer names in its own words, when it says something next to [seedStyles]: a Latin style («Bachata en…») or
     * one of the same family. A word of another family is only a title («A Night at the Opera» in a rock queue, «Rock with You» in a pop one).
     */
    fun styleNamed(title: String?, album: String?, seedStyles: Set<String>): String? {
        val named = MusicStyle.fromText(listOfNotNull(title, album).joinToString(" ")) ?: return null
        val counts = MusicStyle.style(named)?.latinNative == true || seedStyles.any { MusicStyle.familyOf(it) == MusicStyle.familyOf(named) }
        return named.takeIf { counts }
    }

    /**
     * [songs] (the singer's list, most played first) that the queue plays: never one whose own words name another style than
     * [seedStyles] (empty = the queue's style is unknown, nothing is judged) nor one [leaveOut] turns away; first those recorded like the
     * song he chose ([sameKind]: studio or live, and its years when both are known), then the rest, each group in the given order.
     */
    fun <T> pick(
        songs: List<T>,
        seedStyles: Set<String>,
        styleOf: (T) -> String?,
        sameKind: (T) -> Boolean,
        leaveOut: (T) -> Boolean,
    ): List<T> {
        val fits = songs.filter { song ->
            !leaveOut(song) && (seedStyles.isEmpty() || styleOf(song).let { it == null || it in seedStyles })
        }
        return fits.filter(sameKind) + fits.filterNot(sameKind)
    }
}
