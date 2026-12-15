package iad1tya.echo.music.ui.newui

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import iad1tya.echo.music.R
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import iad1tya.echo.music.utils.discovery.GenreTileArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Owner 2026-12-15 («las otras tarjetas no salen con portadas… dinámicas, como las que salen recién instalado»): the cover of each
 * «Pedir música» suggestion card. Apple Music's own artwork for the mood or genre the card asks for (the same daily artwork the genre and
 * mood tiles show, [DiscoveryRepository.appleCategoryArt]); else the cover of the first YouTube Music playlist its words find. Two
 * cards never share one cover. Asked once when the page opens, nothing per frame.
 */
internal object MusicRequestIdeaArt {
    /** Each card's Apple room names (the English names [GenreTileArt] already reads), best first. */
    private val MOODS: Map<Int, List<String>> = mapOf(
        R.string.music_request_suggestion_study to listOf("Focus", "Chill"),
        R.string.music_request_suggestion_focus to listOf("Focus", "Motivation"),
        R.string.music_request_suggestion_gym to listOf("Fitness", "Motivation"),
        R.string.music_request_suggestion_sleep to listOf("Sleep", "Chill"),
        R.string.music_request_suggestion_drive to listOf("Commuting", "Feel Good"),
        R.string.music_request_suggestion_party to listOf("Party", "Motivation"),
        R.string.music_request_suggestion_morning to listOf("Feel Good", "Motivation"),
        R.string.music_request_suggestion_afternoon to listOf("Chill", "Feel Good"),
        R.string.music_request_suggestion_night to listOf("Love", "Chill"),
        R.string.music_request_suggestion_rain to listOf("Feeling Blue", "Chill"),
        R.string.music_request_suggestion_sunday to listOf("Chill", "Feel Good"),
        R.string.music_request_suggestion_cleaning to listOf("Motivation", "Feel Good"),
        R.string.music_request_suggestion_throwback to listOf("2000s"),
        R.string.music_request_suggestion_deepcuts to listOf("Indie", "Alternative"),
        R.string.music_request_suggestion_worship to listOf("Christian", "Gospel"),
    )

    /** A card's words → the first playlist cover they found (this run of the app only). */
    private val searched = ConcurrentHashMap<String, String>()

    /**
     * The cover of each card in [ideas] (its string resource and its words, in the order shown), by resource; a card with none is
     * left out and keeps its colour.
     */
    suspend fun covers(context: Context, ideas: List<Pair<Int, String>>): Map<Int, String> = withContext(Dispatchers.IO) {
        if (ideas.isEmpty()) return@withContext emptyMap()
        val reading = runCatching {
            DiscoveryRepository.appleCategoryArt(context, DiscoveryRepository.contentCountry(context))
        }.getOrNull()
        val apple = reading?.art.orEmpty()
        // Like the genre tiles: YouTube is asked only once every Apple room was read today (Apple not answering = no search per card).
        val online = reading?.complete == true && runCatching { GenreCache.mayUseNetwork(context) }.getOrDefault(false)
        val used = HashSet<String>()
        val out = HashMap<Int, String>()
        for ((res, words) in ideas) {
            val url = pick(MOODS[res].orEmpty(), apple, used)?.let(::auraGenreArtLarge)
                ?: if (online) playlistCover(words, used) else null
            if (url != null) {
                used += url
                out[res] = url
            }
        }
        out
    }

    /** The first of [moods] Apple has artwork for that no other card took. Pure. */
    internal fun pick(moods: List<String>, apple: Map<String, String>, used: Set<String>): String? =
        moods.firstNotNullOfOrNull { apple[GenreTileArt.normalize(it)]?.takeIf { url -> auraGenreArtLarge(url) !in used } }

    private suspend fun playlistCover(words: String, used: Set<String>): String? {
        searched[words]?.takeIf { it !in used }?.let { return it }
        val found = YouTube.search(words, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()
            ?.items?.filterIsInstance<PlaylistItem>()
            ?.firstNotNullOfOrNull { it.thumbnail?.takeIf { url -> url.isNotBlank() && url !in used } }
            ?: return null
        searched[words] = found
        return found
    }
}
