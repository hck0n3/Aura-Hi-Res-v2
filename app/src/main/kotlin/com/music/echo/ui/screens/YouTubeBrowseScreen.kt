

package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.GridThumbnailHeight
import iad1tya.echo.music.constants.SmallGridThumbnailHeight
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.newui.AURA_WIDE_HERO_MIN_WIDTH
import iad1tya.echo.music.ui.newui.AuraAlbumHero
import iad1tya.echo.music.ui.newui.AuraBitChordHomeScope
import iad1tya.echo.music.ui.newui.AuraChip
import iad1tya.echo.music.ui.newui.AuraCoverFocusEffect
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraDetailBackButton
import iad1tya.echo.music.ui.newui.AuraEmpty
import iad1tya.echo.music.ui.newui.AuraGenreFeaturedCard
import iad1tya.echo.music.ui.newui.AuraGenrePageHeader
import iad1tya.echo.music.ui.newui.AuraGroupedYtItemShelves
import iad1tya.echo.music.ui.newui.AuraHomeShelfSkeleton
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AURA_BITCHORD_GUTTER
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.AuraWideTop
import iad1tya.echo.music.ui.newui.ScrollStateBusReporter
import iad1tya.echo.music.ui.newui.auraGenreArtLarge
import iad1tya.echo.music.ui.newui.auraGenreFaces
import iad1tya.echo.music.ui.newui.auraGenreFeatured
import iad1tya.echo.music.ui.newui.auraOpenDiscoveryList
import iad1tya.echo.music.ui.newui.auraPlaySeasonalList
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.auraStatusBarPadding
import iad1tya.echo.music.ui.newui.novedadesPlayRelease
import iad1tya.echo.music.ui.newui.rememberAuraBloomForCover
import iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale
import iad1tya.echo.music.ui.newui.rememberAuraSearchDialPhone
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.viewmodels.DiscoveryViewModel
import iad1tya.echo.music.viewmodels.YouTubeBrowseViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun YouTubeBrowseScreen(
    navController: NavController,
    viewModel: YouTubeBrowseViewModel = hiltViewModel(),
    discoveryViewModel: DiscoveryViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val browseResult by viewModel.result.collectAsState()
    val failed by viewModel.failed.collectAsState()

    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    // «Tamaño de la cuadrícula» still acts here: the ratio the classic grid shrank by.
    val cardScale = if (gridItemSize == GridItemSize.BIG) 1f else SmallGridThumbnailHeight / GridThumbnailHeight
    // Owner 2026-12-09 («ese estilo y distribución para cuando entro en un género»): in the new design the new Inicio's card sizes,
    // one row per shelf and songs in pages of four ([AuraGroupedYtItemShelves.newHomeScale]). Null = the previous design.
    val newHomeScale = rememberAuraNewHomeScale()
    // Row 1114 (owner 2026-12-12, «C · Dial» on the phone): a header plate with the cover and the big title, small-capital shelf
    // titles and the songs in a plate (the new Inicio's phone look, [AuraBitChordHomeScope]). Tablet, wide, TV, car and the
    // previous design keep the page as it was.
    val dial = rememberAuraSearchDialPhone()

    val listState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }

    val result = browseResult
    // G1 (owner 2026-12-06): Spotify's and Apple Music's lists of this mood or genre, asked once YouTube Music's own is shown.
    if (result != null) discoveryViewModel.loadGenrePage(result.title)
    val spotifyLists by discoveryViewModel.genrePageSpotify.collectAsState()
    val appleLists by discoveryViewModel.genrePageApple.collectAsState()
    // A section's shelves key their cards by id, and YouTube can send one item twice in a section.
    val sections = remember(result) {
        result?.items.orEmpty().map { it.title to it.items.distinctBy { item -> item.id } }.filter { it.second.isNotEmpty() }
    }
    // The page's image is the one its tile showed: the genre's own artwork, else the cover of the page's first playlist.
    val heroUrl = remember(result) {
        result?.let { page ->
            auraGenreArtLarge(page.title?.let { DiscoveryRepository.peekCategoryTileArt(it, viewModel.browseId, viewModel.params) })
                ?: page.items.asSequence().flatMap { it.items }.filterIsInstance<PlaylistItem>().firstNotNullOfOrNull { it.thumbnail }
        }
    }
    // Row 360: the page wears its own image's colours (not the song playing) while it is shown.
    // Row 1028: a genre page is not an artist / album / playlist page — the new design's flat tone stays the song playing's.
    // Row 1236 (owner: «Sí, en todas»): the image is the first playlist's own picture (not the genre's artwork) — YouTube's 2×2
    // collage shows as its first cover, and the page wears that cover's colours.
    val heroListArt = remember(result, heroUrl) {
        heroUrl != null && result?.items.orEmpty().any { section -> section.items.any { it is PlaylistItem && it.thumbnail == heroUrl } }
    }
    AuraCoverFocusEffect(heroUrl, detailPage = false, listArt = heroListArt)
    // Row 1400 (owner 2026-12-16, «Opción C — Mezcla», the dial phone): a few of the page's artists over the cover, its first
    // playlist as a featured card, and chips that filter the page to one of its sections («Todo»: the whole page).
    val genreFaces = remember(sections) { auraGenreFaces(sections.map { it.second }) }
    val featured = remember(sections, heroUrl) { auraGenreFeatured(sections.map { it.second }, heroUrl) }
    var genreChip by rememberSaveable { mutableStateOf<String?>(null) }
    val spotifyChip = stringResource(R.string.discovery_genre_spotify)
    val appleChip = stringResource(R.string.discovery_genre_apple)
    val chips = if (dial) {
        sections.mapIndexedNotNull { index, (title, _) -> title?.takeIf { it.isNotBlank() }?.let { "yt_$index" to it } } +
            listOfNotNull(spotifyLists?.let { "spotify" to spotifyChip }, appleLists?.let { "apple" to appleChip })
    } else emptyList()
    val shownChip = genreChip?.takeIf { key -> chips.size >= 2 && chips.any { it.first == key } }
    val bloom = rememberAuraBloomForCover(heroUrl, mediaMetadata?.id, listArt = heroListArt)

    val insets = LocalPlayerAwareWindowInsets.current
    val bottomPad = insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() + 24.dp

    val openItem: (YTItem) -> Unit = { item ->
        ActionLog.tap(ActionId.YTBROWSE_ITEM)
        when (item) {
            is SongItem -> {
                if (item.id == mediaMetadata?.id) {
                    playerConnection.togglePlayPause()
                } else {
                    playerConnection.playQueue(
                        YouTubeQueue.radio(item.toMediaMetadata())
                    )
                }
            }
            is AlbumItem -> navController.navigate("album/${item.id}")
            is ArtistItem -> navController.navigate("artist/${item.id}")
            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
        }
    }
    val openItemMenu: (YTItem) -> Unit = { item ->
        ActionLog.tap(ActionId.YTBROWSE_ITEM_MENU)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            when (item) {
                is SongItem ->
                    YouTubeSongMenu(
                        song = item,
                        navController = navController,
                        onDismiss = menuState::dismiss,
                    )
                is AlbumItem ->
                    YouTubeAlbumMenu(
                        albumItem = item,
                        navController = navController,
                        onDismiss = menuState::dismiss,
                    )
                is ArtistItem ->
                    YouTubeArtistMenu(
                        artist = item,
                        onDismiss = menuState::dismiss,
                    )
                is PlaylistItem ->
                    YouTubePlaylistMenu(
                        playlist = item,
                        coroutineScope = coroutineScope,
                        onDismiss = menuState::dismiss,
                    )
            }
        }
    }
    // A Spotify or Apple Music list opens its songs matched on YouTube Music; it never starts playback and has no YouTube menu.
    val openList: (YTItem) -> Unit = { item ->
        ActionLog.tap(ActionId.YTBROWSE_ITEM)
        ArtistLists.keyOf(item)?.let { key -> auraOpenDiscoveryList(navController, key, item.title, item.thumbnail) }
    }

    AuraTvFocusScope {
        Box(
            Modifier
                .fillMaxSize()
                .auraScreenBackground(bloom, intensity = 0.40f),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = bottomPad),
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
                    .tvFocusRestorer(),
            ) {
                if (result == null && failed) {
                    item(key = "ytbrowse_failed", contentType = "ytbrowse_failed") {
                        Column {
                            Spacer(Modifier.height(auraStatusBarPadding() + 72.dp))
                            AuraEmpty(
                                text = stringResource(R.string.aura_pane_load_failed),
                                actionLabel = stringResource(R.string.retry),
                                onAction = { ActionLog.tap(ActionId.YTBROWSE_RETRY); viewModel.retry() },
                            )
                        }
                    }
                } else if (result == null) {
                    item(key = "ytbrowse_skeleton", contentType = "ytbrowse_skeleton") {
                        Column {
                            Spacer(Modifier.height(auraStatusBarPadding() + 56.dp))
                            ShimmerHost {
                                AuraHomeShelfSkeleton(cardScale = cardScale)
                                AuraHomeShelfSkeleton(cardScale = cardScale)
                            }
                        }
                    }
                } else {
                    item(key = "ytbrowse_hero", contentType = "ytbrowse_hero") {
                        val pageTitle: @Composable (Dp) -> Unit = { sidePad ->
                            val title = result.title
                            if (!title.isNullOrBlank()) {
                                Text(
                                    text = title,
                                    style = AuraType.ScreenTitle,
                                    color = AuraPalette.OnGround,
                                    maxLines = 2,
                                    overflow = AuraDefaultOverflow,
                                    modifier = Modifier.padding(horizontal = sidePad),
                                )
                            }
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            if (dial && (heroUrl != null || !result.title.isNullOrBlank())) {
                                // Row 1400 (replaces row 1114's plate): the cover across the width under the floating back button,
                                // dissolving into the page, with «GÉNERO», the big title and the page's artists' faces.
                                AuraGenrePageHeader(
                                    title = result.title,
                                    imageUrl = heroUrl,
                                    listArt = heroListArt,
                                    faces = genreFaces,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            } else if (heroUrl == null) {
                                // No image: the title alone, below the floating back button.
                                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Spacer(Modifier.height(auraStatusBarPadding() + 56.dp))
                                    pageTitle(32.dp)
                                }
                            } else if (maxWidth >= AURA_WIDE_HERO_MIN_WIDTH) {
                                AuraWideTop(
                                    thumbnailUrl = heroUrl,
                                    seed = heroUrl,
                                    listArt = heroListArt,
                                    lean = rememberLeanMode(),
                                    modifier = Modifier.padding(bottom = 8.dp),
                                    info = { pageTitle(0.dp) },
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    AuraAlbumHero(
                                        thumbnailUrl = heroUrl,
                                        albumId = null,
                                        canvasPrimaryUrl = null,
                                        canvasFallbackUrl = null,
                                        canvasEnabled = false,
                                        isPlaying = false,
                                        listState = listState,
                                        seed = heroUrl,
                                        listArt = heroListArt,
                                    )
                                    pageTitle(32.dp)
                                }
                            }
                        }
                    }

                    // Row 1400: «Todo» and one chip per titled section and per Spotify / Apple Music shelf, on the dial phone when the
                    // page has two or more of them. A chip shows only its section; «Todo» (or the chip tapped again) the whole page.
                    if (chips.size >= 2) {
                        item(key = "ytbrowse_chips", contentType = "ytbrowse_chips") {
                            AuraBitChordHomeScope(enabled = dial, phone = dial) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusRestorer(),
                                ) {
                                    item(key = "ytbrowse_chip_all") {
                                        AuraChip(
                                            text = stringResource(R.string.filter_all),
                                            selected = shownChip == null,
                                            onClick = { ActionLog.tap(ActionId.YTBROWSE_CHIP); genreChip = null },
                                        )
                                    }
                                    items(chips, key = { it.first }) { (key, label) ->
                                        AuraChip(
                                            text = label,
                                            selected = shownChip == key,
                                            onClick = {
                                                ActionLog.tap(ActionId.YTBROWSE_CHIP)
                                                genreChip = if (shownChip == key) null else key
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // Row 1400: the page's first playlist, large; ▶ plays it as Inicio's seasonal lists do, a tap opens it.
                    if (dial && shownChip == null && featured != null) {
                        item(key = "ytbrowse_featured", contentType = "ytbrowse_featured") {
                            AuraGenreFeaturedCard(
                                playlist = featured,
                                onOpen = { openItem(featured) },
                                onMenu = { openItemMenu(featured) },
                                onPlay = {
                                    ActionLog.tap(ActionId.YTBROWSE_FEATURED_PLAY)
                                    auraPlaySeasonalList(playerConnection, featured)
                                },
                                modifier = Modifier
                                    .animateItem()
                                    .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp, bottom = 8.dp),
                            )
                        }
                    }

                    sections.forEachIndexed { index, (title, sectionItems) ->
                        if (shownChip == null || shownChip == "yt_$index") item(key = "ytbrowse_section_$index", contentType = "ytbrowse_section") {
                            AuraBitChordHomeScope(enabled = dial, phone = dial) {
                            Column(Modifier.animateItem()) {
                                if (!title.isNullOrBlank()) AuraSectionHeader(title = title)
                                AuraGroupedYtItemShelves(
                                    items = sectionItems,
                                    cardScale = cardScale,
                                    newHomeScale = newHomeScale,
                                    isPlaying = isPlaying,
                                    activeId = mediaMetadata?.id,
                                    activeAlbumId = mediaMetadata?.album?.id,
                                    onClick = openItem,
                                    onLongClick = openItemMenu,
                                    onPlay = { album ->
                                        ActionLog.tap(ActionId.ITEM_YT_ALBUM_PLAY)
                                        novedadesPlayRelease(album, coroutineScope, context, playerConnection)
                                    },
                                )
                            }
                            }
                        }
                    }

                    // G1: below YouTube Music's sections, the same shelves; none when the service has no lists for this page.
                    listOfNotNull(
                        spotifyLists?.let { Triple("spotify", R.string.discovery_genre_spotify, it) },
                        appleLists?.let { Triple("apple", R.string.discovery_genre_apple, it) },
                    ).forEach { (source, titleRes, lists) ->
                        if (shownChip == null || shownChip == source) item(key = "ytbrowse_editorial_$source", contentType = "ytbrowse_section") {
                            AuraBitChordHomeScope(enabled = dial, phone = dial) {
                            Column(Modifier.animateItem()) {
                                AuraSectionHeader(title = stringResource(titleRes))
                                AuraGroupedYtItemShelves(
                                    items = lists,
                                    cardScale = cardScale,
                                    newHomeScale = newHomeScale,
                                    isPlaying = isPlaying,
                                    activeId = null,
                                    activeAlbumId = null,
                                    onClick = openList,
                                    onLongClick = {},
                                )
                            }
                            }
                        }
                    }
                }
            }

            // Back only, floating over the image, as the playlist pages: no bar over the list (row 518).
            AuraDetailBackButton(
                onClick = { ActionLog.tap(ActionId.YTBROWSE_BACK); navController.navigateUp() },
                glass = dial,
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                    // Row 1114: on the dial phone the glass circle's edge on the plates' 16 dp edge.
                    .padding(horizontal = if (dial) AURA_BITCHORD_GUTTER - 2.dp else 6.dp, vertical = 4.dp),
            )
        }
    }
}
