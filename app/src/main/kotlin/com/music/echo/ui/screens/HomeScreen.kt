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
import iad1tya.echo.music.ui.component.ChipsRow
import iad1tya.echo.music.ui.component.HideOnScrollFAB
import iad1tya.echo.music.ui.component.LocalBottomSheetPageState
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.NavigationTitle
import iad1tya.echo.music.ui.component.shimmer.GridItemPlaceHolder
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.component.shimmer.TextPlaceholder
import iad1tya.echo.music.ui.component.SongListItem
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


/**
 * The shelves of Inicio under the quick access and the «Para ti» hero (both drawn above them, outside this list).
 *
 * Owner 2026-12-02 («no quiero contenido repetitivo» and the comparison with the big streaming apps): «Top diario»,
 * «Canciones del momento», «Reproducido recientemente» and «Tu mix de %s» are no longer shelves of their own — the month's
 * most played replaces the first two, the hero and «Seguir escuchando» cover the recents, and the genre mix is one of «Tus
 * mixes» — and the pinned playlists («Fijadas en inicio») join the quick-access block.
 */
sealed class HomeSection(val id: String) {
    // «Seguir escuchando»: the feed's listen-again shelf, or the albums / artists played lately.
    data object KeepListening : HomeSection("keep_listening")
    // «Novedades de tus artistas»: the release radar's releases not heard yet (the same rules as Novedades).
    data object NewFromArtists : HomeSection("new_from_artists")
    // «Tus mixes»: the feed's mixes shelf, or up to three daily / genre mixes.
    data object Mixes : HomeSection("mixes")
    // Owner 2026-12-08: playlists for the season of the year, Christian, secular or both by the user's listening (`SeasonalShelf`).
    data object Seasonal : HomeSection("seasonal")
    // Row 1679 (owner 2026-12-18): the time-of-day mix under its day's name («Viernes por la noche: dembow») when it is not the hero.
    data object DayMix : HomeSection("day_mix")
    // «Descubre»: up to two other feed shelves, or up to two «Similares a…» rows.
    data object Discover : HomeSection("discover")
    data object ForgottenFavorites : HomeSection("forgotten_favorites")
    // «Lo más escuchado este mes».
    data object MonthTop : HomeSection("month_top")
    // Row 1680 (owner 2026-12-18, «Cápsula del tiempo»): «Hace un año escuchabas» and «Tus favoritas de <año pasado>».
    data object OneYearAgo : HomeSection("one_year_ago")
    data object LastYearFavorites : HomeSection("last_year_favorites")
    // Row 1001 (owner 2026-12-06): «Recomendado para ti (IA)» and «Descubrimiento semanal» are no sections: they are pinned
    // first among the quick-access pins (`auraHomePins`).
    data object Podcasts : HomeSection("podcasts")
    data object AccountPlaylists : HomeSection("account_playlists")
    data object FromTheCommunity : HomeSection("from_the_community")
    // A feed shelf no section above took (index into `homePage.sections`).
    data class HomePageSection(val index: Int) : HomeSection("home_page_section_$index")
    data object MoodAndGenres : HomeSection("mood_and_genres")
}

/**
 * Which Inicio shelves exist, and in which order.
 *
 * Pure function of the feed's shape (whether each source produced something) and the preferences that reorder or cap the
 * home. The default order is the owner's (2026-12-02): what is built from the user first, then what is the same for anybody,
 * moods last. Whether a shelf is finally drawn is decided afterwards by the one «already shown» set of Inicio
 * (`AuraHomeShown`): a shelf left with fewer than three items is hidden.
 */
internal fun computeHomeSections(
    randomizeHomeOrder: Boolean,
    randomSeed: Long,
    tasteOnlyHome: Boolean,
    perfOn: Boolean,
    hasKeepListening: Boolean,
    hasNewFromArtists: Boolean,
    hasMixes: Boolean,
    hasDiscover: Boolean,
    hasForgottenFavorites: Boolean,
    hasMonthTop: Boolean,
    hasPodcasts: Boolean,
    hasAccountPlaylists: Boolean,
    hasCommunity: Boolean,
    homePageSectionIndexes: List<Int>,
    hasMoodAndGenres: Boolean,
    hasSeasonal: Boolean = false,
    hasDayMix: Boolean = false,
    hasOneYearAgo: Boolean = false,
    hasLastYearFavorites: Boolean = false,
): List<HomeSection> {
    // Perf mode (ULTRA): cap the home to the light shelves (the quick access and the hero above, and the first mix) so a
    // weak / TV / car GPU doesn't choke scrolling a long tail of carousels.
    if (perfOn) return if (hasMixes) listOf(HomeSection.Mixes) else emptyList()

    val personal = buildList {
        if (hasKeepListening) add(HomeSection.KeepListening)
        // «Novedades de tus artistas» IS the user's taste (releases from artists they follow / play) — shown even in
        // taste-only mode.
        if (hasNewFromArtists) add(HomeSection.NewFromArtists)
        if (hasMixes) add(HomeSection.Mixes)
        if (hasSeasonal) add(HomeSection.Seasonal)
        if (hasDayMix) add(HomeSection.DayMix)
        if (hasDiscover) add(HomeSection.Discover)
        if (hasForgottenFavorites) add(HomeSection.ForgottenFavorites)
        if (hasMonthTop) add(HomeSection.MonthTop)
        if (hasOneYearAgo) add(HomeSection.OneYearAgo)
        if (hasLastYearFavorites) add(HomeSection.LastYearFavorites)
        if (hasPodcasts) add(HomeSection.Podcasts)
        if (hasAccountPlaylists) add(HomeSection.AccountPlaylists)
    }
    // Generic shelves (the same for anybody) stay out of a taste-only home, as before.
    val generic = buildList {
        if (!tasteOnlyHome && hasCommunity) add(HomeSection.FromTheCommunity)
        if (!tasteOnlyHome) homePageSectionIndexes.forEach { add(HomeSection.HomePageSection(it)) }
    }
    // Owner 2026-12-02: «Estado de ánimo y géneros» always closes Inicio, «Solo mi gusto» or not (it is a door to browse,
    // not a shelf of somebody else's picks).
    val moods = if (hasMoodAndGenres) listOf(HomeSection.MoodAndGenres) else emptyList()

    if (!randomizeHomeOrder) return personal + generic + moods
    // «Orden aleatorio»: each group shuffles within itself (seeded, so a recomposition keeps the order); the personal
    // shelves still come before the generic ones and the moods stay last. The seasonal shelf arrives after the rest of Inicio
    // is on screen: it is left out of the shuffle and goes after the mixes, so its arrival never moves the other shelves.
    val shuffled = (personal - HomeSection.Seasonal).shuffled(Random(randomSeed)).toMutableList()
    val mixesAt = shuffled.indexOf(HomeSection.Mixes)
    if (hasSeasonal) shuffled.add(if (mixesAt >= 0) mixesAt + 1 else shuffled.size, HomeSection.Seasonal)
    return shuffled + generic.shuffled(Random(randomSeed + 1)) + moods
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
    // is left as it was plus the forced-dark term: Aura forces the app dark, and the light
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
                    // Row 1002: a list the user saved wears the list frame, as on every other screen.
                    val framed = iad1tya.echo.music.ui.newui.auraGeneratedCoverFor(item.playlist)
                    if (framed != null) {
                        iad1tya.echo.music.ui.newui.AuraCover(
                            thumbnailUrl = item.playlist.thumbnail,
                            size = 100.dp,
                            seed = item.playlist.id,
                            generated = framed,
                        )
                    } else Column(modifier = Modifier.fillMaxSize()) {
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
