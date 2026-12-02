package iad1tya.echo.music.ui.screens

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.HorizontalCenteredHeroCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.SnackbarHostState
import iad1tya.echo.music.ui.newui.AuraPullRefreshIndicator
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.crossfade
import coil3.request.ImageRequest
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.utils.completed
import com.music.innertube.utils.parseCookieString
import com.music.innertube.YouTube
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.GridThumbnailHeight
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.ListItemHeight
import iad1tya.echo.music.constants.ListThumbnailSize
import iad1tya.echo.music.constants.HomeTasteOnlyKey
import iad1tya.echo.music.constants.HomeRichLayoutKey
import iad1tya.echo.music.constants.RandomizeHomeOrderKey
import iad1tya.echo.music.constants.ShowSpeedDialKey
import iad1tya.echo.music.constants.SmallGridThumbnailHeight
import iad1tya.echo.music.constants.ThumbnailCornerRadius
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.reco.AutoRecoPlaylistWorker
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.AlbumGridItem
import iad1tya.echo.music.ui.component.ArtistGridItem
import iad1tya.echo.music.ui.component.ChipsRow
import iad1tya.echo.music.ui.component.HideOnScrollFAB
import iad1tya.echo.music.ui.component.LocalBottomSheetPageState
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.NavigationTitle
import iad1tya.echo.music.ui.component.RandomizeGridItem
import iad1tya.echo.music.ui.component.shimmer.GridItemPlaceHolder
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.component.shimmer.TextPlaceholder
import iad1tya.echo.music.ui.component.SongGridItem
import iad1tya.echo.music.ui.component.SongListItem
import iad1tya.echo.music.ui.component.SpeedDialGridItem
import iad1tya.echo.music.ui.component.YouTubeGridItem
import iad1tya.echo.music.ui.component.YouTubeListItem
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.ArtistMenu
import iad1tya.echo.music.ui.menu.PlaylistMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.theme.rememberNewUiForcesDarkTheme
import iad1tya.echo.music.ui.utils.SnapLayoutInfoProvider
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.utils.anySyncActive
import iad1tya.echo.music.utils.isInternetAvailable
import iad1tya.echo.music.utils.listItemShape
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.constants.AiRecommendedPlaylistKey
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.CommunityPlaylistItem
import iad1tya.echo.music.viewmodels.HomeViewModel
import java.time.ZoneId
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import iad1tya.echo.music.viewmodels.DailyDiscoverItem
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog


sealed class HomeSection(val id: String, val baseWeight: Int) {
    data object SpeedDial : HomeSection("speed_dial", 100)
    data object QuickPicks : HomeSection("quick_picks", 90)
    // "Mix diario N": the old single DailyDiscover carousel split into up to 3 per-seed mixes.
    data class DailyMix(val index: Int) : HomeSection("daily_mix_$index", 80)
    // "Mix de la mañana/tarde/noche": light local row, near QuickPicks.
    data object TimeOfDayMix : HomeSection("time_of_day_mix", 85)
    // "Recomendado para ti (IA)": the persistent daily AI playlist (AutoRecoPlaylistWorker).
    data object AiRecommended : HomeSection("ai_recommended", 88)
    data object NewFromArtists : HomeSection("new_from_artists", 65)
    // "Nuevos lanzamientos": explorePage.newReleaseAlbums (previously fetched but never rendered).
    data object NewReleases : HomeSection("new_releases", 60)
    data object GenreMix : HomeSection("genre_mix", 45)
    data object KeepListening : HomeSection("keep_listening", 50)
    data object AccountPlaylists : HomeSection("account_playlists", 40)
    data object ForgottenFavorites : HomeSection("forgotten_favorites", 30)
    data object FromTheCommunity : HomeSection("from_the_community", 20)
    data class SimilarRecommendation(val index: Int) : HomeSection("similar_recommendation_$index", 10)
    data class HomePageSection(val index: Int) : HomeSection("home_page_section_$index", 10)
    data object MoodAndGenres : HomeSection("mood_and_genres", 5)
}

/**
 * Which Home shelves exist, and in which order.
 *
 * Pure function of the feed's shape (how many items each source produced) and the four preferences
 * that reorder or cap the home. Extracted from `HomeScreen`'s `remember` block so the classic Home and
 * the "Interfaz nueva" Home share ONE copy: both screens must agree on what a user sees and in which
 * order, and a second copy of these weights would drift the first time one of them is tuned.
 *
 * Behaviour is unchanged from the inline version — same guards, same weights, same perf-mode cap.
 */
