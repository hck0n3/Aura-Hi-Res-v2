package iad1tya.echo.music.reco

import android.content.Context

/**
 * Fila 356 — el estilo de cada ARTISTA según las etiquetas de Last.fm (lo que sus oyentes llaman a su música).
 *
 * Dueño 2026-12-04: «La de Last.fm, busca una alternativa y cuando la encuentres elimina a Last.fm del código». La clave de
 * Aura contesta a `artist.getTopTags` con el error 33 («Pro Required»), así que ya no se pide nada a Last.fm ni al Worker que
 * guardaba sus etiquetas. Lo que cada aparato aprendió antes se sigue leyendo (estos archivos nunca se borran ni se renombran);
 * para los artistas nuevos deciden el género de iTunes ([GenreCache]) y lo aprendido de los títulos ([ArtistStyleMemory]), que ya
 * se consultaban en los mismos sitios.
 */
object ArtistTagStyles {
    private const val PREFS = "artist_lastfm_style"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Fila 365 (dueño 2026-10-09: *"música de los 80 cristiana en inglés y dice que no encontró nada"*). Whether the tags said
     * Christian, kept apart in its own file.
     */
    private const val CHRISTIAN_PREFS = "artist_lastfm_christian"

    /** Row 459 — the artist's genre FAMILY and (hint of) LANGUAGE from the same Last.fm answer, kept apart in their own file. */
    private const val LANE_PREFS = "artist_lastfm_lane"

    /** What the tags said beyond the style: the genre [family] and a [language] hint. Either may be null. */
    data class TagLane(val family: String?, val language: String?)

    private fun lanePrefs(context: Context) = context.getSharedPreferences(LANE_PREFS, Context.MODE_PRIVATE)

    // "urbano|es", "|es", "rock|" — empty = nothing.
    internal fun decodeLane(value: String): TagLane {
        val i = value.indexOf('|')
        if (i < 0) return TagLane(value.takeIf { it.isNotBlank() }, null)
        return TagLane(value.substring(0, i).takeIf { it.isNotBlank() }, value.substring(i + 1).takeIf { it.isNotBlank() })
    }

    /** artist key → family/language hint; artists never looked up (or with nothing to say) are left out. Off the main thread. */
    fun laneSnapshot(context: Context): Map<String, TagLane> =
        lanePrefs(context).all.mapNotNull { (k, v) ->
            (v as? String)?.let { decodeLane(it) }?.takeIf { it.family != null || it.language != null }?.let { k to it }
        }.toMap()

    private fun christianPrefs(context: Context) = context.getSharedPreferences(CHRISTIAN_PREFS, Context.MODE_PRIVATE)

    /** artist key → whether Last.fm tagged it Christian; artists never looked up are left out. Off the main thread. */
    fun christianSnapshot(context: Context): Map<String, Boolean> =
        christianPrefs(context).all.mapNotNull { (k, v) -> (v as? Boolean)?.let { k to it } }.toMap()

    /** artist key → style id; artists Last.fm had nothing for are left out. One disk read; off the main thread. */
    fun snapshot(context: Context): Map<String, String> =
        prefs(context).all.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotBlank() }?.let { k to it } }.toMap()
}
