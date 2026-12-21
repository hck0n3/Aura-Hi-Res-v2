package iad1tya.echo.music.playback

/**
 * Owner 2026-12-21: «así como YouTube Premium, pregunte después de tres horas de reproducción continua si está allí
 * escuchando música, y si el usuario no responde luego de un minuto, pare la reproducción por completo», and «la música
 * la para desde que sale el aviso». The times are his; the service ([MusicService.stillListeningAsk]) applies them.
 */
object StillListeningPolicy {
    /** Continuous playback before «¿Sigues escuchando?»: three hours. */
    const val ASK_AFTER_MS = 3L * 60 * 60 * 1000

    /** How long the question waits for an answer before it closes with the music stopped: one minute. */
    const val ANSWER_WINDOW_MS = 60_000L
}
