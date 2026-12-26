package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.pages.MoodAndGenres
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.auraOpenDiscoveryList
import iad1tya.echo.music.ui.newui.rememberAuraGenreArtUrl
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.DiscoveryViewModel
import iad1tya.echo.music.viewmodels.MoodAndGenresViewModel
import iad1tya.echo.music.viewmodels.YouTubeBrowseViewModel

// Buscar ▸ a genre or a mood, on the TV (owner 2026-12-03: «cuando voy al apartado de búsqueda y elijo un género y quiero bajar,
// no puedo»). The genre's page was the phone's classic `YouTubeBrowseScreen` (a grid of `YouTubeGridItem`s under its own app
// bar), and Buscar's «Explorar» was the phone's `AuraExploreTab` — a LazyColumn of its own nested in a fixed 720 dp box of
// Buscar's list: the remote walked into a second scroller inside the first and could not get down past it. On the TV both are
// now ONE list each, of the TV's own focusable rows and shelves, like Spotify's «Explorar todo» and its category pages.

/** Genre tiles per row on the 960 dp design screen (Spotify's «Explorar todo»: four wide tiles). */
internal const val TV_GENRE_COLUMNS = 4

/** The rows of the genre grid: [columns] tiles each, keyed by section and row (YouTube repeats browse ids). Pure, for test. */
internal fun <T> tvGenreRows(items: List<T>, columns: Int): List<List<T>> = items.chunked(columns.coerceAtLeast(1))

/**
 * The mood / genre sections as rows of the caller's own list (never a list inside a list): a title per section, then rows
 * of [TvGenreTile]s. [onOpen] is the caller's (it logs its tap).
 */