internal fun computeHomeSections(
    randomizeHomeOrder: Boolean,
    randomSeed: Long,
    tasteOnlyHome: Boolean,
    showSpeedDial: Boolean,
    perfOn: Boolean,
    speedDialCount: Int,
    quickPickCount: Int,
    dailyMixItemCounts: List<Int>,
    timeOfDayMixSongCount: Int,
    aiRecommendedSongCount: Int,
    keepListeningCount: Int,
    accountPlaylistCount: Int,
    forgottenFavoritesCount: Int,
    communityPlaylistCount: Int,
    newFromArtistsCount: Int,
    genreMixSongCount: Int,
    similarRecommendationCount: Int,
    homePageSectionCount: Int,
    hasMoodAndGenres: Boolean,
    newReleaseAlbumCount: Int,
): List<HomeSection> {
    val list = mutableListOf<HomeSection>()

    if (showSpeedDial && speedDialCount > 0) list.add(HomeSection.SpeedDial)
    if (quickPickCount > 0) list.add(HomeSection.QuickPicks)
    // "Mix de la mañana/tarde/noche" — light local row, only when there's enough history.
    if (timeOfDayMixSongCount > 0) list.add(HomeSection.TimeOfDayMix)
    // "Recomendado para ti (IA)" IS the user's taste (built from their own history) — shown even in
    // taste-only mode; only exists once the opt-in worker has produced a non-empty playlist.
    if (aiRecommendedSongCount > 0) list.add(HomeSection.AiRecommended)
    // "From the community" is generic (not the user's taste) — hidden in taste-only mode.
    if (!tasteOnlyHome && communityPlaylistCount > 0) list.add(HomeSection.FromTheCommunity)
    // Up to 3 "Mix diario N" shelves, one per seed.
    dailyMixItemCounts.take(3).forEachIndexed { i, itemCount ->
        if (itemCount > 0) list.add(HomeSection.DailyMix(i))
    }
    // "Novedades de tus artistas" IS the user's taste (releases from artists they follow/play) — shown
    // even in taste-only mode (no tasteOnlyHome guard).
    if (newFromArtistsCount > 0) list.add(HomeSection.NewFromArtists)
    // "Nuevos lanzamientos": the explore feed's new-release albums (generic-ish but musical news) —
    // only when non-empty; gated off in perf mode below (heavy carousel).
    if (newReleaseAlbumCount > 0) list.add(HomeSection.NewReleases)
    if (keepListeningCount > 0) list.add(HomeSection.KeepListening)
    if (accountPlaylistCount > 0) list.add(HomeSection.AccountPlaylists)
    if (forgottenFavoritesCount > 0) list.add(HomeSection.ForgottenFavorites)
    // "Tu mix de [Género]" IS the user's taste (their own songs from their top genre) — shown even in
    // taste-only mode (no tasteOnlyHome guard).
    if (genreMixSongCount > 0) list.add(HomeSection.GenreMix)

    // Cap the "Similar a…" shelves: more than a few near-identical rows just makes a long,
    // monotonous tail at the bottom of the home.
    (0 until similarRecommendationCount).take(3).forEach { i ->
        list.add(HomeSection.SimilarRecommendation(i))
    }

    // Raw YouTube home feed = the same generic suggestions YouTube shows everyone. In taste-only
    // mode it stays OUT of the home (the user only wants their own taste here); it's still
    // available under Search/Explore. The taste-based YouTube recommendations come from
    // SimilarRecommendation + DailyDiscover (seeded from the user's followed artists, history,
    // favourites and albums).
    if (!tasteOnlyHome) {
        (0 until homePageSectionCount).forEach { i ->
            list.add(HomeSection.HomePageSection(i))
        }
    }

    // Generic genre/mood browse grid — hidden in taste-only mode.
    if (!tasteOnlyHome && hasMoodAndGenres) list.add(HomeSection.MoodAndGenres)

    val ordered: List<HomeSection> = if (randomizeHomeOrder) {
        list.sortedByDescending { section ->
            val sectionRandom = Random(randomSeed + section.id.hashCode())

            val base = when (section) {
                HomeSection.QuickPicks -> 10000
                HomeSection.SpeedDial,
                HomeSection.NewFromArtists,
                is HomeSection.DailyMix -> 500

                HomeSection.TimeOfDayMix,
                HomeSection.AiRecommended,
                HomeSection.KeepListening,
                HomeSection.AccountPlaylists,
                HomeSection.ForgottenFavorites,
                HomeSection.GenreMix,
                HomeSection.NewReleases,
                HomeSection.FromTheCommunity -> 300

                else -> 100
            }

            val modifier = when (section) {
                HomeSection.QuickPicks -> 0
                HomeSection.SpeedDial,
                HomeSection.NewFromArtists -> sectionRandom.nextInt(-200, 400)

                // The up-to-3 "Mix diario N" shelves shuffle as ONE group: a single shared weight
                // seeded by the group key (per-section ids "daily_mix_N" gave each mix an
                // independent weight, rendering them out of order / interleaved), tie-broken by
                // index so 1/2/3 stay contiguous and in order wherever the group lands.
                is HomeSection.DailyMix ->
                    Random(randomSeed + "daily_mix".hashCode()).nextInt(-200, 400) - section.index

                HomeSection.TimeOfDayMix,
                HomeSection.AiRecommended,
                HomeSection.KeepListening,
                HomeSection.AccountPlaylists,
                HomeSection.ForgottenFavorites,
                HomeSection.GenreMix,
                HomeSection.NewReleases,
                HomeSection.FromTheCommunity -> sectionRandom.nextInt(-100, 400)

                else -> sectionRandom.nextInt(-50, 50)
            }
            base + modifier
        }
    } else {
        // Logical reading order (the stable default): quick access -> for you -> time-of-day mix
        // (light row) -> daily mixes -> new from your artists -> new releases -> continue -> your
        // library -> re-engage -> more like X. The light TimeOfDayMix row sits between the QuickPicks
        // hero and the "Mix diario" carousels so heavy carousels are never adjacent.
        val defaultOrder = mapOf<HomeSection, Int>(
            HomeSection.SpeedDial to 1000,
            HomeSection.QuickPicks to 900,
            // Apple Listen Now: recents sit near the top, then Made for You, then new music.
            HomeSection.KeepListening to 880,
            HomeSection.AiRecommended to 860,
            HomeSection.TimeOfDayMix to 850,
            // Row 432 (owner 2026-10-18: «que Inicio sea más personal que nunca, que sienta que me conoce»): everything
            // that is BUILT FROM THE USER now sits above everything that is the same for anybody. "Tu mix de [género]",
            // "Porque escuchaste…" and "Favoritas olvidadas" used to sit BELOW the generic new-releases and community
            // shelves (480 / 400 / 500 against 620 / 450), i.e. the most personal rows were the last ones anyone
            // scrolled to. Order now: quick access → made for you → daily mixes → genre mix → "similar to" → forgotten
            // favourites → new from your artists → your playlists → then the shared, generic shelves.
            HomeSection.GenreMix to 690,
            HomeSection.ForgottenFavorites to 670,
            HomeSection.NewFromArtists to 650,
            HomeSection.AccountPlaylists to 600,
            HomeSection.NewReleases to 420,
            HomeSection.FromTheCommunity to 300,
            HomeSection.MoodAndGenres to 10
        )

        list.sortedByDescending { section ->
            when (section) {
                is HomeSection.DailyMix -> 700 - section.index
                is HomeSection.SimilarRecommendation -> 680 - section.index
                is HomeSection.HomePageSection -> 200 - section.index
                else -> defaultOrder[section] ?: 0
            }
        }
    }

    // Perf mode (ULTRA): cap the home to a few light shelves so a weak / TV / car GPU doesn't choke
    // scrolling a long tail of carousels. Keep the taste shelves that have dedicated light LazyRow
    // paths (QuickPicks + the FIRST daily mix — matching the old DailyDiscover gating) plus the cheap
    // SpeedDial tiles and the light TimeOfDayMix row; drop the rest (incl. the NewReleases carousel).
    return if (perfOn) {
        listOfNotNull(
            ordered.firstOrNull { it == HomeSection.SpeedDial },
            ordered.firstOrNull { it == HomeSection.QuickPicks },
            ordered.firstOrNull { it == HomeSection.TimeOfDayMix },
            ordered.firstOrNull { it is HomeSection.DailyMix && it.index == 0 },
        )
    } else {
        ordered
    }
}

