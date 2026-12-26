package iad1tya.echo.music.ui.tv

import android.widget.Toast
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.SuggestionRegionKey
import iad1tya.echo.music.constants.SuggestionRegionSlugToName
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionAlbum
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionArtist
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionMatch
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionTrack
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionsViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.systemRegionCode
import iad1tya.echo.music.viewmodels.ExploreViewModel

// Buscar ▸ «Tendencias» and «Álbumes nuevos» on the TV. They were the phone's `AuraTrendingTab` / `AuraNewAlbumsTab` — each a
// LazyColumn / grid of its own nested in a fixed 720 dp box of Buscar's list, taller than the 540 dp screen: the remote walked
// into a second scroller inside the first (the bug class «Explorar» had, 51aba7fc). Now their shelves and rows are rows of
// Buscar's own list, built from the SAME view models, with the same taps, toasts and destinations.

/** What «Tendencias» shows and does: the Aura tab's own [SuggestionsViewModel] and calls. */
internal class TvTrending(
    val youtubeTop: List<SuggestionTrack>?,
    val tracks: List<SuggestionTrack>?,
    val albums: List<SuggestionAlbum>?,
    val artists: List<SuggestionArtist>?,
    val videos: List<SuggestionTrack>?,
    val isLoading: Boolean,
    val isManualLoading: Boolean,
    val regionLabel: String?,
    val appleChartsUrl: (String) -> String,
    val onTrack: (SuggestionTrack) -> Unit,
    val onVideo: (SuggestionTrack) -> Unit,
    val onAlbum: (SuggestionAlbum) -> Unit,
    val onArtist: (SuggestionArtist) -> Unit,
    val onMore: (String) -> Unit,
    val onRetry: () -> Unit,
) {
    val everythingEmpty: Boolean
        get() = tracks == null && artists == null && albums == null && videos == null && youtubeTop == null
}

/**
 * «Tendencias»' state, as `AuraTrendingTab` reads it: the same region preference and refresh, the same background
 * pre-resolution of the Apple entries (cancelled when the tab leaves), the same toasts before each slow resolve.
 */
@Composable
internal fun rememberTvTrending(
    navController: NavController,
    viewModel: SuggestionsViewModel = hiltViewModel(),
): TvTrending {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val playerConnection = LocalPlayerConnection.current
    val tracks by viewModel.suggestionTracks.collectAsState()
    val artists by viewModel.suggestionArtists.collectAsState()
    val albums by viewModel.suggestionAlbums.collectAsState()
    val videos by viewModel.suggestionVideos.collectAsState()
    val youtubeTop by viewModel.youtubeTopTracks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isManualLoading by viewModel.isManualLoading.collectAsState()
    val (regionCode) = rememberPreference(key = SuggestionRegionKey, defaultValue = "system")

    LaunchedEffect(regionCode) { viewModel.refresh(regionCode) }
    LaunchedEffect(tracks, videos) {
        viewModel.prewarm(tracks.orEmpty().take(29), SuggestionMatch.Kind.SONG)
        viewModel.prewarm(videos.orEmpty(), SuggestionMatch.Kind.VIDEO)
    }

    return TvTrending(
        youtubeTop = youtubeTop,
        tracks = tracks,
        albums = albums,
        artists = artists,
        videos = videos,
        isLoading = isLoading,
        isManualLoading = isManualLoading,
        regionLabel = SuggestionRegionSlugToName[regionCode],
        appleChartsUrl = { path ->
            val code = if (regionCode == "system") systemRegionCode() else regionCode.lowercase()
            "https://music.apple.com/$code/charts$path"
        },
        onTrack = { track ->
            Toast.makeText(context, context.getString(R.string.aura_trending_loading_item, track.title), Toast.LENGTH_SHORT).show()
            viewModel.playTrack(track, playerConnection)
        },
        onVideo = { video ->
            Toast.makeText(context, "Cargando video ${video.title}...", Toast.LENGTH_SHORT).show()
            viewModel.playVideo(video, playerConnection)
        },
        onAlbum = { album ->
            Toast.makeText(context, context.getString(R.string.aura_trending_loading_item, album.title), Toast.LENGTH_SHORT).show()
            viewModel.navigateToAlbum(album, navController)
        },
        onArtist = { artist ->
            Toast.makeText(context, context.getString(R.string.aura_trending_loading_item, artist.name), Toast.LENGTH_SHORT).show()
            viewModel.navigateToArtist(artist, navController)
        },
        onMore = { url -> uriHandler.openUri(url) },
        onRetry = { viewModel.refresh(regionCode, force = true) },
    )
}

