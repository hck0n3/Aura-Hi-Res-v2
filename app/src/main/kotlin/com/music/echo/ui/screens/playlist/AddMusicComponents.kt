package iad1tya.echo.music.ui.screens.playlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.newui.AuraAppleCoverDividerInset
import iad1tya.echo.music.ui.newui.AuraAppleListRowFrame
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraDetailSkeletonRow
import iad1tya.echo.music.ui.newui.AuraDrawableIconButton
import iad1tya.echo.music.ui.newui.AuraIconButton
import iad1tya.echo.music.ui.newui.AuraIconGlyph
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSongRow
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraStableCoverImage
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.viewmodels.LocalPlaylistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Trailing "+" that adds the row's song instantly and flips to a check once added (Apple-Music-style
 * instant feedback). The check is also shown for a de-duped add — either way the song IS in the playlist.
 */
@Composable
fun AddOrAddedButton(
    added: Boolean,
    onAdd: () -> Unit,
) {
    if (added) {
        IconButton(onClick = {}, enabled = false) {
            Icon(
                painter = painterResource(R.drawable.done),
                contentDescription = stringResource(R.string.done),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    } else {
        IconButton(onClick = { ActionLog.tap(ActionId.ADDMUSIC_ADD_BUTTON); onAdd() }) {
            Icon(
                painter = painterResource(R.drawable.add),
                contentDescription = stringResource(R.string.add_music),
            )
        }
    }
}

/**
 * "Suggested Songs" footer section: a header with a refresh button, plus 5 rows recommended from the
 * playlist's own content. Tapping the ROW (or title) PLAYS the song in the main player; tapping the
 * ARTWORK previews it in place (Apple behavior: artwork tap toggles the preview); the trailing "+" adds
 * the song to the playlist immediately. While the first (instant local-first) batch is still computing,
 * shimmer placeholders show instead of a blank.
 */
@Composable
fun SuggestedSongsSection(
    viewModel: LocalPlaylistViewModel,
    previewController: SongPreviewController,
    playerConnection: PlayerConnection,
    modifier: Modifier = Modifier,
) {
    val suggestions by viewModel.suggestedSongs.collectAsState()
    val isRefreshing by viewModel.isRefreshingSuggestions.collectAsState()
    val loaded by viewModel.suggestionsLoaded.collectAsState()
    val addedIds = remember { mutableStateListOf<String>() }
    val coroutineScope = rememberCoroutineScope()

    // Show shimmer while the first batch is still being computed OR a refresh top-up is in flight and we
    // have nothing yet — never a bare blank. Once loaded and genuinely empty, collapse the section.
    val showShimmer = suggestions.isEmpty() && (!loaded || isRefreshing)
    if (suggestions.isEmpty() && !showShimmer) return

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = AuraSpacing.Gutter, end = 6.dp, top = AuraSpacing.SectionTop),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.suggested_songs),
                style = AuraType.ContentSection,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.weight(1f),
            )
            // ALWAYS clickable — never gated on isRefreshing. The initial auto-load's Phase-B network
            // top-up used to flip isRefreshing=true and disable the button, so a first tap in that
            // window was silently eaten (user had to tap twice). refreshSuggestions() already carries a
            // ~300ms debounce that stops rapid double-fire, so the button can stay live at all times.
            AuraDrawableIconButton(
                painterId = R.drawable.refresh,
                contentDescription = stringResource(R.string.refresh),
                onClick = { ActionLog.tap(ActionId.ADDMUSIC_SUGGESTIONS_REFRESH); previewController.stop(); viewModel.refreshSuggestions() },
                tint = AuraPalette.OnGroundMuted,
            )
        }

        if (showShimmer) {
            // The Aura skeleton row (album, artist, search) instead of the classic Material placeholder.
            ShimmerHost {
                repeat(5) { AuraDetailSkeletonRow() }
            }
            return@Column
        }

        suggestions.forEachIndexed { index, song ->
            val isPreviewing = previewController.currentPreviewId == song.id
            val added = song.id in addedIds
            // The section is one item of the page's list: a row counts as seen once half of it is on screen (row 2080).
            var seen by remember(song.id) { mutableStateOf(false) }
            val seenModifier = if (seen) Modifier else Modifier.onGloballyPositioned { row ->
                if (!seen && row.size.height > 0 && row.boundsInWindow().height >= row.size.height / 2f) {
                    seen = true
                    viewModel.onSuggestionsSeen(listOf(song.id))
                }
            }
            AuraAppleListRowFrame(
                showDivider = index < suggestions.lastIndex,
                dividerInset = AuraAppleCoverDividerInset,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = seenModifier) {
                    Box(modifier = Modifier.weight(1f)) {
                        AuraSongRow(
                            title = song.song.title,
                            subtitle = song.artists.joinToString { it.name },
                            thumbnailUrl = song.song.thumbnailUrl,
                            seed = song.id,
                            isActive = isPreviewing,
                            isPlaying = isPreviewing && !previewController.isLoading,
                            explicit = song.song.explicit,
                            artworkSize = 50.dp,
                            artworkRatio = 1f,
                            artworkShape = AuraShapes.Artwork,
                            showQualityBadge = false,
                            appleLayout = true,
                            onClick = {
                                ActionLog.tap(ActionId.ADDMUSIC_SUGGESTION_PLAY)
                                // Real playback must stop any active preview so two songs don't play at once.
                                previewController.stop()
                                val videoId = song.id
                                if (videoId.isNotBlank()) {
                                    // Play by videoId — reliable and seeds radio (footer items are real DB rows,
                                    // online-fallback ones already resolved to song.id == videoId before showing).
                                    playerConnection.playQueue(
                                        YouTubeQueue(WatchEndpoint(videoId = videoId), song.toMediaMetadata()),
                                    )
                                } else {
                                    // Extremely rare (a DB row always has a videoId key); fall back to search.
                                    coroutineScope.launch(Dispatchers.IO) {
                                        val match = YouTube
                                            .search(
                                                "${song.title} ${song.artists.joinToString { it.name }}",
                                                YouTube.SearchFilter.FILTER_SONG,
                                            )
                                            .getOrNull()
                                            ?.items
                                            ?.filterIsInstance<SongItem>()
                                            ?.firstOrNull()
                                        if (match != null) {
                                            withContext(Dispatchers.Main) {
                                                playerConnection.playQueue(
                                                    YouTubeQueue(
                                                        WatchEndpoint(videoId = match.id),
                                                        match.toMediaMetadata(),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                        )
                        // Artwork tap = PREVIEW (Apple behavior). Row/title tap = PLAY in the main player.
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(50.dp)
                                .clip(AuraShapes.Artwork)
                                .clickable { previewController.toggle(song.id) },
                        )
                    }
                    if (added) {
                        AuraIconGlyph(
                            icon = AuraIcons.Check,
                            contentDescription = stringResource(R.string.done),
                            tint = AuraPalette.Teal,
                            modifier = Modifier
                                .sizeIn(minWidth = AuraSpacing.MinTouchTarget, minHeight = AuraSpacing.MinTouchTarget)
                                .wrapContentSize(),
                        )
                    } else {
                        AuraIconButton(
                            icon = AuraIcons.Plus,
                            contentDescription = stringResource(R.string.add_music),
                            onClick = {
                                ActionLog.tap(ActionId.ADDMUSIC_ADD_BUTTON)
                                viewModel.addLocalSongs(listOf(song.id)) { addedIds.add(song.id) }
                            },
                            tint = AuraPalette.Teal,
                        )
                    }
                }
            }
        }
    }
}

/**
 * "Featured Artists" footer section: a horizontal row of circular artist avatars (the distinct artists
 * appearing across the playlist, most-frequent first). Tapping navigates to the artist screen.
 */
@Composable
fun FeaturedArtistsSection(
    viewModel: LocalPlaylistViewModel,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val artists by viewModel.featuredArtists.collectAsState()
    // Row 1003: coming on screen again asks again the photos that failed before.
    LaunchedEffect(viewModel) { viewModel.onFeaturedArtistsShown() }
    FeaturedArtistsSection(artists = artists, navController = navController, modifier = modifier)
}

/** The same section for any [artists] (X1: the foot of a list brought from another platform). */
@Composable
fun FeaturedArtistsSection(
    artists: List<ArtistEntity>,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.featured_artists),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(artists, key = { it.id }) { artist ->
                FeaturedArtistItem(
                    artist = artist,
                    onClick = { ActionLog.tap(ActionId.ADDMUSIC_FEATURED_ARTIST); navController.navigate("artist/${artist.id}") },
                )
            }
        }
    }
}

@Composable
private fun FeaturedArtistItem(
    artist: ArtistEntity,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(84.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(72.dp),
        ) {
            // Row 1003: the artist glyph stays under the photo, so a photo still loading, missing or failed shows it instead of
            // an empty circle. A photo that failed, the first load included, is asked once more when the network comes back or
            // when the row is redrawn a minute later (AuraStableCoverImage).
            Icon(
                painter = painterResource(R.drawable.artist),
                contentDescription = null,
                modifier = Modifier
                    .padding(20.dp)
                    .size(32.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!artist.thumbnailUrl.isNullOrBlank()) {
                AuraStableCoverImage(
                    url = artist.thumbnailUrl,
                    contentScale = ContentScale.Crop,
                    decodeTo = 544,
                    seed = artist.id,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
