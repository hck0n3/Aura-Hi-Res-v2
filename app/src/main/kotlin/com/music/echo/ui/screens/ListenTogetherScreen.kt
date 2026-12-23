package iad1tya.echo.music.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AppBarHeight
import iad1tya.echo.music.constants.ListenTogetherInTopBarKey
import iad1tya.echo.music.constants.ListenTogetherUsernameKey
import iad1tya.echo.music.listentogether.ConnectionState
import iad1tya.echo.music.listentogether.PendingJoin
import iad1tya.echo.music.listentogether.PendingSuggestion
import iad1tya.echo.music.listentogether.RoomMember
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanel
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.newui.rememberAuraSearchDialPhone
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.launch
import iad1tya.echo.music.ui.component.auraDrawnGround

/**
 * Listen Together — the SimpMusic/Metrolist room screen, on this app's surfaces.
 *
 * The ENGINE is the SimpMusic port (protocol + session + playback bridge); this screen only renders
 * [iad1tya.echo.music.listentogether.ListenTogetherState]. Room semantics that differ from the previous
 * implementation and are visible here:
 * - Joining waits for the HOST to approve (`pendingJoinCode`), shown as its own state.
 * - The buffer barrier is named out loud (`waitingForNames`) — playback stops for the slowest
 *   device, and silence without explanation reads as a hang.
 * - Chat is GONE: the metroproto wire protocol has no chat message, so the old chat was a private
 *   extension that only worked between two of OUR clients. (Regla 5: ocultar también es perder —
 *   documentado en el registro, fila 190.)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenTogetherScreen(
    navController: NavController,
    showTopBar: Boolean = false
) {
    val context = LocalContext.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val windowInsets = LocalPlayerAwareWindowInsets.current

    if (listenTogetherManager == null) {
        NotConfiguredContent()
        return
    }

    val connectionState by listenTogetherManager.connectionState.collectAsState()
    val roomState by listenTogetherManager.roomState.collectAsState()
    val pendingJoinRequests by listenTogetherManager.pendingJoinRequests.collectAsState()
    val pendingSuggestions by listenTogetherManager.pendingSuggestions.collectAsState()
    // The room fans out BUFFER_WAIT with the participants still loading the track; the state
    // exposes it per member (isBuffering) AND as the id list — both are rendered below.
    val bufferingUsers by listenTogetherManager.bufferingUsers.collectAsState()
    val blockedUsernames by listenTogetherManager.blockedUsernames.collectAsState()

    val (listenTogetherInTopBar) = rememberPreference(ListenTogetherInTopBarKey, defaultValue = true)
    val shouldShowTopBar = showTopBar || listenTogetherInTopBar

    var savedUsername by rememberPreference(ListenTogetherUsernameKey, "")
    var roomCodeInput by rememberSaveable { mutableStateOf("") }
    var usernameInput by rememberSaveable { mutableStateOf(savedUsername) }
    var joinErrorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var managing by rememberSaveable { mutableStateOf<String?>(null) }

    val kickedFromRoomText = stringResource(R.string.listen_together_kicked_from_room)
    val connectionFailedText = stringResource(R.string.listen_together_connection_failed)
    val notAuraCodeText = stringResource(R.string.listen_together_not_aura_code)
    val invalidRoomCodeText = stringResource(R.string.invalid_room_code)
    val joinRequestDeniedText = stringResource(R.string.join_request_denied)

    LaunchedEffect(savedUsername) {
        if (usernameInput.isBlank() && savedUsername.isNotBlank()) {
            usernameInput = savedUsername
        }
    }

    // The session owns the error message (bad code, host declined, server error, kicked); surface
    // it once and clear it — a transient failure must not wedge the form.
    LaunchedEffect(roomState?.error) {
        val error = roomState?.error
        joinErrorMessage = error?.let { raw ->
            when {
                raw == iad1tya.echo.music.listentogether.RoomCodes.NOT_AURA_CODE_ERROR -> notAuraCodeText
                raw.contains("kicked", ignoreCase = true) -> kickedFromRoomText
                raw == iad1tya.echo.music.listentogether.ROOM_GONE_ERROR -> invalidRoomCodeText
                raw == iad1tya.echo.music.listentogether.JOIN_DECLINED_ERROR -> joinRequestDeniedText
                else -> raw
            }
        }
        if (error != null) listenTogetherManager.clearError()
    }

    val isInRoom = roomState?.inRoom == true
    val isHost = roomState?.isHost == true

    val memberForDialog = managing?.let { id -> roomState?.members?.firstOrNull { it.userId == id } }
    if (memberForDialog != null) {
        UserActionDialog(
            username = memberForDialog.username,
            isBlocked = blockedUsernames.any { it.equals(memberForDialog.username, ignoreCase = true) },
            onKick = {
                ActionLog.tap(ActionId.LT_KICK)
                listenTogetherManager.kickUser(memberForDialog.userId, "Removed by host")
                managing = null
            },
            onBlockAndKick = {
                ActionLog.tap(ActionId.LT_BLOCK_KICK)
                listenTogetherManager.blockUser(memberForDialog.username)
                listenTogetherManager.kickUser(memberForDialog.userId, "Removed by host")
                managing = null
            },
            onTransferOwnership = {
                ActionLog.tap(ActionId.LT_TRANSFER_HOST)
                listenTogetherManager.transferHost(memberForDialog.userId)
                managing = null
            },
            onDismiss = { managing = null }
        )
    }

    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val bringIntoViewRequester = remember { BringIntoViewRequester() }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop = backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            lazyListState.animateScrollToItem(0)
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    // ONE flag read for the whole screen; every panel below takes it as a parameter.
    val skin = rememberAuraPanelSkin()
    val auraDark = skin.darkGround
    // Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): in Ajustes' right pane, on the deep ground, the screen lets the
    // index's ground show and its bar wears the depth (the tab keeps its own flat ground).
    val deepSettings = auraDark && iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()
    // Row 1296 (review): off the Ajustes deep ground, on the new design's flat ground the page paints the ground while drawing, the
    // colour of its bar's plate (also darkened beside the split player); otherwise its background as before.
    val drawnGround = iad1tya.echo.music.ui.component.auraDrawnGroundOn() && !deepSettings
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    // Row 1117: «B · Entrada y tarjeta grande» on the phone with the new design (the Buscar / Sin conexión gate: never TV,
    // car, tablet or a landscape phone); everywhere else the screen stays as it was.
    val bPhone = rememberAuraSearchDialPhone()

    LazyColumn(
        state = lazyListState,
        modifier = Modifier
            .fillMaxSize()
            .then(if (drawnGround) Modifier.auraDrawnGround(true) else Modifier.background(if (deepSettings) Color.Transparent else if (auraDark) AuraPalette.Ground else MaterialTheme.colorScheme.background))
            .imePadding()
            .tvFocusRestorer(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = windowInsets.asPaddingValues().calculateTopPadding() + 16.dp,
            bottom = windowInsets.asPaddingValues().calculateBottomPadding() + 16.dp + AppBarHeight
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Not-in-room + connected: the room you create disappears if you background the app with
        // nothing playing, because Android freezes an idle process. Said once, not as a dialog.
        if (!bPhone && connectionState is ConnectionState.Connected && !isInRoom) {
            item {
                Text(
                    text = stringResource(R.string.listen_together_background_disconnect_note),
                    style = AuraType.CalloutSubtitle,
                    color = skin.inkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (isInRoom) {
            roomState?.let { room ->
                // The buffer barrier, said out loud: playback genuinely stops until everyone is
                // ready, and naming who is being waited for is what stops the silence reading as
                // a hang (SimpMusic rule).
                if (room.waitingForNames.isNotEmpty()) {
                    item {
                        if (bPhone) BufferBarrierStrip(names = room.waitingForNames, skin = skin)
                        else BufferBarrierBanner(names = room.waitingForNames, skin = skin)
                    }
                }

                item {
                    if (bPhone) {
                        RoomTicketCard(
                            roomCode = room.roomCode.orEmpty(),
                            isHost = isHost,
                            hostName = room.members.firstOrNull { it.isHost }?.username.orEmpty(),
                            skin = skin,
                            context = context
                        )
                    } else {
                        RoomStatusCard(
                            roomCode = room.roomCode.orEmpty(),
                            isHost = isHost,
                            hostName = room.members.firstOrNull { it.isHost }?.username.orEmpty(),
                            skin = skin,
                            context = context
                        )
                    }
                }

                item {
                    if (bPhone) RoomMemberBubbles(
                        members = room.members,
                        isHost = isHost,
                        skin = skin,
                        currentUserId = room.selfUserId,
                        onUserClick = { clickedUserId ->
                            ActionLog.tap(ActionId.LT_MEMBER)
                            if (isHost && clickedUserId != room.selfUserId) {
                                managing = clickedUserId
                            }
                        }
                    ) else ConnectedUsersSection(
                        members = room.members,
                        isHost = isHost,
                        skin = skin,
                        currentUserId = room.selfUserId,
                        onUserClick = { clickedUserId ->
                            ActionLog.tap(ActionId.LT_MEMBER)
                            if (isHost && clickedUserId != room.selfUserId) {
                                managing = clickedUserId
                            }
                        }
                    )
                }

                if (isHost && pendingJoinRequests.isNotEmpty()) {
                    item {
                        PendingJoinRequestsSection(
                            requests = pendingJoinRequests,
                            skin = skin,
                            onApprove = { ActionLog.tap(ActionId.LT_REQUEST_APPROVE); listenTogetherManager.approveJoin(it) },
                            onReject = { ActionLog.tap(ActionId.LT_REQUEST_REJECT); listenTogetherManager.rejectJoin(it, "Rejected by host") },
                            bPhone = bPhone
                        )
                    }
                }

                if (isHost && pendingSuggestions.isNotEmpty()) {
                    item {
                        PendingSuggestionsSection(
                            suggestions = pendingSuggestions,
                            skin = skin,
                            onApprove = { ActionLog.tap(ActionId.LT_SUGGESTION_APPROVE); listenTogetherManager.approveSuggestion(it) },
                            onReject = { ActionLog.tap(ActionId.LT_SUGGESTION_REJECT); listenTogetherManager.rejectSuggestion(it, "Rejected by host") },
                            bPhone = bPhone
                        )
                    }
                }

                if (bPhone) item {
                    OutlinedButton(
                        onClick = { ActionLog.tap(ActionId.LT_LEAVE); listenTogetherManager.leaveRoom() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = AuraSpacing.MinTouchTarget)
                            .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                        shape = AuraShapes.Pill,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.logout),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.leave_room),
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else item {
                    Button(
                        onClick = { ActionLog.tap(ActionId.LT_LEAVE); listenTogetherManager.leaveRoom() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        shape = AuraShapes.Pill
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.logout),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.leave_room),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        } else if (roomState?.pendingJoinCode != null) {
            // Joining is not immediate — the host has to approve it. Without this state a wrong
            // code and a host who has not looked at their phone are indistinguishable.
            item {
                WaitingForApprovalCard(
                    code = roomState?.pendingJoinCode.orEmpty(),
                    skin = skin,
                    onCancel = { ActionLog.tap(ActionId.LT_JOIN_CANCEL); listenTogetherManager.session.cancelJoin() }
                )
            }
        } else {
            item {
                JoinCreateRoomSection(
                    skin = skin,
                    bPhone = bPhone,
                    usernameInput = usernameInput,
                    onUsernameChange = { usernameInput = it },
                    roomCodeInput = roomCodeInput,
                    onRoomCodeChange = { roomCodeInput = it },
                    onSharedServerCode = {
                        // Row 818: a pasted Metrolist code would be cut to a wrong Aura one; say why and leave the field empty.
                        joinErrorMessage = notAuraCodeText
                        roomCodeInput = ""
                    },
                    savedUsername = savedUsername,
                    joinErrorMessage = joinErrorMessage,
                    isConnected = connectionState is ConnectionState.Connected,
                    waitingForApprovalText = stringResource(R.string.waiting_for_approval),
                    bringIntoViewRequester = bringIntoViewRequester,
                    onCreateRoom = {
                        ActionLog.tap(ActionId.LT_CREATE)
                        val username = usernameInput.takeIf { it.isNotBlank() } ?: savedUsername
                        val finalUsername = username.trim()
                        if (finalUsername.isNotBlank()) {
                            savedUsername = finalUsername
                            joinErrorMessage = null
                            listenTogetherManager.createRoom(finalUsername)
                        } else {
                            Toast.makeText(context, R.string.error_username_empty, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onJoinRoom = {
                        ActionLog.tap(ActionId.LT_JOIN)
                        val username = usernameInput.takeIf { it.isNotBlank() } ?: savedUsername
                        val finalUsername = username.trim()
                        if (finalUsername.isNotBlank()) {
                            savedUsername = finalUsername
                            joinErrorMessage = null
                            listenTogetherManager.joinRoom(roomCodeInput, finalUsername)
                        } else {
                            Toast.makeText(context, R.string.error_username_empty, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onFieldFocused = {
                        coroutineScope.launch {
                            bringIntoViewRequester.bringIntoView()
                        }
                    }
                )
            }
        }

        if (bPhone && connectionState is ConnectionState.Connected && !isInRoom) {
            item {
                Text(
                    text = stringResource(R.string.listen_together_background_disconnect_note),
                    style = AuraType.CalloutSubtitle,
                    color = skin.inkMuted,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                )
            }
        }

        if (bPhone && !isInRoom) {
            item { HowItWorksSteps(skin = skin) }
        }

        item {
            val openSettings = { ActionLog.tap(ActionId.LT_SETTINGS); navController.navigate("settings/integrations/listen_together") }
            if (bPhone) SettingsRow(skin = skin, onClick = openSettings)
            else SettingsLinkCard(onClick = openSettings)
        }

        // "How it Works" is a listed feature of this screen (UI_INVENTORY 14.1) — dropping it in
        // the port would have been a silent loss (regla 5: ocultar también es perder). Restored,
        // now through real string resources in the three locales instead of the old hardcoded
        // English (the inventory itself flagged that as a defect).
        if (!bPhone && !isInRoom) {
            item {
                AuraPanel(
                    skin = skin,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.listen_together_how_title),
                            style = AuraType.MenuGroupLabel,
                            fontWeight = FontWeight.Normal,
                            color = skin.inkFaint
                        )

                        InstructionStep(
                            title = stringResource(R.string.listen_together_how_step1_title),
                            description = stringResource(R.string.listen_together_how_step1_desc),
                            skin = skin
                        )
                        InstructionStep(
                            title = stringResource(R.string.listen_together_how_step2_title),
                            description = stringResource(R.string.listen_together_how_step2_desc),
                            skin = skin
                        )
                        InstructionStep(
                            title = stringResource(R.string.listen_together_how_step3_title),
                            description = stringResource(R.string.listen_together_how_step3_desc),
                            skin = skin
                        )
                    }
                }
            }
        }
    }

    if (shouldShowTopBar) {
        // Row 1117: «Desconectar» / «Conectar» as an outlined pill on the B phone; elsewhere the plain text button.
        val connectionPillColors = if (bPhone) ButtonDefaults.textButtonColors(contentColor = skin.accent) else ButtonDefaults.textButtonColors()
        val connectionPillBorder = if (bPhone) BorderStroke(1.5.dp, skin.accent.copy(alpha = 0.6f)) else null
        iad1tya.echo.music.ui.component.AuraTopAppBar(
            deepGround = deepSettings, // Row 1131 review: a flat ground keeps a flat bar; row 1213: on the Ajustes deep ground, its depth.
            title = { Text(stringResource(R.string.listen_together)) },
            navigationIcon = {
                IconButton(
                    onClick = { ActionLog.tap(ActionId.LT_BACK); navController.navigateUp() },
                    onLongClick = null
                ) {
                    Icon(
                        painterResource(R.drawable.arrow_back),
                        contentDescription = null
                    )
                }
            },
            actions = {
                when (val state = connectionState) {
                    is ConnectionState.Connected -> {
                        TextButton(
                            onClick = { ActionLog.tap(ActionId.LT_DISCONNECT); listenTogetherManager.disconnect() },
                            modifier = Modifier.tvFocusable(isTvOrCar),
                            colors = connectionPillColors,
                            border = connectionPillBorder,
                        ) {
                            Text(stringResource(R.string.disconnect))
                        }
                    }
                    is ConnectionState.Failed -> {
                        TextButton(
                            onClick = { ActionLog.tap(ActionId.LT_CONNECT); listenTogetherManager.connect() },
                            modifier = Modifier.tvFocusable(isTvOrCar),
                            colors = connectionPillColors,
                            border = connectionPillBorder,
                        ) {
                            Text(stringResource(R.string.connect))
                        }
                    }
                    is ConnectionState.Disconnected -> {
                        TextButton(
                            onClick = { ActionLog.tap(ActionId.LT_CONNECT); listenTogetherManager.connect() },
                            modifier = Modifier.tvFocusable(isTvOrCar),
                            colors = connectionPillColors,
                            border = connectionPillBorder,
                        ) {
                            Text(stringResource(R.string.connect))
                        }
                    }
                    is ConnectionState.Connecting -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                }
            }
        )
    }
}

/** The room waits for the slowest device; the banner names them (SimpMusic BufferBanner). */
/** The "How it Works" rows — restored from the pre-port screen (UI_INVENTORY 14.1). */
@Composable
private fun InstructionStep(title: String, description: String, skin: AuraPanelSkin) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            style = AuraType.RowTitle,
            fontWeight = FontWeight.SemiBold,
            color = skin.ink
        )
        Text(
            text = description,
            style = AuraType.RowSubtitle,
            color = skin.inkMuted,
            // `RowSubtitle` carries its own 18 sp leading; the classic 20 sp override only applies to
            // the `bodyMedium` it replaces.
            lineHeight = TextUnit.Unspecified
        )
    }
}

