package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.ui.screens.HomeSection
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.discovery.DiscoveryParsers
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import iad1tya.echo.music.utils.discovery.DiscoveryRules
import iad1tya.echo.music.viewmodels.ArtistListResolver
import iad1tya.echo.music.viewmodels.DiscoveryViewModel

/**
 * # The discovery shelves (owner 2026-12-03)
 *
 * «Usa lo que Aura ya puede leer de Spotify, Apple Music y YouTube Music para mejorar la app»: the four discovery shelves of Inicio.
 * Data and requests: [DiscoveryViewModel]; this file only draws and routes taps.
 *
 * Each shelf goes right after the section of the same kind ([auraDiscoveryAnchors]) — the week's releases after «Novedades de
 * tus artistas», the editorial lists after «Tus mixes», the similar artists after «Descubre», the country's top after «Lo más
 * escuchado este mes» — and appears only when its data is there, so the shelves already on screen never wait for it, and an item added
 * below or above the one in view does not move the list (LazyColumn keeps the first visible item by key). They follow Inicio's
 * «sin contenido repetido» rule (registry row 928): nothing the feed shows comes back, nothing repeats between them, and a shelf left
 * with fewer than three is hidden ([buildAuraDiscoveryHome]).
 */

internal enum class AuraDiscoveryShelf { RELEASES, EDITORIAL, SIMILAR, CHARTS }

/**
 * What Inicio shows (owner 2026-12-03: «que haya otra opción híbrida aparte de solo mi gusto para que se combine mi gusto con esto»),
 * stored in `HomeHybridKey`; [ALL] (the old `homeTasteOnly` off) is no longer offered since 2026-12-18 (owner: no switches). The editorial lists of
 * the user's genres and «Descubre por artistas parecidos» are built from the user's taste and show in every mode; the country's top
 * and the week's releases (the same for anybody in the country) only in [HYBRID] and [ALL]; YouTube's other generic shelves only in
 * [ALL] (`computeHomeSections`).
 */
internal enum class AuraHomeMode {
    TASTE, HYBRID, ALL;

    /** «Lo más escuchado en tu país» and «Lanzamientos de la semana». */
    val showsTrends: Boolean get() = this != TASTE

    /** Whether this mode is taste-based (every mode but [ALL]). */
    val tasteOnly: Boolean get() = this != ALL

    /** The value of `HomeHybridKey` for this mode; [ALL] does not read it and keeps [current]. */
    fun hybrid(current: Boolean): Boolean = when (this) {
        TASTE -> false
        HYBRID -> true
        ALL -> current
    }

    companion object {
        fun of(tasteOnly: Boolean, hybrid: Boolean): AuraHomeMode = when {
            !tasteOnly -> ALL
            hybrid -> HYBRID
            else -> TASTE
        }
    }
}

/**
 * The «Gusto + tendencias» chip of Inicio's chips row (owner 2026-12-03: «que salga la opción para cambiar a donde sale todo más mi gusto.
 * Y si la vuelvo a tocar se desactive»): selected while the mode is [AuraHomeMode.HYBRID]. A tap turns it on from any other mode; a tap
 * while on goes back to [from], the mode it was turned on from, else to «Solo mi gusto». Pure.
 */
internal fun auraHybridChipToggle(current: AuraHomeMode, from: AuraHomeMode?): AuraHomeMode =
    if (current != AuraHomeMode.HYBRID) AuraHomeMode.HYBRID
    else from?.takeIf { it != AuraHomeMode.HYBRID } ?: AuraHomeMode.TASTE

/**
 * After which section of Inicio each discovery shelf is drawn: the section of the same kind when Inicio has it, else the nearest one
 * that does; null = after the last section. Pure.
 */
internal fun auraDiscoveryAnchors(sections: List<HomeSection>): Map<AuraDiscoveryShelf, HomeSection?> {
    fun first(vararg preferred: HomeSection): HomeSection? = preferred.firstOrNull { it in sections }
    return mapOf(
        AuraDiscoveryShelf.RELEASES to first(HomeSection.NewFromArtists, HomeSection.KeepListening),
        AuraDiscoveryShelf.EDITORIAL to first(HomeSection.Mixes, HomeSection.Discover, HomeSection.NewFromArtists, HomeSection.KeepListening),
        AuraDiscoveryShelf.SIMILAR to first(HomeSection.Discover, HomeSection.Mixes, HomeSection.NewFromArtists, HomeSection.KeepListening),
        AuraDiscoveryShelf.CHARTS to first(
            HomeSection.MonthTop, HomeSection.ForgottenFavorites, HomeSection.Discover, HomeSection.Mixes,
            HomeSection.NewFromArtists, HomeSection.KeepListening,
        ),
    )
}

