package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.CountryCodeToName
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.podcast.PodcastCategory
import iad1tya.echo.music.podcast.PodcastEpisode
import iad1tya.echo.music.podcast.PodcastProgressStore
import iad1tya.echo.music.podcast.PodcastRegionByLocation
import iad1tya.echo.music.podcast.PodcastShow
import iad1tya.echo.music.podcast.toMediaMetadata
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.newui.AuraCoverCard
import iad1tya.echo.music.ui.newui.AuraGlassRowMinHeight
import iad1tya.echo.music.ui.newui.auraMenuRowLabel
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraIconButton
import iad1tya.echo.music.ui.newui.AuraIconGlyph
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import iad1tya.echo.music.ui.newui.AuraDetailBackButton
import iad1tya.echo.music.ui.newui.AuraGlassCorner
import iad1tya.echo.music.ui.newui.AuraSearchDialOn
import iad1tya.echo.music.ui.newui.AuraSearchGroupLabel
import iad1tya.echo.music.ui.newui.AuraSearchIconDial
import iad1tya.echo.music.ui.newui.AuraSearchSolidFill
import iad1tya.echo.music.ui.newui.AuraTopControlSize
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraTopControlGlass
import iad1tya.echo.music.ui.newui.rememberAuraSearchDialPhone
import iad1tya.echo.music.viewmodels.PodcastViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastScreen(
    navController: NavController,
    viewModel: PodcastViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsState()
    val shows by viewModel.shows.collectAsState()
    val selectedShow by viewModel.selectedShow.collectAsState()
    val episodes by viewModel.episodes.collectAsState()
    val trending by viewModel.trending.collectAsState()
    val pinned by viewModel.pinned.collectAsState()
    val region by viewModel.region.collectAsState()
    val pickedRegion by viewModel.pickedRegion.collectAsState()
    val progress by viewModel.progress.collectAsState()
    var showRegionDialog by remember { mutableStateOf(false) }
    val playerConnection = LocalPlayerConnection.current

    val showPinned = selectedShow?.let { s -> pinned.any { it.id == s.id } } ?: false

    val skin = rememberAuraPanelSkin()
    val ground = if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.surface
    val accent = skin.accent

    if (skin.darkGround) {
        PremiumPodcastScreen(
            navController = navController,
            viewModel = viewModel,
            query = query,
            shows = shows,
            selectedShow = selectedShow,
            episodes = episodes,
            trending = trending,
            pinned = pinned,
            region = region,
            pickedRegion = pickedRegion,
            progress = progress,
            showPinned = showPinned,
            showRegionDialog = showRegionDialog,
            onShowRegionDialog = { showRegionDialog = it },
            playerConnection = playerConnection,
        )
        return
    }

    Scaffold(
        containerColor = ground,
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                deepGround = false, // Row 1131 review: this page paints its own flat ground.
                title = {
                    Text(
                        selectedShow?.title ?: stringResource(R.string.podcasts),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        ActionLog.tap(ActionId.PODCAST_BACK)
                        if (selectedShow != null) viewModel.closeShow() else navController.navigateUp()
                    }) { Icon(painterResource(R.drawable.arrow_back), contentDescription = null) }
                },
                actions = {
                    selectedShow?.let { s ->
                        IconButton(onClick = { ActionLog.tap(ActionId.PODCAST_PIN); viewModel.togglePin(s) }) {
                            Icon(
                                painter = painterResource(R.drawable.favorite),
                                contentDescription = "Guardar",
                                tint = if (showPinned) accent
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ground,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().background(ground).padding(padding)) {
            ClassicPodcastBody(
                viewModel = viewModel,
                query = query,
                shows = shows,
                selectedShow = selectedShow,
                episodes = episodes,
                trending = trending,
                pinned = pinned,
                region = region,
                progress = progress,
                skin = skin,
                accent = accent,
                onShowRegionDialog = { showRegionDialog = true },
                playerConnection = playerConnection,
            )
        }
    }

    if (showRegionDialog && !skin.darkGround) {
        ClassicRegionDialog(
            region = pickedRegion,
            onSelect = {
                viewModel.setRegion(it)
                showRegionDialog = false
            },
            onDismiss = { showRegionDialog = false },
        )
    }
}

@Composable
private fun PremiumPodcastScreen(
    navController: NavController,
    viewModel: PodcastViewModel,
    query: String,
    shows: List<PodcastShow>,
    selectedShow: PodcastShow?,
    episodes: List<PodcastEpisode>,
    trending: Map<PodcastCategory, List<PodcastShow>>,
    pinned: List<PodcastShow>,
    region: String,
    pickedRegion: String,
    progress: Map<String, PodcastProgressStore.Progress>,
    showPinned: Boolean,
    showRegionDialog: Boolean,
    onShowRegionDialog: (Boolean) -> Unit,
    playerConnection: PlayerConnection?,
) {
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    val insets = LocalPlayerAwareWindowInsets.current
    val topInset = remember(insets) { insets.only(WindowInsetsSides.Top) }
    // Row 1114 (owner 2026-12-12, «C · Dial» on the phone): glass back and heart, the categories' icon selector, the region as
    // Radio's «País» row, plates for what was started and for the episodes, the seasons' selector. Tablet, wide, TV, car and
    // the previous design keep this page as it was.
    val dial = rememberAuraSearchDialPhone()
    val onBack: () -> Unit = {
        ActionLog.tap(ActionId.PODCAST_SHOW_BACK)
        if (selectedShow != null) viewModel.closeShow() else navController.navigateUp()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 0.40f),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(topInset),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (dial) AuraSpacing.Gutter - 2.dp else 4.dp, end = if (dial) AuraSpacing.Gutter - 2.dp else AuraSpacing.Gutter, top = 8.dp),
            ) {
                if (dial) {
                    AuraDetailBackButton(onClick = onBack, glass = true)
                } else {
                    AuraIconButton(
                        icon = AuraIcons.ChevronRight,
                        contentDescription = "Atrás",
                        onClick = onBack,
                        size = 22.dp,
                        tint = AuraPalette.OnGroundMuted,
                        modifier = Modifier.rotate(180f),
                    )
                }
                Text(
                    text = selectedShow?.title ?: stringResource(R.string.podcasts),
                    style = AuraType.ScreenTitle,
                    color = AuraPalette.OnGround,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                selectedShow?.let { s ->
                    if (dial) {
                        PodcastDialHeart(
                            pinned = showPinned,
                            onToggle = { ActionLog.tap(ActionId.PODCAST_SHOW_PIN); viewModel.togglePin(s) },
                        )
                    } else {
                        IconButton(onClick = { ActionLog.tap(ActionId.PODCAST_SHOW_PIN); viewModel.togglePin(s) }) {
                            Icon(
                                painter = painterResource(R.drawable.favorite),
                                contentDescription = "Guardar",
                                tint = if (showPinned) AuraPalette.Teal else AuraPalette.OnGroundMuted,
                            )
                        }
                    }
                }
            }

            if (selectedShow == null) {
                PodcastSearchField(
                    value = query,
                    onValueChange = { viewModel.query.value = it },
                    onSearch = { viewModel.search() },
                    shape = if (dial) AuraShapes.Pill else AuraShapes.Card,
                )

                if (viewModel.searching) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                        CircularProgressIndicator(color = AuraPalette.Teal)
                    }
                }

                if (dial) {
                    PodcastDialCatalogue(
                        viewModel = viewModel,
                        query = query,
                        shows = shows,
                        trending = trending,
                        pinned = pinned,
                        region = region,
                        progress = progress,
                        insets = insets,
                        onShowRegionDialog = onShowRegionDialog,
                        playerConnection = playerConnection,
                    )
                } else LazyColumn(
                    contentPadding = insets.only(WindowInsetsSides.Bottom).asPaddingValues(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (query.isNotBlank() && shows.isNotEmpty()) {
                        items(shows, key = { it.id }) { show ->
                            PremiumShowRow(show) { viewModel.openShow(show) }
                        }
                    } else {
                        item(key = "region") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { ActionLog.tap(ActionId.PODCAST_REGION); onShowRegionDialog(true) }
                                    .padding(
                                        horizontal = AuraSpacing.Gutter,
                                        vertical = 10.dp,
                                    ),
                            ) {
                                Icon(
                                    painterResource(R.drawable.trending_up),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = AuraPalette.Teal,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Lo más escuchado en: ${CountryCodeToName[region.uppercase()] ?: region.uppercase()}",
                                    style = AuraType.RowTitle,
                                    color = AuraPalette.Teal,
                                )
                            }
                        }

                        val continueList = progress.values
                            .filter { !it.finished && it.title.isNotBlank() && it.positionMs > 0 }
                            .sortedByDescending { it.updatedAt }
                            .take(15)
                        if (continueList.isNotEmpty()) {
                            item(key = "continue_h") {
                                AuraSectionHeader(title = "Continuar escuchando")
                            }
                            item(key = "continue_c") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                    modifier = Modifier.padding(top = AuraSpacing.SectionGap),
                                ) {
                                    items(continueList, key = { it.audioUrl }) { p ->
                                        AuraCoverCard(
                                            title = p.title,
                                            subtitle = "▶ min ${p.positionMs / 60000} · ${p.showTitle}",
                                            thumbnailUrl = p.artworkUrl,
                                            seed = p.audioUrl,
                                            width = 118.dp,
                                            onClick = {
                                                ActionLog.tap(ActionId.PODCAST_CONTINUE)
                                                val md = MediaMetadata(
                                                    id = p.audioUrl,
                                                    title = p.title,
                                                    artists = listOf(
                                                        MediaMetadata.Artist(null, p.showTitle),
                                                    ),
                                                    duration = (p.durationMs / 1000).toInt(),
                                                    thumbnailUrl = p.artworkUrl,
                                                )
                                                playerConnection?.playQueue(
                                                    ListQueue(
                                                        title = p.showTitle,
                                                        items = listOf(md.toMediaItem()),
                                                        startIndex = 0,
                                                        position = p.positionMs,
                                                    ),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (pinned.isNotEmpty()) {
                            item(key = "pinned_h") {
                                AuraSectionHeader(title = stringResource(R.string.home_your_podcasts))
                            }
                            item(key = "pinned_c") {
                                SavedShowsGrid(
                                    shows = pinned.distinctBy { it.id },
                                    skin = rememberAuraPanelSkin(),
                                    premium = true,
                                ) { viewModel.openShow(it) }
                            }
                        }

                        viewModel.categories.forEach { cat ->
                            val list = trending[cat]
                            if (!list.isNullOrEmpty()) {
                                item(key = "h_${cat.genreId}") {
                                    AuraSectionHeader(title = cat.name)
                                }
                                item(key = "c_${cat.genreId}") {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
                                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                                        modifier = Modifier.padding(top = AuraSpacing.SectionGap),
                                    ) {
                                        items(list, key = { it.id }) { show ->
                                            AuraCoverCard(
                                                title = show.title,
                                                subtitle = show.author,
                                                thumbnailUrl = show.artworkUrl,
                                                seed = show.id,
                                                width = 118.dp,
                                                onClick = { ActionLog.tap(ActionId.PODCAST_OPEN_SHOW); viewModel.openShow(show) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (viewModel.loadingTrending && trending.isEmpty()) {
                            item(key = "loading") {
                                Box(
                                    Modifier.fillMaxWidth().padding(40.dp),
                                    Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = AuraPalette.Teal)
                                }
                            }
                        }
                        item(key = "spacer") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            } else {
                PremiumEpisodeList(
                    dial = dial,
                    selectedShow = selectedShow,
                    episodes = episodes,
                    progress = progress,
                    loading = viewModel.loadingEpisodes,
                    insets = insets,
                    onPlay = { ep0, resumeMs ->
                        val globalIndex = episodes.indexOfFirst { it.id == ep0.id }
                        viewModel.recordPlay(ep0, selectedShow.feedUrl, selectedShow.artworkUrl)
                        playerConnection?.playQueue(
                            ListQueue(
                                title = selectedShow.title,
                                items = episodes.map { it.toMediaMetadata().toMediaItem() },
                                startIndex = globalIndex.coerceAtLeast(0),
                                position = resumeMs,
                            ),
                        )
                    },
                )
            }
        }
    }

    if (showRegionDialog) {
        ListDialog(onDismiss = { onShowRegionDialog(false) }) {
            item {
                Text(
                    "Región de los podcasts",
                    style = AuraType.ScreenTitle,
                    color = AuraPalette.OnGround,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            val regions = (listOf(PodcastRegionByLocation, "us" to "Estados Unidos") +
                CountryCodeToName.toList().map { it.first.lowercase() to it.second })
                .distinctBy { it.first }
            // Owner 2026-12-21: «los menús de podcast tienen que tener el mismo estilo de Aura»: the rows of the floating menus' glass
            // slab (auraGlassSegment, as the player's artist chooser), the region in use ticked.
            itemsIndexed(regions, key = { _, it -> it.first }) { index, (code, name) ->
                val selected = code == pickedRegion
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .auraGlassSegment(first = index == 0, last = index == regions.lastIndex)
                        .heightIn(min = AuraGlassRowMinHeight)
                        .clickable {
                            ActionLog.tap(ActionId.PODCAST_REGION_PICK)
                            viewModel.setRegion(code)
                            onShowRegionDialog(false)
                        }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = name,
                        style = auraMenuRowLabel(),
                        color = if (selected) AuraPalette.Teal else AuraPalette.OnGround,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        AuraIconGlyph(icon = AuraIcons.Check, contentDescription = null, size = 18.dp, tint = AuraPalette.Teal)
                    }
                }
            }
            item {
                TextButton(
                    onClick = { ActionLog.tap(ActionId.PODCAST_REGION_CLOSE); onShowRegionDialog(false) },
                    modifier = Modifier.padding(8.dp),
                ) {
                    Text("Cerrar", color = AuraPalette.Teal)
                }
            }
        }
    }
}

@Composable
private fun PodcastSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    /** Row 1114: the dial phone's rounded field. */
    shape: Shape = AuraShapes.Card,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 10.dp)
            .clip(shape)
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        AuraIconGlyph(
            icon = AuraIcons.Search,
            contentDescription = null,
            size = 16.dp,
            tint = AuraPalette.OnGroundFaint,
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = "Buscar podcast",
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundGhost,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = AuraType.RowSubtitle.copy(color = AuraPalette.OnGround),
                cursorBrush = SolidColor(AuraPalette.Teal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            AuraIconButton(
                icon = AuraIcons.Plus,
                contentDescription = "Borrar la búsqueda",
                onClick = { ActionLog.tap(ActionId.PODCAST_SEARCH_CLEAR); onValueChange("") },
                size = 16.dp,
                tint = AuraPalette.OnGroundFaint,
                modifier = Modifier.rotate(45f),
            )
        }
    }
}

@Composable
private fun PremiumShowRow(
    show: PodcastShow,
    /** Row 1114: 12 dp inside the dial phone's plate. */
    horizontalPadding: Dp = AuraSpacing.Gutter,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 10.dp),
    ) {
        AsyncImage(
            model = show.artworkUrl,
            contentDescription = null,
            modifier = Modifier
                .size(56.dp)
                .clip(AuraShapes.Artwork),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                show.title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                show.author,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PremiumEpisodeList(
    selectedShow: PodcastShow,
    episodes: List<PodcastEpisode>,
    progress: Map<String, PodcastProgressStore.Progress>,
    loading: Boolean,
    insets: androidx.compose.foundation.layout.WindowInsets,
    onPlay: (PodcastEpisode, Long) -> Unit,
    /** Row 1114: «C · Dial» on the phone ([PodcastDialEpisodes]). */
    dial: Boolean = false,
) {
    when {
        loading && episodes.isEmpty() -> {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator(color = AuraPalette.Teal)
            }
        }
        episodes.isEmpty() -> {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text(
                    "No se pudieron cargar los episodios.",
                    color = AuraPalette.OnGroundMuted,
                    // Row 1114: in its plate on the dial phone.
                    modifier = if (dial) {
                        Modifier
                            .padding(horizontal = AuraSpacing.Gutter)
                            .fillMaxWidth()
                            .auraGlassSegment(first = true, last = true)
                            .padding(24.dp)
                    } else {
                        Modifier
                    },
                    textAlign = if (dial) TextAlign.Center else TextAlign.Start,
                )
            }
        }
        dial -> PodcastDialEpisodes(
            selectedShow = selectedShow,
            episodes = episodes,
            progress = progress,
            insets = insets,
            onPlay = onPlay,
        )
        else -> {
            val bySeason = episodes.groupBy { it.season }
            LazyColumn(
                contentPadding = PaddingValues(
                    start = AuraSpacing.Gutter,
                    end = AuraSpacing.Gutter,
                    top = 8.dp,
                    bottom = insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding(),
                ),
            ) {
                bySeason.forEach { (season, eps) ->
                    if (season != null) {
                        item(key = "season_$season") {
                            AuraSectionHeader(
                                title = "Temporada $season",
                                modifier = Modifier.padding(horizontal = 0.dp),
                            )
                        }
                    }
                    itemsIndexed(eps, key = { _, ep -> ep.id }) { _, ep ->
                        val prog = progress[ep.id]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    ActionLog.tap(ActionId.PODCAST_EPISODE)
                                    val resumeMs = prog?.takeIf { !it.finished }?.positionMs ?: 0L
                                    onPlay(ep, resumeMs)
                                }
                                .padding(vertical = 10.dp),
                        ) {
                            AsyncImage(
                                model = ep.artworkUrl ?: selectedShow.artworkUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(AuraShapes.Artwork),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ep.title,
                                    style = AuraType.RowTitle,
                                    color = AuraPalette.OnGround,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildString {
                                    ep.episode?.let { append("Ep. $it") }
                                    ep.durationSec?.let {
                                        if (isNotEmpty()) append(" · ")
                                        append("${it / 60} min")
                                    }
                                }
                                val stateText = when {
                                    prog?.finished == true -> "✓ Finalizado"
                                    prog != null && prog.positionMs > 0 ->
                                        "▶ Continuar (min ${prog.positionMs / 60000})"
                                    else -> null
                                }
                                if (meta.isNotBlank()) {
                                    Text(
                                        meta,
                                        style = AuraType.CalloutSubtitle,
                                        color = AuraPalette.OnGroundMuted,
                                    )
                                }
                                if (stateText != null) {
                                    Text(
                                        stateText,
                                        style = AuraType.CalloutSubtitle,
                                        color = AuraPalette.Teal,
                                    )
                                }
                            }
                            AuraIconGlyph(
                                icon = AuraIcons.Play,
                                contentDescription = null,
                                size = 22.dp,
                                tint = AuraPalette.OnGround,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicPodcastBody(
    viewModel: PodcastViewModel,
    query: String,
    shows: List<PodcastShow>,
    selectedShow: PodcastShow?,
    episodes: List<PodcastEpisode>,
    trending: Map<PodcastCategory, List<PodcastShow>>,
    pinned: List<PodcastShow>,
    region: String,
    progress: Map<String, PodcastProgressStore.Progress>,
    skin: AuraPanelSkin,
    accent: Color,
    onShowRegionDialog: () -> Unit,
    playerConnection: PlayerConnection?,
) {
    if (selectedShow == null) {
        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.query.value = it },
            label = { Text("Buscar podcast") },
            leadingIcon = { Icon(painterResource(R.drawable.search), contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
            colors = OutlinedTextFieldDefaults.colors(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))

        if (viewModel.searching) {
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        if (query.isNotBlank() && shows.isNotEmpty()) {
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(shows, key = { it.id }) { show ->
                    ShowRow(show, skin) { viewModel.openShow(show) }
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = { ActionLog.tap(ActionId.PODCAST_REGION_OPEN); onShowRegionDialog() })
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Icon(
                    painterResource(R.drawable.trending_up),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = accent,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Lo más escuchado en: ${CountryCodeToName[region.uppercase()] ?: region.uppercase()}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
            }
            LazyColumn {
                val continueList = progress.values
                    .filter { !it.finished && it.title.isNotBlank() && it.positionMs > 0 }
                    .sortedByDescending { it.updatedAt }
                    .take(15)
                if (continueList.isNotEmpty()) {
                    item { SectionHeader("Continuar escuchando", skin) }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(continueList, key = { it.audioUrl }) { p ->
                                ContinueCard(p, skin) {
                                    val md = MediaMetadata(
                                        id = p.audioUrl,
                                        title = p.title,
                                        artists = listOf(MediaMetadata.Artist(null, p.showTitle)),
                                        duration = (p.durationMs / 1000).toInt(),
                                        thumbnailUrl = p.artworkUrl,
                                    )
                                    playerConnection?.playQueue(
                                        ListQueue(
                                            title = p.showTitle,
                                            items = listOf(md.toMediaItem()),
                                            startIndex = 0,
                                            position = p.positionMs,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                if (pinned.isNotEmpty()) {
                    item { SectionHeader("Guardados", skin) }
                    item {
                        SavedShowsGrid(pinned.distinctBy { it.id }, skin) { viewModel.openShow(it) }
                    }
                }
                viewModel.categories.forEach { cat ->
                    val list = trending[cat]
                    if (!list.isNullOrEmpty()) {
                        item(key = "h_${cat.genreId}") { SectionHeader(cat.name, skin) }
                        item(key = "c_${cat.genreId}") {
                            ShowCarousel(list, skin) { viewModel.openShow(it) }
                        }
                    }
                }
                if (viewModel.loadingTrending && trending.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    } else {
        if (viewModel.loadingEpisodes && episodes.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        } else if (episodes.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text(
                    "No se pudieron cargar los episodios.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val bySeason = episodes.groupBy { it.season }
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                bySeason.forEach { (season, eps) ->
                    if (season != null) {
                        item(key = "season_$season") { SectionHeader("Temporada $season", skin) }
                    }
                    itemsIndexed(eps, key = { _, ep -> ep.id }) { _, ep ->
                        val prog = progress[ep.id]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    ActionLog.tap(ActionId.PODCAST_SHOW_EPISODE)
                                    val globalIndex = episodes.indexOfFirst { it.id == ep.id }
                                    val resumeMs = prog?.takeIf { !it.finished }?.positionMs ?: 0L
                                    viewModel.recordPlay(
                                        ep,
                                        selectedShow.feedUrl,
                                        selectedShow.artworkUrl,
                                    )
                                    playerConnection?.playQueue(
                                        ListQueue(
                                            title = selectedShow.title,
                                            items = episodes.map { it.toMediaMetadata().toMediaItem() },
                                            startIndex = globalIndex.coerceAtLeast(0),
                                            position = resumeMs,
                                        ),
                                    )
                                }
                                .padding(vertical = 10.dp),
                        ) {
                            AsyncImage(
                                model = ep.artworkUrl,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ep.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = buildString {
                                    ep.episode?.let { append("Ep. $it") }
                                    ep.durationSec?.let {
                                        if (isNotEmpty()) append(" · ")
                                        append("${it / 60} min")
                                    }
                                }
                                val stateText = when {
                                    prog?.finished == true -> "✓ Finalizado"
                                    prog != null && prog.positionMs > 0 ->
                                        "▶ Continuar (min ${prog.positionMs / 60000})"
                                    else -> null
                                }
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.bodySmall)
                                }
                                if (stateText != null) {
                                    Text(
                                        stateText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = accent,
                                    )
                                }
                            }
                            Icon(
                                painterResource(R.drawable.play),
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicRegionDialog(
    region: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val regions = (listOf(PodcastRegionByLocation, "us" to "Estados Unidos") +
        CountryCodeToName.toList().map { it.first.lowercase() to it.second }).distinctBy { it.first }
    DefaultDialog(
        onDismiss = onDismiss,
        title = { Text("Región de los podcasts") },
        buttons = {
            TextButton(onClick = { ActionLog.tap(ActionId.PODCAST_REGION_DIALOG_CLOSE); onDismiss() }) { Text("Cerrar") }
        },
    ) {
        LazyColumn(modifier = Modifier.weight(1f, fill = false).height(360.dp)) {
            items(regions, key = { it.first }) { (code, name) ->
                Text(
                    text = name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { ActionLog.tap(ActionId.PODCAST_REGION_DIALOG_PICK); onSelect(code) }
                        .padding(vertical = 12.dp),
                    fontWeight = if (code == region) FontWeight.Bold else FontWeight.Normal,
                    color = if (code == region) AuraPalette.Teal else AuraPalette.OnGround,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, skin: AuraPanelSkin = rememberAuraPanelSkin()) {
    Text(
        text = text,
        style = AuraType.MenuGroupLabel,
        fontWeight = FontWeight.Normal,
        color = skin.inkFaint,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun ContinueCard(
    p: PodcastProgressStore.Progress,
    skin: AuraPanelSkin = rememberAuraPanelSkin(),
    onClick: () -> Unit,
) {
    val accent = skin.accent
    Column(modifier = Modifier.width(150.dp).clickable { onClick() }) {
        PodcastArtwork(p.artworkUrl, 150.dp, skin = skin)
        Spacer(Modifier.height(6.dp))
        Text(
            p.title,
            style = AuraType.RowTitle,
            fontWeight = FontWeight.SemiBold,
            color = skin.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            p.showTitle,
            style = AuraType.CalloutSubtitle,
            color = skin.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "▶ min ${p.positionMs / 60000}",
            style = AuraType.CalloutSubtitle,
            color = accent,
        )
    }
}

@Composable
private fun ShowCarousel(
    shows: List<PodcastShow>,
    skin: AuraPanelSkin = rememberAuraPanelSkin(),
    onClick: (PodcastShow) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(shows, key = { it.id }) { show ->
            Column(
                modifier = Modifier.width(130.dp).clickable { onClick(show) },
            ) {
                PodcastArtwork(show.artworkUrl, 130.dp, skin = skin)
                Spacer(Modifier.height(6.dp))
                Text(
                    show.title,
                    style = AuraType.RowTitle,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    show.author,
                    style = AuraType.CalloutSubtitle,
                    color = skin.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PodcastArtwork(
    url: String?,
    size: androidx.compose.ui.unit.Dp,
    corner: androidx.compose.ui.unit.Dp = 12.dp,
    skin: AuraPanelSkin = rememberAuraPanelSkin(),
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(skin.fill),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painterResource(R.drawable.queue_music),
                contentDescription = null,
                tint = skin.inkMuted,
                modifier = Modifier.size(size * 0.4f),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedShowsGrid(
    shows: List<PodcastShow>,
    skin: AuraPanelSkin = rememberAuraPanelSkin(),
    premium: Boolean = false,
    onClick: (PodcastShow) -> Unit,
) {
    if (premium) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AuraSpacing.Gutter)
                .padding(top = AuraSpacing.SectionGap),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            shows.forEach { show ->
                AuraCoverCard(
                    title = show.title,
                    thumbnailUrl = show.artworkUrl,
                    seed = show.id,
                    width = 104.dp,
                    onClick = { onClick(show) },
                )
            }
        }
    } else {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            shows.forEach { show ->
                Column(modifier = Modifier.width(104.dp).clickable { onClick(show) }) {
                    PodcastArtwork(show.artworkUrl, 104.dp, skin = skin)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        show.title,
                        style = AuraType.CalloutSubtitle,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowRow(
    show: PodcastShow,
    skin: AuraPanelSkin = rememberAuraPanelSkin(),
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 8.dp),
    ) {
        AsyncImage(
            model = show.artworkUrl,
            contentDescription = null,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                show.title,
                style = AuraType.RowTitle,
                color = skin.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                show.author,
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ── Podcasts «C · Dial» (row 1114, owner 2026-12-12; the phone with the new design) ─────────────────────

/** The icon of a podcast category in the dial's selector (the categories are [PodcastRepository]'s fixed iTunes genres). */
private fun podcastCategoryGlyph(genreId: Int): Int = when (genreId) {
    1303 -> R.drawable.sparks // Comedia
    1489 -> R.drawable.notification // Noticias
    1324 -> R.drawable.group // Sociedad y cultura
    1321 -> R.drawable.stats // Negocios
    1304 -> R.drawable.info // Educación
    1318 -> R.drawable.network_node // Tecnología
    1545 -> R.drawable.speed // Deportes
    1512 -> R.drawable.favorite // Salud
    1488 -> R.drawable.videocam // Cine y TV
    1487 -> R.drawable.music_note // Música
    else -> R.drawable.queue_music
}

/**
 * The catalogue on the dial phone: the categories' icon selector (a tap scrolls to that category's row; every row stays listed
 * below), «Lo más escuchado en: País» as Radio's «País» row (the same region list), «CONTINUAR ESCUCHANDO» in a plate with each
 * episode's progress, «TUS PODCASTS» and the category rows under small capitals. The search results are a plate of rows.
 */
@Composable
private fun PodcastDialCatalogue(
    viewModel: PodcastViewModel,
    query: String,
    shows: List<PodcastShow>,
    trending: Map<PodcastCategory, List<PodcastShow>>,
    pinned: List<PodcastShow>,
    region: String,
    progress: Map<String, PodcastProgressStore.Progress>,
    insets: WindowInsets,
    onShowRegionDialog: (Boolean) -> Unit,
    playerConnection: PlayerConnection?,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val continueList = remember(progress) {
        progress.values
            .filter { !it.finished && it.title.isNotBlank() && it.positionMs > 0 }
            .sortedByDescending { it.updatedAt }
            .take(15)
    }
    val savedShows = remember(pinned) { pinned.distinctBy { it.id } }
    val categoryRows = viewModel.categories.mapNotNull { cat -> trending[cat]?.takeIf { it.isNotEmpty() }?.let { cat to it } }
    // The list's index of the first category heading: the selector, the region row, «Continuar escuchando» (heading + rows) and
    // «Tus podcasts» (heading + grid), in the order the list below draws them. Each category is then a heading and its row.
    val firstCategoryIndex = (if (categoryRows.isNotEmpty()) 1 else 0) + 1 +
        (if (continueList.isNotEmpty()) 1 + continueList.size else 0) +
        (if (savedShows.isNotEmpty()) 2 else 0)
    val lastCategory = (categoryRows.size - 1).coerceAtLeast(0)
    // While the selector (row 0) is on screen the scroll cannot tell which category was jumped to: the tapped one stays marked.
    var tappedCategory by rememberSaveable { mutableIntStateOf(0) }
    // The category in view (the first one above it): read only when the first visible row changes.
    val selectedCategory by remember(firstCategoryIndex, lastCategory) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) tappedCategory.coerceIn(0, lastCategory)
            else ((listState.firstVisibleItemIndex - firstCategoryIndex) / 2).coerceIn(0, lastCategory)
        }
    }
    val countryName = CountryCodeToName[region.uppercase()] ?: region.uppercase()

    LazyColumn(
        state = listState,
        contentPadding = insets.only(WindowInsetsSides.Bottom).asPaddingValues(),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (query.isNotBlank() && shows.isNotEmpty()) {
            itemsIndexed(shows, key = { _, show -> show.id }, contentType = { _, _ -> "podcast_dial_show" }) { index, show ->
                Box(
                    Modifier
                        .padding(horizontal = AuraSpacing.Gutter)
                        .fillMaxWidth()
                        .auraGlassSegment(first = index == 0, last = index == shows.lastIndex, dividerInset = 12.dp),
                ) {
                    PremiumShowRow(show, horizontalPadding = 12.dp) { viewModel.openShow(show) }
                }
            }
        } else {
            if (categoryRows.isNotEmpty()) {
                item(key = "dial_categories", contentType = "podcast_dial_categories") {
                    AuraSearchIconDial(
                        cells = categoryRows.map { (cat, _) -> podcastCategoryGlyph(cat.genreId) to cat.name },
                        selected = selectedCategory,
                        onSelect = { index ->
                            ActionLog.tap(ActionId.PODCAST_CATEGORY_JUMP)
                            tappedCategory = index
                            scope.launch { listState.animateScrollToItem(firstCategoryIndex + 2 * index) }
                        },
                        modifier = Modifier.padding(horizontal = AuraSpacing.Gutter, vertical = 4.dp),
                    )
                }
            }
            item(key = "region", contentType = "podcast_dial_region") {
                AuraLiveRadioCountryRow(
                    country = countryName,
                    title = "Lo más escuchado en: $countryName",
                    hint = "Toca para cambiar la región",
                    onClick = { ActionLog.tap(ActionId.PODCAST_REGION); onShowRegionDialog(true) },
                    modifier = Modifier.padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
                )
            }

            if (continueList.isNotEmpty()) {
                item(key = "continue_h", contentType = "podcast_dial_label") {
                    AuraSearchGroupLabel(text = "Continuar escuchando", modifier = Modifier.padding(horizontal = AuraSpacing.Gutter))
                }
                itemsIndexed(
                    continueList,
                    key = { _, p -> "continue_${p.audioUrl}" },
                    contentType = { _, _ -> "podcast_dial_continue" },
                ) { index, p ->
                    PodcastDialContinueRow(
                        p = p,
                        first = index == 0,
                        last = index == continueList.lastIndex,
                        onClick = {
                            ActionLog.tap(ActionId.PODCAST_CONTINUE)
                            val md = MediaMetadata(
                                id = p.audioUrl,
                                title = p.title,
                                artists = listOf(MediaMetadata.Artist(null, p.showTitle)),
                                duration = (p.durationMs / 1000).toInt(),
                                thumbnailUrl = p.artworkUrl,
                            )
                            playerConnection?.playQueue(
                                ListQueue(
                                    title = p.showTitle,
                                    items = listOf(md.toMediaItem()),
                                    startIndex = 0,
                                    position = p.positionMs,
                                ),
                            )
                        },
                    )
                }
            }

            if (savedShows.isNotEmpty()) {
                item(key = "pinned_h", contentType = "podcast_dial_label") {
                    AuraSearchGroupLabel(
                        text = stringResource(R.string.home_your_podcasts),
                        modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
                    )
                }
                item(key = "pinned_c", contentType = "podcast_dial_saved") {
                    SavedShowsGrid(
                        shows = savedShows,
                        skin = rememberAuraPanelSkin(),
                        premium = true,
                    ) { viewModel.openShow(it) }
                }
            }

            categoryRows.forEach { (cat, list) ->
                item(key = "h_${cat.genreId}", contentType = "podcast_dial_label") {
                    AuraSearchGroupLabel(text = cat.name, modifier = Modifier.padding(horizontal = AuraSpacing.Gutter))
                }
                item(key = "c_${cat.genreId}", contentType = "podcast_dial_shelf") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        items(list, key = { it.id }) { show ->
                            AuraCoverCard(
                                title = show.title,
                                subtitle = show.author,
                                thumbnailUrl = show.artworkUrl,
                                seed = show.id,
                                width = 118.dp,
                                onClick = { ActionLog.tap(ActionId.PODCAST_OPEN_SHOW); viewModel.openShow(show) },
                            )
                        }
                    }
                }
            }

            if (viewModel.loadingTrending && trending.isEmpty()) {
                item(key = "loading", contentType = "podcast_dial_loading") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) {
                        CircularProgressIndicator(color = AuraPalette.Teal)
                    }
                }
            }
            item(key = "spacer", contentType = "podcast_dial_spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** The teal ▶ of the dial's rows: drawn only, the whole row is the button (UI inventory: the episodes' ▶ is not a button). */
@Composable
private fun PodcastDialPlayGlyph() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(AuraPalette.Teal),
    ) {
        AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 18.dp, tint = AuraPalette.Ground)
    }
}

/**
 * A started episode in «CONTINUAR ESCUCHANDO»: cover, title, «▶ min N · programa» and, when both the minute reached and the
 * episode's length are stored ([PodcastProgressStore.Progress.positionMs] / [PodcastProgressStore.Progress.durationMs]), how
 * far it got. A tap resumes it at that minute, as the card did.
 */
@Composable
private fun PodcastDialContinueRow(
    p: PodcastProgressStore.Progress,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = AuraSpacing.Gutter)
            .fillMaxWidth()
            .auraGlassSegment(first = first, last = last, dividerInset = 12.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        PodcastArtwork(p.artworkUrl, 48.dp, corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                p.title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "▶ min ${p.positionMs / 60000} · ${p.showTitle}",
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (p.durationMs > 0 && p.positionMs > 0) {
                val fraction = (p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(AuraShapes.Pill)
                        .background(AuraPalette.SurfaceLine),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(AuraPalette.Teal),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        PodcastDialPlayGlyph()
    }
}

/** «Guardar» on the dial phone: the heart in the glass circle of the back button, teal while the show is saved. */
@Composable
private fun PodcastDialHeart(pinned: Boolean, onToggle: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AuraSpacing.MinTouchTarget)
            .clip(CircleShape)
            .toggleable(value = pinned, role = Role.Switch, onValueChange = { onToggle() })
            .semantics { contentDescription = "Guardar" },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(AuraTopControlSize)
                .auraTopControlGlass(CircleShape),
        ) {
            Icon(
                painter = painterResource(R.drawable.favorite),
                contentDescription = null,
                tint = if (pinned) AuraPalette.Teal else AuraPalette.OnGroundMuted,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/**
 * An open show on the dial phone: its plate (cover, title, author), the seasons' selector when there are two or more (a tap
 * scrolls to that season; every season stays listed) and each season's episodes in a plate with «Ep. N · N min», «✓ Finalizado» /
 * «▶ Continuar (min N)» and the teal ▶. A tap plays from that episode at its minute, as before.
 */
@Composable
private fun PodcastDialEpisodes(
    selectedShow: PodcastShow,
    episodes: List<PodcastEpisode>,
    progress: Map<String, PodcastProgressStore.Progress>,
    insets: WindowInsets,
    onPlay: (PodcastEpisode, Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val groups = remember(episodes) { episodes.groupBy { it.season }.entries.toList() }
    val seasons = remember(groups) { groups.mapNotNull { it.key } }
    val showDial = seasons.size >= 2
    // The list's index of each group's first row (its «Temporada N» heading when it has one), in the order drawn below:
    // the show's plate, the selector, then each group's heading and episodes.
    val groupStarts = remember(groups, showDial) {
        var next = 1 + (if (showDial) 1 else 0)
        groups.map { (season, eps) -> next.also { next += (if (season != null) 1 else 0) + eps.size } }
    }
    val seasonStarts = remember(groups, groupStarts) { groups.indices.filter { groups[it].key != null }.map { groupStarts[it] } }
    // While the selector (row 1) is on screen the scroll cannot tell which season was jumped to: the tapped one stays marked.
    var tappedSeason by remember(seasonStarts) { mutableIntStateOf(0) }
    // The season in view (the last one whose heading is at or above the top): read only when the first visible row changes.
    val selectedSeason by remember(seasonStarts) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex <= 1) tappedSeason.coerceIn(0, (seasonStarts.size - 1).coerceAtLeast(0))
            else seasonStarts.indexOfLast { it <= listState.firstVisibleItemIndex }.coerceAtLeast(0)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            top = 8.dp,
            bottom = insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding(),
        ),
    ) {
        item(key = "show_header", contentType = "podcast_dial_show_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = AuraSpacing.Gutter)
                    .fillMaxWidth()
                    .auraGlassSegment(first = true, last = true)
                    .padding(12.dp),
            ) {
                PodcastArtwork(selectedShow.artworkUrl, 72.dp, corner = 10.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        selectedShow.title,
                        style = AuraType.SheetTitle,
                        color = AuraPalette.OnGround,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selectedShow.author.isNotBlank()) {
                        Text(
                            selectedShow.author,
                            style = AuraType.RowSubtitle,
                            color = AuraPalette.OnGroundMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (showDial) {
            item(key = "season_dial", contentType = "podcast_dial_seasons") {
                PodcastSeasonDial(
                    labels = seasons.map { "Temporada $it" },
                    selected = selectedSeason,
                    onSelect = { index ->
                        ActionLog.tap(ActionId.PODCAST_SEASON_JUMP)
                        tappedSeason = index
                        seasonStarts.getOrNull(index)?.let { target -> scope.launch { listState.animateScrollToItem(target) } }
                    },
                    modifier = Modifier.padding(start = AuraSpacing.Gutter, end = AuraSpacing.Gutter, top = 12.dp),
                )
            }
        }
        groups.forEach { (season, eps) ->
            if (season != null) {
                item(key = "season_$season", contentType = "podcast_dial_label") {
                    AuraSearchGroupLabel(text = "Temporada $season", modifier = Modifier.padding(horizontal = AuraSpacing.Gutter))
                }
            }
            itemsIndexed(eps, key = { _, ep -> ep.id }, contentType = { _, _ -> "podcast_dial_episode" }) { index, ep ->
                val prog = progress[ep.id]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = AuraSpacing.Gutter)
                        .fillMaxWidth()
                        .padding(top = if (season == null && index == 0) 12.dp else 0.dp)
                        .auraGlassSegment(first = index == 0, last = index == eps.lastIndex, dividerInset = 12.dp)
                        .clickable {
                            ActionLog.tap(ActionId.PODCAST_EPISODE)
                            val resumeMs = prog?.takeIf { !it.finished }?.positionMs ?: 0L
                            onPlay(ep, resumeMs)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    AsyncImage(
                        model = ep.artworkUrl ?: selectedShow.artworkUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(AuraShapes.Artwork),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            ep.title,
                            style = AuraType.RowTitle,
                            color = AuraPalette.OnGround,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = buildString {
                            ep.episode?.let { append("Ep. $it") }
                            ep.durationSec?.let {
                                if (isNotEmpty()) append(" · ")
                                append("${it / 60} min")
                            }
                        }
                        val stateText = when {
                            prog?.finished == true -> "✓ Finalizado"
                            prog != null && prog.positionMs > 0 ->
                                "▶ Continuar (min ${prog.positionMs / 60000})"
                            else -> null
                        }
                        if (meta.isNotBlank()) {
                            Text(
                                meta,
                                style = AuraType.CalloutSubtitle,
                                color = AuraPalette.OnGroundMuted,
                            )
                        }
                        if (stateText != null) {
                            Text(
                                stateText,
                                style = AuraType.CalloutSubtitle,
                                color = AuraPalette.Teal,
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    PodcastDialPlayGlyph()
                }
            }
        }
    }
}

/**
 * The seasons as one segmented control (Buscar's dial fill, the chosen cell in its green): equal cells while each keeps room
 * for «Temporada NN» at the user's font size; otherwise every cell takes that room and the control slides sideways.
 */
@Composable
private fun PodcastSeasonDial(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(AuraGlassCorner)
    val cellShape = RoundedCornerShape(AuraGlassCorner - 5.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val minCell = 120.dp * LocalDensity.current.fontScale
        val share = (maxWidth - 10.dp - 6.dp * (labels.size - 1)) / labels.size
        val equal = share >= minCell
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(AuraSearchSolidFill)
                .then(if (equal) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                .padding(5.dp)
                .selectableGroup(),
        ) {
            labels.forEachIndexed { index, label ->
                val on = index == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .then(if (equal) Modifier.weight(1f) else Modifier.widthIn(min = minCell))
                        .heightIn(min = AuraSpacing.MinTouchTarget)
                        .clip(cellShape)
                        .then(if (on) Modifier.background(AuraSearchDialOn) else Modifier)
                        .selectable(selected = on, role = Role.Tab, onClick = { onSelect(index) })
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        style = AuraType.Chip,
                        color = if (on) Color.White else AuraPalette.OnGround.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
