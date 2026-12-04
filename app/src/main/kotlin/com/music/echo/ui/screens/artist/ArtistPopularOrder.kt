package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.SongItem
import iad1tya.echo.music.viewmodels.reconKey

/**
 * Owner-approved idea «Populares en orden real»: the artist's popular songs ordered by what is most played on Spotify (its top tracks;
 * Apple Music's «Top Songs» when Spotify has none), not only by YouTube Music's list. The ranked songs go first, each one the YouTube
 * Music song of the same title (edition words aside, live apart) — or, when YouTube Music's list lacks it, the song the strict matching
 * found on YouTube Music ([Ranking.extra]); then the rest of YouTube Music's list in its order. The shelf keeps its length.
 */
object ArtistPopularOrder {

    /** Spotify's top tracks are 10; Apple's «Top Songs» shelf as many. */
    const val MAX_RANKED = 10

    /** [keys]: the ranked titles ([songKey]) in order; [extra]: by key, the YouTube Music song of a ranked one YouTube's list lacks. */
    @kotlinx.serialization.Serializable
    data class Ranking(val keys: List<String>, val extra: Map<String, SongItem> = emptyMap())

    /** One song title as the ranking compares it: [reconKey] (edition words dropped, live kept apart), accents and case aside. */
    fun songKey(title: String): String = ArtistDiscography.fold(reconKey(title))

    /** [songs] in the ranking's order, the same length; [songs] itself when there is nothing to rank by. */
    fun reorder(songs: List<SongItem>, ranking: Ranking?): List<SongItem> {
        if (ranking == null || ranking.keys.isEmpty() || songs.isEmpty()) return songs
        val used = HashSet<String>()
        val top = ranking.keys.mapNotNull { key ->
            val song = songs.firstOrNull { it.id !in used && songKey(it.title) == key } ?: ranking.extra[key]?.takeIf { it.id !in used }
            song?.also { used += it.id }
        }
        if (top.isEmpty()) return songs
        return (top + songs.filter { it.id !in used }).take(songs.size)
    }
}