@Composable
private fun BufferBarrierBanner(
    names: List<String>,
    skin: AuraPanelSkin
) {
    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (names.isEmpty()) stringResource(R.string.listen_together_waiting_everyone)
                else stringResource(R.string.listen_together_waiting_for, names.joinToString(", ")),
                style = AuraType.RowTitle,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.listen_together_buffer_resumes),
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun NotConfiguredContent() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.listen_together_not_configured),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(32.dp)
        )
    }
}

@Composable
private fun RoomStatusCard(
    roomCode: String,
    isHost: Boolean,
    hostName: String,
    skin: AuraPanelSkin,
    context: Context
) {
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.room_code),
                style = AuraType.SectionLabel,
                color = skin.inkFaint,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = roomCode,
                style = AuraType.Technical.copy(fontSize = 34.sp, lineHeight = 40.sp),
                color = skin.accent,
                fontWeight = FontWeight.Bold,
                letterSpacing = 6.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isHost)
                    stringResource(R.string.listen_together_you_are_host)
                else
                    stringResource(R.string.listen_together_hosted_by, hostName),
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                textAlign = TextAlign.Center
            )

            if (isHost) {
                Spacer(modifier = Modifier.height(16.dp))
                // echomusic://listen?code=… is the scheme this app registers (AndroidManifest) and
                // parses (MainActivity.handleDeepLink: host "listen" + "code" query parameter).
                val inviteLink = remember(roomCode) { "echomusic://listen?code=$roomCode" }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalButton(
                        shape = AuraShapes.Pill,
                        modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Pill),
                        onClick = {
                            ActionLog.tap(ActionId.LT_COPY_LINK)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("Listen Together Link", inviteLink)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.link),
                            contentDescription = stringResource(R.string.copy_link),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.copy_link))
                    }

                    FilledTonalButton(
                        shape = AuraShapes.Pill,
                        modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Pill),
                        onClick = {
                            ActionLog.tap(ActionId.LT_COPY_CODE)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("Room Code", roomCode)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.content_copy),
                            contentDescription = stringResource(R.string.copy_code),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.copy_code))
                    }
                }
                // Row 615: the same invite as a QR — the other device points its camera at it and the app opens already joining
                // (the echomusic://listen deep link, the one the copied link uses).
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                    iad1tya.echo.music.ui.component.QrImage(text = inviteLink, size = 168.dp)
                }
                Text(
                    text = stringResource(R.string.qr_scan_hint),
                    style = AuraType.RowSubtitle,
                    color = skin.inkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun ConnectedUsersSection(
    members: List<RoomMember>,
    isHost: Boolean,
    skin: AuraPanelSkin,
    currentUserId: String,
    onUserClick: (String) -> Unit
) {
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.listen_together_users, members.size),
                style = AuraType.MenuGroupLabel,
                fontWeight = FontWeight.Normal,
                color = skin.inkFaint
            )
            Spacer(modifier = Modifier.height(12.dp))

            Column(Modifier.fillMaxWidth()) {
                members.forEachIndexed { index, member ->
                    if (index > 0) {
                        Box(
                            Modifier
                                .padding(start = 52.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(
                                    skin.line
                                )
                        )
                    }
                    val clickable = isHost && member.userId != currentUserId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                Modifier.sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                            )
                            .then(
                                if (clickable) {
                                    Modifier
                                        .tvFocusable(isTvOrCar, RoundedCornerShape(12.dp), scaleFocused = 1f)
                                        .clickable { onUserClick(member.userId) }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                    ) {
                        AvatarBadge(
                            letter = member.username.take(1).uppercase(),
                            isHost = member.isHost,
                            isSelf = member.userId == currentUserId,
                            skin = skin
                        )
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = member.username,
                                    style = AuraType.RowTitle,
                                    fontWeight = FontWeight.SemiBold,
                                    color = skin.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (member.isHost) {
                                    Text(
                                        // A guest sees «Anfitrión» on the host's row; only the host reads «Eres el anfitrión».
                                        text = stringResource(
                                            if (member.userId == currentUserId) R.string.listen_together_you_are_host else R.string.host_label,
                                        ),
                                        style = AuraType.QualityBadge,
                                        color = skin.accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                member.isBuffering -> MaterialTheme.colorScheme.tertiary
                                                member.isConnected -> skin.accent
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                )
                                Text(
                                    text = when {
                                        member.isBuffering -> stringResource(R.string.listen_together_user_buffering)
                                        !member.isConnected -> stringResource(R.string.listen_together_user_disconnected)
                                        else -> stringResource(R.string.listen_together_user_in_sync)
                                    },
                                    style = AuraType.RowSubtitle,
                                    color = skin.inkMuted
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
private fun AvatarBadge(
    letter: String,
    isHost: Boolean,
    isSelf: Boolean,
    skin: AuraPanelSkin,
    size: Dp = 40.dp,
    fontSize: TextUnit = TextUnit.Unspecified
) {
    Surface(
        modifier = Modifier.size(size),
        shape = CircleShape,
        // Host = accent, you = blue, everyone else = the card's own wash (the render's ramp).
        color = when {
            isHost -> skin.accent
            isSelf -> if (skin.darkGround) AuraPalette.Blue
            else MaterialTheme.colorScheme.secondary
            else -> skin.fill
        }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            Text(
                text = letter,
                style = AuraType.RowTitle,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                color = when {
                    isHost || isSelf ->
                        if (skin.darkGround) AuraPalette.OnAccent
                        else MaterialTheme.colorScheme.onPrimary
                    else -> skin.inkMuted
                }
            )
        }
    }
}

@Composable
private fun WaitingForApprovalCard(
    code: String,
    skin: AuraPanelSkin,
    onCancel: () -> Unit
) {
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.waiting_for_approval),
                style = AuraType.SectionLabel,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.tertiary
            )
            Text(
                text = code.chunked(4).joinToString("  "),
                style = AuraType.Technical.copy(fontSize = 24.sp),
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                color = skin.ink
            )
            Text(
                text = stringResource(R.string.listen_together_waiting_approval_desc),
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onCancel, modifier = Modifier.tvFocusable(isTvOrCar)) {
                Text(stringResource(R.string.cancel_join))
            }
        }
    }
}

@Composable
private fun PendingJoinRequestsSection(
    requests: List<PendingJoin>,
    skin: AuraPanelSkin,
    onApprove: (String) -> Unit,
    onReject: (String) -> Unit,
    bPhone: Boolean = false
) {
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    if (bPhone) {
        DecisionCards(title = stringResource(R.string.listen_together_join_requests), skin = skin) {
            requests.forEach { request ->
                DecisionCard(
                    title = request.username,
                    subtitle = stringResource(R.string.listen_together_just_asked),
                    skin = skin,
                    isTvOrCar = isTvOrCar,
                    onApprove = { onApprove(request.userId) },
                    onReject = { onReject(request.userId) },
                ) {
                    Box(Modifier.clearAndSetSemantics {}) {
                        AvatarBadge(letter = request.username.take(1).uppercase(), isHost = false, isSelf = false, skin = skin, size = 38.dp)
                    }
                }
            }
        }
        return
    }
    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.listen_together_join_requests),
                style = AuraType.MenuGroupLabel,
                fontWeight = FontWeight.Normal,
                color = skin.inkFaint
            )
            Spacer(modifier = Modifier.height(12.dp))

            requests.forEach { request ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(Modifier.sizeIn(minHeight = AuraSpacing.MinTouchTarget))
                        .padding(vertical = 8.dp)
                ) {
                    AvatarBadge(letter = request.username.take(1).uppercase(), isHost = false, isSelf = false, skin = skin)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = request.username,
                            style = AuraType.RowTitle,
                            fontWeight = FontWeight.SemiBold,
                            color = skin.ink
                        )
                        Text(
                            text = stringResource(R.string.listen_together_just_asked),
                            style = AuraType.RowSubtitle,
                            color = skin.inkMuted
                        )
                    }
                    MaterialIconButton(onClick = { onApprove(request.userId) }, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = stringResource(R.string.approve),
                            tint = skin.accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    MaterialIconButton(onClick = { onReject(request.userId) }, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = stringResource(R.string.reject),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingSuggestionsSection(
    suggestions: List<PendingSuggestion>,
    skin: AuraPanelSkin,
    onApprove: (String) -> Unit,
    onReject: (String) -> Unit,
    bPhone: Boolean = false
) {
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    if (bPhone) {
        DecisionCards(title = stringResource(R.string.pending_suggestions), skin = skin) {
            suggestions.forEach { suggestion ->
                DecisionCard(
                    title = suggestion.track.title,
                    subtitle = stringResource(R.string.listen_together_suggestion_by, suggestion.fromUsername),
                    skin = skin,
                    isTvOrCar = isTvOrCar,
                    onApprove = { onApprove(suggestion.suggestionId) },
                    onReject = { onReject(suggestion.suggestionId) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(skin.fill)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.queue_music),
                            contentDescription = null,
                            tint = skin.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        return
    }
    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.pending_suggestions),
                style = AuraType.MenuGroupLabel,
                fontWeight = FontWeight.Normal,
                color = skin.inkFaint
            )
            Spacer(modifier = Modifier.height(12.dp))

            suggestions.forEach { suggestion ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(Modifier.sizeIn(minHeight = AuraSpacing.MinTouchTarget))
                        .padding(vertical = 8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.queue_music),
                        contentDescription = null,
                        tint = skin.accent,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = suggestion.track.title,
                            style = AuraType.RowTitle,
                            fontWeight = FontWeight.SemiBold,
                            color = skin.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.listen_together_suggestion_by, suggestion.fromUsername),
                            style = AuraType.RowSubtitle,
                            color = skin.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    MaterialIconButton(onClick = { onApprove(suggestion.suggestionId) }, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
                        Icon(
                            painter = painterResource(R.drawable.check),
                            contentDescription = stringResource(R.string.approve),
                            tint = skin.accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    MaterialIconButton(onClick = { onReject(suggestion.suggestionId) }, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = stringResource(R.string.reject),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun JoinCreateRoomSection(
    skin: AuraPanelSkin,
    bPhone: Boolean,
    usernameInput: String,
    onUsernameChange: (String) -> Unit,
    roomCodeInput: String,
    onRoomCodeChange: (String) -> Unit,
    onSharedServerCode: () -> Unit,
    savedUsername: String,
    joinErrorMessage: String?,
    isConnected: Boolean,
    waitingForApprovalText: String,
    bringIntoViewRequester: BringIntoViewRequester,
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit,
    onFieldFocused: () -> Unit = {}
) {
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    // The SimpMusic input rules, applied at the edge so the protocol never has to reject:
    // metroserver caps usernames at 50 and mints 8-char uppercase room codes.
    fun onUsernameChangeCapped(value: String) = onUsernameChange(value.take(50))
    // Row 601: the code length follows the rooms in use (Aura's own rooms are 6 characters, the shared server's 8).
    val auraRooms by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.constants.ListenTogetherAuraRoomsKey, true)
    fun onRoomCodeChangeNormalized(value: String) =
        if (iad1tya.echo.music.listentogether.RoomCodes.isSharedServerCode(value)) {
            onSharedServerCode()
        } else {
            onRoomCodeChange(iad1tya.echo.music.listentogether.RoomCodes.normalize(value, auraRooms))
        }

    if (bPhone) {
        val hasUsername = usernameInput.trim().isNotBlank() || savedUsername.isNotBlank()
        val hasRoomCode = iad1tya.echo.music.listentogether.RoomCodes.isComplete(roomCodeInput, auraRooms)
        val canAct = hasUsername && isConnected
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
            ) {
                RoomChoiceCard(
                    icon = R.drawable.add,
                    label = stringResource(R.string.create_room),
                    selected = selectedTab == 0,
                    skin = skin,
                    isTvOrCar = isTvOrCar,
                    onClick = { ActionLog.tap(ActionId.LT_TAB_CREATE); selectedTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                RoomChoiceCard(
                    icon = R.drawable.login,
                    label = stringResource(R.string.join_room),
                    selected = selectedTab == 1,
                    skin = skin,
                    isTvOrCar = isTvOrCar,
                    onClick = { ActionLog.tap(ActionId.LT_TAB_JOIN); selectedTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }

            JoinErrorBanner(joinErrorMessage = joinErrorMessage)

            UsernameField(
                value = usernameInput,
                onValueChange = ::onUsernameChangeCapped,
                onClear = { ActionLog.tap(ActionId.LT_NAME_CLEAR); onUsernameChange("") },
                skin = skin,
                isTvOrCar = isTvOrCar,
                onFieldFocused = onFieldFocused
            )

            AnimatedVisibility(
                visible = selectedTab == 1,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                RoomCodeBoxes(
                    code = roomCodeInput,
                    length = iad1tya.echo.music.listentogether.RoomCodes.length(auraRooms),
                    onCodeChange = ::onRoomCodeChangeNormalized,
                    onClear = { ActionLog.tap(ActionId.LT_CODE_CLEAR); onRoomCodeChange("") },
                    skin = skin,
                    isTvOrCar = isTvOrCar,
                    bringIntoViewRequester = bringIntoViewRequester,
                    onFieldFocused = onFieldFocused
                )
            }

            Button(
                onClick = if (selectedTab == 0) onCreateRoom else onJoinRoom,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                enabled = if (selectedTab == 0) canAct else canAct && hasRoomCode,
                shape = AuraShapes.Pill,
                colors = ButtonDefaults.buttonColors(
                    containerColor = skin.accent,
                    contentColor = if (skin.darkGround) AuraPalette.OnAccent
                    else MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    stringResource(if (selectedTab == 0) R.string.create_room else R.string.join_room),
                    style = AuraType.RowTitle,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            if (!isConnected) {
                Text(
                    text = connectionNeededText(),
                    style = AuraType.RowSubtitle,
                    color = skin.inkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        return
    }

    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AuraShapes.Pill)
                    .background(
                        skin.fill
                    ),
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                Button(
                    onClick = { ActionLog.tap(ActionId.LT_TAB_CREATE); selectedTab = 0 },
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                    shape = AuraShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedTab == 0) {
                            skin.accent
                        } else Color.Transparent,
                        contentColor = if (selectedTab == 0) {
                            if (skin.darkGround) AuraPalette.OnAccent
                            else MaterialTheme.colorScheme.onPrimary
                        } else {
                            skin.inkMuted
                        }
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.add),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.create_room), fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { ActionLog.tap(ActionId.LT_TAB_JOIN); selectedTab = 1 },
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                    shape = AuraShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedTab == 1) {
                            if (skin.darkGround) AuraPalette.Blue
                            else MaterialTheme.colorScheme.tertiary
                        } else Color.Transparent,
                        contentColor = if (selectedTab == 1) {
                            if (skin.darkGround) AuraPalette.OnAccent
                            else MaterialTheme.colorScheme.onTertiary
                        } else {
                            skin.inkMuted
                        }
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.login),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.join_room), fontWeight = FontWeight.SemiBold)
                }
            }

            OutlinedTextField(
                value = usernameInput,
                onValueChange = ::onUsernameChangeCapped,
                label = { Text(stringResource(R.string.username)) },
                placeholder = { Text(stringResource(R.string.enter_username)) },
                leadingIcon = {
                    Icon(
                        painterResource(R.drawable.person),
                        null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (usernameInput.isNotBlank()) {
                        MaterialIconButton(onClick = { ActionLog.tap(ActionId.LT_NAME_CLEAR); onUsernameChange("") }, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
                            Icon(painterResource(R.drawable.close), null)
                        }
                    }
                },
                singleLine = true,
                shape = AuraShapes.Card,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = skin.accent,
                    unfocusedBorderColor = skin.line,
                    focusedContainerColor = skin.fill,
                    unfocusedContainerColor = skin.fill
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onFieldFocused() }
            )

            AnimatedVisibility(
                visible = selectedTab == 1,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                OutlinedTextField(
                    value = roomCodeInput,
                    onValueChange = ::onRoomCodeChangeNormalized,
                    label = { Text(stringResource(R.string.room_code)) },
                    placeholder = { Text(stringResource(R.string.enter_room_code)) },
                    leadingIcon = {
                        Icon(
                            painterResource(R.drawable.group),
                            null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    trailingIcon = {
                        if (roomCodeInput.isNotBlank()) {
                            MaterialIconButton(onClick = { ActionLog.tap(ActionId.LT_CODE_CLEAR); onRoomCodeChange("") }, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
                                Icon(painterResource(R.drawable.close), null)
                            }
                        }
                    },
                    singleLine = true,
                    shape = AuraShapes.Card,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = skin.accent,
                        unfocusedBorderColor = skin.line,
                        focusedContainerColor = skin.fill,
                        unfocusedContainerColor = skin.fill
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(bringIntoViewRequester)
                        .onFocusChanged { if (it.isFocused) onFieldFocused() }
                )
            }

            JoinErrorBanner(joinErrorMessage = joinErrorMessage)

            val hasUsername = usernameInput.trim().isNotBlank() || savedUsername.isNotBlank()
            val hasRoomCode = iad1tya.echo.music.listentogether.RoomCodes.isComplete(roomCodeInput, auraRooms)
            // SimpMusic gates both buttons on a live socket: sending create_room with no server is
            // a message that goes nowhere, and the room state never changes.
            val canAct = hasUsername && isConnected

            if (selectedTab == 0) {
                Button(
                    onClick = onCreateRoom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                    enabled = canAct,
                    shape = AuraShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = skin.accent,
                        contentColor = if (skin.darkGround) AuraPalette.OnAccent
                        else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.add),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.create_room), fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = onJoinRoom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                    enabled = canAct && hasRoomCode,
                    shape = AuraShapes.Pill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (skin.darkGround) AuraPalette.Blue
                        else MaterialTheme.colorScheme.tertiary,
                        contentColor = if (skin.darkGround) AuraPalette.OnAccent
                        else MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.login),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.join_room), fontWeight = FontWeight.SemiBold)
                }
            }

            if (!isConnected) {
                Text(
                    text = connectionNeededText(),
                    style = AuraType.RowSubtitle,
                    color = skin.inkMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun JoinErrorBanner(joinErrorMessage: String?) {
    AnimatedVisibility(
        visible = joinErrorMessage != null,
        enter = fadeIn() + slideInVertically(),
        exit = fadeOut() + shrinkVertically()
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AuraShapes.Card,
            color = MaterialTheme.colorScheme.errorContainer
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Icon(
                    painterResource(R.drawable.error),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = joinErrorMessage ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun connectionNeededText(): String = stringResource(R.string.listen_together_not_connected_hint)

@Composable
private fun SettingsLinkCard(onClick: () -> Unit) {
    iad1tya.echo.music.ui.component.Material3SettingsGroup(
        items = listOf(
            iad1tya.echo.music.ui.component.Material3SettingsItem(
                icon = painterResource(R.drawable.settings),
                title = { Text(stringResource(R.string.settings)) },
                description = { Text(stringResource(R.string.listen_together_settings_desc)) },
                onClick = onClick
            )
        )
    )
}

@Composable
private fun UserActionDialog(
    username: String,
    isBlocked: Boolean,
    onKick: () -> Unit,
    onBlockAndKick: () -> Unit,
    onTransferOwnership: () -> Unit,
    onDismiss: () -> Unit
) {
    // Row 897: one TV-remote gate read for this panel (free inside the screen's AuraTvFocusScope).
    val isTvOrCar = rememberAuraTvFocus()
    DefaultDialog(
        onDismiss = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.group),
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.manage_user),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = username,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        buttons = {
            TextButton(onClick = { ActionLog.tap(ActionId.LT_MEMBER_SHEET_CANCEL); onDismiss() }) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusable(isTvOrCar, RoundedCornerShape(12.dp), scaleFocused = 1f)
                    .clickable(onClick = onKick),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.kick_user),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = stringResource(R.string.kick_user_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Blocks by NAME, then kicks. The protocol has no ban and the server mints a new user
            // id per connection, so the id cannot be blocked on — the name is the only thing that
            // survives a reconnect, and it is changeable. A convenience, not a security control
            // (upstream documents the same limitation).
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusable(isTvOrCar, RoundedCornerShape(12.dp), scaleFocused = 1f)
                    .clickable(onClick = onBlockAndKick),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.permanently_kick_user),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.permanently_kick_user_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusable(isTvOrCar, RoundedCornerShape(12.dp), scaleFocused = 1f)
                    .clickable(onClick = onTransferOwnership),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.crown),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.transfer_ownership),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.transfer_ownership_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

// ── Row 1117: «B · Entrada y tarjeta grande» (phone, new design) ─────────────────────────────────────────────────────

private val WaitingAmber = Color(0xFFFF9F0A)
private val WaitingAmberInkOnDark = Color(0xFFFFD08A)
private val WaitingAmberInkOnLight = Color(0xFF7A4A00)
private val StepNumberPrefix = Regex("""^\s*\d+[.)]\s*""")
private val TicketStubWidth = 144.dp

@Composable
private fun onAccentInk(skin: AuraPanelSkin): Color =
    if (skin.darkGround) AuraPalette.OnAccent else MaterialTheme.colorScheme.onPrimary

@Composable
private fun SectionTitle(text: String, skin: AuraPanelSkin) {
    Text(
        text = text,
        style = AuraType.ContentSection,
        color = skin.ink,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun FieldLabel(text: String, skin: AuraPanelSkin, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = AuraType.RowSubtitle,
        fontWeight = FontWeight.Bold,
        color = skin.inkMuted,
        modifier = modifier.padding(start = 4.dp)
    )
}

@Composable
private fun ClearFieldButton(onClick: () -> Unit, skin: AuraPanelSkin, isTvOrCar: Boolean) {
    MaterialIconButton(onClick = onClick, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(skin.ink.copy(alpha = 0.22f))
        ) {
            Icon(painterResource(R.drawable.close), stringResource(R.string.clear), tint = skin.ink, modifier = Modifier.size(14.dp))
        }
    }
}

/** «Crear» / «Unirse» as two big cards; the chosen one wears the accent border. */
@Composable
private fun RoomChoiceCard(
    icon: Int,
    label: String,
    selected: Boolean,
    skin: AuraPanelSkin,
    isTvOrCar: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .tvFocusable(isTvOrCar, shape, scaleFocused = 1f)
            .clip(shape)
            .background(if (selected) skin.accent.copy(alpha = 0.12f) else skin.fill)
            .border(1.5.dp, if (selected) skin.accent else Color.Transparent, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .padding(14.dp)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = skin.ink,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = label,
            style = AuraType.ContentSection.copy(fontSize = 18.sp, lineHeight = 22.sp),
            color = skin.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UsernameField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    skin: AuraPanelSkin,
    isTvOrCar: Boolean,
    onFieldFocused: () -> Unit
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = AuraType.RowTitle.copy(color = skin.ink),
        cursorBrush = SolidColor(skin.accent),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFieldFocused() },
        decorationBox = { innerTextField ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FieldLabel(stringResource(R.string.username), skin)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = AuraSpacing.MinTouchTarget)
                        .clip(RoundedCornerShape(14.dp))
                        .background(skin.fill)
                        .padding(start = 14.dp, end = 2.dp)
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp)
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = stringResource(R.string.enter_username),
                                style = AuraType.RowTitle,
                                color = skin.inkFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                    if (value.isNotBlank()) {
                        ClearFieldButton(onClick = onClear, skin = skin, isTvOrCar = isTvOrCar)
                    } else {
                        Spacer(Modifier.width(12.dp))
                    }
                }
            }
        }
    )
}