/** What the discovery shelves of Inicio show after the «already shown» rule; null = not drawn. */
internal class AuraDiscoveryHome(
    val chartSongs: List<DiscoveryRepository.ChartSong>?,
    val chartAlbums: List<DiscoveryRepository.ChartAlbum>?,
    val releases: List<DiscoveryParsers.ItunesEntry>?,
    val editorial: List<DiscoveryViewModel.EditorialPick>?,
    val similar: List<DiscoveryViewModel.SimilarArtist>?,
)

/**
 * Title-and-artist keys of every song and album Inicio already shows ([DiscoveryRules.songKey]): the feed's shelves, its local «Seguir
 * escuchando» and the pins of the quick access.
 */
internal fun auraHomeFeedKeys(feed: AuraHomeFeed): Set<String> {
    val keys = HashSet<String>()
    fun song(s: Song) {
        keys.add(DiscoveryRules.songKey(s.song.title, s.artists.firstOrNull()?.name.orEmpty()))
    }
    fun local(item: LocalItem) {
        when (item) {
            is Song -> song(item)
            is Album -> keys.add(DiscoveryRules.songKey(item.album.title, item.artists.firstOrNull()?.name.orEmpty()))
            else -> Unit
        }
    }
    fun yt(item: YTItem) {
        when (item) {
            is SongItem -> keys.add(DiscoveryRules.songKey(item.title, item.artists.firstOrNull()?.name.orEmpty()))
            is AlbumItem -> keys.add(DiscoveryRules.songKey(item.title, item.artists?.firstOrNull()?.name.orEmpty()))
            else -> Unit
        }
    }
    listOfNotNull(feed.hero, feed.forgotten, feed.monthTop, feed.dayMix, feed.oneYearAgo, feed.lastYearFavorites).flatten().forEach(::song)
    (listOfNotNull(feed.keepListeningYt, feed.mixesYt, feed.newFromArtists) + feed.discoverYt + feed.rawSections.values +
        feed.discoverLocal.map { it.items } + listOf(feed.pins)).flatten().forEach(::yt)
    feed.keepListeningLocal.orEmpty().forEach(::local)
    return keys
}

/**
 * The discovery shelves of Inicio, top to bottom in the order they are drawn (releases, editorial lists, similar artists, the country's
 * top), each claiming against [feedKeys] and the shelves before it. Pure.
 */
internal fun buildAuraDiscoveryHome(
    feedKeys: Set<String>,
    charts: DiscoveryRepository.CountryCharts?,
    releases: List<DiscoveryParsers.ItunesEntry>?,
    editorial: List<DiscoveryViewModel.EditorialPick>?,
    similar: List<DiscoveryViewModel.SimilarArtist>?,
): AuraDiscoveryHome {
    val shown = HashSet(feedKeys)
    val min = DiscoveryViewModel.MIN_SHELF
    val releasesShown = DiscoveryRules.claimFresh(releases, shown, { DiscoveryRules.songKey(it.title, it.artist) }, min)
    val editorialShown = DiscoveryRules.claimFresh(editorial, shown, { "playlist:" + it.playlist.id }, min)
    val similarShown = DiscoveryRules.claimFresh(
        similar, shown,
        { DiscoveryRules.songKey(it.song.title, it.song.artists.firstOrNull()?.name.orEmpty()) }, min,
    )
    val chartSongs = DiscoveryRules.claimFresh(charts?.songs, shown, { DiscoveryRules.songKey(it.title, it.artist) }, min)
    val chartAlbums = DiscoveryRules.claimFresh(charts?.albums, shown, { DiscoveryRules.songKey(it.title, it.artist) }, min)
    return AuraDiscoveryHome(chartSongs, chartAlbums, releasesShown, editorialShown, similarShown)
}

/** The key of a card whose tap is matched on YouTube Music ([DiscoveryViewModel.working]): its card shows a spinner meanwhile. */
internal object AuraDiscoveryTapKeys {
    const val CHART_ALL = "tap_chart_all"
    fun release(entry: DiscoveryParsers.ItunesEntry) = "tap_rel_" + entry.appleId
    fun chartSong(song: DiscoveryRepository.ChartSong) = "tap_chs_" + DiscoveryRules.songKey(song.title, song.artist)
    fun chartAlbum(album: DiscoveryRepository.ChartAlbum) = "tap_cha_" + DiscoveryRules.songKey(album.title, album.artist)
    fun genreAlbum(item: DiscoveryRepository.GenreItem) = "tap_gal_" + item.appleId
    fun genreSong(item: DiscoveryRepository.GenreItem) = "tap_gso_" + item.appleId
}

