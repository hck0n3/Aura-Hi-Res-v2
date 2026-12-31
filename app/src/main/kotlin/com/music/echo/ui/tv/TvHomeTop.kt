package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraHomeHeroFaces
import iad1tya.echo.music.ui.newui.AuraHomeHeroPlan
import iad1tya.echo.music.ui.newui.AuraHomePlayShape
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraMusicRequestCard
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraWrappedHomeCard
import iad1tya.echo.music.ui.utils.AuraTvFocusScope

// The first page of the TV's Inicio (owner 2026-12-26, «2. Como en la PC»): the day's artist behind, «Tu sonido de hoy» with its ▶,
// the five places and «Destacados para ti», all of it in one screen.

/** One place under the title. */
@Stable
internal class TvPlace(
    val key: String,
    val title: String,
    val icon: ImageVector,
    val look: TvPosterLook,
    val busy: Boolean = false,
    val onClick: () -> Unit,
)

/** One card of «Destacados para ti»: a picture of its own ([tile]) or, with a [look], a colour with up to two [faces]. */
@Stable
internal class TvPick(
    val key: String,
    val title: String,
    val label: String?,
    val tile: TvTile? = null,
    val look: TvPosterLook? = null,
    val faces: List<String> = emptyList(),
    val active: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/** The first page. [onFocused] runs whenever the remote is on it: the backdrop goes back to the day's artist. */
@Composable
internal fun LazyItemScope.TvHomeTop(
    listState: LazyListState,
    itemKey: Any,
    navController: NavController,
    greeting: String,
    plan: AuraHomeHeroPlan?,
    onPlay: (() -> Unit)?,
    places: List<TvPlace>,
    picks: List<TvPick>,
    picksLoading: Boolean,
    memory: TvFocusMemory,
    onFocused: () -> Unit,
) {
    TvPage(
        state = listState,
        key = itemKey,
        modifier = Modifier.tvTop(memory).onFocusChanged { if (it.hasFocus) onFocused() }.focusGroup(),
        hero = {
            Box(Modifier.fillMaxSize().padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 8.dp)) {
                Column {
                    TvKicker(greeting)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        TvFitText(
                            text = stringResource(R.string.home_hero_title),
                            style = TvType.Page,
                            min = 24.sp,
                            lines = 2,
                            modifier = Modifier.width(TvHomeTitleWidth).height(TvHomeTitleHeight),
                        )
                        TvHomePlay(onPlay, Modifier.tvRemembers(memory, "home_play"))
                    }
                    if (plan != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            AuraHomeHeroFaces(plan.faces)
                            plan.leadName?.let {
                                TvFitText(
                                    text = stringResource(R.string.home_hero_lead, it),
                                    style = TvType.PlayerArtist,
                                    modifier = Modifier.widthIn(max = 380.dp),
                                )
                            }
                        }
                    }
                }
                // «Tu año en Aura» (December 1 – January 16, nothing otherwise): its rule and actions, whole on this first screen.
                Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp).tvRemembers(memory, "home_wrapped")) {
                    AuraTvFocusScope {
                        AuraWrappedHomeCard(
                            navController = navController,
                            modifier = Modifier.width(TvWrappedHomeWidth),
                            banner = { modifier, year, onStart, onDismiss -> TvWrappedHomeBanner(year, onStart, onDismiss, modifier) },
                        )
                    }
                }
            }
        },
        shelf = {
            // A plain Row: «Pedir música»'s card runs the request (its pause and its music coming in) and must not leave the
            // composition while the remote is at the other end of the row.
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = TvSpacing.Edge).focusGroup(),
            ) {
                AuraMusicRequestCard(modifier = Modifier.weight(1f).tvRemembers(memory, "home_request"), tv = true)
                places.forEach { TvPlacePill(it.title, it.icon, it.look, it.onClick, Modifier.weight(1f).tvRemembers(memory, it.key), it.busy) }
            }
            // Its room is kept while the feed loads; an account with nothing to show has no title over an empty row.
            if (picks.isEmpty() && !picksLoading) return@TvPage
            Text(
                text = stringResource(R.string.home_bc_top_picks),
                style = TvType.Shelf.copy(fontSize = 21.sp),
                color = TvColors.OnGround,
                modifier = Modifier.padding(start = TvSpacing.Edge, top = 12.dp),
            )
            Box(Modifier.fillMaxWidth().height(TvPickHeight + TvLargeRowInset * 2)) {
                val row = rememberLazyListState()
                val seen = remember { TvPicksSeen(picks.firstOrNull()?.key) }
                // Cards that arrive before the first one show at once, unless the remote is already in the row.
                LaunchedEffect(picks.firstOrNull()?.key) {
                    val first = picks.firstOrNull()?.key
                    if (first != seen.first && !seen.focused) row.scrollToItem(0)
                    seen.first = first
                }
                TvLargeRow(row, Modifier.tvMusic(memory.music).onFocusChanged { seen.focused = it.hasFocus }) {
                    items(picks, key = { it.key }) { TvPickCard(it, memory) }
                }
            }
        },
    )
}