/**
 * The room code typed into one box per character. Underneath it is ONE text field (paste, IME actions, backspace and
 * TalkBack work on the whole code); its own glyphs, cursor and handles are transparent and the boxes draw the code.
 * [length] is the rooms' code length (`RoomCodes.length`), never a fixed 6.
 */
@Composable
private fun RoomCodeBoxes(
    code: String,
    length: Int,
    onCodeChange: (String) -> Unit,
    onClear: () -> Unit,
    skin: AuraPanelSkin,
    isTvOrCar: Boolean,
    bringIntoViewRequester: BringIntoViewRequester,
    onFieldFocused: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val held = remember { mutableStateOf(TextFieldValue(code, TextRange(code.length))) }
    val value = if (held.value.text == code) held.value else TextFieldValue(code, TextRange(code.length))
    val hidden = remember { TextSelectionColors(handleColor = Color.Transparent, backgroundColor = Color.Transparent) }
    val boxShape = RoundedCornerShape(12.dp)
    CompositionLocalProvider(LocalTextSelectionColors provides hidden) {
        BasicTextField(
            value = value,
            onValueChange = { next: TextFieldValue ->
                // The caret always sits after the last box; a long-press selection is kept so the paste menu works.
                held.value = if (next.selection.collapsed) next.copy(selection = TextRange(next.text.length)) else next
                onCodeChange(next.text)
            },
            singleLine = true,
            textStyle = AuraType.RowTitle.copy(color = Color.Transparent),
            cursorBrush = SolidColor(Color.Transparent),
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(bringIntoViewRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFieldFocused()
                },
            decorationBox = { innerTextField ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FieldLabel(stringResource(R.string.room_code), skin, Modifier.weight(1f))
                        if (code.isNotBlank()) {
                            ClearFieldButton(onClick = onClear, skin = skin, isTvOrCar = isTvOrCar)
                        }
                    }
                    Box(Modifier.fillMaxWidth()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (length > 6) 5.dp else 7.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clearAndSetSemantics {}
                        ) {
                            val next = code.length.coerceAtMost(length - 1)
                            repeat(length) { index ->
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .clip(boxShape)
                                        .background(skin.fill)
                                        .border(1.5.dp, if (focused && index == next) skin.accent else Color.Transparent, boxShape)
                                ) {
                                    Text(
                                        text = code.getOrNull(index)?.toString().orEmpty(),
                                        style = AuraType.ContentSection.copy(fontSize = 24.sp, lineHeight = 28.sp),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = skin.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 24.sp)
                                    )
                                }
                            }
                        }
                        Box(Modifier.matchParentSize()) { innerTextField() }
                    }
                }
            }
        )
    }
}

