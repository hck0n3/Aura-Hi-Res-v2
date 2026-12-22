package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.stats.GenreArt
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.SuggestionRegionKey
import iad1tya.echo.music.constants.SuggestionRegionSlugToName
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionAlbum
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionArtist
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionMatch
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionTrack
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionsViewModel
import iad1tya.echo.music.ui.utils.rememberIsWideLayout
import iad1tya.echo.music.ui.utils.rememberIsWideShell
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.systemRegionCode
import iad1tya.echo.music.utils.discovery.DiscoveryParsers
import iad1tya.echo.music.viewmodels.DiscoveryViewModel
import iad1tya.echo.music.viewmodels.ExploreViewModel
import iad1tya.echo.music.viewmodels.MoodAndGenresViewModel
import kotlin.math.max
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer

/**
 * # The three content tabs of the new Buscar
 *
 * Explorar (estados de ánimo y géneros), Sugerencias (las listas de Apple Music / YouTube) y Álbum
 * (novedades). Each one keeps the SAME view model, the SAME endpoints and the SAME retry as its
 * classic counterpart — only the drawing changed.
 */

// ── Shared furniture ──────────────────────────────────────────────────────────────────────────────

/** The loading line the whole redesign uses. Cheap, no spinner, no per-frame work. */
@Composable
internal fun AuraLoadingLine(modifier: Modifier = Modifier) {
    AuraTechnicalText(
        text = "CARGANDO…",
        color = AuraPalette.OnGroundGhost,
        modifier = modifier.padding(horizontal = AuraSpacing.Gutter, vertical = 24.dp),
    )
}

/** A "Reintentar" / "Actualizar" pill in the new language. */
@Composable
private fun AuraPillAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Owner 2026-12-12 («hay mucho cristal»): the new design's pill is solid, without the glass hairline.
    val solid = rememberAuraNewHomeScale() != null
    Box(
        modifier = modifier
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .auraTvRing(AuraShapes.Pill)
            .clip(AuraShapes.Pill)
            .then(
                when {
                    solid -> Modifier.background(AuraSearchSolidFill)
                    auraBitChordGlass() -> Modifier.auraTopControlGlass(AuraShapes.Pill)
                    else -> Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                },
            )
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = AuraType.Chip,
            color = AuraPalette.Teal,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** An empty / failed state with one action under it. */
@Composable
private fun AuraStateWithAction(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 48.dp),
    ) {
        Text(
            text = text,
            style = AuraType.RowTitle,
            color = AuraPalette.OnGroundMuted,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = AuraDefaultOverflow,
        )
        AuraPillAction(label = actionLabel, onClick = { ActionLog.tap(ActionId.SEARCHTAB_EMPTY_ACTION); onAction() })
    }
}

