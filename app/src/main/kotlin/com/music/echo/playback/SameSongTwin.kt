package iad1tya.echo.music.playback

import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV

/**
 * Owner 2026-12-15 («todo el contenido de YouTube tiene que ser reproducible»): when YouTube says a link is gone («Este video
 * no se encuentra disponible» from every client), the SAME song is very often still on YouTube Music under another link —
 * its official audio, the album track, another upload. This picks that twin from a song search: same song (title and lead
 * artist, the queue's own identity [NoRepeatKey.versionOf], so a live or remix version is never taken for the studio one),
 * a length within [DURATION_SLACK_S] when both are known, the official audio first. Pure.
 */
object SameSongTwin {
    const val DURATION_SLACK_S = 8

    data class Wanted(val id: String, val title: String, val artist: String?, val durationS: Int?)

    fun pick(wanted: Wanted, candidates: List<SongItem>): SongItem? {
        if (wanted.title.isBlank() || wanted.artist.isNullOrBlank()) return null
        val key = NoRepeatKey.versionOf(wanted.title, wanted.artist)
        return candidates
            .filter { it.id != wanted.id && it.id.isNotBlank() }
            .filter { NoRepeatKey.versionOf(it.title, it.artists.firstOrNull()?.name) == key }
            .filter { c ->
                val a = wanted.durationS?.takeIf { it > 0 }
                val b = c.duration?.takeIf { it > 0 }
                a == null || b == null || kotlin.math.abs(a - b) <= DURATION_SLACK_S
            }
            .sortedBy { if (it.musicVideoType == MUSIC_VIDEO_TYPE_ATV) 0 else 1 }
            .firstOrNull()
    }
}
