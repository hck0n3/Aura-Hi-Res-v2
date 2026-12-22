package iad1tya.echo.music.utils

import android.content.Context
import androidx.core.app.NotificationManagerCompat

/**
 * Row 2030 (owner 2026-12-22: «siempre me muestra un punto rojo», «quiero que sean temporales»): Android keeps the dot on
 * Aura's icon lit while any notice of hers is in the shade, and these stayed there until he tapped or swiped them.
 *
 * What they tell is also in the app (Novedades, Biblioteca, Estadísticas), so opening Aura takes them out ([clearOnOpen]),
 * and one nobody opens leaves on its own after [LIFETIME_MS]. «Actualización disponible» is not cleared on open (it still asks
 * for something); it only expires.
 */
object TemporaryNotices {
    /** «Nuevo de…», the release radar's daily notice. */
    const val RELEASE_ALERT_ID = 2002

    /** «Aura se actualizó». */
    const val UPDATED_ID = 2004

    /** «Tu semana en Aura». */
    const val WEEKLY_SUMMARY_ID = 2005

    /** «Ya salió y está en tu Biblioteca». Its own id: it used 2003, the «Actualización disponible» one, and each erased the other. */
    const val RELEASE_SAVED_ID = 2007

    /** An import's or a scheduled sync's result; the running import keeps its own id. */
    const val IMPORT_RESULT_ID = 2008

    /** One day, the life the owner gave the old notices (row 134). */
    const val LIFETIME_MS = 24 * 60 * 60 * 1000L

    fun clearOnOpen(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        intArrayOf(RELEASE_ALERT_ID, UPDATED_ID, WEEKLY_SUMMARY_ID, RELEASE_SAVED_ID, IMPORT_RESULT_ID).forEach { id ->
            runCatching { manager.cancel(id) }
        }
    }
}
