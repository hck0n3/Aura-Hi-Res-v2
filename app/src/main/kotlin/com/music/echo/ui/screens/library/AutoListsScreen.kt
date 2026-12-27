package iad1tya.echo.music.ui.screens.library

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.extensions.togglePlayPause
import iad1tya.echo.music.localmedia.AutoKind
import iad1tya.echo.music.localmedia.AutoList
import iad1tya.echo.music.localmedia.AutoLists
import iad1tya.echo.music.localmedia.AutoRule
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraAppleCoverDividerInset
import iad1tya.echo.music.ui.newui.AuraAppleListRowFrame
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSongRow
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.auraAppleDurationLabel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.OwnAutoListsViewModel

/** What is being written on the page of a list, the same on the phone and on the TV. */
internal class AutoListDraft(
    val page: OwnAutoListsViewModel,
    val saved: AutoList?,
    val slots: List<AutoSlot>,
    val title: String,
    /** Empty until the person gives it one: then the rules name it. */
    val typedTitle: String,
    val songs: List<Song>,
    val kinds: List<AutoKind>,
    val change: (List<AutoSlot>) -> Unit,
    val rename: (String) -> Unit,
    /** Opens the window of a word, or the one of the kinds with null. */
    val choose: (Int?) -> Unit,
) {
    val rules: List<AutoRule> = autoRulesOf(slots)
    val changed: Boolean = saved == null || saved.rules.toSet() != rules.toSet() || saved.title != title
}

/** Null while the songs or the list are read. The windows its words open are drawn here. */
@Composable
internal fun rememberAutoListDraft(page: OwnAutoListsViewModel, onGone: () -> Unit): AutoListDraft? {
    val r = LocalResources.current
    val context = LocalContext.current
    val music = page.music.collectAsState().value
    val lists = page.lists.collectAsState().value
    val saved = lists?.firstOrNull { it.id == page.listId }
    // The rules as they are kept, so a page the system closed opens as it was being written.
    var written by rememberSaveable { mutableStateOf<String?>(null) }
    var words by remember { mutableStateOf<List<AutoSlot>?>(null) }
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Int?>(null) }
    var adding by remember { mutableStateOf(false) }

    LaunchedEffect(lists != null, saved == null) {
        if (lists != null && saved == null && page.listId != null) {
            Toast.makeText(context, R.string.own_auto_gone, Toast.LENGTH_SHORT).show()
            onGone()
        }
    }
    if (music == null || lists == null || (page.listId != null && saved == null)) return null
    val kinds = remember(music) { autoKindsOf(music) }
    val slots = words ?: remember(kinds) {
        autoSlotsOf(written?.let { AutoLists.read(it).firstOrNull()?.rules } ?: saved?.rules.orEmpty(), kinds)
    }
    val change: (List<AutoSlot>) -> Unit = { new ->
        words = new
        written = AutoLists.with(null, AutoList("", page.source, "", autoRulesOf(new)))
    }
    val rules = autoRulesOf(slots)
    val title = (typed ?: saved?.title.orEmpty()).trim().ifEmpty { autoListName(slots, r) }
    val songs = remember(music, rules) { if (rules.isEmpty()) emptyList() else music.ruledBy(rules) }

    open?.let { at ->
        val slot = slots.getOrNull(at) ?: return@let
        AutoWordDialog(
            slot = slot,
            music = music,
            onPick = { rule -> open = null; change(slots.toMutableList().also { it[at] = slot.copy(rule = rule) }) },
            // The word every sentence starts with stays: it says «cualquiera».
            onRemove = if (slot.kind.start && slots.count { it.kind == slot.kind } == 1) null else {
                { open = null; change(slots.filterIndexed { i, _ -> i != at }) }
            },
            onDismiss = { open = null },
        )
    }
    if (adding) {
        AutoKindDialog(
            kinds = kinds,
            onPick = { kind ->
                adding = false
                // A word of that kind still to choose is the one to choose.
                val free = slots.indexOfFirst { it.kind == kind && it.rule == null }
                if (free >= 0) {
                    open = free
                } else {
                    val new = inOrder(slots + AutoSlot(kind, null))
                    change(new)
                    open = new.indexOfLast { it.kind == kind }
                }
            },
            onDismiss = { adding = false },
        )
    }
    return AutoListDraft(
        page, saved, slots, title, typed ?: saved?.title.orEmpty(), songs, kinds, change, { typed = it },
        choose = { at -> if (at == null) adding = true else open = at },
    )
}

/** Plays the list from [index]; the queue is that list. */
@Composable
internal fun rememberAutoListPlay(draft: AutoListDraft): (Int) -> Unit {
    val connection = LocalPlayerConnection.current
    return { index ->
        connection?.playQueue(
            ListQueue(title = draft.title, items = draft.songs.map { it.toMediaItem() }, startIndex = index, contextId = draft.contextId),
        )
    }
}

