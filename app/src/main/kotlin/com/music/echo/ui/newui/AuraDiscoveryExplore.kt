package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.discovery.DiscoveryParsers
import iad1tya.echo.music.viewmodels.DiscoveryViewModel

/**
 * Owner 2026-12-03 («Explorar con categorías reales»): Spotify's own browse categories in Buscar ▸ Explorar, next to the moods and
 * genres it already had. Data: [DiscoveryViewModel.loadExplore] (one request a day, the app's language).
 */

/**
 * Buscar ▸ Explorar: Spotify's categories (genres, moods, decades, activities — the music ones of its «Explorar todo», in the app's
 * language) as Aura genre tiles with their artwork. A tile opens the category's playlists ([AuraDiscoveryCategorySheet]); nothing plays.
 */
internal fun LazyListScope.auraDiscoveryCategoryItems(
    categories: List<DiscoveryParsers.SpotifyCategory>?,
    columns: Int,
    minHeight: androidx.compose.ui.unit.Dp,
    onCategory: (DiscoveryParsers.SpotifyCategory) -> Unit,
    solid: Boolean = false,
    /** Row 1110 (Buscar «C · Dial» on the phone): a small-capitals title and compact tiles. */
    dial: Boolean = false,
) {
    val list = categories?.takeIf { it.isNotEmpty() } ?: return
    item(key = "aura_explore_categories_header", contentType = "aura_explore_header") {
        if (dial) {
            AuraSearchGroupLabel(
                text = stringResource(R.string.discovery_categories),
                modifier = Modifier.animateItem().padding(horizontal = AuraSpacing.Gutter),
            )
        } else {
            AuraSectionHeader(title = stringResource(R.string.discovery_categories), modifier = Modifier.animateItem())
        }
    }
    itemsIndexed(
        items = list.chunked(columns),
        key = { rowIndex, _ -> "aura_explore_category_row_$rowIndex" },
        contentType = { _, _ -> "aura_explore_category_row" },
    ) { _, row ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = AuraSpacing.Gutter, vertical = 5.dp),
        ) {
            row.forEach { category ->
                AuraGenreTile(
                    label = category.title,
                    onClick = { ActionLog.tap(ActionId.SEARCHTAB_CATEGORY); onCategory(category) },
                    modifier = Modifier.weight(1f),
                    minHeight = minHeight,
                    imageUrl = category.imageUrl,
                    solid = solid,
                    compact = dial,
                )
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** The playlists of a Spotify category, in a sheet: a tap opens one as a song list (no playback). Read when the sheet opens. */
@Composable
internal fun AuraDiscoveryCategorySheet(
    category: DiscoveryParsers.SpotifyCategory,
    viewModel: DiscoveryViewModel,
    onPlaylist: (DiscoveryParsers.SpotifyPlaylistCard) -> Unit,
) {
    var playlists by remember(category.id) { mutableStateOf<List<DiscoveryParsers.SpotifyPlaylistCard>?>(null) }
    var failed by remember(category.id) { mutableStateOf(false) }
    LaunchedEffect(category.id) {
        val found = viewModel.categoryPlaylists(category.id)
        if (found.isNullOrEmpty()) failed = true else playlists = found
    }
    Column(Modifier.fillMaxWidth()) {
        AuraSectionHeader(title = category.title)
        val list = playlists
        when {
            list != null -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                items(list, key = { it.id }) { playlist ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .auraTvRing(AuraShapes.Highlight)
                            .clip(AuraShapes.Highlight)
                            .auraClickableInternal(
                                onClick = { ActionLog.tap(ActionId.SEARCHTAB_CATEGORY_PLAYLIST); onPlaylist(playlist) },
                                contentDescription = playlist.title,
                            )
                            .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
                    ) {
                        AuraCover(thumbnailUrl = playlist.imageUrl, size = 52.dp, seed = playlist.id)
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = playlist.title,
                                style = AuraType.RowTitle,
                                color = AuraPalette.OnGround,
                                maxLines = 2,
                                overflow = AuraDefaultOverflow,
                            )
                            playlist.description?.let { description ->
                                Text(
                                    text = description,
                                    style = AuraType.RowSubtitle,
                                    color = AuraPalette.OnGroundMuted,
                                    maxLines = 2,
                                    overflow = AuraDefaultOverflow,
                                )
                            }
                        }
                    }
                }
            }
            failed -> AuraEmpty(text = stringResource(R.string.discovery_category_failed))
            else -> AuraLoadingLine()
        }
    }
}

