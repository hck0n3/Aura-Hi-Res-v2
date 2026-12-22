package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.AuraNotice
import iad1tya.echo.music.utils.AuraNotices
import iad1tya.echo.music.utils.TemporaryNotices
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Row 2031 (owner 2026-12-22, option «A · En tu foto»): Aura's own notices. A gold dot on the account photo while there is one
// not looked at, a glass capsule that comes down for a few seconds when one arrives, and the list on top of the account menu.

private val AuraNoticeGold = Color(0xFFFFD978)

/** The capsule's time on screen; the system's accessibility timeout can make it longer. */
internal const val AURA_NOTICE_CAPSULE_MS = 5_000L

/** True while a notice has not been looked at: the photo's dot. */
@Composable
internal fun rememberAuraNoticeUnseen(): Boolean {
    val items by AuraNotices.items.collectAsState()
    return items.any { !it.seen }
}

@Composable
internal fun AuraNoticeDot(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(AuraPalette.Ground)
            .padding(1.5.dp)
            .clip(CircleShape)
            .background(AuraNoticeGold),
    )
}

@Composable
private fun AuraNoticeCover(notice: AuraNotice, ink: Color) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(44.dp).clip(shape).background(ink.copy(alpha = 0.10f)),
    ) {
        Icon(
            painter = painterResource(
                when (notice.kind) {
                    AuraNotice.Kind.RELEASE -> R.drawable.new_release
                    AuraNotice.Kind.SAVED -> R.drawable.library_music
                    AuraNotice.Kind.WEEK -> R.drawable.stats
                    AuraNotice.Kind.UPDATE -> R.drawable.update
                    AuraNotice.Kind.IMPORT -> R.drawable.download
                },
            ),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(20.dp),
        )
        if (notice.image != null) {
            AsyncImage(
                model = notice.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun AuraNoticeTexts(notice: AuraNotice, ink: Color, muted: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = notice.title,
            style = AuraType.RowTitle.copy(fontWeight = FontWeight.SemiBold),
            color = ink,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
        )
        if (notice.body.isNotBlank()) {
            Text(text = notice.body, style = AuraType.RowSubtitle, color = muted, maxLines = 2, overflow = AuraDefaultOverflow)
        }
    }
}

/**
 * The newest notice nobody was told of, [AURA_NOTICE_CAPSULE_MS] over the page and gone. [shown] is the caller's: it waits while
 * the player is open or another window owns the screen. One capsule for all that arrived together; the rest are in the menu.
 */
@Composable
fun AuraNoticeCapsuleHost(shown: Boolean, onOpen: (AuraNotice) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val accessibility = LocalAccessibilityManager.current
    val items by AuraNotices.items.collectAsState()
    val next = items.firstOrNull { !it.announced }
    var current by remember { mutableStateOf<AuraNotice?>(null) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(next?.id, next?.at, shown) {
        if (next == null || !shown) return@LaunchedEffect
        delay(700)
        current = next
        visible = true
        withContext(Dispatchers.IO) { AuraNotices.markAnnounced(context) }
    }
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        delay(
            accessibility?.calculateRecommendedTimeoutMillis(
                AURA_NOTICE_CAPSULE_MS,
                containsIcons = true,
                containsText = true,
                containsControls = true,
            ) ?: AURA_NOTICE_CAPSULE_MS,
        )
        visible = false
    }
    // Hidden before its time (the menu or the player opened): it is told, it does not come back.
    LaunchedEffect(shown) {
        if (!shown) visible = false
    }
    // They leave on their own with the app open too: one wait until the oldest expires, not a poll.
    LaunchedEffect(items) {
        val oldest = items.minOfOrNull { it.at } ?: return@LaunchedEffect
        delay((oldest + TemporaryNotices.LIFETIME_MS - System.currentTimeMillis()).coerceAtLeast(0L) + 1_000L)
        withContext(Dispatchers.IO) { AuraNotices.refresh(context) }
    }

    AnimatedVisibility(
        visible = visible && shown && items.any { it.id == current?.id },
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier,
    ) {
        val notice = current ?: return@AnimatedVisibility
        val skin = rememberAuraPanelSkin()
        val hazeState = LocalOverlayHazeState.current
        val shape = RoundedCornerShape(30.dp)
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                // Under the row of the photo and the chips.
                .padding(start = 16.dp, end = 16.dp, top = 60.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = AuraDialogMaxWidthDp.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .then(
                        if (skin.darkGround) {
                            Modifier.background(AuraPalette.FloatingWindowPlate).floatingWindowGlass(hazeState)
                        } else {
                            Modifier.background(auraFloatingContainerColor())
                        },
                    )
                    .border(if (skin.darkGround) AuraMenuBorder else androidx.compose.foundation.BorderStroke(1.dp, skin.line), shape)
                    .clickable(role = Role.Button) {
                        ActionLog.tap(ActionId.MAIN_NOTICE_CAPSULE)
                        visible = false
                        onOpen(notice)
                    }
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .padding(start = 8.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
            ) {
                AuraNoticeCover(notice, skin.ink)
                Spacer(Modifier.width(12.dp))
                AuraNoticeTexts(notice, skin.ink, skin.inkMuted, Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.notices_view),
                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = skin.ink,
                    maxLines = 1, overflow = AuraDefaultOverflow,
                )
            }
        }
    }
}

