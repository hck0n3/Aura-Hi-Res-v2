package iad1tya.echo.music.playback

import android.os.SystemClock
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.reco.RouteTaste
import timber.log.Timber

/**
 * Row 1690 — one song ended ([learnListening], player thread, field reads only): its pace from what «Transición DJ» already knows of
 * it (its genre class, its measured tempo; nothing measured or looked up here) feeds the session's [SessionMoment.Tracker]. Logs the
 * moment id and a count only, never the song.
 */
internal fun MusicService.noteMomentSong(id: String, heard: Boolean, route: RouteTaste.Route?, nowMs: Long) {
    val genre = djMix.genreClass[id]
    val tempo = djMix.facts[id]?.let { QueueEnergy.tempoOf(it.bpmA, it.bpmZ) }
    val change = listenLearning.moment.onSong(
        pace = SessionMoment.paceOf(genre, tempo),
        heard = heard,
        hour = java.time.LocalTime.now().hour,
        speaker = route == RouteTaste.Route.SPEAKER,
        nowMs = nowMs,
    ) ?: return
    Timber.tag(TAG).i("QUEUE moment %s -> %s votes=%d", change.from?.key ?: "none", change.to?.key ?: "none", change.votes)
}

/** Row 1690 — the user's pick in the queue's «Momento» chip (null = «Quitar»): sticks for the session. Player thread. */
internal fun MusicService.chooseSessionMoment(moment: SessionMoment.Moment?) {
    listenLearning.moment.choose(moment, SystemClock.elapsedRealtime())
    Timber.tag(TAG).i("QUEUE moment chosen=%s", moment?.key ?: "none")
}
