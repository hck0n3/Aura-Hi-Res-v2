

package iad1tya.echo.music.ui.screens

import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.newui.AuraDetailHeader
import iad1tya.echo.music.ui.newui.AuraEmpty
import iad1tya.echo.music.ui.newui.AuraGenreTile
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraSearchGroupLabel
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.ScrollStateBusReporter
import iad1tya.echo.music.ui.newui.auraExploreColumns
import iad1tya.echo.music.ui.newui.auraExploreTileHeight
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.auraStatusBarPadding
import iad1tya.echo.music.ui.newui.auraWideSizingPaneDp
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.rememberAuraGenreArtUrl
import iad1tya.echo.music.ui.newui.rememberAuraSearchDialPhone
import iad1tya.echo.music.ui.newui.rememberAuraWideTabs
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.viewmodels.MoodAndGenresViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodAndGenresScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: MoodAndGenresViewModel = hiltViewModel(),
) {
    val localConfiguration = LocalConfiguration.current
    val itemsPerRow = if (localConfiguration.orientation == ORIENTATION_LANDSCAPE) 3 else 2

    val moodAndGenresList by viewModel.moodAndGenres.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val wideTabs = rememberAuraWideTabs()
    val sizingPane = auraWideSizingPaneDp()
    // Row 1114 (owner 2026-12-12, «C · Dial» on the phone): Buscar ▸ Explorar's dial look — the glass back circle and the big
    // title, small capitals over each block and its compact solid tiles three a row. Tablet, wide, TV, car and the previous
    // design keep this page as it was.
    val dial = rememberAuraSearchDialPhone()

    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val bloom = rememberAuraBloom(mediaMetadata?.id)

    val listState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }

    val insets = LocalPlayerAwareWindowInsets.current
    val bottomPad = insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() + 24.dp

    // Owner 2026-12-02 («todo en esta app tiene que seguir con el mismo diseño… lo más premium posible»): the same Aura
    // layout as Buscar ▸ Explorar — section headers, the Aura tile, the gutter — instead of the classic Material buttons.
    AuraTvFocusScope {
        Box(
            Modifier
                .fillMaxSize()
                .auraScreenBackground(bloom, intensity = 0.42f),
        ) {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal)),
            ) {
                // Never fewer than before (two, three with the phone on its side); a wide pane gets Explorar's three to five.
                // Row 1114: three tiles a row only while each keeps room for a long word at the user's font size (Buscar's rule).
                val dialColumns = if ((maxWidth - 32.dp) / 3 >= 96.dp * LocalDensity.current.fontScale) 3 else 2
                val columns = if (dial) dialColumns else maxOf(itemsPerRow, auraExploreColumns(maxWidth, wideTabs, sizingPane, LocalDensity.current.fontScale))
                val tileMinHeight = auraExploreTileHeight(dial, wideTabs, sizingPane)
                LazyColumn(
                    state = listState,
                    // Row 518: the status bar only — this screen draws no bar over the list, its header is the first item.
                    contentPadding = PaddingValues(
                        top = auraStatusBarPadding(),
                        bottom = bottomPad,
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusRestorer(),
                ) {
                    item(key = "mood_and_genres_header", contentType = "mood_and_genres_header") {
                        AuraDetailHeader(
                            title = stringResource(R.string.mood_and_genres),
                            onBack = { ActionLog.tap(ActionId.MOODS_BACK); navController.navigateUp() },
                            modifier = Modifier.animateItem(),
                            big = dial,
                        )
                    }

                    if (moodAndGenresList == null && isLoading) {
                        item(key = "mood_and_genres_loading", contentType = "mood_and_genres_loading") {
                            ShimmerHost(modifier = Modifier.animateItem()) {
                                Spacer(
                                    Modifier
                                        .padding(start = AuraSpacing.Gutter, top = AuraSpacing.SectionTop)
                                        .width(160.dp)
                                        .height(22.dp)
                                        .clip(AuraShapes.Pill)
                                        .background(AuraPalette.SurfaceFill),
                                )
                                repeat(8) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = AuraSpacing.Gutter, vertical = 5.dp),
                                    ) {
                                        repeat(columns) {
                                            Spacer(
                                                Modifier
                                                    .weight(1f)
                                                    .height(tileMinHeight)
                                                    .clip(AuraShapes.Card)
                                                    .background(AuraPalette.SurfaceFill),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (moodAndGenresList == null && !isLoading) {
                        item(key = "mood_and_genres_failed", contentType = "mood_and_genres_failed") {
                            AuraEmpty(
                                text = stringResource(R.string.couldnt_load_recommendations),
                                // Row 1114: in its plate on the dial phone.
                                modifier = Modifier
                                    .animateItem()
                                    .then(
                                        if (dial) {
                                            Modifier
                                                .padding(horizontal = AuraSpacing.Gutter, vertical = 12.dp)
                                                .auraGlassSegment(first = true, last = true)
                                        } else {
                                            Modifier
                                        },
                                    ),
                                actionLabel = stringResource(R.string.retry),
                                onAction = { ActionLog.tap(ActionId.MOODS_RETRY); viewModel.retry() },
                            )
                        }
                    }

                    // Review 2026-12-04: a header and then one item per row (as Buscar ▸ Explorar), so only the rows shown are
                    // composed and only their tiles ask for their artwork.
                    moodAndGenresList?.forEachIndexed { index, moodAndGenres ->
                        item(key = "mood_and_genres_section_$index") {
                            if (dial) {
                                AuraSearchGroupLabel(
                                    text = moodAndGenres.title,
                                    modifier = Modifier.animateItem().padding(horizontal = AuraSpacing.Gutter),
                                )
                            } else {
                                AuraSectionHeader(title = moodAndGenres.title, modifier = Modifier.animateItem())
                            }
                        }
                        itemsIndexed(
                            items = moodAndGenres.items.chunked(columns),
                            key = { rowIndex, _ -> "mood_and_genres_section_${index}_row_$rowIndex" },
                        ) { _, row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .padding(horizontal = AuraSpacing.Gutter, vertical = 5.dp),
                            ) {
                                row.forEach {
                                    AuraGenreTile(
                                        label = it.title,
                                        onClick = {
                                            ActionLog.tap(ActionId.MOODS_ITEM)
                                            navController.navigate("youtube_browse/${it.endpoint.browseId}?params=${it.endpoint.params}")
                                        },
                                        modifier = Modifier.weight(1f),
                                        minHeight = tileMinHeight,
                                        imageUrl = rememberAuraGenreArtUrl(it),
                                        color = Color(it.stripeColor),
                                        solid = dial,
                                        compact = dial,
                                    )
                                }

                                repeat(columns - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