/** The notices on top of the account menu; draws nothing when there is none. Opening the menu turns the dot off. */
@Composable
internal fun AuraNoticesSection(onOpen: (AuraNotice) -> Unit, ink: Color, muted: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val items by AuraNotices.items.collectAsState()
    if (items.isEmpty()) return
    LaunchedEffect(items) {
        if (items.any { !it.seen }) withContext(Dispatchers.IO) { AuraNotices.markSeen(context) }
    }
    val today = LocalDate.now()
    val removeLabel = stringResource(R.string.notices_remove)
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.notices_title),
                style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                color = ink,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .clip(AuraShapes.Pill)
                    .clickable(role = Role.Button) {
                        ActionLog.tap(ActionId.SETDLG_NOTICES_CLEAR)
                        AuraNotices.clear(context)
                    }
                    .padding(horizontal = 12.dp),
            ) {
                Text(text = stringResource(R.string.notices_clear_all), style = AuraType.RowSubtitle, color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
            }
        }
        items.forEachIndexed { index, notice ->
            key(notice.id) {
                val swipe = rememberSwipeToDismissBoxState(positionalThreshold = { it * 0.4f })
                LaunchedEffect(swipe.currentValue) {
                    if (swipe.currentValue != SwipeToDismissBoxValue.Settled) {
                        ActionLog.tap(ActionId.SETDLG_NOTICE_REMOVE)
                        AuraNotices.remove(context, notice.id)
                    }
                }
                SwipeToDismissBox(state = swipe, backgroundContent = {}) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .auraGlassSegment(first = index == 0, last = index == items.lastIndex)
                            .clip(auraSettingsSegmentShape(index == 0, index == items.lastIndex))
                            .clickable(role = Role.Button) {
                                ActionLog.tap(ActionId.SETDLG_NOTICE_OPEN)
                                onOpen(notice)
                            }
                            .semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction(removeLabel) {
                                        AuraNotices.remove(context, notice.id)
                                        true
                                    },
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        AuraNoticeCover(notice, ink)
                        Spacer(Modifier.width(12.dp))
                        AuraNoticeTexts(notice, ink, muted, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        val day = Instant.ofEpochMilli(notice.at).atZone(ZoneId.systemDefault()).toLocalDate()
                        Text(
                            text = stringResource(if (day == today) R.string.today else R.string.yesterday),
                            style = AuraType.RowSubtitle,
                            color = muted,
                            maxLines = 1, overflow = AuraDefaultOverflow,
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.notices_footer),
            style = AuraType.RowSubtitle,
            color = muted,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
    }
}