@Composable
fun CommunityPlaylistCard(
    item: CommunityPlaylistItem,
    onClick: () -> Unit,
    onSongClick: (SongItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val context = LocalContext.current
    // Card fill picked by dark/light. This site never read DarkModeKey — it asks the SYSTEM only — so it
    // is left as it was plus the "Interfaz nueva" term: the redesign forces the app dark, and the light
    // branch here (surfaceVariant at 50% alpha) is a pale card on the redesign's near-black ground.
    val isDark = rememberNewUiForcesDarkTheme() || isSystemInDarkTheme()

    val containerColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }

    val dbPlaylist by database.playlistByBrowseId(item.playlist.id).collectAsState(initial = null)
    val isBookmarked = dbPlaylist?.playlist?.bookmarkedAt != null

    iad1tya.echo.music.ui.component.AuraCard(
        modifier = modifier
            .width(320.dp)
            .height(420.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor
        ),
        shape = RoundedCornerShape(28.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(modifier = Modifier.weight(1f)) {
                            AsyncImage(
                                model = item.songs.getOrNull(0)?.thumbnail?.resize(544, 544),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            )
                            AsyncImage(
                                model = item.songs.getOrNull(1)?.thumbnail?.resize(544, 544),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            )
                        }
                        Row(modifier = Modifier.weight(1f)) {
                            AsyncImage(
                                model = item.songs.getOrNull(2)?.thumbnail?.resize(544, 544),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            )
                            AsyncImage(
                                model = item.songs.getOrNull(3)?.thumbnail?.resize(544, 544),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = item.playlist.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.playlist.author?.name ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp)
            ) {
                item.songs.take(3).forEach { song ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(onClick = { ActionLog.tap(ActionId.HOMECOMM_SONG); onSongClick(song) }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = song.thumbnail.resize(544, 544),
                            contentDescription = null,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                text = song.artists.joinToString(", ") { it.name },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
            ) {
                IconButton(
                    onClick = {
                        ActionLog.tap(ActionId.HOMECOMM_PLAY)
                        item.playlist.playEndpoint?.let {
                            playerConnection?.playQueue(YouTubeQueue(it))
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_widget_play),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(
                    onClick = {
                        ActionLog.tap(ActionId.HOMECOMM_RADIO)
                        item.playlist.radioEndpoint?.let {
                            playerConnection?.playQueue(YouTubeQueue(it))
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.radio),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(
                    onClick = {
                        ActionLog.tap(ActionId.HOMECOMM_SAVE)
                        // P35: run the bookmark save on the lifecycle-safe application scope
                        // (outlives composition) instead of the composition-bound rememberCoroutineScope,
                        // so scrolling the card off-screen can't cancel a half-finished song save.
                        val appScope = (context.applicationContext as iad1tya.echo.music.App).applicationScope
                        appScope.launch(Dispatchers.IO) {
                            if (dbPlaylist?.playlist == null) {
                                database.transaction {
                                    val playlistEntity = PlaylistEntity(
                                        name = item.playlist.title,
                                        browseId = item.playlist.id,
                                        thumbnailUrl = item.playlist.thumbnail,
                                        remoteSongCount = item.playlist.songCountText?.split(" ")?.firstOrNull()?.toIntOrNull(),
                                        playEndpointParams = item.playlist.playEndpoint?.params,
                                        shuffleEndpointParams = item.playlist.shuffleEndpoint?.params,
                                        radioEndpointParams = item.playlist.radioEndpoint?.params
                                    ).toggleLike()
                                    insert(playlistEntity)
                                    appScope.launch(Dispatchers.IO) {
                                        item.songs.ifEmpty {
                                            YouTube.playlist(item.playlist.id).completed()
                                                .getOrNull()?.songs.orEmpty()
                                        }.map { it.toMediaMetadata() }
                                            .onEach(::insert)
                                            .mapIndexed { index, song ->
                                                PlaylistSongMap(
                                                    songId = song.id,
                                                    playlistId = playlistEntity.id,
                                                    position = index,
                                                    setVideoId = song.setVideoId
                                                )
                                            }
                                            .forEach(::insert)
                                    }
                                }
                            } else {
                                // Read the Compose state HERE: the transaction lambda runs later on the DB
                                // executor, where a now-null dbPlaylist meant an NPE on a worker thread.
                                val currentPlaylist = dbPlaylist?.playlist
                                if (currentPlaylist != null) {
                                    database.transaction {
                                        update(currentPlaylist.toggleLike())
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), CircleShape)
                ) {
                    Icon(
                        painter = painterResource(if (isBookmarked) R.drawable.library_add_check else R.drawable.library_add),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
