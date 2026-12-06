package iad1tya.echo.music.playlistimport

/**
 * Requests about the LISTENER and not about music in general: «lo que más escucho», «mis favoritas» ([Kind.MOST_PLAYED]) and
 * «algo diferente», «algo que no haya escuchado» ([Kind.DISCOVER]).
 *
 * Owner (2026-12-05): «la función de pedir música sin IA… quiero que actúe como si tuviera IA activada». Nothing in the ladder
 * knew what the listener plays: the phrase was searched as if it were a song title. Only the phone has the answer (its own play
 * history), so these are answered there; the history is never sent (see `AiPlaylistGenerator.personalFromHistory`).
 *
 * Recognised only when the request asks for nothing else (no style, artist, language, years, exclusion or moment): «mis
 * favoritas de salsa» stays a salsa request and «algo diferente para estudiar» a study one. Pure, no network. Tested in
 * `MusicRequestPersonalTest`.
 */
object MusicRequestPersonal {

    enum class Kind { MOST_PLAYED, DISCOVER }

    private val PHRASES: List<Pair<String, Kind>> = listOf(
        "que mas escucho" to Kind.MOST_PLAYED,
        "que mas he escuchado" to Kind.MOST_PLAYED,
        "que mas oigo" to Kind.MOST_PLAYED,
        "que mas me gusta" to Kind.MOST_PLAYED,
        "que mas me gustan" to Kind.MOST_PLAYED,
        "mis mas escuchadas" to Kind.MOST_PLAYED,
        "mis canciones mas escuchadas" to Kind.MOST_PLAYED,
        "mis favoritas" to Kind.MOST_PLAYED,
        "mis favoritos" to Kind.MOST_PLAYED,
        "mis canciones favoritas" to Kind.MOST_PLAYED,
        "mi musica favorita" to Kind.MOST_PLAYED,
        "my favorites" to Kind.MOST_PLAYED,
        "my most played" to Kind.MOST_PLAYED,
        "algo diferente" to Kind.DISCOVER,
        "algo distinto" to Kind.DISCOVER,
        "que no haya escuchado" to Kind.DISCOVER,
        "que no he escuchado" to Kind.DISCOVER,
        "que nunca haya escuchado" to Kind.DISCOVER,
        "que nunca he escuchado" to Kind.DISCOVER,
        "que no haya oido" to Kind.DISCOVER,
        "que no conozco" to Kind.DISCOVER,
        "que no conozca" to Kind.DISCOVER,
        "sorprendeme" to Kind.DISCOVER,
        "something different" to Kind.DISCOVER,
        "surprise me" to Kind.DISCOVER,
    )

    /** What may stand next to one of [PHRASES] without making it another request («… a lo que siempre escucho»). */
    private val LISTENING_WORDS = setOf(
        "escucho", "escuchado", "escuche", "oigo", "oido", "pongo", "haya", "he", "suelo", "normalmente", "ya", "yo", "todavia", "aun",
    )

    fun parse(prompt: String): Kind? {
        val intent = MusicRequestIntent.parse(prompt)
        if (intent.checkable || intent.likeArtist != null) return null
        val text = " ${MusicRequestIntent.fold(intent.cleanPrompt)} "
        val (phrase, kind) = PHRASES.firstOrNull { text.contains(" ${it.first} ") } ?: return null
        val rest = text.replace(" $phrase ", " ").split(' ').filter { it.isNotBlank() && it !in LISTENING_WORDS }.joinToString(" ")
        if (MusicRequestMoods.hasMoment(rest)) return null
        return kind.takeIf { !MusicRequestQuery.hasSubstance(MusicRequestQuery.residualBeyondCategory(rest)) }
    }
}
