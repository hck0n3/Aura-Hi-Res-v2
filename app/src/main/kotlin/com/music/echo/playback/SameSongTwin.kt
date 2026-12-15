package iad1tya.echo.music.playback

import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV

/**
 * Owner 2026-12-15 («todo el contenido de YouTube tiene que ser reproducible»): when YouTube says a link is gone («Este video
 * no se encuentra disponible» from every client), the SAME song is very often still on YouTube Music under another link —
 * its official audio, the album track, another upload. This picks that twin from a song search: same song (title and lead
 * artist, the queue's own identity [NoRepeatKey.versionOf], so a live or remix version is never taken for the studio one),
 * an acoustic / unplugged take only for an acoustic one (the queue key folds those), both lengths known and within
 * [DURATION_SLACK_S], never an id in [exclude], the official audio first. Pure.
 */
object SameSongTwin {
    const val DURATION_SLACK_S = 8

    data class Wanted(val id: String, val title: String, val artist: String?, val durationS: Int?)

    private val acoustic = Regex("""\b(acoustic|ac[uú]stic[oa]?|unplugged)\b""", RegexOption.IGNORE_CASE)

    fun pick(wanted: Wanted, candidates: List<SongItem>, exclude: Set<String> = emptySet()): SongItem? {
        if (wanted.title.isBlank() || wanted.artist.isNullOrBlank()) return null
        val wantedS = wanted.durationS?.takeIf { it > 0 } ?: return null
        val key = NoRepeatKey.versionOf(wanted.title, wanted.artist)
        val wantedAcoustic = acoustic.containsMatchIn(wanted.title)
        return candidates
            .filter { it.id != wanted.id && it.id.isNotBlank() && it.id !in exclude }
            .filter { NoRepeatKey.versionOf(it.title, it.artists.firstOrNull()?.name) == key }
            .filter { acoustic.containsMatchIn(it.title) == wantedAcoustic }
            .filter { c ->
                val b = c.duration?.takeIf { it > 0 }
                b != null && kotlin.math.abs(wantedS - b) <= DURATION_SLACK_S
            }
            .sortedBy { if (it.musicVideoType == MUSIC_VIDEO_TYPE_ATV) 0 else 1 }
            .firstOrNull()
    }
}
