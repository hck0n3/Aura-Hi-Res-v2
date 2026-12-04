package iad1tya.echo.music.reco

import android.content.Context

/**
 * Fila 361 — ¿es un artista REAL? Oyentes de Last.fm por artista, para apartar los canales anónimos.
 *
 * 🔴 Dueño (2026-10-09): *"le pedí reggaeton cristiano y puso reggaeton cristiano pero de artistas que no son
 * conocidos, generados por IA"*. YouTube está lleno de canciones generadas por IA subidas por canales que
 * nadie escucha; la búsqueda las devuelve igual que a un artista de verdad. Last.fm cuenta oyentes reales:
 * un canal de IA tiene cero o casi cero; hasta un artista cristiano local tiene cientos.
 *
 * Dueño 2026-12-04: «elimina a Last.fm del código». La clave de Aura contesta a `artist.getInfo` con el error 33
 * («Pro Required»), así que ya no se pide nada; lo que cada aparato guardó antes se sigue leyendo.
 */
object ArtistPopularity {
    private const val PREFS = "artist_lastfm_listeners"

    /** Below this many Last.fm listeners an artist counts as unknown (anonymous / AI-generated uploads). */
    const val MIN_LISTENERS = 100L

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** artist key → listeners. Stored as "listeners:epochDay". One disk read; off the main thread. */
    fun snapshot(context: Context): Map<String, Long> =
        prefs(context).all.mapNotNull { (k, v) ->
            (v as? String)?.substringBefore(':')?.toLongOrNull()?.let { k to it }
        }.toMap()

    /**
     * True when Last.fm ANSWERED that the artist is unknown. [strict]: also when Last.fm has never heard of
     * the artist at all (≤ 0 — the usual case for an anonymous/AI channel, but also for a small real artist
     * Last.fm never catalogued); not strict: only an artist Last.fm knows with fewer than [MIN_LISTENERS].
     * Not looked up yet → false (never judged). Pure.
     */
    fun isUnknownArtist(listeners: Map<String, Long>, artist: String?, strict: Boolean = true): Boolean {
        val n = listeners[ArtistStyleMemory.key(artist) ?: return false] ?: return false
        if (n <= 0L) return strict
        return n < MIN_LISTENERS
    }
}
