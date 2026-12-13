/*
 * Row 1032 (owner 2026-12-09, beta6 «Aura = BitChord»: «adapta el diseño de Aura a este de BitChord: todo el inicio y sus otras
 * pantallas»; addendum «los mismos tamaños que tiene BitChord … también los estilos»): BitChord's Library and Explore page parts,
 * for Biblioteca and Novedades in the new design.
 * Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0): sharedUi/.../screens/LibraryScreen.kt (the big heading,
 * `LibraryLinkList`, LINK_ICON_SIZE / LINK_ICON_GAP), sharedUi/.../screens/HomeScreen.kt (`SectionHeader`, the 26 dp foot of
 * `Shelf`), sharedUi/.../screens/ExploreScreen.kt (the heading's 8 / 14 dp) and sharedUi/.../components/Common.kt
 * (`LIBRARY_GRID_SPACING`, `libraryGrid`).
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberLeanMode

/** Under each shelf's row, before the next heading (HomeScreen.kt `Shelf`, LibraryScreen.kt `LibraryGridShelf`). */
internal val AURA_BC_SHELF_FOOT = 26.dp

/** Between the cards of a library grid, across (Common.kt LIBRARY_GRID_SPACING). */
internal val AURA_BC_GRID_SPACING = 12.dp

/** Between the rows of a library grid (LibraryScreen.kt `LibraryGridPage`'s verticalArrangement). */
internal val AURA_BC_GRID_ROW_GAP = 20.dp

/** The narrowest a grid card gets before a column gives way, and the column bounds (Common.kt `libraryGrid`). */
private val AURA_BC_GRID_MIN_CARD = 140.dp
private const val AURA_BC_GRID_MIN_COLUMNS = 2
private const val AURA_BC_GRID_MAX_COLUMNS = 5

/** A folder row's glyph and the gap after it (LibraryScreen.kt LINK_ICON_SIZE / LINK_ICON_GAP). */
private val AURA_BC_LINK_ICON = 24.dp
private val AURA_BC_LINK_GAP = 16.dp

/**
 * BitChord's `libraryGrid`: how many cards sit across [available] dp of row (the pane less both gutters) and how wide each is —
 * as many 140 dp cards as fit with 12 dp between them, never fewer than 2 nor more than 5. Pure.
 * Row 1145: [wideColumns] (the wide sizing rule's columns of covers, null on a phone) replaces that count on a wide pane; the
 * cards still fill the row exactly.
 */
internal fun auraBitChordLibraryGrid(available: Dp, wideColumns: Int? = null): Pair<Int, Dp> {
    val raw = ((available + AURA_BC_GRID_SPACING) / (AURA_BC_GRID_MIN_CARD + AURA_BC_GRID_SPACING)).toInt()
    val columns = wideColumns ?: raw.coerceIn(AURA_BC_GRID_MIN_COLUMNS, AURA_BC_GRID_MAX_COLUMNS)
    return columns to (available - AURA_BC_GRID_SPACING * (columns - 1)) / columns
}

/** [base] with its top replaced by [top]: a list that starts under the frosted bar instead of under the status bar. */
@Composable
internal fun auraBitChordContentPadding(base: PaddingValues, top: Dp): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = base.calculateStartPadding(direction),
        top = top,
        end = base.calculateEndPadding(direction),
        bottom = base.calculateBottomPadding(),
    )
}

/**
 * A tab's big heading (LibraryScreen.kt / ExploreScreen.kt): displayLarge at the page gutter, 8 dp above it and [bottom] under it
 * (8 on Library, 14 on Explore). Shrinks to fit like [AuraScreenHeader]'s title rather than cutting it.
 */
@Composable
internal fun AuraBitChordPageTitle(
    title: String,
    modifier: Modifier = Modifier,
    bottom: Dp = 8.dp,
) {
    Text(
        text = AnnotatedString(title),
        style = AuraType.ScreenTitle,
        color = AuraPalette.OnGround,
        maxLines = 1,
        overflow = AuraDefaultOverflow,
        autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,
        modifier = modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp, bottom = bottom),
    )
}

/**
 * A shelf heading (HomeScreen.kt `SectionHeader`): titleMedium over an optional bodyMedium line, 16 dp in and 10 dp above and
 * below, and the text action («Ver todo», «Editar»…) at its end in the accent colour.
 */
@Composable
internal fun AuraBitChordShelfHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: String? = null,
    actionDescription: String? = action,
    onAction: (() -> Unit)? = null,
    /** Row 1130 (Novedades «A · Portada y negro»): Inicio B's 21 sp section title instead of titleMedium. */
    titleStyle: TextStyle? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(horizontal = AURA_BITCHORD_GUTTER)
            .fillMaxWidth(),
    ) {
        // BitChord's 10 dp above and below the heading; the action's 48 dp touch box (review) sits beside it, centred.
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                text = title,
                style = titleStyle ?: AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        if (action != null && onAction != null) {
            Text(
                text = action,
                style = MaterialTheme.typography.titleSmall,
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    // Row 1032 (review): a 48 dp tall target, as the pills it replaces had; the text stays where BitChord draws it.
                    .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                    .clip(AuraShapes.Highlight)
                    .clickable(role = Role.Button, onClickLabel = actionDescription, onClick = onAction)
                    .padding(start = 12.dp)
                    .wrapContentHeight(Alignment.CenterVertically),
            )
        }
    }
}