/** A chart entry as a TV card: the chart position, then the artist (the phone's rank badge, in words). */
private fun suggestionTile(key: String, rank: Int, title: String, artist: String?, artworkUrl: String?, round: Boolean = false): TvTile =
    TvTile(key = key, title = title, subtitle = tvSubtitle("#$rank", artist), artworkUrl = artworkUrl, round = round)

/** «Tendencias»' shelves as rows of the caller's list: the Aura tab's five shelves, its states and its source line. */
internal fun LazyListScope.tvTrendingShelves(trending: TvTrending, memory: TvFocusMemory, listState: LazyListState) {
    if (trending.isLoading && !trending.isManualLoading && trending.everythingEmpty) {
        item(key = "tv_trending_loading") { TvMessage(stringResource(R.string.tv_loading)) }
    }
    trending.youtubeTop?.takeIf { it.isNotEmpty() }?.let { list ->
        item(key = "tv_trending_yt") {
            TvTrackShelf(stringResource(R.string.trending_top_global), "tv_trend_yt", list, memory, trending.onTrack, tvShelfRow(listState, "tv_trending_yt")) {
                trending.onMore("https://music.youtube.com/charts")
            }
        }
    }
    trending.tracks?.takeIf { it.isNotEmpty() }?.let { list ->
        item(key = "tv_trending_apple") {
            val title = listOfNotNull(stringResource(R.string.trending_apple_top), trending.regionLabel).joinToString(" · ")
            TvTrackShelf(title, "tv_trend_apple", list, memory, trending.onTrack, tvShelfRow(listState, "tv_trending_apple")) { trending.onMore(trending.appleChartsUrl("")) }
        }
    }
    trending.albums?.takeIf { it.isNotEmpty() }?.let { list ->
        item(key = "tv_trending_albums") {
            TvShelf(title = stringResource(R.string.trending_albums), modifier = tvShelfRow(listState, "tv_trending_albums")) {
                itemsIndexed(list, key = { index, _ -> "tv_trend_album/$index" }) { index, album ->
                    TvCard(
                        tile = suggestionTile("tv_trend_album/$index", album.rank, album.title, album.artist, album.thumbnailUrl),
                        memory = memory,
                        onClick = { ActionLog.tap(ActionId.SEARCHTAB_ALBUM); trending.onAlbum(album) },
                    )
                }
                item(key = "more") {
                    TvSeeMore { ActionLog.tap(ActionId.SEARCHTAB_ALBUMS_SEE_MORE); trending.onMore(trending.appleChartsUrl("/albums")) }
                }
            }
        }
    }
    trending.artists?.takeIf { it.isNotEmpty() }?.let { list ->
        item(key = "tv_trending_artists") {
            TvShelf(title = stringResource(R.string.trending_artists), modifier = tvShelfRow(listState, "tv_trending_artists")) {
                itemsIndexed(list, key = { index, _ -> "tv_trend_artist/$index" }) { index, artist ->
                    TvCard(
                        tile = suggestionTile("tv_trend_artist/$index", artist.rank, artist.name, null, artist.thumbnailUrl, round = true),
                        memory = memory,
                        onClick = { ActionLog.tap(ActionId.SEARCHTAB_ARTIST); trending.onArtist(artist) },
                    )
                }
            }
        }
    }
    trending.videos?.takeIf { it.isNotEmpty() }?.let { list ->
        item(key = "tv_trending_videos") {
            TvTrackShelf(stringResource(R.string.trending_videos), "tv_trend_video", list, memory, trending.onVideo, tvShelfRow(listState, "tv_trending_videos")) {
                trending.onMore(trending.appleChartsUrl("/videos"))
            }
        }
    }
    if (trending.everythingEmpty && !trending.isLoading) {
        item(key = "tv_trending_empty") {
            TvStateWithRetry(stringResource(R.string.trending_none), trending.onRetry)
        }
    }
    if (!trending.everythingEmpty) {
        item(key = "tv_trending_source") { TvMessage(stringResource(R.string.trending_source_apple)) }
    }
}

/** A shelf of chart songs or videos and its «Ver más» at the end, the Aura tab's `AuraTrackShelf`. */
@Composable
private fun TvTrackShelf(
    title: String,
    keyPrefix: String,
    tracks: List<SuggestionTrack>,
    memory: TvFocusMemory,
    onTrack: (SuggestionTrack) -> Unit,
    modifier: Modifier,
    onMore: () -> Unit,
) {
    TvShelf(title = title, modifier = modifier) {
        itemsIndexed(tracks, key = { index, _ -> "$keyPrefix/$index" }) { index, track ->
            TvCard(
                tile = suggestionTile("$keyPrefix/$index", track.rank, track.title, track.artist, track.thumbnailUrl),
                memory = memory,
                onClick = { ActionLog.tap(ActionId.SEARCHTAB_TRACK); onTrack(track) },
            )
        }
        item(key = "more") {
            TvSeeMore { ActionLog.tap(ActionId.SEARCHTAB_TRACKS_SEE_MORE); onMore() }
        }
    }
}

