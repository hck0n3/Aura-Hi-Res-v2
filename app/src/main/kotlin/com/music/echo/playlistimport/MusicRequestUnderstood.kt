package iad1tya.echo.music.playlistimport

/**
 * Owner 2026-12-18 («Sí, mostrarlo»): what «Pedir música» understood, said in one line under the list so a wrong reading shows
 * at once («Salsa · 1980–1989 · sin en vivo · sin Marc Anthony»). Only what a reader actually took from the request; the words
 * are put together on screen in the user's language. Pure.
 */
data class MusicRequestUnderstood(
    val styles: List<String> = emptyList(),
    val excluded: List<String> = emptyList(),
    val live: MusicRequestLive.Pref? = null,
    val christian: Boolean = false,
    val secular: Boolean = false,
    /** A language code («es», «en», «pt»), named on screen in the user's own language. */
    val language: String? = null,
    val years: IntRange? = null,
    val era: MusicRequestIntent.Era? = null,
    val best: Boolean = false,
    val count: Int? = null,
    val likeArtist: String? = null,
) {
    val isEmpty: Boolean
        get() = this == MusicRequestUnderstood()

    companion object {
        /** [prompt] gives back a refused name as it was written («Marc Anthony», not «marc anthony»); [count] as it will play. */
        fun of(
            intent: MusicRequestIntent.Intent,
            live: MusicRequestLive.Pref?,
            prompt: String = "",
            count: Int? = intent.count,
        ): MusicRequestUnderstood = MusicRequestUnderstood(
            styles = intent.styles.map(iad1tya.echo.music.reco.MusicStyle::displayName),
            excluded = intent.excludedStyles.map(iad1tya.echo.music.reco.MusicStyle::displayName) +
                intent.excludedTerms.map { asWritten(it, prompt) },
            live = live,
            christian = intent.christian,
            secular = intent.secular,
            language = intent.language,
            years = intent.eraRange?.let { it.from..it.to } ?: intent.year?.let { it..it },
            era = intent.era,
            best = intent.best,
            count = count,
            likeArtist = intent.likeArtist,
        )

        /** [folded] («marc anthony») as the same words stand in [prompt] («Marc Anthony»), else as it is. */
        fun asWritten(folded: String, prompt: String): String {
            val words = prompt.split(Regex("""\s+""")).filter { it.isNotBlank() }
            val n = folded.split(' ').size
            for (k in 0..words.size - n) {
                val slice = words.subList(k, k + n)
                if (MusicRequestIntent.fold(slice.joinToString(" ")) == folded) return slice.joinToString(" ").trim(',', '.', ';')
            }
            return folded
        }

        fun years(range: IntRange): String = if (range.first == range.last) "${range.first}" else "${range.first}–${range.last}"
    }
}