/**
 * The Library's folders as BitChord draws them (LibraryScreen.kt `LibraryLinkList`): a plain list — glyph, name, chevron, a
 * hairline between rows from the name onwards — instead of tiles. Every shortcut keeps its own action.
 */
@Composable
internal fun AuraBitChordLinkList(
    links: List<AuraLibraryShortcut>,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(top = 4.dp, bottom = 22.dp)) {
        links.forEachIndexed { index, link ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .auraClickableInternal(onClick = link.onClick, contentDescription = link.label)
                    .padding(horizontal = AURA_BITCHORD_GUTTER),
            ) {
                AuraIconGlyph(icon = link.icon, contentDescription = null, size = AURA_BC_LINK_ICON, tint = AuraPalette.Teal)
                Spacer(Modifier.width(AURA_BC_LINK_GAP))
                Text(
                    text = link.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = AuraPalette.OnGround,
                    // Row 567: a long name («Canciones que me gustan» at a large font) takes a second line, never cut.
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.weight(1f),
                )
                AuraIconGlyph(
                    icon = AuraIcons.ChevronRight,
                    contentDescription = null,
                    size = 20.dp,
                    tint = AuraPalette.OnGroundMuted.copy(alpha = 0.6f),
                )
            }
            if (index < links.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER + AURA_BC_LINK_ICON + AURA_BC_LINK_GAP),
                    thickness = 0.5.dp,
                    color = AuraPalette.SurfaceLine,
                )
            }
        }
    }
}

/** True when the shell offers its global actions ([LocalAuraTopActions]); false: no actions pill at all. */
@Composable
internal fun auraHasTopActions(): Boolean = LocalAuraTopActions.current != null

/**
 * The global actions inside BitChord's actions pill ([AuraFrostedTopBar]'s `actions`). The collapsed header's rule (owner
 * 2026-10-17: «el avatar siempre se mire y los demás botones de arriba quedan ocultos»): the account and one toggle at rest, the
 * other buttons (Reconocer, Escuchar juntos, Historial, Sin conexión) appear in the same pill, after the account and toggle
 * (row 1135: the pill sits at the leading side), when it is open. The same shared choice as [AuraScreenHeader] ([AuraHeaderActions]).
 *
 * Row 1032 (review): [barWidth] is the bar's width. Open, the extra buttons scroll sideways inside what is left of it — clear of
 * «Atrás» when [withBack] — so the pill never runs over the back circle or past the screen's edge; account and toggle stay put.
 */
@Composable
internal fun AuraBitChordTopActions(barWidth: Dp? = null, withBack: Boolean = false) {
    val expanded = AuraHeaderActions.expanded
    val lean = rememberLeanMode()
    val turn by animateFloatAsState(
        // Row 1135: the pill sits at the leading side, so it opens to the right: the chevron points right while closed.
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (lean) snap() else tween(180),
        label = "aura_bc_top_actions_chevron",
    )
    CompositionLocalProvider(LocalAuraTopActionsPart provides AuraTopActionsPart.AccountOnly) { AuraTopActions() }
    AuraIconButton(
        icon = AuraIcons.ChevronRight,
        contentDescription = stringResource(if (expanded) R.string.header_actions_hide else R.string.header_actions_show),
        onClick = { ActionLog.tap(ActionId.HDR_HEADER_TOGGLE); AuraHeaderActions.expanded = !AuraHeaderActions.expanded },
        modifier = Modifier.graphicsLayer { rotationZ = turn },
    )
    if (expanded) {
        val extras: @Composable () -> Unit = {
            CompositionLocalProvider(LocalAuraTopActionsPart provides AuraTopActionsPart.WithoutAccount) { AuraTopActions() }
        }
        if (barWidth == null) {
            extras()
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(AURA_BC_PILL_SPACING),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = auraBitChordTopActionsScrollWidth(barWidth, withBack))
                    .horizontalScroll(rememberScrollState()),
            ) { extras() }
        }
    }
}

/** The bar's geometry (AuraFrostedTopBar.kt): controls' outer edge 14 dp in, 48 dp touch boxes 6 dp apart, 8 dp after «Atrás». */
private val AURA_BC_PILL_EDGE = 14.dp
private val AURA_BC_PILL_SPACING = 6.dp
private val AURA_BC_BACK_BOX = 48.dp
private val AURA_BC_BACK_GAP = 8.dp

/**
 * How wide the open pill's sideways-scrolling buttons may get on a [barWidth] bar: the bar less its two edges, «Atrás» and its gap
 * when [withBack], and the account and toggle (two 48 dp boxes and their gaps). Never below one button. Pure.
 */
internal fun auraBitChordTopActionsScrollWidth(barWidth: Dp, withBack: Boolean): Dp {
    val start = if (withBack) AURA_BC_PILL_EDGE + AURA_BC_BACK_BOX + AURA_BC_BACK_GAP else AURA_BC_PILL_EDGE
    val fixed = (AuraSpacing.MinTouchTarget + AURA_BC_PILL_SPACING) * 2
    return (barWidth - start - AURA_BC_PILL_EDGE - fixed).coerceAtLeast(AuraSpacing.MinTouchTarget)
}

/**
 * The bar's title while the toggle above is closed; null while it is open, so the wider pill never runs over a centred title.
 */
internal fun auraBitChordBarTitle(title: String): String? = if (AuraHeaderActions.expanded) null else title