/** A shelf that is a row of a longer list: scrolled to and drawn only as a whole. */
internal fun tvShelfRow(state: LazyListState, key: Any): Modifier =
    Modifier.tvWholeOnly(state, key).tvBringWhole().padding(top = 6.dp, bottom = TvSpacing.ShelfGap)

/** The shelf's «Ver más», the Aura shelf's last pill: halfway down the cards, as on the phone. */
@Composable
private fun TvSeeMore(onClick: () -> Unit) {
    TvPillButton(
        text = stringResource(R.string.trending_see_more),
        onClick = onClick,
        modifier = Modifier.padding(top = TvLargeCardWidth / 2 - TvControlHeight / 2),
    )
}

/** An empty or failed tab: the message and «Reintentar» (the Explorar tab's state block). */
@Composable
private fun TvStateWithRetry(text: String, onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        TvMessage(text)
        TvPillButton(
            text = stringResource(R.string.retry),
            onClick = { ActionLog.tap(ActionId.TV_SEARCH_RETRY); onRetry() },
        )
    }
}

/** What «Álbumes nuevos» shows: the Aura tab's own [ExploreViewModel] (the same albums, filters and honest error). */
internal class TvNewAlbums(
    val albums: List<AlbumItem>?,
    val isLoading: Boolean,
    val loadFailed: Boolean,
    val playingAlbumId: String?,
    val onRetry: () -> Unit,
)

@Composable
internal fun rememberTvNewAlbums(viewModel: ExploreViewModel = hiltViewModel()): TvNewAlbums {
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by (playerConnection?.mediaMetadata?.collectAsState() ?: remember { mutableStateOf(null) })
    val explorePage by viewModel.explorePage.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val loadFailed by viewModel.loadFailed.collectAsState()
    return TvNewAlbums(
        albums = explorePage?.newReleaseAlbums,
        isLoading = isLoading,
        loadFailed = loadFailed,
        playingAlbumId = mediaMetadata?.album?.id,
        onRetry = viewModel::retry,
    )
}

/**
 * «Álbumes nuevos» as rows of the caller's list ([TV_LARGE_CARDS_PER_ROW] cards each), the Aura tab's grid: OK opens the album, a
 * long press its menu ([TvItemActions], the same `album/` route and `YouTubeAlbumMenu`), the album playing outlined.
 */
internal fun LazyListScope.tvNewAlbumRows(
    newAlbums: TvNewAlbums,
    memory: TvFocusMemory,
    kinds: TvKinds,
    actions: TvItemActions,
    listState: LazyListState,
) {
    val albums = newAlbums.albums
    when {
        newAlbums.isLoading && albums.isNullOrEmpty() -> item(key = "tv_new_albums_state") { TvMessage(stringResource(R.string.tv_loading)) }
        albums.isNullOrEmpty() -> item(key = "tv_new_albums_state") {
            TvStateWithRetry(
                stringResource(if (newAlbums.loadFailed) R.string.couldnt_load_new_releases else R.string.no_new_releases),
                newAlbums.onRetry,
            )
        }
        else -> itemsIndexed(
            albums.distinctBy { it.id }.chunked(TV_LARGE_CARDS_PER_ROW),
            key = { rowIndex, _ -> "tv_new_albums_row_$rowIndex" },
        ) { rowIndex, row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(TvLargeCardGap),
                modifier = Modifier
                    .tvWholeOnly(listState, "tv_new_albums_row_$rowIndex")
                    .tvBringWhole()
                    .fillMaxWidth()
                    .padding(horizontal = TvSpacing.Edge, vertical = 8.dp)
                    // The remote comes back to the card of this row it left from.
                    .focusRestorer()
                    .focusGroup(),
            ) {
                row.forEach { album ->
                    TvCard(
                        tile = album.toTvTile(kinds),
                        memory = memory,
                        active = newAlbums.playingAlbumId == album.id,
                        onClick = { ActionLog.tap(ActionId.SEARCHTAB_NEW_ALBUM); actions.openYt(album) },
                        onLongClick = { ActionLog.tap(ActionId.SEARCHTAB_NEW_ALBUM_MENU); actions.menuYt(album) },
                    )
                }
            }
        }
    }
}
