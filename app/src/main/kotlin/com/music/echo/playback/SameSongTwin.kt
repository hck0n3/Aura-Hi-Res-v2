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

    /** What an upload says after its title: «Song | official video», «Song // Album». */
    private val titleTail = Regex("""\s(\||//|•)\s?(.+)$""")

    /** Another recording or somebody else's: such a tail makes it another song. */
    private val otherTake = Regex(
        """\b(live|en vivo|ao vivo|directo|remix|cover|karaoke|instrumental|pista|acoustic|ac[uú]stic[oa]?|unplugged|sped up|slowed|nightcore|8d)\b""",
        RegexOption.IGNORE_CASE,
    )

    private val acoustic = Regex("""\b(acoustic|ac[uú]stic[oa]?|unplugged)\b""", RegexOption.IGNORE_CASE)

    /**
     * Row 2210, for when [pick] finds none: an upload by the same artist whose title is the song's plus a tail of its own («🌾🔥 CUANDO DIOS
     * ME HABLÓ EN EL CAMPO | Testimonio Musical Norteño Cristiano»). The length must match as in [pick]. Pure.
     */
    fun pickUpload(wanted: Wanted, candidates: List<SongItem>, exclude: Set<String> = emptySet()): SongItem? {
        val bare = candidates.mapNotNull { c ->
            val tail = titleTail.find(c.title) ?: return@mapNotNull null
            if (otherTake.containsMatchIn(tail.groupValues[2])) null else c.copy(title = c.title.substring(0, tail.range.first))
        }
        return pick(wanted, bare, exclude)?.let { twin -> candidates.first { it.id == twin.id } }
    }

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
