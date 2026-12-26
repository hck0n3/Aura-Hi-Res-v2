package iad1tya.echo.music.viewmodels

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.utils.ArtistPageCache
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Row 2287 (owner 2026-12-26: the search answers of Aura PC in all of them): what the search offers while it is typed. YouTube
 * Music's own suggestions decide, best match first, and the page of the best match's artist fills in the rest: a full search for
 * half a word takes the letters as they are and answers with whatever is called exactly that. Port of Aura PC's
 * `ui/src/lib/searchstage.ts`. Pure.
 */
object SearchPrediction {
    /** How many of each the artist's page fills up to. What was suggested is never left out. */
    const val SONGS = 4
    const val ALBUMS = 3
    const val LISTS = 2

    /** The page is asked for once the typing pauses. */
    const val PAGE_PAUSE_MS = 300L

    /** Whose page fills in the rest: the best match itself, else who it is by, else an artist suggested. */
    fun artistOf(items: List<YTItem>): String? {
        val by = when (val hero = items.firstOrNull() ?: return null) {
            is ArtistItem -> return hero.id
            is SongItem -> hero.artists
            is AlbumItem -> hero.artists.orEmpty()
            is PlaylistItem -> emptyList()
        }
        return by.firstNotNullOfOrNull { it.id } ?: items.firstNotNullOfOrNull { (it as? ArtistItem)?.id }
    }

    /** What an artist's page has to fill in with. */
    data class Page(val artistId: String, val songs: List<SongItem>, val more: List<YTItem>)

    /** [keep] leaves out what is hidden. The page's first list of songs is the artist's most played. */
    fun page(artistId: String, page: ArtistPage, keep: (List<YTItem>) -> List<YTItem>): Page = Page(
        artistId = artistId,
        songs = keep(page.sections.firstOrNull { it.items.firstOrNull() is SongItem }?.items.orEmpty())
            .filterIsInstance<SongItem>().filterNot { it.isVideoSong },
        more = keep(page.sections.flatMap { it.items }).filterNot { it is SongItem },
    )

    /** The best match, then songs, albums, and artists or playlists: the suggested ones first in each. Each one once. */
    fun stage(items: List<YTItem>, page: Page?): List<YTItem> {
        val hero = items.firstOrNull() ?: return emptyList()
        val rest = items.drop(1)
        val fill = page?.takeIf { it.artistId == artistOf(items) }
        val more = fill?.more.orEmpty()
        val seen = hashSetOf(hero.id)
        fun take(suggested: List<YTItem>, fromPage: List<YTItem>, upTo: Int): List<YTItem> {
            val out = suggested.filter { seen.add(it.id) }
            return out + fromPage.filter { it.id !in seen }.distinctBy { it.id }.take((upTo - out.size).coerceAtLeast(0)).onEach { seen.add(it.id) }
        }
        val songs = take(rest.filterIsInstance<SongItem>(), fill?.songs.orEmpty(), SONGS)
        val albums = take(rest.filterIsInstance<AlbumItem>(), more.filterIsInstance<AlbumItem>(), ALBUMS)
        val people = rest.filterIsInstance<ArtistItem>()
        val playlists = rest.filterIsInstance<PlaylistItem>()
        val pagePlaylists = more.filterIsInstance<PlaylistItem>()
        val lists = take(
            people + playlists,
            if (people.isEmpty() && (playlists.isNotEmpty() || pagePlaylists.isNotEmpty())) pagePlaylists else more.filterIsInstance<ArtistItem>(),
            LISTS,
        )
        return listOf(hero) + songs + albums + lists
    }

    /** [stage] as [LiveSearchRules.sections] reads it: an artist's own songs go with the artist's card. */
    fun groups(items: List<YTItem>, page: Page?): List<List<YTItem>> {
        val stage = stage(items, page)
        val hero = stage.firstOrNull() ?: return emptyList()
        if (hero !is ArtistItem) return listOf(listOf(hero), stage)
        val own = (stage.filterIsInstance<SongItem>() + page?.takeIf { it.artistId == hero.id }?.songs.orEmpty())
            .filter { song -> !song.isVideoSong && song.artists.any { it.id == hero.id } }
            .distinctBy { it.id }
        return listOf(listOf(hero) + own.take(LiveSearchRules.TOP_SONGS), stage)
    }
}

/** The artist pages read while typing: the next letter of the same name, or going back to it, asks nothing. */
internal class SearchArtistPages(private val context: Context) {
    private val pages = object : LinkedHashMap<String, ArtistPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtistPage>?) = size > KEPT
    }

    /**
     * Null when it did not come. The one kept on disk serves while the artist page would not ask again either; a new one waits for
     * the typing to pause: the next key cancels it.
     */
    suspend fun of(artistId: String): ArtistPage? {
        synchronized(pages) { pages[artistId] }?.let { return it }
        val savedAt = ArtistPageCache.savedAt(context, artistId)
        val fresh = savedAt != null &&
            ArtistPageCache.keptIsEnough(savedAt, System.currentTimeMillis(), ArtistCompletedData.CHECK_EVERY_MS, saverOnMobile = false)
        val kept = if (fresh) ArtistPageCache.load(context, artistId) else null
        val page = kept ?: run {
            delay(SearchPrediction.PAGE_PAUSE_MS)
            val answer = YouTube.artist(artistId).getOrNull()
            currentCoroutineContext().ensureActive()
            answer?.also { ArtistPageCache.save(context, artistId, it) }
        }
        return page?.also { synchronized(pages) { pages[artistId] = it } }
    }

    private companion object {
        const val KEPT = 24
    }
}