/** The buffer barrier as the amber strip: who is being waited for, then why the music stopped. */
@Composable
private fun BufferBarrierStrip(names: List<String>, skin: AuraPanelSkin) {
    val ink = if (skin.darkGround) WaitingAmberInkOnDark else WaitingAmberInkOnLight
    val waiting = if (names.isEmpty()) stringResource(R.string.listen_together_waiting_everyone)
    else stringResource(R.string.listen_together_waiting_for, names.joinToString(", "))
    val resumes = stringResource(R.string.listen_together_buffer_resumes)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(WaitingAmber.copy(alpha = 0.16f))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.timer),
            contentDescription = null,
            tint = ink,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp)
        )
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(waiting) }
                append(" · ")
                append(resumes)
            },
            style = AuraType.RowSubtitle,
            color = ink
        )
    }
}

/**
 * The room as a concert ticket: the code, who controls the music and (host only) the two copy pills on the left; the
 * invite QR on the torn stub on the right, dark on white with its quiet zone. With large text the stub goes under it.
 */
@Composable
private fun RoomTicketCard(
    roomCode: String,
    isHost: Boolean,
    hostName: String,
    skin: AuraPanelSkin,
    context: Context
) {
    val isTvOrCar = rememberAuraTvFocus()
    val shape = RoundedCornerShape(20.dp)
    val stacked = LocalDensity.current.fontScale > 1.3f
    val tear = skin.ink.copy(alpha = 0.35f)
    // echomusic://listen?code=… is the scheme this app registers (AndroidManifest) and parses (MainActivity.handleDeepLink).
    val inviteLink = remember(roomCode) { "echomusic://listen?code=$roomCode" }
    val ticket = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(skin.fill)
        .background(Brush.linearGradient(listOf(skin.accent.copy(alpha = 0.40f), skin.accent.copy(alpha = 0.12f))))
    val main: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier = modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)
        ) {
            Text(
                text = stringResource(R.string.room_code),
                style = AuraType.RowSubtitle,
                fontWeight = FontWeight.Bold,
                color = skin.ink.copy(alpha = 0.75f)
            )
            Text(
                text = roomCode,
                style = AuraType.Technical.copy(fontSize = 36.sp, lineHeight = 42.sp),
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = skin.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 36.sp)
            )
            Text(
                text = if (isHost)
                    stringResource(R.string.listen_together_you_are_host)
                else
                    stringResource(R.string.listen_together_hosted_by, hostName),
                style = AuraType.RowSubtitle,
                fontWeight = FontWeight.Bold,
                color = skin.accent
            )
            if (isHost) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TicketPill(
                        icon = R.drawable.link,
                        label = stringResource(R.string.copy_link),
                        skin = skin,
                        isTvOrCar = isTvOrCar,
                        onClick = {
                            ActionLog.tap(ActionId.LT_COPY_LINK)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("Listen Together Link", inviteLink)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                        }
                    )
                    TicketPill(
                        icon = R.drawable.content_copy,
                        label = stringResource(R.string.copy_code),
                        skin = skin,
                        isTvOrCar = isTvOrCar,
                        onClick = {
                            ActionLog.tap(ActionId.LT_COPY_CODE)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("Room Code", roomCode)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }
    }
    val stub: @Composable () -> Unit = {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(16.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .padding(4.dp)
        ) {
            // Row 615: the same invite as a QR — the other device points its camera at it and the app opens already joining.
            iad1tya.echo.music.ui.component.QrImage(text = inviteLink, size = 104.dp)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        when {
            !isHost -> Box(ticket) { main(Modifier.fillMaxWidth()) }
            stacked -> Column(ticket, horizontalAlignment = Alignment.CenterHorizontally) {
                main(Modifier.fillMaxWidth())
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            drawLine(
                                color = tear,
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                            )
                        }
                ) { stub() }
            }
            else -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = ticket.drawBehind {
                    val x = if (layoutDirection == LayoutDirection.Ltr) size.width - TicketStubWidth.toPx() else TicketStubWidth.toPx()
                    drawLine(
                        color = tear,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                    )
                }
            ) {
                main(Modifier.weight(1f))
                Box(Modifier.width(TicketStubWidth), contentAlignment = Alignment.Center) { stub() }
            }
        }
        if (isHost) {
            Text(
                text = stringResource(R.string.qr_scan_hint),
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 6.dp)
            )
        }
    }
}

