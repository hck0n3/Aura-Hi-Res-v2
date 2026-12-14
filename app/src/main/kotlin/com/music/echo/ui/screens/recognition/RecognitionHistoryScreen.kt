

package iad1tya.echo.music.ui.screens.recognition

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.RecognitionHistory
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.NavigationTitle
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanel
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraWidthClass
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraScreenTitleAutoSize
import iad1tya.echo.music.ui.newui.auraInterInForce
import iad1tya.echo.music.ui.newui.auraSettingsSegmentShape
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.component.auraDrawnGround

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecognitionHistoryScreen(
    navController: NavController
) {
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()

    val historyItems by database.recognitionHistory().collectAsState(initial = emptyList())
    var showClearDialog by remember { mutableStateOf(false) }
    var itemToDelete by remember { mutableStateOf<RecognitionHistory?>(null) }

    
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }

    
    val filteredItems = remember(historyItems, query) {
        if (query.text.isEmpty()) historyItems
        else historyItems.filter { item ->
            item.title.contains(query.text, ignoreCase = true) ||
                item.artist.contains(query.text, ignoreCase = true)
        }
    }

    
    val todayLabel = stringResource(R.string.today)
    val yesterdayLabel = stringResource(R.string.yesterday)
    val thisWeekLabel = stringResource(R.string.this_week)
    val groupedItems = remember(filteredItems, todayLabel, yesterdayLabel, thisWeekLabel) {
        val today = LocalDate.now()
        filteredItems.groupBy { item ->
            val date = item.recognizedAt.toLocalDate()
            when {
                date == today                -> todayLabel
                date == today.minusDays(1)  -> yesterdayLabel
                date >= today.minusDays(7)  -> thisWeekLabel
                else -> item.recognizedAt.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
            }
        }
    }

    if (showClearDialog) {
        DefaultDialog(
            onDismiss = { showClearDialog = false },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.delete),
                    contentDescription = null
                )
            },
            title = { Text(stringResource(R.string.clear_recognition_history)) },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.RECHIST_CLEAR_CANCEL); showClearDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.RECHIST_CLEAR_CONFIRM)
                        coroutineScope.launch(Dispatchers.IO) {
                            database.query {
                                clearRecognitionHistory()
                            }
                        }
                        showClearDialog = false
                    }
                ) {
                    Text(stringResource(R.string.clear))
                }
            }
        ) {
            Text(
                text = stringResource(R.string.clear_recognition_history_confirm),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    itemToDelete?.let { item ->
        DefaultDialog(
            onDismiss = { itemToDelete = null },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.delete),
                    contentDescription = null
                )
            },
            title = { Text(stringResource(R.string.delete)) },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.RECHIST_DELETE_CANCEL); itemToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.RECHIST_DELETE_CONFIRM)
                        coroutineScope.launch(Dispatchers.IO) {
                            database.query {
                                deleteRecognitionHistoryById(item.id)
                            }
                        }
                        itemToDelete = null
                    }
                ) {
                    Text(stringResource(R.string.delete))
                }
            }
        ) {
            Text(
                text = stringResource(R.string.delete_playlist_confirm, item.title),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    // ONE flag read for the whole screen; the list rows take it as a parameter, so a 200-entry
    // history still holds exactly one DataStore subscription.
    val skin = rememberAuraPanelSkin()
    val auraDark = skin.darkGround
    val ground = if (auraDark) AuraPalette.Ground else MaterialTheme.colorScheme.background
    // Row 1296 (review): on the new design's flat ground the page and its date headers paint the ground while drawing, the
    // colour of the bar's plate (also darkened beside the split player).
    val drawnGround = iad1tya.echo.music.ui.component.auraDrawnGroundOn()

    // Owner 2026-12-12 chose «A · Como el iPhone» (row 1115) for the phone with the new design; a tablet / wide window, the
    // TV's «Gestionar», the car and a light ground keep the page below.
    val window = auraWindowInfo()
    if (auraDark && rememberAuraNewHomeScale() != null && window.widthClass == AuraWidthClass.Compact && !window.isCompactHeight) {
        RecognitionHistoryPhone(
            navController = navController,
            skin = skin,
            ground = ground,
            historyEmpty = historyItems.isEmpty(),
            filteredItems = filteredItems,
            groupedItems = groupedItems,
            query = query,
            onQueryChange = { query = it },
            onClearAll = { showClearDialog = true },
            onDelete = { itemToDelete = it },
        )
        return
    }

    Scaffold(
        modifier = Modifier.auraDrawnGround(drawnGround),
        // `MaterialTheme.colorScheme.background` IS the `Scaffold` default.
        containerColor = if (drawnGround) Color.Transparent else ground,
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                deepGround = false, // Row 1131 review: this page paints its own flat ground.
                title = { Text(stringResource(R.string.recognition_history)) },
                navigationIcon = {
                    IconButton(
                        onClick = { ActionLog.tap(ActionId.RECHIST_BACK); navController.navigateUp() },
                        onLongClick = null
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = null
                        )
                    }
                },
                actions = {
                    if (historyItems.isNotEmpty()) {
                        IconButton(onClick = { ActionLog.tap(ActionId.RECHIST_CLEAR); showClearDialog = true }) {
                            Icon(
                                painter = painterResource(R.drawable.clear_all),
                                contentDescription = stringResource(R.string.clear_recognition_history)
                            )
                        }
                    }
                },
                colors = if (auraDark) {
                    androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                        containerColor = AuraPalette.Ground,
                        titleContentColor = skin.ink,
                        navigationIconContentColor = skin.ink,
                        actionIconContentColor = skin.ink,
                    )
                } else {
                    // The `TopAppBar` default, spelled out so the classic bar is unchanged.
                    androidx.compose.material3.TopAppBarDefaults.topAppBarColors()
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.search),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.search),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (query.text.isNotEmpty()) {
                        IconButton(onClick = { ActionLog.tap(ActionId.RECHIST_SEARCH_CLEAR); query = TextFieldValue() }) {
                            Icon(
                                painter = painterResource(R.drawable.close),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    // The render's search field is the same translucent wash as its cards.
                    focusedContainerColor   = skin.fill,
                    unfocusedContainerColor = skin.fill,
                    focusedIndicatorColor   = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor  = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            
            when {
                historyItems.isEmpty() -> {
                    
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.history),
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = skin.inkFaint
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.no_recognition_history),
                                style = AuraType.RowSubtitle,
                                color = skin.inkMuted
                            )
                        }
                    }
                }
                filteredItems.isEmpty() -> {
                    
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.search),
                                contentDescription = null,
                                modifier = Modifier.size(64.dp),
                                tint = skin.inkFaint
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.no_results_for_query, query.text),
                                style = AuraType.RowSubtitle,
                                color = skin.inkMuted
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = LocalPlayerAwareWindowInsets.current
                            .only(WindowInsetsSides.Bottom)
                            .asPaddingValues()
                    ) {
                        if (query.text.isEmpty()) {
                            
                            groupedItems.forEach { (label, groupItems) ->
                                stickyHeader(key = "header_$label") {
                                    // The header is OPAQUE by construction — rows scroll under
                                    // it — so it has to match whatever ground the screen is
                                    // painting, or the new UI gets a light stripe on black.
                                    val headerModifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (drawnGround) Modifier.auraDrawnGround(true) else Modifier.background(if (auraDark) ground else MaterialTheme.colorScheme.surface))
                                    // Same date header as Historial: the Aura section header on the Aura ground.
                                    if (auraDark) {
                                        AuraSectionHeader(title = label, modifier = headerModifier)
                                    } else {
                                        NavigationTitle(title = label, modifier = headerModifier)
                                    }
                                }
                                items(
                                    items = groupItems,
                                    key = { it.id }
                                ) { item ->
                                    RecognitionHistoryItem(
                                        item = item,
                                        skin = skin,
                                        onClick = {
                                            ActionLog.tap(ActionId.RECHIST_ITEM)
                                            val searchQuery = "${item.title} ${item.artist}"
                                            navController.navigate("search/${java.net.URLEncoder.encode(searchQuery, "UTF-8")}")
                                        },
                                        onDelete = {
                                            itemToDelete = item
                                        }
                                    )
                                }
                            }
                        } else {
                            
                            items(
                                items = filteredItems,
                                key = { it.id }
                            ) { item ->
                                RecognitionHistoryItem(
                                    item = item,
                                    skin = skin,
                                    onClick = {
                                        ActionLog.tap(ActionId.RECHIST_ITEM_SEARCH)
                                        val searchQuery = "${item.title} ${item.artist}"
                                        navController.navigate("search/${java.net.URLEncoder.encode(searchQuery, "UTF-8")}")
                                    },
                                    onDelete = {
                                        itemToDelete = item
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecognitionHistoryItem(
    item: RecognitionHistory,
    skin: AuraPanelSkin,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormatter = remember { DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm") }

    AuraPanel(
        skin = skin,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            AsyncImage(
                model = item.coverArtUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(60.dp)
                    // The render's artwork radius, matching every restyled row elsewhere.
                    .clip(AuraShapes.Artwork),
                contentScale = ContentScale.Crop
            )

            Spacer(modifier = Modifier.width(12.dp))


            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = item.title,
                    style = AuraType.RowTitle,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.artist,
                    style = AuraType.RowSubtitle,
                    color = skin.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.recognizedAt.format(dateFormatter),
                    // A timestamp is technical data — tracked monospace in the render.
                    style = AuraType.Technical,
                    color = skin.inkFaint
                )
            }


            IconButton(onClick = { ActionLog.tap(ActionId.RECHIST_ITEM_DELETE); onDelete() }) {
                Icon(
                    painter = painterResource(R.drawable.delete),
                    contentDescription = stringResource(R.string.delete_from_history),
                    tint = skin.inkMuted
                )
            }
        }
    }
}

/**
 * «A · Como el iPhone» (row 1115): ‹ and the trash stay in the bar with no title; the large title and «Buscar» scroll away
 * with the list (row 1037), the date headers stick as before and each date's rows are one inset grey group. The same
 * dialogs, search, empty states and taps as the page above.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun RecognitionHistoryPhone(
    navController: NavController,
    skin: AuraPanelSkin,
    ground: Color,
    historyEmpty: Boolean,
    filteredItems: List<RecognitionHistory>,
    groupedItems: Map<String, List<RecognitionHistory>>,
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    onClearAll: () -> Unit,
    onDelete: (RecognitionHistory) -> Unit,
) {
    fun openSearch(item: RecognitionHistory) {
        val searchQuery = "${item.title} ${item.artist}"
        navController.navigate("search/${java.net.URLEncoder.encode(searchQuery, "UTF-8")}")
    }

    Scaffold(
        containerColor = ground,
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                deepGround = false, // Row 1131 review: this page paints its own flat ground.
                title = {},
                navigationIcon = {
                    IconButton(
                        onClick = { ActionLog.tap(ActionId.RECHIST_BACK); navController.navigateUp() },
                        onLongClick = null
                    ) {
                        Icon(
                            imageVector = AuraIcons.ChevronRight,
                            contentDescription = stringResource(R.string.cd_back),
                            modifier = Modifier
                                .size(26.dp)
                                .rotate(180f),
                        )
                    }
                },
                actions = {
                    if (!historyEmpty) {
                        IconButton(onClick = { ActionLog.tap(ActionId.RECHIST_CLEAR); onClearAll() }) {
                            Icon(
                                painter = painterResource(R.drawable.delete),
                                contentDescription = stringResource(R.string.clear_recognition_history)
                            )
                        }
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = ground,
                    titleContentColor = skin.ink,
                    navigationIconContentColor = skin.accent,
                    actionIconContentColor = skin.accent,
                ),
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            // Row 1106: the player-aware bottom inset goes inside the scroll, so the rows pass under the mini and the bar.
            contentPadding = LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Bottom)
                .asPaddingValues()
        ) {
            item(key = "rec_hist_title", contentType = "rec_hist_title") {
                Text(
                    text = stringResource(R.string.recognition_history),
                    style = AuraType.ScreenTitle,
                    color = skin.ink,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,
                    modifier = Modifier.padding(start = 18.dp, end = 16.dp, bottom = 10.dp),
                )
            }
            item(key = "rec_hist_search", contentType = "rec_hist_search") {
                TextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search),
                            style = MaterialTheme.typography.bodyLarge,
                            color = skin.inkMuted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.search),
                            contentDescription = null,
                            tint = skin.inkMuted
                        )
                    },
                    trailingIcon = {
                        if (query.text.isNotEmpty()) {
                            IconButton(onClick = { ActionLog.tap(ActionId.RECHIST_SEARCH_CLEAR); onQueryChange(TextFieldValue()) }) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = null,
                                    tint = skin.inkMuted
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.colors(
                        // The mock's grey iPhone search field.
                        focusedContainerColor   = RecognitionIosFieldFill,
                        unfocusedContainerColor = RecognitionIosFieldFill,
                        focusedIndicatorColor   = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor  = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            when {
                historyEmpty -> item(key = "rec_hist_empty", contentType = "rec_hist_empty") {
                    RecognitionHistoryPhoneEmpty(
                        icon = R.drawable.history,
                        text = stringResource(R.string.no_recognition_history),
                        skin = skin,
                    )
                }
                filteredItems.isEmpty() -> item(key = "rec_hist_no_results", contentType = "rec_hist_empty") {
                    RecognitionHistoryPhoneEmpty(
                        icon = R.drawable.search,
                        text = stringResource(R.string.no_results_for_query, query.text),
                        skin = skin,
                    )
                }
                query.text.isEmpty() -> groupedItems.forEach { (label, groupItems) ->
                    stickyHeader(key = "header_$label", contentType = "rec_hist_header") {
                        // OPAQUE like the header above: the rows scroll under it.
                        Text(
                            text = label,
                            style = AuraType.ContentSection,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = skin.ink,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ground)
                                .padding(start = 18.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                        )
                    }
                    itemsIndexed(
                        items = groupItems,
                        key = { _, item -> item.id },
                        contentType = { _, _ -> "rec_hist_row" }
                    ) { index, item ->
                        RecognitionHistoryPhoneRow(
                            item = item,
                            skin = skin,
                            first = index == 0,
                            last = index == groupItems.lastIndex,
                            onClick = {
                                ActionLog.tap(ActionId.RECHIST_ITEM)
                                openSearch(item)
                            },
                            onDelete = { onDelete(item) }
                        )
                    }
                }
                else -> {
                    item(key = "rec_hist_results_top", contentType = "rec_hist_gap") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    itemsIndexed(
                        items = filteredItems,
                        key = { _, item -> item.id },
                        contentType = { _, _ -> "rec_hist_row" }
                    ) { index, item ->
                        RecognitionHistoryPhoneRow(
                            item = item,
                            skin = skin,
                            first = index == 0,
                            last = index == filteredItems.lastIndex,
                            onClick = {
                                ActionLog.tap(ActionId.RECHIST_ITEM_SEARCH)
                                openSearch(item)
                            },
                            onDelete = { onDelete(item) }
                        )
                    }
                }
            }
        }
    }
}

/** The mock's iPhone search field: `rgba(118,118,128,.24)`. */
private val RecognitionIosFieldFill = Color(0xFF767680).copy(alpha = 0.24f)

@Composable
private fun RecognitionHistoryPhoneEmpty(
    @DrawableRes icon: Int,
    text: String,
    skin: AuraPanelSkin,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp, end = 32.dp, top = 96.dp),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = skin.inkFaint
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = text,
            style = AuraType.RowSubtitle,
            color = skin.inkMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/** One row of an inset grey group: cover, title, artist, date and the trash. */
@Composable
private fun RecognitionHistoryPhoneRow(
    item: RecognitionHistory,
    skin: AuraPanelSkin,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormatter = remember { DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm") }

    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .auraGlassSegment(first = first, last = last, dividerInset = 76.dp)
            .clip(auraSettingsSegmentShape(first, last))
            .clickable { onClick() }
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = item.coverArtUrl,
            contentDescription = null,
            modifier = Modifier
                .size(52.dp)
                .clip(AuraShapes.Artwork),
            contentScale = ContentScale.Crop
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = item.title,
                style = AuraType.RowTitle,
                fontWeight = FontWeight.SemiBold,
                color = skin.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.artist,
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.recognizedAt.format(dateFormatter),
                style = AuraType.Technical,
                color = skin.inkFaint
            )
        }

        IconButton(onClick = { ActionLog.tap(ActionId.RECHIST_ITEM_DELETE); onDelete() }) {
            Icon(
                painter = painterResource(R.drawable.delete),
                contentDescription = stringResource(R.string.delete_from_history),
                tint = skin.inkMuted
            )
        }
    }
}