internal val AutoListDraft.contextId: String get() = "local:auto:${saved?.id ?: OwnAutoListsViewModel.NEW}"

@Composable
internal fun AutoDeleteDialog(title: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.own_auto_delete_title, title)) },
        text = { Text(stringResource(R.string.own_auto_delete_desc)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        confirmButton = {
            TextButton(onClick = { ActionLog.tap(ActionId.OWN_AUTO_DELETE); onDelete() }) { Text(stringResource(R.string.own_auto_delete)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OwnPage(title: String?, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { if (title != null) Text(title, style = AuraType.SheetTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = stringResource(R.string.back_button_desc))
                    }
                },
                actions = { actions() },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AuraPalette.Ground.copy(alpha = 0.88f),
                    titleContentColor = AuraPalette.OnGround,
                    navigationIconContentColor = AuraPalette.OnGround,
                    actionIconContentColor = AuraPalette.OnGround,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                top = 8.dp,
                bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding() + 20.dp,
            ),
            content = content,
        )
    }
}

/** Row 2324, Biblioteca ▸ Local (or Nube) ▸ «Listas automáticas»: a new one, and those there are with their songs now. */
@Composable
fun AutoListsScreen(navController: NavController, page: OwnAutoListsViewModel = hiltViewModel()) {
    val music by page.music.collectAsState()
    val lists by page.lists.collectAsState()
    OwnPage(
        title = stringResource(R.string.own_auto_title),
        onBack = { ActionLog.tap(ActionId.OWN_AUTO_BACK); navController.navigateUp() },
    ) {
        item(key = "new") {
            ListCard(
                title = stringResource(R.string.own_auto_new),
                line = stringResource(R.string.own_auto_new_line),
                icon = R.drawable.add,
            ) { ActionLog.tap(ActionId.OWN_AUTO_NEW); navController.navigate(autoListRoute(page.source, OwnAutoListsViewModel.NEW)) }
        }
        items(lists.orEmpty(), key = { it.id }) { list ->
            val count = remember(music, list) { music?.ruledBy(list.rules)?.size }
            ListCard(
                title = list.title,
                line = count?.let { pluralStringResource(R.plurals.n_song, it, it) }.orEmpty(),
                icon = R.drawable.auto_awesome,
            ) { ActionLog.tap(ActionId.OWN_AUTO_OPEN); navController.navigate(autoListRoute(page.source, list.id)) }
        }
    }
}

internal fun autoListsRoute(source: String) = "own_auto_lists/$source"
internal fun autoListRoute(source: String, id: String) = "own_auto_list/$source/$id"

@Composable
private fun ListCard(title: String, line: String, icon: Int, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = AuraShapes.Card,
        color = AuraPalette.SurfaceFill,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = AuraPalette.Teal, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = AuraType.RowTitle, color = AuraPalette.OnGround)
                Text(line, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted)
            }
        }
    }
}