/** The rank marker the charts carry ("#1"), drawn as a technical badge over the cover. */
@Composable
private fun AuraRankBadge(rank: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(6.dp)
            .clip(AuraShapes.Pill)
            .background(AuraPalette.Ground.copy(alpha = 0.72f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        AuraTechnicalText(text = "#$rank", color = AuraPalette.Teal)
    }
}

/**
 * Wide window (an unfolded foldable, a tablet) AND a content pane that really is wide: the covers and tiles of the three
 * tabs are bigger there (owner 2026-10-20: *«todo está muy pequeño»* when unfolded). The window test keeps a phone on its side
 * (wide but short) on its phone layout; the pane test keeps a screen squeezed by the split player on it too.
 */
@Composable
internal fun rememberAuraWideTabs(): Boolean {
    val paneWide = rememberIsWideLayout()
    val windowWide = rememberIsWideShell()
    return paneWide && windowWide
}

/**
 * Mood / genre tiles per row: two on a phone (what already shipped), more as a wide pane grows. Row 1998: where the sizing rule
 * applies ([sizingPaneDp], [auraWideSizingPaneDp]) tiles from 168 dp, three beside the split player (two when a long word would
 * not fit at the user's [fontScale]). Pure.
 */
internal fun auraExploreColumns(paneWidth: Dp, wide: Boolean, sizingPaneDp: Float = 0f, fontScale: Float = 1f): Int {
    if (sizingPaneDp >= AURA_SPLIT_PAGE_SIZING_MIN_DP) {
        val room = paneWidth - AuraSpacing.Gutter * 2 + 10.dp
        val columns = (room / 178.dp).toInt().coerceIn(3, 5)
        return if (columns == 3 && room / 3 - 10.dp < 96.dp * fontScale) 2 else columns
    }
    if (!wide) return 2
    val spacing = 10.dp
    val available = paneWidth - AuraSpacing.Gutter * 2
    return ((available + spacing) / (190.dp + spacing)).toInt().coerceIn(3, 5)
}

/**
 * Buscar's mood / genre tiles per row, shared with «Tu año en Aura»'s genres (row 1207): on the dial phone (row 1110) three while
 * each keeps room for a long word at the user's font size (review 2026-12-12, row 1072), else two; elsewhere [auraExploreColumns]. Pure.
 */
internal fun auraExploreTileColumns(paneWidth: Dp, fontScale: Float, dial: Boolean, wide: Boolean, sizingPaneDp: Float = 0f): Int =
    if (dial) {
        if ((paneWidth - 32.dp) / 3 >= 96.dp * fontScale) 3 else 2
    } else {
        auraExploreColumns(paneWidth, wide, sizingPaneDp, fontScale)
    }

/** Buscar's mood / genre tile height, shared with «Tu año en Aura»'s genres (row 1207); row 1998: 60 dp under the sizing rule. Pure. */
internal fun auraExploreTileHeight(dial: Boolean, wide: Boolean, sizingPaneDp: Float = 0f): Dp =
    if (dial) 58.dp else if (sizingPaneDp >= AURA_SPLIT_PAGE_SIZING_MIN_DP) 60.dp else if (wide) 84.dp else 64.dp

/** How much bigger the shelf covers of the Sugerencias tab are in a wide window. */
internal const val AURA_WIDE_SHELF_SCALE = 1.3f

// ── 1. Explorar ───────────────────────────────────────────────────────────────────────────────────

/**
 * Estados de ánimo y géneros. Same `MoodAndGenresViewModel`, same `youtube_browse` destination with
 * the same `browseId`/`params`, same retry.
 */
@Composable
fun AuraExploreTab(
    navController: NavController,
    viewModel: MoodAndGenresViewModel = hiltViewModel(),
    discoveryViewModel: DiscoveryViewModel = hiltViewModel(),
) {
    val sections by viewModel.moodAndGenres.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val menuState = LocalMenuState.current

    val listState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }

    val wideTabs = rememberAuraWideTabs()
    // Owner 2026-12-12 («hay mucho cristal»): the new design's tiles are solid (never the TV, never the previous design).
    val solidTiles = rememberAuraNewHomeScale() != null
    // Row 1110 (Buscar «C · Dial» on the phone): «Buscar en» + «RECIENTES» open the list; compact tiles in 3 columns.
    val dialHeader = LocalAuraSearchDialHeader.current
    val dial = dialHeader != null
    val sizingPane = auraWideSizingPaneDp()
    val tileHeight = auraExploreTileHeight(dial, wideTabs, sizingPane)

    // Owner 2026-12-03 («Explorar con categorías reales»): Spotify's categories, asked for once the moods are there (or failed).
    // Phone, foldable and tablet only: the TV's Buscar (which reuses this tab) stays as it was.
    val isTvOrCar = iad1tya.echo.music.ui.utils.rememberIsTvOrCar()
    val categories = discoveryViewModel.categories.collectAsState().value.takeUnless { isTvOrCar }
    LaunchedEffect(sections != null || !isLoading, isTvOrCar) {
        if (!isTvOrCar && (sections != null || !isLoading)) discoveryViewModel.loadExplore()
    }
    val openCategory: (DiscoveryParsers.SpotifyCategory) -> Unit = { category ->
        menuState.show {
            AuraDiscoveryCategorySheet(
                category = category,
                viewModel = discoveryViewModel,
                onPlaylist = { playlist ->
                    menuState.dismiss()
                    auraOpenSpotifyList(navController, playlist)
                },
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val columns = auraExploreTileColumns(maxWidth, LocalDensity.current.fontScale, dial, wideTabs, sizingPane)
    // The categories arrive above the moods: when the list is still at its top, it stays at the top (they come into view) instead
    // of keeping the moods' header first. Any other position is kept as it is.
    val categoryItems = categories?.takeIf { it.isNotEmpty() }?.let { 1 + (it.size + columns - 1) / columns } ?: 0
    val leadItems = if (dial) 1 else 0
    LaunchedEffect(categoryItems) {
        if (categoryItems > 0 && !listState.isScrollInProgress &&
            listState.firstVisibleItemIndex == leadItems + categoryItems && listState.firstVisibleItemScrollOffset == 0
        ) {
            listState.scrollToItem(0)
        }
    }
    LazyColumn(
        state = listState,
        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        // Row 897: the remote comes back to the row it left.
        modifier = Modifier.fillMaxSize().tvFocusRestorer(),
    ) {
        if (dialHeader != null) {
            item(key = "aura_search_dial_header", contentType = "aura_search_dial_header") {
                dialHeader(Modifier.padding(horizontal = AuraSpacing.Gutter))
            }
        }
        auraDiscoveryCategoryItems(
            categories = categories,
            columns = columns,
            minHeight = tileHeight,
            onCategory = openCategory,
            solid = solidTiles,
            dial = dial,
        )

        // KEYS BY POSITION, NOT BY CONTENT. The previous key was
        // "aura_explore_row_<section title>_<first entry's browseId>", and it CRASHED the app the moment
        // the user opened Buscar: every entry under "Estados de ánimo y momentos" carries the SAME
        // browseId (FEmusic_moods_and_genres_category) and differs only in `params`, so from the second
        // chunk on the key repeated and Compose threw IllegalArgumentException ("Key ... was already
        // used") during draw. Two sections sharing a title would have done the same to the headers.
        // Section index + row index cannot collide whatever the server returns, and they are stable
        // across recomposition (this list never reorders), which is what `animateItem` needs.
        sections?.forEachIndexed { sectionIndex, section ->
            item(key = "aura_explore_header_$sectionIndex", contentType = "aura_explore_header") {
                if (dial) {
                    AuraSearchGroupLabel(text = section.title, modifier = Modifier.animateItem().padding(horizontal = AuraSpacing.Gutter))
                } else {
                    AuraSectionHeader(title = section.title, modifier = Modifier.animateItem())
                }
            }

            val rows = section.items.chunked(columns)
            itemsIndexed(
                items = rows,
                key = { rowIndex, _ -> "aura_explore_row_${sectionIndex}_$rowIndex" },
            ) { _, row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(horizontal = AuraSpacing.Gutter, vertical = 5.dp),
                ) {
                    row.forEach { entry ->
                        AuraGenreTile(
                            label = entry.title,
                            onClick = {
                                ActionLog.tap(ActionId.SEARCHTAB_GENRE)
                                navController.navigate(
                                    "youtube_browse/${entry.endpoint.browseId}?params=${entry.endpoint.params}",
                                )
                            },
                            modifier = Modifier.weight(1f),
                            minHeight = tileHeight,
                            imageUrl = rememberAuraGenreArtUrl(entry),
                            color = Color(entry.stripeColor),
                            solid = solidTiles,
                            compact = dial,
                        )
                    }
                    // Keep a lone tile at its own width instead of letting it stretch.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (sections == null) {
            item(key = "aura_explore_state", contentType = "aura_explore_state") {
                if (isLoading) {
                    AuraLoadingLine()
                } else {
                    AuraStateWithAction(
                        text = stringResource(R.string.couldnt_load_recommendations),
                        actionLabel = stringResource(R.string.retry),
                        onAction = viewModel::retry,
                    )
                }
            }
        }

        item(key = "aura_explore_bottom_spacer", contentType = "aura_explore_bottom_spacer") { Spacer(Modifier.height(24.dp)) }
    }
    }
}

/** The solid tile's cover, tilted past its corner, and the veil that keeps its white label readable on any genre colour. */
private val AuraSolidTileArt = 64.dp
/** Row 1110: the cover of Buscar «C · Dial»'s compact three-column tiles. */
private val AuraSolidTileArtCompact = 40.dp
private val AuraSolidTileShade = Color.Black.copy(alpha = 0.22f)

/** A mood/genre entry: BitChord crystal in the new design (owner 2026-12-11), else `SurfaceFill` + hairline; solid (owner 2026-12-12) wins. */
@Composable
internal fun AuraGenreTile(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 64.dp,
    /** Owner 2026-12-03 (Spotify's categories in Explorar): the category's own artwork at the tile's end. */
    imageUrl: String? = null,
    /** Owner 2026-12-04 («los géneros no tienen portadas»): the user's own covers of this genre, first in [GenreArt.pick]. */
    covers: List<String> = emptyList(),
    /** Owner 2026-12-04 («todos los géneros de Aura tengan portadas»): the genre's own colour (YouTube Music's stripe) for the
     *  designed cover ([GenreArt.pick]); null = an Aura accent. */
    color: Color? = null,
    /** Owner 2026-12-04 («Como Apple Music», «sin letras»): no initial on the colour while the artwork loads or when there is none;
     *  true only for «Tu año en Aura», whose genres keep their initial. */
    showInitial: Boolean = false,
    /** Owner 2026-12-12 («en búsqueda hay mucho cristal»): Apple Music's browse tile — the genre's colour, its cover tilted at the corner. */
    solid: Boolean = false,
    /** Row 1110 (Buscar «C · Dial» on the phone): the solid tile at three per row — a smaller cover and label. */
    compact: Boolean = false,
    /** Row 1129 («Tu año en Aura» on the phone): false = the plate without the glass, on the black ground. */
    glass: Boolean = true,
) {
    if (solid) {
        val art = remember(covers, imageUrl, label) { GenreArt.pick(covers, imageUrl, label) }
        // Row 1236 third review: the tile's artwork (never a song cover of the user's) is a list's own picture: its first cover.
        val tileArt = art is GenreArt.Art.Single && art.url == imageUrl
        Box(
            modifier = modifier
                .sizeIn(minHeight = minHeight)
                .auraTvRing(AuraShapes.Card)
                .clip(AuraShapes.Card)
                .then(if (color != null) Modifier.background(color) else Modifier.background(AuraPalette.coverPlaceholder(label)))
                .background(AuraSolidTileShade)
                .auraClickableInternal(onClick = onClick, contentDescription = label),
        ) {
            AuraGenreArt(
                art = art,
                size = if (compact) AuraSolidTileArtCompact else AuraSolidTileArt,
                seed = label,
                color = color,
                decodeTo = 128,
                // Only Explorar's tiles are solid, and they never draw the letter (owner 2026-12-04, «sin letras»).
                showInitial = false,
                listArt = tileArt,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = if (compact) 8.dp else 14.dp, y = if (compact) 8.dp else 12.dp)
                    .graphicsLayer { rotationZ = 22f },
            )
            // Review 2026-12-12: the name keeps clear of the cover's corner unless its longest word would then be cut in the middle.
            val solidStyle = (if (compact) AuraType.Chip.copy(fontSize = 13.sp, lineHeight = 16.sp) else AuraType.RowTitle).copy(fontWeight = FontWeight.Bold)
            val solidMeasurer = rememberTextMeasurer()
            val solidDensity = LocalDensity.current
            val solidLongestWordDp = remember(label, solidMeasurer, solidDensity, solidStyle) {
                val px = label.split(Regex("""\s+""")).filter { it.isNotEmpty() }
                    .maxOfOrNull { solidMeasurer.measure(it, solidStyle, softWrap = false).size.width } ?: 0
                with(solidDensity) { px.toDp().value }
            }
            BoxWithConstraints(Modifier.align(Alignment.TopStart).fillMaxWidth()) {
                val clearEnd = !constraints.hasBoundedWidth || solidLongestWordDp <= maxWidth.value - 12f - 44f
                // Owner 2026-12-12: a word that does not fit even then shrinks just enough to stay whole (never below 75 %).
                // Review 2026-12-12: 1 dp spare for the padding's rounding to whole pixels.
                val roomDp = maxWidth.value - 24f - 1f
                val fit = if (clearEnd || solidLongestWordDp <= roomDp) 1f else (roomDp / solidLongestWordDp).coerceIn(0.75f, 1f)
                Text(
                    text = label,
                    // Scaled in pixels, not sp: Android 14+'s non-linear font scaling would otherwise leave the word too wide.
                    style = if (fit < 1f) solidStyle.copy(fontSize = with(solidDensity) { (solidStyle.fontSize.toPx() * fit).toSp() }) else solidStyle,
                    color = Color.White,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(start = 12.dp, top = 10.dp, end = if (clearEnd) 44.dp else 12.dp, bottom = 10.dp),
                )
            }
        }
        return
    }
    Box(
        modifier = modifier
            .sizeIn(minHeight = minHeight)
            .auraTvRing(AuraShapes.Card)
            .clip(AuraShapes.Card)
            .then(
                if (glass && auraBitChordGlass()) {
                    Modifier.auraTopControlGlass(AuraShapes.Card)
                } else {
                    Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
                },
            )
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val art = remember(covers, imageUrl, label) { GenreArt.pick(covers, imageUrl, label) }
        // Row 1236 third review: as the solid tile's.
        val tileArt = art is GenreArt.Art.Single && art.url == imageUrl
        // Review 2026-12-04: on a narrow tile (two columns on a small phone, Inicio's small grid) the cover beside the name
        // shrinks, and when even then the name would be cut inside a word it goes behind the name instead.
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        // Row 1056: with Inter, BitChord's mood / genre title (ExploreScreen.kt `MoodGenreSleeve`, titleMedium Bold, 16 sp);
        // Buscar ▸ Explorar keeps today's chip type (AuraKeepTodayFace).
        val chipStyle = if (auraInterInForce()) AuraType.RowTitle.copy(fontWeight = FontWeight.W700) else AuraType.Chip
        val longestWordDp = remember(label, measurer, density, chipStyle) {
            val px = label.split(Regex("""\s+""")).filter { it.isNotEmpty() }
                .maxOfOrNull { measurer.measure(it, chipStyle, softWrap = false).size.width } ?: 0
            with(density) { px.toDp().value }
        }
        BoxWithConstraints(contentAlignment = Alignment.CenterStart) {
            val coverDp = if (constraints.hasBoundedWidth) GenreArt.tileCoverDp(maxWidth.value, longestWordDp) else GenreArt.TILE_COVER_DP
            if (coverDp != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(GenreArt.TILE_GAP_DP.dp)) {
                    Text(
                        text = label,
                        style = chipStyle,
                        color = AuraPalette.OnGround,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.weight(1f),
                    )
                    AuraGenreArt(art = art, size = coverDp.dp, seed = label, color = color, decodeTo = 128, showInitial = showInitial, listArt = tileArt)
                }
            } else {
                AuraGenreArt(
                    art = art,
                    size = GenreArt.TILE_COVER_DP.dp,
                    seed = label,
                    color = color,
                    decodeTo = 128,
                    showInitial = showInitial,
                    listArt = tileArt,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .graphicsLayer { alpha = 0.35f },
                )
                Text(
                    text = label,
                    style = chipStyle,
                    color = AuraPalette.OnGround,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// ── 2. Sugerencias ────────────────────────────────────────────────────────────────────────────────

/**
 * The charts tab: YouTube's global top plus Apple Music's songs / albums / artists / videos for the
 * region chosen in Ajustes › Contenido ([SuggestionRegionKey]).
 *
 * Same `SuggestionsViewModel`: the same scrape, the same background pre-resolution of video ids
 * (`prewarm`, so a tap plays instantly instead of doing a search round-trip), the same
 * `playTrack` / `playVideo` / `navigateToAlbum` / `navigateToArtist`, the same pull-to-refresh.
 *
 * **One thing is deliberately dropped: the "plays" counters.** The classic rows print
 * `2_500_000 / (rank + 2)` and `15_000_000 / (rank + 8)` as "1.2M plays" — a number computed from the
 * chart position, not fetched from anywhere. Nothing in this app knows a track's play count on Apple
 * Music, so the new rows show the rank (which IS real) and nothing else.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraTrendingTab(
    navController: NavController,
    viewModel: SuggestionsViewModel = hiltViewModel(),
) {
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
    val shelfScale = if (rememberAuraWideTabs()) AURA_WIDE_SHELF_SCALE else 1f
    // Row 1133: on a wide pane of the new design, the sizing rule's covers, artists and videos (AuraWideSizing.kt).
    val widePane = auraWideSizingPaneDp()
    val coverWidth = auraWideShelfCardWidth(widePane, AuraContentKind.Album) ?: (130.dp * shelfScale * auraSmallPhoneScale(widePane))

    LaunchedEffect(regionCode) { viewModel.refresh(regionCode) }

    // Pre-resolve the visible Apple entries in the background, exactly as the classic tab does. Driven
    // by a LaunchedEffect so it is cancelled when the tab leaves composition — no leak, no heat.
    LaunchedEffect(tracks, videos) {
        viewModel.prewarm(tracks.orEmpty().take(29), SuggestionMatch.Kind.SONG)
        viewModel.prewarm(videos.orEmpty(), SuggestionMatch.Kind.VIDEO)
    }

    val appleChartsUrl: (String) -> String = { path ->
        val code = if (regionCode == "system") systemRegionCode() else regionCode.lowercase()
        "https://music.apple.com/$code/charts$path"
    }
    val regionLabel = SuggestionRegionSlugToName[regionCode]

    val everythingEmpty = tracks == null && artists == null && albums == null &&
        videos == null && youtubeTop == null

    val pullState = rememberPullToRefreshState()
    // Row 1110 (Buscar «C · Dial» on the phone): «Buscar en» + «RECIENTES» open the list.
    val dialHeader = LocalAuraSearchDialHeader.current

    val listState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }

    PullToRefreshBox(
        isRefreshing = isManualLoading,
        onRefresh = { viewModel.refresh(regionCode, force = true) },
        state = pullState,
        indicator = {
            AuraPullRefreshIndicator(
                state = pullState,
                isRefreshing = isManualLoading,
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = Modifier.fillMaxSize().tvFocusRestorer(),
        ) {
            if (dialHeader != null) {
                item(key = "aura_search_dial_header", contentType = "aura_search_dial_header") {
                    dialHeader(Modifier.padding(horizontal = AuraSpacing.Gutter))
                }
            }
            if (isLoading && !isManualLoading && everythingEmpty) {
                item(key = "aura_trending_loading", contentType = "aura_trending_loading") { AuraLoadingLine() }
            }

            youtubeTop?.takeIf { it.isNotEmpty() }?.let { list ->
                item(key = "aura_trending_yt", contentType = "aura_trending_yt") {
                    AuraTrackShelf(
                        title = stringResource(R.string.trending_top_global),
                        label = null,
                        tracks = list,
                        cardWidth = coverWidth,
                        onMore = { uriHandler.openUri("https://music.youtube.com/charts") },
                        onTrack = { track ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.aura_trending_loading_item, track.title),
                                Toast.LENGTH_SHORT,
                            ).show()
                            viewModel.playTrack(track, playerConnection)
                        },
                    )
                }
            }

            tracks?.takeIf { it.isNotEmpty() }?.let { list ->
                item(key = "aura_trending_apple", contentType = "aura_trending_apple") {
                    AuraTrackShelf(
                        title = stringResource(R.string.trending_apple_top),
                        label = regionLabel,
                        tracks = list,
                        cardWidth = coverWidth,
                        onMore = { uriHandler.openUri(appleChartsUrl("")) },
                        onTrack = { track ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.aura_trending_loading_item, track.title),
                                Toast.LENGTH_SHORT,
                            ).show()
                            viewModel.playTrack(track, playerConnection)
                        },
                    )
                }
            }

            albums?.takeIf { it.isNotEmpty() }?.let { list ->
                item(key = "aura_trending_albums", contentType = "aura_trending_albums") {
                    AuraAlbumShelf(
                        title = stringResource(R.string.trending_albums),
                        albums = list,
                        cardWidth = coverWidth,
                        onMore = { uriHandler.openUri(appleChartsUrl("/albums")) },
                        onAlbum = { album ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.aura_trending_loading_item, album.title),
                                Toast.LENGTH_SHORT,
                            ).show()
                            viewModel.navigateToAlbum(album, navController)
                        },
                    )
                }
            }

            artists?.takeIf { it.isNotEmpty() }?.let { list ->
                item(key = "aura_trending_artists", contentType = "aura_trending_artists") {
                    AuraArtistShelf(
                        title = stringResource(R.string.trending_artists),
                        artists = list,
                        cardWidth = auraWideShelfCardWidth(widePane, AuraContentKind.Artist) ?: (104.dp * shelfScale * auraSmallPhoneScale(widePane)),
                        onArtist = { artist ->
                            Toast.makeText(
                                context,
                                context.getString(R.string.aura_trending_loading_item, artist.name),
                                Toast.LENGTH_SHORT,
                            ).show()
                            viewModel.navigateToArtist(artist, navController)
                        },
                    )
                }
            }

            videos?.takeIf { it.isNotEmpty() }?.let { list ->
                item(key = "aura_trending_videos", contentType = "aura_trending_videos") {
                    AuraTrackShelf(
                        title = stringResource(R.string.trending_videos),
                        label = null,
                        tracks = list,
                        // Videos keep their native 16:9 frame, as the results list does.
                        ratio = 16f / 9f,
                        cardWidth = auraWideShelfCardWidth(widePane, AuraContentKind.Video) ?: (210.dp * shelfScale * auraSmallPhoneScale(widePane)),
                        onMore = { uriHandler.openUri(appleChartsUrl("/videos")) },
                        onTrack = { video ->
                            Toast.makeText(
                                context,
                                "Cargando video ${video.title}...",
                                Toast.LENGTH_SHORT,
                            ).show()
                            viewModel.playVideo(video, playerConnection)
                        },
                    )
                }
            }

            if (everythingEmpty && !isLoading) {
                item(key = "aura_trending_empty", contentType = "aura_trending_empty") {
                    AuraStateWithAction(
                        text = stringResource(R.string.trending_none),
                        actionLabel = stringResource(R.string.retry),
                        onAction = { viewModel.refresh(regionCode, force = true) },
                    )
                }
            }

            if (!everythingEmpty) {
                item(key = "aura_trending_source", contentType = "aura_trending_source") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 36.dp, bottom = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AuraTechnicalText(
                            text = stringResource(R.string.trending_source_apple),
                            color = AuraPalette.OnGroundGhost,
                        )
                    }
                }
            }

            item(key = "aura_trending_bottom_spacer", contentType = "aura_trending_bottom_spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun AuraTrackShelf(
    title: String,
    label: String?,
    tracks: List<SuggestionTrack>,
    onMore: () -> Unit,
    onTrack: (SuggestionTrack) -> Unit,
    modifier: Modifier = Modifier,
    ratio: Float = 1f,
    cardWidth: Dp = 130.dp,
) {
    Column(modifier) {
        AuraSectionHeader(title = title, label = label, onClick = { ActionLog.tap(ActionId.SEARCHTAB_TRACKS_MORE); onMore() })
        val (listState, fling) = rememberAuraShelfFlingBehavior()
        LazyRow(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AuraSpacing.SectionGap)
                .passVerticalToParent(listState)
                // Row 897: left/right walks the carousel and comes back to the card it left.
                .tvFocusRestorer(),
        ) {
            items(tracks, key = { "${it.rank}_${it.title}_${it.artist}" }) { track ->
                AuraCoverCard(
                    title = track.title,
                    subtitle = track.artist,
                    thumbnailUrl = track.thumbnailUrl,
                    seed = track.videoId ?: (track.title + track.artist),
                    width = cardWidth,
                    ratio = ratio,
                    onClick = { ActionLog.tap(ActionId.SEARCHTAB_TRACK); onTrack(track) },
                    badge = { AuraRankBadge(track.rank, Modifier.align(Alignment.TopStart)) },
                    modifier = Modifier.animateItem(),
                )
            }
            item(key = "more", contentType = "more") {
                AuraPillAction(
                    label = stringResource(R.string.trending_see_more),
                    onClick = { ActionLog.tap(ActionId.SEARCHTAB_TRACKS_SEE_MORE); onMore() },
                    modifier = Modifier.padding(top = cardWidth / 2),
                )
            }
        }
    }
}

@Composable
private fun AuraAlbumShelf(
    title: String,
    albums: List<SuggestionAlbum>,
    onMore: () -> Unit,
    onAlbum: (SuggestionAlbum) -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 130.dp,
) {
    Column(modifier) {
        AuraSectionHeader(title = title, onClick = { ActionLog.tap(ActionId.SEARCHTAB_ALBUMS_MORE); onMore() })
        val (listState, fling) = rememberAuraShelfFlingBehavior()
        LazyRow(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AuraSpacing.SectionGap)
                .passVerticalToParent(listState)
                // Row 897: left/right walks the carousel and comes back to the card it left.
                .tvFocusRestorer(),
        ) {
            items(albums, key = { "${it.rank}_${it.title}" }) { album ->
                AuraCoverCard(
                    title = album.title,
                    subtitle = album.artist,
                    thumbnailUrl = album.thumbnailUrl,
                    seed = album.title + album.artist,
                    width = cardWidth,
                    onClick = { ActionLog.tap(ActionId.SEARCHTAB_ALBUM); onAlbum(album) },
                    badge = { AuraRankBadge(album.rank, Modifier.align(Alignment.TopStart)) },
                    modifier = Modifier.animateItem(),
                )
            }
            item(key = "more", contentType = "more") {
                AuraPillAction(
                    label = stringResource(R.string.trending_see_more),
                    onClick = { ActionLog.tap(ActionId.SEARCHTAB_ALBUMS_SEE_MORE); onMore() },
                    modifier = Modifier.padding(top = cardWidth / 2),
                )
            }
        }
    }
}

@Composable
private fun AuraArtistShelf(
    title: String,
    artists: List<SuggestionArtist>,
    onArtist: (SuggestionArtist) -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 104.dp,
) {
    Column(modifier) {
        AuraSectionHeader(title = title)
        val (listState, fling) = rememberAuraShelfFlingBehavior()
        LazyRow(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AuraSpacing.SectionGap)
                .passVerticalToParent(listState)
                // Row 897: left/right walks the carousel and comes back to the card it left.
                .tvFocusRestorer(),
        ) {
            items(artists, key = { "${it.rank}_${it.name}" }) { artist ->
                AuraCoverCard(
                    title = artist.name,
                    thumbnailUrl = artist.thumbnailUrl,
                    seed = artist.name,
                    width = cardWidth,
                    shape = CircleShape,
                    onClick = { ActionLog.tap(ActionId.SEARCHTAB_ARTIST); onArtist(artist) },
                    badge = { AuraRankBadge(artist.rank, Modifier.align(Alignment.BottomEnd)) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

// ── 3. Álbum (novedades) ──────────────────────────────────────────────────────────────────────────

/**
 * Novedades. Same `ExploreViewModel`, same `GridItemsSizeKey` size preference, same long-press
 * `YouTubeAlbumMenu`, and the same honest split between "no se pudo cargar" and "no hay novedades".
 */
@Composable
fun AuraNewAlbumsTab(
    navController: NavController,
    viewModel: ExploreViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by (
        playerConnection?.mediaMetadata?.collectAsState()
            ?: remember { mutableStateOf(null) }
        )
    val isPlaying by (
        playerConnection?.isEffectivelyPlaying?.collectAsState()
            ?: remember { mutableStateOf(false) }
        )

    val explorePage by viewModel.explorePage.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val loadFailed by viewModel.loadFailed.collectAsState()
    val albums = explorePage?.newReleaseAlbums

    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val wideTabs = rememberAuraWideTabs()
    // Row 1110 (Buscar «C · Dial» on the phone): «Buscar en» + «RECIENTES» open the page, in every state.
    val dialHeader = LocalAuraSearchDialHeader.current

    // isNullOrEmpty (not == null): after a successful-but-empty load the page is non-null with an
    // empty album list — Reintentar must show the loading line again, not freeze on the empty state.
    when {
        // Review 2026-12-12: with the dial header (an expanded history can be taller than the screen) these states scroll.
        isLoading && albums.isNullOrEmpty() -> Column(
            Modifier
                .fillMaxSize()
                .then(if (dialHeader != null) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            dialHeader?.invoke(Modifier.padding(horizontal = AuraSpacing.Gutter))
            AuraLoadingLine()
        }

        albums.isNullOrEmpty() -> Column(
            Modifier
                .fillMaxSize()
                .then(if (dialHeader != null) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        ) {
            dialHeader?.invoke(Modifier.padding(horizontal = AuraSpacing.Gutter))
            Box(
                Modifier
                    .fillMaxWidth()
                    .then(if (dialHeader != null) Modifier.padding(vertical = 48.dp) else Modifier.weight(1f)),
                contentAlignment = Alignment.Center,
            ) {
                AuraStateWithAction(
                    text = stringResource(
                        if (loadFailed) R.string.couldnt_load_new_releases else R.string.no_new_releases,
                    ),
                    actionLabel = stringResource(R.string.retry),
                    onAction = viewModel::retry,
                )
            }
        }

        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val spacing = 12.dp
            val minCard = when {
                wideTabs && gridItemSize == GridItemSize.BIG -> 190.dp
                wideTabs -> 140.dp
                gridItemSize == GridItemSize.BIG -> 140.dp
                else -> 104.dp
            }
            val available = maxWidth - AuraSpacing.Gutter * 2
            // Row 1133: on a wide pane of the new design, the sizing rule's columns of covers (the grid's own width when narrower).
            val columns = auraWideGridColumns(minOf(auraWideSizingPaneDp(), maxWidth.value), AuraWideItem.Cover)
                ?: max(2, ((available + spacing) / (minCard + spacing)).toInt())
            val cardWidth = (available - spacing * (columns - 1)) / columns
            val listState = rememberLazyGridState()
            // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
            ScrollStateBusReporter { listState.isScrollInProgress }

            LazyVerticalGrid(
                state = listState,
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing),
                contentPadding = PaddingValues(
                    start = AuraSpacing.Gutter,
                    end = AuraSpacing.Gutter,
                    top = 10.dp,
                    bottom = 24.dp +
                        LocalPlayerAwareWindowInsets.current.asPaddingValues()
                            .calculateBottomPadding(),
                ),
                modifier = Modifier.fillMaxSize().tvFocusRestorer(),
            ) {
                if (dialHeader != null) {
                    item(key = "aura_search_dial_header", contentType = "aura_search_dial_header", span = { GridItemSpan(maxLineSpan) }) {
                        dialHeader(Modifier)
                    }
                }
                items(
                    items = albums.distinctBy { it.id },
                    key = { it.id },
                ) { album ->
                    AuraCoverCard(
                        title = album.title,
                        subtitle = album.artists?.joinToString { it.name },
                        thumbnailUrl = album.thumbnail,
                        seed = album.id,
                        width = cardWidth,
                        isActive = mediaMetadata?.album?.id == album.id,
                        isPlaying = isPlaying,
                        // Wide window: the type pill (ÁLBUM / EP / SENCILLO) and the «E», like every other search result.
                        badge = {
                            if (wideTabs) {
                                AuraTypeBadge(
                                    auraContentKind(album),
                                    Modifier.align(Alignment.TopStart).padding(7.dp),
                                )
                            }
                        },
                        explicit = wideTabs && album.explicit,
                        onClick = { ActionLog.tap(ActionId.SEARCHTAB_NEW_ALBUM); navController.navigateOnce("album/${album.id}") },
                        onLongClick = {
                            ActionLog.tap(ActionId.SEARCHTAB_NEW_ALBUM_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                YouTubeAlbumMenu(
                                    albumItem = album,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}
