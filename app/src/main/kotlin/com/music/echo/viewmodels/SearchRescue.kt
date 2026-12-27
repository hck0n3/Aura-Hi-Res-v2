package iad1tya.echo.music.viewmodels

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.SearchResult
import com.music.innertube.pages.SearchSummary
import com.music.innertube.pages.SearchSummaryPage
import com.music.innertube.retryableInnerTubeError
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.reportException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Row 2307: a search the user made, and its results when YouTube Music does not answer it. The suggestions are another service, which goes on answering when
 * the search is refused: what they name, and the music of the best match's artist, instead of an empty screen with an error.
 */
object SearchRescue {
    /** The search alone, with its retries: YouTube can leave it hanging and still answer the suggestions. */
    private const val SEARCH_WAIT_MS = 20_000L
    private const val SUGGESTIONS_WAIT_MS = 8_000L
    private const val PAGE_WAIT_MS = 8_000L
    private const val TRIES = 3
    private const val RETRY_MS = 700L

    /** What each shelf is called. */
    data class Titles(val top: String, val songs: String, val albums: String, val artists: String, val playlists: String)

    /** What «Todo» shows. A refusal is not repeated, a dropped connection is. Null only when nothing answers. */
    suspend fun summary(context: Context, query: String): SearchSummaryPage? {
        var found: SearchSummaryPage? = null
        withTimeoutOrNull(SEARCH_WAIT_MS) {
            for (attempt in 1..TRIES) {
                val answer = YouTube.searchSummary(query)
                found = answer.getOrNull()
                val error = answer.exceptionOrNull() ?: break
                reportException(error)
                if (!retryableInnerTubeError(error)) break
                delay(RETRY_MS * attempt)
            }
        }
        currentCoroutineContext().ensureActive()
        return found?.takeIf { it.summaries.isNotEmpty() } ?: page(context, query) ?: found
    }

    /** What a type chip shows. Null when nothing answers. */
    suspend fun filtered(context: Context, query: String, filter: YouTube.SearchFilter): SearchResult? {
        val answer = withTimeoutOrNull(SEARCH_WAIT_MS) { YouTube.search(query, filter) }
        currentCoroutineContext().ensureActive()
        answer?.exceptionOrNull()?.let(::reportException)
        return answer?.getOrNull() ?: page(context, query)?.let { only(it, filter) }
    }

    /** Null when the suggestions name nothing either. */
    private suspend fun page(context: Context, query: String): SearchSummaryPage? {
        val items = withTimeoutOrNull(SUGGESTIONS_WAIT_MS) { YouTube.searchSuggestions(query, asAccount = true).getOrNull() }
            ?.recommendedItems.orEmpty()
        val artistId = SearchPrediction.artistOf(items)
        val fill = artistId?.let { id -> withTimeoutOrNull(PAGE_WAIT_MS) { SearchArtistPages(context).of(id) } }
            ?.sections?.flatMap { it.items }.orEmpty()
        Timber.w("SEARCH_RESCUE suggested=%d artistPage=%d", items.size, fill.size)
        val titles = Titles(
            top = context.getString(R.string.top_result),
            songs = context.getString(R.string.songs),
            albums = context.getString(R.string.albums),
            artists = context.getString(R.string.artists),
            playlists = context.getString(R.string.playlists),
        )
        return shelves(items, fill, titles).takeIf { it.isNotEmpty() }?.let(::SearchSummaryPage)
    }

    /** The best match, then one shelf for each kind: the suggested ones first in each. Each one once. Pure. */
    fun shelves(items: List<YTItem>, fill: List<YTItem>, titles: Titles): List<SearchSummary> {
        val top = items.firstOrNull() ?: return emptyList()
        val rest = (items + fill).distinctBy { it.id }.filterNot { it.id == top.id }
        val (videos, songs) = rest.filterIsInstance<SongItem>().partition { it.isVideoSong }
        return listOf(
            SearchSummary(titles.top, listOf(top)),
            SearchSummary(titles.songs, songs),
            SearchSummary(titles.albums, rest.filterIsInstance<AlbumItem>()),
            SearchSummary(titles.artists, rest.filterIsInstance<ArtistItem>()),
            // As YouTube.searchSummary names it: SearchSummaryPage.filterVideoSongs knows the shelf by this title.
            SearchSummary("Videos", videos),
            SearchSummary(titles.playlists, rest.filterIsInstance<PlaylistItem>()),
        ).filter { it.items.isNotEmpty() }
    }

    /** What [page] has for one of the results' chips; null when it has nothing of that kind. Pure. */
    fun only(page: SearchSummaryPage, filter: YouTube.SearchFilter): SearchResult? {
        val items = page.summaries.flatMap { it.items }.filter { item ->
            when (filter) {
                YouTube.SearchFilter.FILTER_SONG -> item is SongItem && !item.isVideoSong
                YouTube.SearchFilter.FILTER_VIDEO -> item is SongItem && item.isVideoSong
                YouTube.SearchFilter.FILTER_ALBUM -> item is AlbumItem
                YouTube.SearchFilter.FILTER_ARTIST -> item is ArtistItem
                YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST -> item is PlaylistItem
                else -> false
            }
        }
        return items.takeIf { it.isNotEmpty() }?.let { SearchResult(it, continuation = null) }
    }
}