/** Row 2324, the design the owner picked («1. Como una frase»): the rules read as a sentence, and the songs they give below. */
@Composable
fun AutoListScreen(navController: NavController, page: OwnAutoListsViewModel = hiltViewModel()) {
    val back = { ActionLog.tap(ActionId.OWN_AUTO_BACK); navController.navigateUp(); Unit }
    val draft = rememberAutoListDraft(page, onGone = { navController.navigateUp() })
    if (draft == null) {
        OwnPage(title = null, onBack = back) {}
        return
    }
    val r = LocalResources.current
    val connection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val isPlaying by connection.isPlaying.collectAsState()
    val now by connection.mediaMetadata.collectAsState()
    val play = rememberAutoListPlay(draft)
    var deleting by remember { mutableStateOf(false) }
    if (deleting) {
        // Left first: the page of a list that is gone would say so.
        AutoDeleteDialog(draft.title, onDelete = { deleting = false; navController.navigateUp(); page.delete() }, onDismiss = { deleting = false })
    }

    OwnPage(
        title = null,
        onBack = back,
        actions = {
            if (draft.saved != null) {
                IconButton(onClick = { deleting = true }) {
                    Icon(painterResource(R.drawable.delete), contentDescription = stringResource(R.string.own_auto_delete))
                }
            }
        },
    ) {
        item(key = "sentence") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.own_auto_kicker).uppercase(), style = AuraType.SectionLabel, color = AuraPalette.OnGroundMuted)
                Spacer(Modifier.height(6.dp))
                BasicTextField(
                    value = draft.typedTitle,
                    onValueChange = draft.rename,
                    textStyle = AuraType.ScreenTitle.copy(color = AuraPalette.OnGround),
                    cursorBrush = SolidColor(AuraPalette.Teal),
                    decorationBox = { field ->
                        androidx.compose.foundation.layout.Box {
                            if (draft.typedTitle.isEmpty()) {
                                Text(
                                    draft.title.ifEmpty { stringResource(R.string.own_auto_new) },
                                    style = AuraType.ScreenTitle, color = AuraPalette.OnGround,
                                )
                            }
                            field()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(18.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    draft.slots.forEachIndexed { at, slot ->
                        val joint = autoJoint(draft.slots, at, r)
                        Text(
                            if (at == 0) "${stringResource(R.string.own_auto_songs)} $joint" else joint,
                            style = AuraType.SheetTitle, color = AuraPalette.OnGround,
                        )
                        Word(slot) { ActionLog.tap(ActionId.OWN_AUTO_WORD); draft.choose(at) }
                    }
                    OutlinedButton(onClick = { ActionLog.tap(ActionId.OWN_AUTO_ADD_RULE); draft.choose(null) }) {
                        Icon(painterResource(R.drawable.add), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.own_auto_add), modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Spacer(Modifier.height(18.dp))
                val count = draft.songs.size
                Text(
                    when {
                        draft.rules.isEmpty() -> stringResource(R.string.own_auto_pick)
                        count == 0 -> stringResource(R.string.own_auto_none)
                        else -> stringResource(R.string.own_auto_now, pluralStringResource(R.plurals.n_song, count, count))
                    },
                    style = if (draft.rules.isNotEmpty() && count > 0) AuraType.ContentSection else AuraType.RowSubtitle,
                    color = if (draft.rules.isNotEmpty() && count > 0) AuraPalette.OnGround else AuraPalette.OnGroundMuted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                    if (draft.saved != null && count > 0) {
                        Button(onClick = { ActionLog.tap(ActionId.OWN_AUTO_PLAY); play(0) }) {
                            Icon(painterResource(R.drawable.play), contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.play), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    if (draft.saved == null) {
                        OutlinedButton(onClick = { ActionLog.tap(ActionId.OWN_AUTO_CANCEL); navController.navigateUp() }) {
                            Text(stringResource(android.R.string.cancel))
                        }
                    }
                    if (draft.changed) {
                        Button(
                            enabled = draft.rules.isNotEmpty(),
                            onClick = {
                                ActionLog.tap(ActionId.OWN_AUTO_SAVE)
                                page.save(draft.title, draft.rules)
                                if (draft.saved == null) navController.navigateUp()
                            },
                        ) { Text(stringResource(if (draft.saved == null) R.string.own_auto_create else R.string.own_auto_save)) }
                    }
                }
            }
        }
        itemsIndexed(draft.songs, key = { _, s -> s.id }) { index, song ->
            val menu = {
                ActionLog.tap(ActionId.OWN_AUTO_SONG_MENU)
                menuState.show { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
            }
            AuraAppleListRowFrame(showDivider = index < draft.songs.lastIndex, dividerInset = AuraAppleCoverDividerInset) {
                AuraSongRow(
                    fullTitle = true,
                    title = song.song.title,
                    subtitle = song.artists.joinToString { it.name },
                    thumbnailUrl = song.song.thumbnailUrl,
                    seed = song.id,
                    isActive = song.id == now?.id,
                    isPlaying = isPlaying,
                    liked = song.song.liked,
                    explicit = song.song.explicit,
                    inLibrary = song.song.inLibrary != null,
                    durationLabel = auraAppleDurationLabel(song.song.duration.takeIf { it > 0 }),
                    swipeMediaItem = song.toMediaItem(),
                    onClick = {
                        ActionLog.tap(ActionId.OWN_AUTO_SONG)
                        if (song.id == now?.id) connection.player.togglePlayPause() else play(index)
                    },
                    onLongClick = menu,
                    onMenuClick = menu,
                )
            }
        }
    }
}

/** One word to choose; what is still «cualquiera» is quieter. */
@Composable
private fun Word(slot: AutoSlot, onClick: () -> Unit) {
    val chosen = slot.rule != null
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = AuraPalette.Teal.copy(alpha = if (chosen) 0.16f else 0.06f),
        border = BorderStroke(1.dp, AuraPalette.Teal.copy(alpha = if (chosen) 0.7f else 0.3f)),
        modifier = Modifier.heightIn(min = 44.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            Text(
                slot.rule?.let { autoRuleName(it, LocalResources.current) } ?: stringResource(slot.kind.any),
                style = AuraType.SheetTitle, color = AuraPalette.Teal, modifier = Modifier.weight(1f, fill = false),
            )
            Icon(painterResource(R.drawable.expand_more), contentDescription = null, tint = AuraPalette.Teal, modifier = Modifier.padding(start = 4.dp).size(20.dp))
        }
    }
}