@Composable
private fun TicketPill(
    icon: Int,
    label: String,
    skin: AuraPanelSkin,
    isTvOrCar: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f)
            .clip(AuraShapes.Pill)
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = skin.ink,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = AuraType.RowSubtitle,
            fontWeight = FontWeight.Bold,
            color = skin.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** «N usuarios en la sala»: each member as a big round bubble with the initial, the name and the status dot and text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoomMemberBubbles(
    members: List<RoomMember>,
    isHost: Boolean,
    skin: AuraPanelSkin,
    currentUserId: String,
    onUserClick: (String) -> Unit
) {
    val isTvOrCar = rememberAuraTvFocus()
    val bubbleShape = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SectionTitle(stringResource(R.string.listen_together_users, members.size), skin)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            members.forEach { member ->
                val clickable = isHost && member.userId != currentUserId
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        // Grows with the font so «Desconectado» and «Eres el anfitrión» keep whole words.
                        .width(112.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f))
                        .then(
                            if (clickable) {
                                Modifier
                                    .tvFocusable(isTvOrCar, bubbleShape, scaleFocused = 1f)
                                    .clip(bubbleShape)
                                    .clickable { onUserClick(member.userId) }
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Box(Modifier.clearAndSetSemantics {}) {
                        AvatarBadge(
                            letter = member.username.take(1).uppercase(),
                            isHost = member.isHost,
                            isSelf = member.userId == currentUserId,
                            skin = skin,
                            size = 56.dp,
                            fontSize = 24.sp
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = member.username,
                        style = AuraType.RowTitle,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.ink,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        member.isBuffering -> WaitingAmber
                                        member.isConnected -> skin.accent
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                        )
                        Text(
                            text = when {
                                member.isBuffering -> stringResource(R.string.listen_together_user_buffering)
                                !member.isConnected -> stringResource(R.string.listen_together_user_disconnected)
                                else -> stringResource(R.string.listen_together_user_in_sync)
                            },
                            style = AuraType.RowSubtitle,
                            color = skin.inkMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (member.isHost) {
                        Text(
                            // A guest sees «Anfitrión» on the host's bubble; only the host reads «Eres el anfitrión».
                            text = stringResource(
                                if (member.userId == currentUserId) R.string.listen_together_you_are_host else R.string.host_label,
                            ),
                            style = AuraType.RowSubtitle.copy(fontSize = 11.sp, lineHeight = 13.sp),
                            fontWeight = FontWeight.ExtraBold,
                            color = skin.accent,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DecisionCards(title: String, skin: AuraPanelSkin, content: @Composable () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SectionTitle(title, skin)
        content()
    }
}

/** A join request or a suggestion as its own card, with ✓ (approve) and ✕ (reject). */
@Composable
private fun DecisionCard(
    title: String,
    subtitle: String,
    skin: AuraPanelSkin,
    isTvOrCar: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    leading: @Composable () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(skin.fill)
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.RowTitle,
                fontWeight = FontWeight.SemiBold,
                color = skin.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = AuraType.RowSubtitle,
                color = skin.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        MaterialIconButton(onClick = onApprove, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(skin.accent)
            ) {
                Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = stringResource(R.string.approve),
                    tint = onAccentInk(skin),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        MaterialIconButton(onClick = onReject, modifier = Modifier.tvFocusable(isTvOrCar, CircleShape)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(skin.ink.copy(alpha = 0.12f))
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.reject),
                    tint = skin.ink,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** «Cómo funciona» with the big step numbers; the step titles keep their strings, minus the «1. » the number now draws. */
@Composable
private fun HowItWorksSteps(skin: AuraPanelSkin) {
    val steps = listOf(
        stringResource(R.string.listen_together_how_step1_title) to stringResource(R.string.listen_together_how_step1_desc),
        stringResource(R.string.listen_together_how_step2_title) to stringResource(R.string.listen_together_how_step2_desc),
        stringResource(R.string.listen_together_how_step3_title) to stringResource(R.string.listen_together_how_step3_desc),
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SectionTitle(stringResource(R.string.listen_together_how_title), skin)
        steps.forEachIndexed { index, (title, description) ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "${index + 1}",
                    style = AuraType.ContentSection.copy(fontSize = 30.sp, lineHeight = 32.sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = skin.accent,
                    modifier = Modifier.widthIn(min = 24.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = remember(title) { title.replaceFirst(StepNumberPrefix, "") },
                        style = AuraType.RowTitle,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.ink
                    )
                    Text(
                        text = description,
                        style = AuraType.RowSubtitle,
                        color = skin.inkMuted
                    )
                }
            }
        }
    }
}

/** «Ajustes» · «Configurar servidor, nombre de usuario y más» as a card row with ›. */
@Composable
private fun SettingsRow(skin: AuraPanelSkin, onClick: () -> Unit) {
    val isTvOrCar = rememberAuraTvFocus()
    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(isTvOrCar, shape, scaleFocused = 1f)
            .clip(shape)
            .background(skin.fill)
            .clickable(onClick = onClick)
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.settings),
            contentDescription = null,
            tint = skin.ink,
            modifier = Modifier.size(20.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings),
                style = AuraType.RowTitle,
                fontWeight = FontWeight.SemiBold,
                color = skin.ink
            )
            Text(
                text = stringResource(R.string.listen_together_settings_desc),
                style = AuraType.RowSubtitle,
                color = skin.inkMuted
            )
        }
        Icon(
            painter = painterResource(R.drawable.navigate_next),
            contentDescription = null,
            tint = skin.inkMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}
