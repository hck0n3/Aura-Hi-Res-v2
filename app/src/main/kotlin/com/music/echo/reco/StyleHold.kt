package iad1tya.echo.music.reco

/**
 * Owner 2026-12-21: «la cola variaría, pero mínimo 100 canciones y después puede ir variando»; when the style runs out before that he
 * chose «Buscar más a fondo, sin cambiar». While the smart queue has added fewer than [SONGS] songs to a queue whose style is known,
 * the engine searches the style deeper before it lets the style go (relaxation level 2, row 1723 follow-up). Pure.
 */
object StyleHold {
    const val SONGS = 100

    /** Whether the queue still holds its style: [lockedStyles] known (learned ones too, row 1670) and fewer than [SONGS] songs [added]. */
    fun holds(lockedStyles: Set<String>?, added: Int): Boolean = !lockedStyles.isNullOrEmpty() && added < SONGS
}