/** What [TvHomeTop]'s row last started with, and whether the remote is in it. Plain fields: nothing is drawn from them. */
private class TvPicksSeen(var first: String?) {
    var focused = false
}

private val TvHomeTitleWidth: Dp = 300.dp
private val TvHomeTitleHeight: Dp = 116.dp
private val TvWrappedHomeWidth: Dp = 336.dp
private val TvHomePlaySize: Dp = 84.dp
internal val TvPickHeight: Dp = 170.dp

/** The big scalloped ▶ of the phone's hero; focused, a white ring of its own shape. Dimmed while there is nothing to play yet. */
@Composable
private fun TvHomePlay(onPlay: (() -> Unit)?, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val label = stringResource(R.string.play)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .tvFocusScale(focused, 1.06f)
            .size(TvHomePlaySize)
            .then(if (focused) Modifier.background(TvColors.FocusOutline, AuraHomePlayShape) else Modifier)
            .padding(4.dp)
            .alpha(if (onPlay != null) 1f else 0.5f)
            .clip(AuraHomePlayShape)
            .background(AuraPalette.Teal)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = label) { onPlay?.invoke() },
    ) {
        Icon(AuraIcons.Play, contentDescription = label, tint = AuraPalette.OnAccent, modifier = Modifier.size(36.dp))
    }
}

/** One of the places under Inicio's title: a pill in its own colours. [busy]: what it started is still being prepared. */
@Composable
internal fun TvPlacePill(
    title: String,
    icon: ImageVector,
    look: TvPosterLook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        modifier = modifier
            .tvFocusScale(focused, 1.04f)
            .height(42.dp)
            .clip(TvShapes.Pill)
            .background(Brush.linearGradient(listOf(look.from, look.to)))
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TvColors.OnGround)
        } else {
            Icon(icon, contentDescription = null, tint = TvColors.OnGround, modifier = Modifier.size(19.dp))
        }
        TvFitText(title, TvType.PlayerArtist.copy(fontSize = 16.sp), Modifier.weight(1f), min = 10.sp)
    }
}

/** A tall card of «Destacados para ti», with its small line and its name inside. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvPickCard(pick: TvPick, memory: TvFocusMemory) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TvPosterShape
    Box(
        modifier = Modifier
            .size(TvLargeCardWidth, TvPickHeight)
            .tvFocusScale(focused, 1.04f)
            .tvRemembers(memory, pick.key)
            .clip(shape)
            .background(TvColors.GroundRaised)
            .then(if (focused || pick.active) Modifier.border(3.dp, if (focused) TvColors.FocusOutline else AuraPalette.Teal, shape) else Modifier)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onLongClick = pick.onLongClick,
                onClick = pick.onClick,
            ),
    ) {
        TvPickFace(pick)
        Column(Modifier.align(Alignment.BottomStart).padding(start = 11.dp, end = 9.dp, bottom = 11.dp)) {
            if (!pick.label.isNullOrBlank()) TvFitText(pick.label, TvType.CardSubtitle.copy(fontSize = 12.sp), color = TvColors.OnGround.copy(alpha = 0.85f), lines = 2)
            TvFitText(pick.title, TvType.CardTitle, lines = 3, min = 10.sp, modifier = Modifier.padding(top = 1.dp))
        }
    }
}

@Composable
private fun BoxScope.TvPickFace(pick: TvPick) {
    val look = pick.look
    if (look != null) {
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(look.from, look.to))))
        pick.faces.getOrNull(1)?.let { TvFace(it, 40.dp, Modifier.offset(x = 80.dp, y = 48.dp)) }
        pick.faces.firstOrNull()?.let { TvFace(it, 70.dp, Modifier.offset(x = 10.dp, y = 10.dp)) }
        return
    }
    val tile = pick.tile ?: return
    AuraCover(
        thumbnailUrl = tile.artworkUrl,
        size = TvPickHeight,
        seed = tile.key,
        shape = RoundedCornerShape(0.dp),
        decodeTo = TV_LARGE_CARD_DECODE_PX,
        generated = tile.generated,
        listArt = tile.listArt,
        song = tile.song,
        modifier = Modifier.align(Alignment.Center).requiredSize(TvPickHeight),
    )
    Box(
        Modifier
            .matchParentSize()
            .background(Brush.verticalGradient(*tvEasedStops(0.3f, 0.92f, TvGroundClear, TvColors.Ground.copy(alpha = 0.92f)).toTypedArray())),
    )
}

@Composable
private fun TvFace(url: String, size: Dp, modifier: Modifier) {
    AuraCover(thumbnailUrl = url, size = size, seed = url, shape = CircleShape, decodeTo = 288, modifier = modifier)
}
