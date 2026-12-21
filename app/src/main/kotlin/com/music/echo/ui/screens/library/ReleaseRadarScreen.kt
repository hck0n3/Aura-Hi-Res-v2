package iad1tya.echo.music.ui.screens.library

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.R
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.ui.component.EmptyPlaceholder
import iad1tya.echo.music.ui.newui.NovedadesShelves
import iad1tya.echo.music.ui.newui.auraContentKind
import iad1tya.echo.music.ui.newui.novedadesTypeLabel
import iad1tya.echo.music.ui.newui.novedadesVisitEnds
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.viewmodels.ReleaseRadarViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.component.auraDrawnGround
import iad1tya.echo.music.ui.component.auraDrawnGroundOn
import androidx.compose.ui.graphics.Color

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReleaseRadarScreen(
    navController: NavController,
    viewModel: ReleaseRadarViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val coroutineScope = rememberCoroutineScope()
    val releases by viewModel.releases.collectAsState()
    val caughtUp by viewModel.caughtUp.collectAsState()
    val loaded by viewModel.loaded.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    val lazyListState = rememberLazyListState()
    // Rows 674/675: seen per release shown; a release seen and played meanwhile leaves on the next visit. Row 968: the same
    // visit-end rule as the Novedades tab — opening an album from a row is not leaving, so a release played there is not
    // retired under the user's finger; the visit ends once this entry is off the back stack.
    val visitEntryId = (LocalLifecycleOwner.current as? NavBackStackEntry)?.id
    DisposableEffect(Unit) {
        onDispose {
            if (novedadesVisitEnds(visitEntryId, navController.currentBackStack.value.map { it.id })) viewModel.endRadarVisit()
        }
    }

    // Auto-refresh on open is staleness-gated: ReleaseRadarViewModel.init runs the pass only when the last successful run is
    // older than 6h (heals a stale list when MIUI reaps the weekly Friday worker). The weekly drop is untouched, and the
    // toolbar action below is still an explicit manual override. Row 968: both run in the foreground (runInForeground).

    // Spotify Release Radar parity: weekly worker + stale refresh on open (6h gate), album art/artist/year
    // per row, tap opens album/{playId}, play button runs full album radio. No further gaps found.

    val drawnGround = auraDrawnGroundOn()
    Scaffold(
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                title = { Text(stringResource(R.string.release_radar_title)) },
                navigationIcon = {
                    IconButton(onClick = { ActionLog.tap(ActionId.RADAR_BACK); navController.navigateUp() }) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            ActionLog.tap(ActionId.RADAR_REFRESH)
                            viewModel.refresh()
                            Toast.makeText(
                                context,
                                context.getString(R.string.release_radar_refreshing),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.refresh),
                            contentDescription = stringResource(R.string.release_radar_refreshing),
                        )
                    }
                },
            )
        },
        modifier = Modifier.fillMaxSize().auraDrawnGround(drawnGround),
        // Row 1296 (review): on the new design's flat ground the page paints the ground while drawing, the colour of its bar's
        // plate (also darkened beside the split player); otherwise the Scaffold's default, the theme's ground, as before.
        containerColor = if (drawnGround) Color.Transparent else MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues(),
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .tvFocusRestorer(),
        ) {
            if (releases.isEmpty() && (!loaded || refreshing)) {
                // Row 970 (#8): the database not read yet, or the entry pass still looking — not «no releases».
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (releases.isEmpty()) {
                item {
                    EmptyPlaceholder(
                        icon = R.drawable.new_release,
                        text = stringResource(if (caughtUp) R.string.novedades_caught_up else R.string.release_radar_empty),
                    )
                }
            }

            items(
                items = releases,
                key = { it.id },
            ) { item ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        // Row 675: seen when the row is really on screen, not when the list precomposes it.
                        .onVisibilityChanged { if (it) viewModel.markReleaseShown(item.playId) }
                        .clickable {
                            ActionLog.tap(ActionId.RADAR_OPEN)
                            // Open EXACTLY this release by its OWN playId (the AlbumItem/browseId this row
                            // was built from) so the destination matches the cover shown on the row. Legacy
                            // rows can carry a blank playId — same guard as the play button below — so we
                            // never navigate to a broken/generic "album/" route.
                            if (item.playId.isNotBlank()) {
                                navController.navigate("album/${item.playId}")
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    AsyncImage(
                        model = item.artworkUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Rows 653/710: the same Sencillo/EP/Álbum the Novedades cards print for this row
                        // (the stored radar type as the AlbumItem description, then auraContentKind).
                        val typeLabel = novedadesTypeLabel(
                            auraContentKind(
                                AlbumItem(
                                    browseId = item.playId,
                                    playlistId = "",
                                    title = item.title,
                                    artists = null,
                                    thumbnail = "",
                                    description = NovedadesShelves.typeHint(item.type),
                                ),
                            ),
                        )
                        Text(
                            text = listOfNotNull(typeLabel, item.artist, item.releaseDate.year.toString()).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Explicit PLAY affordance (About promise: "el radar puede reproducir cada estreno
                    // completo"). Radar rows are albums/releases (playId = album browseId, no direct song),
                    // so resolve the album's audio playlist and play the WHOLE release as its own queue —
                    // same album-radio path AlbumScreen/NewReleaseScreen use. The row body keeps opening
                    // the album page. Legacy rows can have a blank playId (same guard as
                    // HomeViewModel.getNewFromArtists) — no button for those.
                    if (item.playId.isNotBlank()) IconButton(
                        onClick = {
                            ActionLog.tap(ActionId.RADAR_PLAY)
                            coroutineScope.launch(Dispatchers.IO) {
                                YouTube.album(item.playId)
                                    .onSuccess { albumPage ->
                                        withContext(Dispatchers.Main) {
                                            // Ronda 10: contextId — ver Items.kt.
                                            playerConnection?.playQueue(
                                                YouTubeAlbumRadio(
                                                    albumPage.album.playlistId,
                                                    contextId = iad1tya.echo.music.playback.ShuffleContexts.album(item.playId),
                                                ),
                                            )
                                        }
                                    }
                                    .onFailure { error ->
                                        reportException(error)
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(
                                                context,
                                                context.getString(R.string.error_unknown),
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.play),
                            contentDescription = stringResource(R.string.play),
                        )
                    }
                }
            }
        }
    }
}