/** The spinner over a card while its tap is being matched. */
@Composable
private fun BoxScope.AuraDiscoveryWorkingBadge() {
    Box(
        modifier = Modifier
            .align(Alignment.Center)
            .size(36.dp)
            .clip(CircleShape)
            .background(AuraPalette.Ground.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        AuraDiscoverySpinner()
    }
}

@Composable
private fun AuraDiscoverySpinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(20.dp),
        strokeWidth = 2.dp,
        color = AuraPalette.Teal,
        trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
    )
}

/** What a tap on a discovery card does; the screen wires these to the player and the navigation. */
internal class AuraDiscoveryActions(
    val playChartSong: (DiscoveryRepository.ChartSong) -> Unit,
    val playChart: (List<DiscoveryRepository.ChartSong>) -> Unit,
    val openChartAlbum: (DiscoveryRepository.ChartAlbum) -> Unit,
    val openRelease: (DiscoveryParsers.ItunesEntry) -> Unit,
    val openPlaylist: (DiscoveryParsers.SpotifyPlaylistCard) -> Unit,
    val playSimilar: (DiscoveryViewModel.SimilarArtist) -> Unit,
    val similarMenu: (DiscoveryViewModel.SimilarArtist) -> Unit,
)

/**
 * Opens a Spotify playlist as a song list, matched on YouTube Music, WITHOUT starting playback: the artist page's list mechanism
 * ([ArtistListResolver], the «This Is» lists), which fills the list while it is shown.
 */
internal fun auraOpenSpotifyList(navController: NavController, playlist: DiscoveryParsers.SpotifyPlaylistCard) {
    val key = ArtistLists.spotifyKey(playlist.id) ?: return
    auraOpenDiscoveryList(navController, key, playlist.title, playlist.imageUrl)
}

/** Opens [key] (a Spotify playlist or an Apple release) as the artist page's song list, without playback; [cover] is the image of its card. */
internal fun auraOpenDiscoveryList(navController: NavController, key: ArtistLists.Key, title: String, cover: String? = null) {
    ArtistListResolver.register(key, title)
    ArtistListResolver.registerCover(key, cover)
    navController.navigateOnce(
        "artist/$AURA_DISCOVERY_ROUTE_OWNER/items?browseId=${ArtistSectionBuffer.PLAYLIST_BUFFER_BROWSE_ID}&params=${key.value}",
    )
}

/** The artist id the list route needs; no artist page has it (the list screen only reads it for an artist's own albums). */
private const val AURA_DISCOVERY_ROUTE_OWNER = "aura_discovery"

