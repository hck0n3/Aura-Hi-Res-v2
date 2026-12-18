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
        fun of(intent: MusicRequestIntent.Intent, live: MusicRequestLive.Pref?): MusicRequestUnderstood = MusicRequestUnderstood(
            styles = intent.styles.toList(),
            excluded = (intent.excludedStyles + intent.excludedTerms).distinct(),
            live = live,
            christian = intent.christian,
            secular = intent.secular,
            language = intent.language,
            years = intent.eraRange?.let { it.from..it.to } ?: intent.year?.let { it..it },
            era = intent.era,
            best = intent.best,
            count = intent.count,
            likeArtist = intent.likeArtist,
        )

        /** «salsa» → «Salsa»; a name the user wrote keeps its own capitals. */
        fun label(word: String): String = word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        fun years(range: IntRange): String = if (range.first == range.last) "${range.first}" else "${range.first}–${range.last}"
    }
}