internal fun LazyListScope.tvGenreSections(
    sections: List<MoodAndGenres>,
    keyPrefix: String,
    memory: TvFocusMemory,
    listState: LazyListState,
    onOpen: (MoodAndGenres.Item) -> Unit,
) {
    sections.forEachIndexed { sectionIndex, section ->
        itemsIndexed(
            tvGenreRows(section.items, TV_GENRE_COLUMNS),
            key = { rowIndex, _ -> "${keyPrefix}_row_${sectionIndex}_$rowIndex" },
        ) { rowIndex, row ->
            // The section's title belongs to its first row, so it never scrolls away from it.
            Column(Modifier.tvWholeOnly(listState, "${keyPrefix}_row_${sectionIndex}_$rowIndex").tvBringWhole()) {
                if (rowIndex == 0) TvSectionTitle(section.title, Modifier.padding(top = 8.dp, bottom = 4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TvLargeCardGap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.Edge, vertical = 7.dp)
                        // The remote comes back to the tile of this row it left from (the group is what it restores into).
                        .focusRestorer()
                        .focusGroup(),
                ) {
                    row.forEachIndexed { column, entry ->
                        val tileKey = "${keyPrefix}_${sectionIndex}_${rowIndex}_$column"
                        TvColourCard(
                            title = entry.title,
                            look = tvGenreLook(entry.stripeColor),
                            covers = listOfNotNull(rememberAuraGenreArtUrl(entry)),
                            coverSize = 78.dp,
                            listArt = true,
                            modifier = Modifier.weight(1f).height(TvGenreTileHeight).tvRemembered(memory, tileKey),
                            onClick = {
                                memory.key = tileKey
                                onOpen(entry)
                            },
                        )
                    }
                    repeat(TV_GENRE_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** A genre's card in YouTube Music's own colour for it, dark enough for its white name. */
internal fun tvGenreLook(stripeColor: Long): TvPosterLook {
    val colour = tvGroundOf(Color(stripeColor))
    return TvPosterLook(colour, tvShade(colour, 0.55f))
}

/** The YouTube browse route of a genre / mood, the phone's own (`AuraExploreTab`, Inicio's chips). */
internal fun tvGenreRoute(entry: MoodAndGenres.Item): String =
    "youtube_browse/${entry.endpoint.browseId}?params=${entry.endpoint.params}"

/**
 * «Estados de ánimo y géneros» on the TV (Inicio's «Ver todo»): the same [MoodAndGenresViewModel] and the same destination
 * per tile as the phone's screen, as one list of the TV's genre rows.
 */
@Composable
internal fun TvMoodAndGenresScreen(
    navController: NavController,
    viewModel: MoodAndGenresViewModel = hiltViewModel(),
) {
    val sections by viewModel.moodAndGenres.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val memory = rememberTvFocusMemory()
    memory.RestoreFocus(ready = sections != null || !isLoading)
    val wash = rememberTvPlayingTint()
    val listState = rememberLazyListState()
    val foot = with(LocalDensity.current) { TvPageFoot.toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(foot) { TvWholeSpec(foot) }) { LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 20.dp),
        modifier = Modifier
            .fillMaxSize()
            .tvGround()
            .tvCoverWash(wash)
            .focusRequester(memory.fallback)
            .focusRestorer(),
    ) {
        item(key = "tv_moods_header") {
            Text(
                text = stringResource(R.string.mood_and_genres),
                style = TvType.Title,
                color = TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp),
            )
        }
        val loaded = sections
        if (loaded == null) {
            item(key = "tv_moods_state") {
                if (isLoading) {
                    TvMessage(stringResource(R.string.tv_loading))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        TvMessage(stringResource(R.string.couldnt_load_recommendations))
                        TvPillButton(
                            text = stringResource(R.string.retry),
                            onClick = { ActionLog.tap(ActionId.TV_SEARCH_RETRY); viewModel.retry() },
                        )
                    }
                }
            }
        } else {
            tvGenreSections(loaded, "tv_moods", memory, listState) { entry ->
                ActionLog.tap(ActionId.SEARCHTAB_GENRE)
                navController.navigate(tvGenreRoute(entry))
            }
        }
    } }
}

/**
 * A genre / mood page on the TV (route `youtube_browse/…`): its title, then one shelf per section YouTube returns (Spotify's
 * category page), every card the TV's own — focusable, Left / Right along a shelf, Down / Up between shelves, the shelf
 * scrolled into view. Same [YouTubeBrowseViewModel] (and so the same explicit / video / Shorts filters) as the phone's grid;
 * OK and the long press do what the TV's other cards do.
 */
@Composable
internal fun TvBrowseScreen(
    navController: NavController,
    viewModel: YouTubeBrowseViewModel = hiltViewModel(),
    discoveryViewModel: DiscoveryViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val browseResult by viewModel.result.collectAsState()
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()
    val result = browseResult
    memory.RestoreFocus(ready = result != null)
    // G1 (owner 2026-12-06): Spotify's and Apple Music's lists of this mood or genre, as on the phone, below YouTube Music's own.
    if (result != null) discoveryViewModel.loadGenrePage(result.title)
    val spotifyLists by discoveryViewModel.genrePageSpotify.collectAsState()
    val appleLists by discoveryViewModel.genrePageApple.collectAsState()
    val spotifyTitle = stringResource(R.string.discovery_genre_spotify)
    val appleTitle = stringResource(R.string.discovery_genre_apple)
    // The page in the genre's own colour, its lists' covers fanned out beside its name.
    val covers = remember(result) {
        result?.items.orEmpty().asSequence().flatMap { it.items }.mapNotNull { it.thumbnail?.takeIf(String::isNotBlank) }.distinct().take(3).toList()
    }
    val tint = rememberTvCoverTint(covers.firstOrNull(), listArt = true).value
    val colour = if (covers.isEmpty()) TvColors.Ground else tvGroundOf(tint)
    val listState = rememberLazyListState()
    Column(Modifier.fillMaxSize().tvGround().tvColourPage(colour)) {
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = TvSpacing.Edge)) {
            Column(Modifier.fillMaxWidth(0.5f).padding(top = 14.dp)) {
                TvKicker(stringResource(R.string.mood_and_genres), color = TvColors.OnGround.copy(alpha = 0.8f))
                TvFitText(
                    text = result?.title.orEmpty(),
                    style = TvType.Page.copy(fontSize = 62.sp),
                    modifier = Modifier.padding(top = 4.dp).height(130.dp),
                    min = 22.sp,
                    lines = 2,
                )
            }
            covers.forEachIndexed { index, url ->
                AuraCover(
                    thumbnailUrl = url,
                    size = TvGenreFanCover,
                    seed = url,
                    shape = RoundedCornerShape(18.dp),
                    decodeTo = TV_LARGE_CARD_DECODE_PX,
                    listArt = true,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = (-12).dp - 104.dp * (covers.size - 1 - index), y = if (index == 1) (-8).dp else 6.dp)
                        .rotate(if (covers.size == 1) 0f else 11f * (index - 1)),
                )
            }
        }
        CompositionLocalProvider(LocalTvLargeCards provides true, LocalBringIntoViewSpec provides remember { TvWholeSpec(0f) }) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TvGenreShelfHeight)
                    .focusRequester(memory.fallback)
                    .focusRestorer(),
            ) {
                if (result == null) {
                    item(key = "tv_browse_loading") { TvMessage(stringResource(R.string.tv_loading)) }
                } else {
            result.items.forEachIndexed { index, section ->
                if (section.items.isEmpty()) return@forEachIndexed
                item(key = "tv_browse_section_$index") {
                    TvShelf(
                        title = section.title,
                        modifier = tvShelfRow(listState, "tv_browse_section_$index"),
                    ) {
                        itemsIndexed(section.items, key = { position, yt -> "${index}/${yt.id}/$position" }) { position, yt ->
                            val cardKey = "${index}/${yt.id}/$position"
                            TvCard(
                                tile = yt.toTvTile(kinds).copy(key = cardKey),
                                memory = memory,
                                active = yt.id == mediaMetadata?.id || yt.id == mediaMetadata?.album?.id,
                                onClick = { ActionLog.tap(ActionId.YTBROWSE_ITEM); actions.openYt(yt) },
                                onLongClick = { ActionLog.tap(ActionId.YTBROWSE_ITEM_MENU); actions.menuYt(yt) },
                            )
                        }
                    }
                }
            }
            // OK opens the list's songs matched on YouTube Music (never playback); a list tile has no YouTube menu.
            listOfNotNull(
                spotifyLists?.let { Triple("spotify", spotifyTitle, it) },
                appleLists?.let { Triple("apple", appleTitle, it) },
            ).forEach { (source, title, lists) ->
                item(key = "tv_browse_$source") {
                    TvShelf(
                        title = title,
                        modifier = tvShelfRow(listState, "tv_browse_$source"),
                    ) {
                        itemsIndexed(lists, key = { position, yt -> "$source/${yt.id}/$position" }) { position, yt ->
                            TvCard(
                                tile = yt.toTvTile(kinds).copy(key = "$source/${yt.id}/$position"),
                                memory = memory,
                                onClick = {
                                    ActionLog.tap(ActionId.YTBROWSE_ITEM)
                                    ArtistLists.keyOf(yt)?.let { key -> auraOpenDiscoveryList(navController, key, yt.title, yt.thumbnail) }
                                },
                            )
                        }
                    }
                }
            }
                }
            }
        }
    }
}

private val TvGenreFanCover = 160.dp

/** One shelf of a genre's page, whole: the page shows one at a time under its name. */
private val TvGenreShelfHeight = 268.dp