/** Emits the discovery shelves anchored after [anchor] (null = after the last section). */
internal fun LazyListScope.auraDiscoveryHomeItems(
    anchor: HomeSection?,
    anchors: Map<AuraDiscoveryShelf, HomeSection?>,
    home: AuraDiscoveryHome,
    cardScale: Float,
    countryName: String,
    actions: AuraDiscoveryActions,
    /** [DiscoveryViewModel.working]: the card being matched. */
    working: String?,
    /** The new Inicio (owner 2026-12-08): the country's top songs as pages of four rows, as every other song list there. */
    songPages: Boolean = false,
) {
    for (shelf in AuraDiscoveryShelf.entries) {
        if (anchors[shelf] != anchor) continue
        when (shelf) {
            AuraDiscoveryShelf.RELEASES -> home.releases?.let { releases ->
                item(key = "aura_discovery_releases", contentType = "aura_discovery_releases") {
                    Column(Modifier.animateItem()) {
                        AuraSectionHeader(title = stringResource(R.string.discovery_week_releases), label = countryName.ifBlank { null })
                        AuraShelf {
                            items(releases, key = { "rel_" + it.appleId }) { entry ->
                                AuraCoverCard(
                                    title = entry.title,
                                    subtitle = listOfNotNull(entry.artist.takeIf { it.isNotBlank() }, entry.genre).joinToString(" · "),
                                    thumbnailUrl = entry.artworkUrl,
                                    seed = entry.appleId,
                                    width = if (auraBitChordHomePhone()) AuraAlbumShelfWidth * cardScale else 150.dp * cardScale,
                                    onClick = { ActionLog.tap(ActionId.HOME_DISCOVERY_RELEASE); actions.openRelease(entry) },
                                    badge = if (working == AuraDiscoveryTapKeys.release(entry)) ({ AuraDiscoveryWorkingBadge() }) else null,
                                )
                            }
                        }
                    }
                }
            }

            AuraDiscoveryShelf.EDITORIAL -> home.editorial?.let { picks ->
                item(key = "aura_discovery_editorial", contentType = "aura_discovery_editorial") {
                    Column(Modifier.animateItem()) {
                        AuraSectionHeader(
                            title = stringResource(R.string.discovery_editorial),
                            label = picks.map { it.category.title }.distinct().joinToString(" · "),
                        )
                        AuraShelf {
                            items(picks, key = { "edl_" + it.playlist.id }) { pick ->
                                AuraCoverCard(
                                    title = pick.playlist.title,
                                    subtitle = pick.category.title,
                                    thumbnailUrl = pick.playlist.imageUrl,
                                    seed = pick.playlist.id,
                                    width = if (auraBitChordHomePhone()) AuraAlbumShelfWidth * cardScale else 150.dp * cardScale,
                                    onClick = { ActionLog.tap(ActionId.HOME_DISCOVERY_EDITORIAL); actions.openPlaylist(pick.playlist) },
                                )
                            }
                        }
                    }
                }
            }

            AuraDiscoveryShelf.SIMILAR -> home.similar?.let { artists ->
                item(key = "aura_discovery_similar", contentType = "aura_discovery_similar") {
                    Column(Modifier.animateItem()) {
                        AuraSectionHeader(
                            title = stringResource(R.string.discovery_similar),
                            label = stringResource(
                                R.string.discovery_similar_because,
                                artists.map { it.becauseOf }.distinct().take(3).joinToString(", "),
                            ),
                        )
                        AuraShelf {
                            items(artists, key = { "sim_" + it.song.id }) { pick ->
                                AuraCoverCard(
                                    title = pick.name,
                                    subtitle = pick.song.title,
                                    thumbnailUrl = pick.imageUrl ?: pick.song.thumbnail,
                                    seed = pick.name,
                                    width = if (auraBitChordHomePhone()) AuraAlbumShelfWidth * cardScale else 132.dp * cardScale,
                                    shape = CircleShape,
                                    onClick = { ActionLog.tap(ActionId.HOME_DISCOVERY_SIMILAR); actions.playSimilar(pick) },
                                    onLongClick = { ActionLog.tap(ActionId.HOME_DISCOVERY_SIMILAR_MENU); actions.similarMenu(pick) },
                                )
                            }
                        }
                    }
                }
            }

            AuraDiscoveryShelf.CHARTS -> if (home.chartSongs != null || home.chartAlbums != null) {
                item(key = "aura_discovery_charts", contentType = "aura_discovery_charts") {
                    Column(Modifier.animateItem()) {
                        AuraSectionHeader(
                            title = stringResource(R.string.discovery_country_top),
                            label = countryName.ifBlank { null },
                            onPlayAll = home.chartSongs?.let { songs -> { ActionLog.tap(ActionId.HOME_DISCOVERY_CHART_PLAY_ALL); actions.playChart(songs) } },
                            leading = if (working == AuraDiscoveryTapKeys.CHART_ALL) ({ AuraDiscoverySpinner() }) else null,
                        )
                        home.chartSongs?.let { songs ->
                            if (songPages) {
                                AuraSongPages(itemCount = songs.size) { index ->
                                    val song = songs[index]
                                    AuraSongRow(
                                        title = song.title,
                                        subtitle = song.artist,
                                        thumbnailUrl = song.artworkUrl,
                                        seed = song.title + song.artist,
                                        leading = if (working == AuraDiscoveryTapKeys.chartSong(song)) ({ AuraDiscoverySpinner() }) else null,
                                        onClick = { ActionLog.tap(ActionId.HOME_DISCOVERY_CHART_SONG); actions.playChartSong(song) },
                                    )
                                }
                            } else AuraShelf {
                                items(songs, key = { "chs_" + DiscoveryRules.songKey(it.title, it.artist) }) { song ->
                                    AuraCoverCard(
                                        title = song.title,
                                        subtitle = song.artist,
                                        thumbnailUrl = song.artworkUrl,
                                        seed = song.title + song.artist,
                                        width = 140.dp * cardScale,
                                        onClick = { ActionLog.tap(ActionId.HOME_DISCOVERY_CHART_SONG); actions.playChartSong(song) },
                                        badge = if (working == AuraDiscoveryTapKeys.chartSong(song)) ({ AuraDiscoveryWorkingBadge() }) else null,
                                    )
                                }
                            }
                        }
                        home.chartAlbums?.let { albums ->
                            // Row 1031 (review): inside the new design's Inicio, its 16 dp gutter.
                            val labelGutter = if (LocalAuraBitChordHome.current) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter
                            AuraSectionLabel(
                                text = stringResource(R.string.albums).uppercase(),
                                modifier = Modifier.padding(start = labelGutter, end = labelGutter, top = 10.dp),
                            )
                            AuraShelf {
                                items(albums, key = { "cha_" + DiscoveryRules.songKey(it.title, it.artist) }) { album ->
                                    AuraCoverCard(
                                        title = album.title,
                                        subtitle = album.artist,
                                        thumbnailUrl = album.artworkUrl,
                                        seed = album.title + album.artist,
                                        width = 140.dp * cardScale,
                                        onClick = { ActionLog.tap(ActionId.HOME_DISCOVERY_CHART_ALBUM); actions.openChartAlbum(album) },
                                        badge = if (working == AuraDiscoveryTapKeys.chartAlbum(album)) ({ AuraDiscoveryWorkingBadge() }) else null,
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

/**
 * Novedades' «Lanzamientos por género» (owner 2026-12-03): one chip per Apple Music genre of the country ([genres], the user's genres
 * first), and the chosen genre's new albums and best new songs ([releases]). A tap finds the album or song on YouTube Music
 * ([DiscoveryViewModel.findAlbum] / [DiscoveryViewModel.findSong]); [working] is the card being matched.
 */
internal fun LazyListScope.auraGenreReleasesItems(
    genres: List<DiscoveryParsers.AppleGenre>?,
    selected: DiscoveryParsers.AppleGenre?,
    releases: DiscoveryRepository.GenreReleases?,
    countryName: String,
    cardScale: Float,
    working: String?,
    onGenre: (DiscoveryParsers.AppleGenre) -> Unit,
    openAlbum: (DiscoveryRepository.GenreItem) -> Unit,
    playSong: (DiscoveryRepository.GenreItem) -> Unit,
    allShownAbove: Boolean = false,
    failed: Boolean = false,
    /** Row 1031 (review): the new design — BitChord's shelf heading, its 16 dp gutter and its shelf rows. */
    bitChord: Boolean = false,
    /**
     * Row 1130 (Novedades «A · Portada y negro» on the phone, with [bitChord]): the 21 sp heading over the country, solid chips and
     * the songs as rows between thin separators on the black (the same tap plays each).
     */
    portada: Boolean = false,
) {
    if (genres.isNullOrEmpty()) return
    item(key = "aura_genre_releases", contentType = "aura_genre_releases") {
        val gutter = if (bitChord) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter
        Column(Modifier.animateItem()) {
            if (portada) {
                AuraBitChordShelfHeader(
                    title = stringResource(R.string.discovery_genre_releases),
                    subtitle = countryName.ifBlank { null },
                    titleStyle = auraPortadaSectionTitle(),
                )
            } else if (bitChord) {
                AuraBitChordShelfHeader(title = stringResource(R.string.discovery_genre_releases), subtitle = countryName.ifBlank { null })
            } else {
                AuraSectionHeader(title = stringResource(R.string.discovery_genre_releases), label = countryName.ifBlank { null })
            }
            // Row 1130: solid chips on the «Portada» phone (glass only on the account pill, the mini player and the bar).
            CompositionLocalProvider(LocalAuraSearchSolid provides (portada || LocalAuraSearchSolid.current)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = gutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp).tvFocusRestorer(),
            ) {
                items(genres, key = { "gen_" + it.curatorId }) { genre ->
                    AuraChip(
                        text = genre.label,
                        selected = genre.curatorId == selected?.curatorId,
                        onClick = { ActionLog.tap(ActionId.NOV_GENRE); onGenre(genre) },
                    )
                }
            }
            }
            // Row 970 (screen audit #15): while the chosen genre loads, a spinner; when it did not load, say so — a tap asks again
            // (as tapping its chip already did). Both used to show nothing.
            if (selected != null && releases == null) {
                if (failed) {
                    Text(
                        text = stringResource(R.string.discovery_genre_releases_failed),
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        modifier = Modifier
                            .padding(start = gutter, end = gutter, top = 4.dp)
                            .clip(AuraShapes.Pill)
                            .auraClickableInternal(onClick = { ActionLog.tap(ActionId.NOV_GENRE); onGenre(selected) })
                            .padding(vertical = 8.dp),
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.padding(start = gutter, end = gutter, top = 12.dp),
                    ) {
                        AuraDiscoverySpinner()
                    }
                }
            }
            // Owner 2026-12-04: Apple has releases for this genre, but none by an artist the user follows.
            // Row 968: Novedades drops the releases its radar already shows ([NovedadesShelves.withoutRadarReleases]); when that
            // was all of them, they are above — not "none of your artists".
            if (releases != null && releases.albums.isEmpty() && releases.songs.isEmpty()) {
                Text(
                    text = stringResource(
                        if (allShownAbove) R.string.discovery_genre_releases_all_above else R.string.discovery_genre_releases_none,
                    ),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    modifier = Modifier.padding(start = gutter, end = gutter, top = 12.dp),
                )
            }
            // Row 1031 (review): BitChord's shelf row in the new design (16 dp gutter, 14 dp between cards), as Novedades' others.
            val shelfMetrics = if (bitChord) AuraBitChordShelfMetrics else null
            releases?.albums?.takeIf { it.isNotEmpty() }?.let { albums ->
                CompositionLocalProvider(LocalAuraShelfMetrics provides shelfMetrics) { AuraShelf {
                    items(albums, key = { "gal_" + it.appleId }) { album ->
                        AuraCoverCard(
                            title = album.title,
                            subtitle = album.artist,
                            thumbnailUrl = album.artworkUrl,
                            seed = album.appleId,
                            width = 150.dp * cardScale,
                            onClick = { ActionLog.tap(ActionId.NOV_GENRE_RELEASE); openAlbum(album) },
                            badge = if (working == AuraDiscoveryTapKeys.genreAlbum(album)) ({ AuraDiscoveryWorkingBadge() }) else null,
                        )
                    }
                } }
            }
            releases?.songs?.takeIf { it.isNotEmpty() }?.let { songs ->
                if (portada) {
                    // Row 1130: «CANCIONES» as rows between thin separators — cover, title, artist and ▶; a tap plays the song as before.
                    AuraSectionLabel(
                        text = stringResource(R.string.songs).uppercase(),
                        modifier = Modifier.padding(start = gutter, end = gutter, top = 18.dp, bottom = 4.dp),
                    )
                    Column(Modifier.padding(horizontal = gutter)) {
                        AuraDivider()
                        songs.forEach { song ->
                            AuraGenreSongRow(
                                song = song,
                                working = working == AuraDiscoveryTapKeys.genreSong(song),
                                onPlay = { ActionLog.tap(ActionId.NOV_GENRE_RELEASE); playSong(song) },
                            )
                            AuraDivider()
                        }
                    }
                } else {
                AuraSectionLabel(
                    text = stringResource(R.string.songs).uppercase(),
                    modifier = Modifier.padding(start = gutter, end = gutter, top = 10.dp),
                )
                CompositionLocalProvider(LocalAuraShelfMetrics provides shelfMetrics) { AuraShelf {
                    items(songs, key = { "gso_" + it.appleId }) { song ->
                        AuraCoverCard(
                            title = song.title,
                            subtitle = song.artist,
                            thumbnailUrl = song.artworkUrl,
                            seed = song.appleId,
                            width = 140.dp * cardScale,
                            onClick = { ActionLog.tap(ActionId.NOV_GENRE_RELEASE); playSong(song) },
                            badge = if (working == AuraDiscoveryTapKeys.genreSong(song)) ({ AuraDiscoveryWorkingBadge() }) else null,
                        )
                    }
                } }
                }
            }
        }
    }
}

/** Row 1130: a song of «Lanzamientos por género» as a row on the black in Novedades «A · Portada y negro»; the whole row plays it. */
@Composable
private fun AuraGenreSongRow(
    song: DiscoveryRepository.GenreItem,
    working: Boolean,
    onPlay: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .auraTvRing(AuraShapes.Highlight)
            .auraClickableInternal(onClick = onPlay, contentDescription = song.title)
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .padding(vertical = 10.dp),
    ) {
        AuraCover(thumbnailUrl = song.artworkUrl, size = 46.dp, seed = song.appleId)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = song.artist,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (working) {
            AuraDiscoverySpinner()
        } else {
            // The mock's accent disc; the row itself is the button.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(AuraPalette.Teal),
            ) {
                AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 15.dp, tint = AuraPalette.OnAccent)
            }
        }
    }
}
