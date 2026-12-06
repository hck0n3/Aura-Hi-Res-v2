package iad1tya.echo.music.playback

/**
 * Registry row ROWNPA (owner 2026-12-06: «en cualquier lado de donde yo esté reproduciendo me permita volver a la canción
 * anterior», and he chose «Las dos cosas»). When the queue has nothing before the current song — a new queue started from Buscar,
 * Inicio, a radio, a mix… — «Anterior» goes back to the song that was playing before it. The 3 s rule stays: past it, the first
 * tap restarts the song. Pure: [MusicService.seekToSongBeforeQueue] reads the player and makes the move.
 */
object PreviousSongRecall {
    /** Songs read from the listening history after a process start (newest first): the current song may be the first one. */
    const val HISTORY_CANDIDATES = 2

    /**
     * Index in [candidateIds] of the song to go back to, or null to do what «Anterior» always did.
     *
     * [restartsPastThreshold]: true for the «Anterior» that restarts the song past [maxSeekToPreviousMs] (media3 `seekToPrevious`:
     * the player, the notification, the widget); false for the gestures that always meant the previous song
     * (`seekToPreviousMediaItem`: the mini player, the swipes, the ambient screen).
     */
    fun pick(
        restartsPastThreshold: Boolean,
        positionMs: Long,
        maxSeekToPreviousMs: Long,
        hasPreviousItem: Boolean,
        currentId: String?,
        candidateIds: List<String>,
    ): Int? {
        if (hasPreviousItem) return null
        if (restartsPastThreshold && positionMs > maxSeekToPreviousMs) return null
        return candidateIds.indexOfFirst { it.isNotEmpty() && it != currentId }.takeIf { it >= 0 }
    }
}
