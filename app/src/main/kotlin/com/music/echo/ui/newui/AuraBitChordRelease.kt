package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.movableContentWithReceiverOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.music.innertube.models.YTItem
import dev.chrisbanes.haze.HazeState
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.FormatEntity
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/*
 * Owner 2026-12-09 (registry row 1030): the album, EP, single and playlist pages of the new design are BitChord's release
 * page — the framed sleeve, the centred title / credit / meta, the Shuffle · Play · Save row (or Play · Shuffle on a list
 * that lives on this device), the «Acerca de» block, the track rows with their hairlines, the shelves, and the floating top
 * bar over a top blur. Only inside [LocalAuraBitChordRelease] = true, which the pages provide when `auraBitChordChrome()`
 * holds (the new design on phone, tablet or foldable, outside the player and Buscar): the previous design, the TV and the car never reach
 * this file, and every Aura function of those pages stays (moved into this layout, never dropped).
 *
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0), app/src/main/java/com/music/bitchord/ui/screens/DetailScreen.kt
 * (ReleaseHeader, ActionPill, CircleIconButton, DetailSearchField, AboutSection, SongRowContent) and MainActivity.kt (the
 * top bar over a detail page).
 */

/** The top bar's «close search» (BitChord swaps the glass for it while the field is open). */
internal val AuraReleaseCloseIcon: ImageVector get() = Icons.Rounded.Close

/** True inside an album / EP / single / playlist page drawn as BitChord's release page (row 1030). */
internal val LocalAuraBitChordRelease = staticCompositionLocalOf { false }

/** The header's side margins (`HEADER_GUTTER`). */
private val ReleaseHeaderGutter = 24.dp

/** The sleeve: 76 % of the page's width, never taller than half the window (`SLEEVE_FRACTION`, `SLEEVE_MAX_HEIGHT`). */
private const val SLEEVE_FRACTION = 0.76f
private const val SLEEVE_MAX_HEIGHT = 0.5f
private val SleeveShape = RoundedCornerShape(12.dp)
private val SleeveShadow = 18.dp

/**
 * Row 1134: the wide release page (Apple Music's album page at 1194 dp, the owner's approved mock): a sleeve of fixed size
 * with the information beside it.
 */
private val ReleaseWideSleeve = 270.dp
private val ReleaseWideGap = 28.dp

/** Row 1134 review: below ~710 dp the sleeve shrinks to this share of the row, so the buttons beside it keep their labels. */
private const val RELEASE_WIDE_SLEEVE_SHARE = 0.38f

/**
 * Row 1134: a release header [paneWidth] wide draws its wide form — from [AURA_MEDIUM_MIN_WIDTH_DP] of its own width
 * (an open foldable, a tablet, the split player's left pane when it is that wide), never on a phone on its side, which
 * keeps the phone page.
 */
@Composable
internal fun auraReleaseWide(paneWidth: Dp): Boolean =
    paneWidth >= AURA_MEDIUM_MIN_WIDTH_DP.dp && !auraWindowInfo().isCompactHeight

/** The action row (`RELEASE_SIDE_BUTTON`, `RELEASE_ACTION_GAP`, `RELEASE_ACTIONS_MAX_WIDTH`). */
internal val AuraReleaseButtonSize = 50.dp
private val ReleaseActionGap = 14.dp
private val ReleaseActionsMaxWidth = 420.dp
private const val DISABLED_ACTION_ALPHA = 0.38f

/** The row grid (`PAGE_GUTTER`, `TRACK_NUMBER_WIDTH`, the 52 dp art, `ROW_DIVIDER_INSET`). */
internal val AuraReleaseRowGutter = 16.dp
private val TrackNumberWidth = 24.dp
private val RowArt = 52.dp
private val RowArtShape = RoundedCornerShape(8.dp)
internal val AuraReleaseNumberDividerInset = TrackNumberWidth + 16.dp
internal val AuraReleaseArtDividerInset = 68.dp
internal val AuraReleaseRowMinHeight = RowArt + 8.dp

/** «Acerca de» sits 22 dp in (`ABOUT_GUTTER` = page gutter + 6). */
internal val AuraReleaseAboutGutter = 22.dp

/**
 * The shelves' cards: 150 dp covers, 248 dp videos (`SHELF_CARD_WIDTH`, `VIDEO_CARD_WIDTH`), the new Inicio's sizes.
 * Row 1133: on a wide pane of the new design, the sizing rule's (AuraWideSizing.kt).
 */
@Composable
internal fun auraReleaseShelfCardScale(item: YTItem): Float = auraNewHomeCardScale(item, 1f, auraWideSizingPaneDp())

/** Material's minimum touch target, kept under BitChord's smaller controls (row 1030 review). */
private val ReleaseTouchTarget = 48.dp

/**
 * Row 1030 review: a [ReleaseTouchTarget]-tall touch area that keeps BitChord's look and spacing. What follows is measured
 * at least 48 dp tall but the layout reports its natural height, so the extra hangs evenly over the neighbours (Compose
 * still hit-tests a child past its parent's bounds while nothing clips it). Put `wrapContentHeight()` after the clickable
 * so the content stays centred in the taller area.
 */
internal fun Modifier.auraReleaseTouchHeight(): Modifier = layout { measurable, constraints ->
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
    val natural = measurable.minIntrinsicHeight(width).coerceIn(constraints.minHeight, constraints.maxHeight)
    val target = maxOf(natural, ReleaseTouchTarget.roundToPx()).coerceAtMost(constraints.maxHeight)
    val placeable = measurable.measure(constraints.copy(minHeight = target, maxHeight = target))
    layout(placeable.width, natural) { placeable.place(0, (natural - placeable.height) / 2) }
}

/** Row 1030 review: a [visual]-sized control (laid out and drawn at that size) with a 48 × 48 dp touch area around it. */
private fun Modifier.auraReleaseTouchSquare(visual: Dp): Modifier = layout { measurable, _ ->
    val target = ReleaseTouchTarget.roundToPx()
    val side = visual.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(target, target))
    layout(side, side) { placeable.place((side - target) / 2, (side - target) / 2) }
}

/** The header's top: BitChord's `topBarContentPadding` (status bar + 52 + 12) less what the list already pads at its top. */
@Composable
internal fun auraReleaseHeaderTop(listTop: Dp = 0.dp): Dp = (auraTopBarContentPadding() - listTop).coerceAtLeast(0.dp)

/**
 * BitChord's `ReleaseHeader`: the framed sleeve ([sleeve] draws inside a 12 dp frame with an 18 dp shadow and a 1 dp edge),
 * the title, the credit (tappable when [onCredit] is set; [credit] may carry its own links), the meta line, [extras] (what
 * Aura adds under the meta: Apple's date and ℗, the audio label, «E», the download state), the action row, then [below].
 *
 * Row 1134 (owner 2026-12-13, «cuando abro un álbum con el cel desplegado no me gusta como sale»): on a wide pane
 * ([auraReleaseWide]: ≥ [AURA_MEDIUM_MIN_WIDTH_DP] of its own width and not a phone on its side) it is Apple Music's album
 * page — the sleeve fixed at [ReleaseWideSleeve] on the left, the same lines, [about] and actions start-aligned on its right;
 * the caller's list continues full width below. Narrow (the phone, the split player's left pane under 560 dp) is unchanged,
 * with [about] right under the header as the pages drew it before.
 *
 * Row 1147: the sleeve and [about] are each ONE movable piece of content that the wide and narrow arrangements place, so
 * crossing the threshold (opening or closing the split player on a Fold) moves them instead of composing them anew: the
 * animated cover keeps playing and «Mostrar más» stays as it was.
 */
@Composable
internal fun AuraBitChordReleaseHeader(
    title: String,
    credit: AnnotatedString?,
    meta: String,
    topPadding: Dp,
    sleeve: @Composable BoxScope.(side: Dp) -> Unit,
    actions: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    sleeveModifier: Modifier = Modifier,
    onCredit: (() -> Unit)? = null,
    /**
     * Row 1030 review: a credit with one link per artist wraps instead of ending in «…», which hid the later names and
     * their links (the previous design's line wrapped too). A single name keeps BitChord's one line.
     */
    creditWraps: Boolean = false,
    extras: (@Composable ColumnScope.() -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
    /** Row 1134: the page's «Acerca de» — beside the sleeve on a wide pane (`wide` = true), under the header otherwise. */
    about: (@Composable ColumnScope.(wide: Boolean) -> Unit)? = null,
) {
    val currentSleeve by rememberUpdatedState(sleeve)
    val currentSleeveModifier by rememberUpdatedState(sleeveModifier)
    val currentAbout by rememberUpdatedState(about)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = auraReleaseWide(maxWidth)
        val wideSleeve = min(ReleaseWideSleeve, (maxWidth - ReleaseHeaderGutter * 2) * RELEASE_WIDE_SLEEVE_SHARE)
        val textAlign = if (wide) TextAlign.Start else TextAlign.Center
        val textGutter = if (wide) 0.dp else ReleaseHeaderGutter
        val sleeveBox = remember {
            movableContentOf { side: Dp ->
                Box(
                    modifier = currentSleeveModifier
                        .size(side)
                        .shadow(SleeveShadow, SleeveShape)
                        .clip(SleeveShape)
                        .background(AuraPalette.GroundRaised),
                ) {
                    currentSleeve.invoke(this, side)
                    // BitChord's 1 dp white rim, drawn AFTER the cover: a `.border` on this box would sit under the opaque
                    // cover child and never show (registry 385's lesson).
                    Box(Modifier.matchParentSize().border(1.dp, Color.White.copy(alpha = 0.15f), SleeveShape))
                }
            }
        }
        val aboutBlock = remember {
            movableContentWithReceiverOf<ColumnScope, Boolean> { aboutWide -> currentAbout?.invoke(this, aboutWide) }
        }
        val info: @Composable ColumnScope.() -> Unit = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = AuraPalette.OnGround,
                textAlign = textAlign,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.padding(horizontal = textGutter),
            )
            if (credit != null && credit.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = credit,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, fontSize = 19.sp),
                    color = AuraPalette.OnGroundMuted,
                    textAlign = textAlign,
                    maxLines = if (creditWraps) Int.MAX_VALUE else 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier
                        .padding(horizontal = textGutter)
                        .then(
                            if (onCredit == null) Modifier else {
                                Modifier
                                    .auraReleaseTouchHeight()
                                    .clip(RoundedCornerShape(6.dp))
                                    .auraClickableInternal(onClick = onCredit, contentDescription = credit.text)
                                    .wrapContentHeight()
                            },
                        ),
                )
            }
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = AuraPalette.OnGroundMuted,
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(horizontal = textGutter),
                )
            }
            extras?.invoke(this)
            if (wide && about != null) {
                Spacer(Modifier.height(10.dp))
                aboutBlock(this, true)
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .widthIn(max = ReleaseActionsMaxWidth)
                    .fillMaxWidth()
                    .padding(horizontal = textGutter),
                horizontalArrangement = Arrangement.spacedBy(ReleaseActionGap),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
            below?.invoke(this)
        }
        if (wide) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = ReleaseHeaderGutter, end = ReleaseHeaderGutter, top = topPadding, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(ReleaseWideGap),
                verticalAlignment = Alignment.Top,
            ) {
                sleeveBox(wideSleeve)
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f),
                    content = info,
                )
            }
        } else {
            val windowHeight = auraWindowInfo().heightDp.dp
            val side = min(maxWidth * SLEEVE_FRACTION, windowHeight * SLEEVE_MAX_HEIGHT)
            Column(Modifier.fillMaxWidth()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = topPadding, bottom = 18.dp),
                ) {
                    sleeveBox(side)
                    Spacer(Modifier.height(20.dp))
                    info()
                }
                if (about != null) aboutBlock(this, false)
            }
        }
    }
}

/** Row 1080: what a list's own cover decodes to inside the sleeve — the album sleeve's size (Modo ligero: smaller). */
@Composable
internal fun auraReleaseSleeveDecode(): Int = if (iad1tya.echo.music.utils.rememberLeanMode()) 640 else 1080

/** The release's cover in its sleeve: [AuraCover] filling the frame (the frame clips and rims it), optional [overlay]. */
@Composable
internal fun AuraReleaseSleeveCover(
    thumbnailUrl: String?,
    side: Dp,
    seed: String?,
    generated: AuraGeneratedCover? = null,
    /** Row 1298 third review: see [AuraCover.onShown]. */
    onShown: (() -> Unit)? = null,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    AuraCover(
        thumbnailUrl = thumbnailUrl,
        size = side,
        seed = seed,
        shape = androidx.compose.ui.graphics.RectangleShape,
        // Modo ligero decodes the big cover smaller, as the previous design's hero does (registry: LeanModeGuardTest).
        decodeTo = if (iad1tya.echo.music.utils.rememberLeanMode()) 640 else 1080,
        fillBleed = true,
        generated = generated,
        onShown = onShown,
        overlay = overlay,
    )
}

/**
 * BitChord's `ActionPill`: 50 dp tall, a pill; [filled] = white with black ink (Play), else the light veil with the glass rim
 * and a 1 dp edge (Shuffle on a list of this device). An 18 dp icon, 8 dp, the label in titleMedium.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraReleasePill(
    icon: ImageVector,
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    busy: Boolean = false,
) {
    val ink = if (filled) Color.Black else AuraPalette.OnGround
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(AuraReleaseButtonSize)
            .alpha(if (enabled) 1f else DISABLED_ACTION_ALPHA)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(Color.White) else Modifier.auraRimButtonOf(CircleShape))
            .combinedClickable(
                enabled = enabled,
                onClickLabel = label,
                role = Role.Button,
                onLongClickLabel = onLongClickLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = ink,
                trackColor = ink.copy(alpha = 0.18f),
            )
        } else {
            Icon(imageVector = icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            // Registry 2003: beside the download circle «Reproducir» and «Aleatorio» were cut; they shrink to fit instead.
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = MaterialTheme.typography.titleMedium.fontSize),
        )
    }
}

/**
 * BitChord's `CircleIconButton`: 50 dp, the light veil, the glass rim and a 1 dp edge, the icon at 44 % in the page's ink
 * ([tint] for Aura's «saved» teal). Disabled = dimmed to 38 %, never removed.
 */
@Composable
internal fun AuraReleaseCircle(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = AuraPalette.OnGround,
    busy: Boolean = false,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(AuraReleaseButtonSize)
            .alpha(if (enabled) 1f else DISABLED_ACTION_ALPHA)
            .clip(CircleShape)
            .auraRimButtonOf(CircleShape)
            .auraClickableInternal(onClick = onClick, enabled = enabled, contentDescription = contentDescription)
            .auraButtonName(contentDescription),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(AuraReleaseButtonSize * 0.44f),
                strokeWidth = 2.dp,
                color = AuraPalette.Teal,
                trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
            )
        } else {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(AuraReleaseButtonSize * 0.44f))
        }
    }
}

/** The header buttons' surface ([auraRimButton]): named here so the pages keep their own counted call sites. */
@Composable
private fun Modifier.auraRimButtonOf(shape: androidx.compose.ui.graphics.Shape): Modifier = auraRimButton(shape)

/**
 * BitChord's `DetailSearchField`, under the header while the top bar's search is open: 46 dp, 12 dp corners, the surface at
 * 60 % with a 0.5 dp edge, an 18 dp glass, the field, and a 30 dp close circle that clears the text first and closes the
 * search once the text is empty.
 */
@Composable
internal fun AuraBitChordSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    focusRequester: FocusRequester,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Row 1030 review: the field is a list item, so the page cannot focus it from a screen-level effect (the item may not
     * be composed yet, or be off-screen, or come back after a rotation). The page raises this flag when the search opens;
     * the field asks for focus itself once it is attached, then calls [onFocusHandled] so a later scroll back does not
     * raise the keyboard again.
     */
    focusPending: Boolean = false,
    onFocusHandled: () -> Unit = {},
) {
    LaunchedEffect(focusPending) {
        if (focusPending) {
            runCatching { focusRequester.requestFocus() }
            onFocusHandled()
        }
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = ReleaseHeaderGutter, end = ReleaseHeaderGutter, bottom = 10.dp)
            .height(46.dp)
            .clip(shape)
            .background(AuraPalette.SurfaceFill.copy(alpha = AuraPalette.SurfaceFill.alpha * 0.6f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(horizontal = 12.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = AuraPalette.OnGround),
                cursorBrush = SolidColor(AuraPalette.Teal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        }
        Spacer(Modifier.width(8.dp))
        val closeLabel = stringResource(if (value.isEmpty()) R.string.close else R.string.search_clear_query)
        Box(
            contentAlignment = Alignment.Center,
            // BitChord's 30 dp close circle, with a 48 dp touch area around it (row 1030 review).
            modifier = Modifier
                .auraReleaseTouchSquare(30.dp)
                .clip(CircleShape)
                .auraClickableInternal(
                    onClick = {
                        ActionLog.tap(ActionId.COLL_SEARCH_CLEAR)
                        if (value.isEmpty()) onClose() else onValueChange("")
                    },
                    contentDescription = closeLabel,
                )
                .auraButtonName(closeLabel),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** BitChord's «About» title: titleMedium, 22 dp in, 2 dp over and 6 dp under. The text is [AuraDetailDescription]. */
@Composable
internal fun AuraReleaseAboutTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = AuraPalette.OnGround,
        maxLines = 1,
        overflow = AuraDefaultOverflow,
        modifier = Modifier.padding(start = AuraReleaseAboutGutter, end = AuraReleaseAboutGutter, top = 2.dp, bottom = 6.dp),
    )
}

/**
 * The top of a release page (MainActivity.kt over a detail page): BitChord's top blur, then the floating bar — the back
 * circle and the actions in their glass pill. Owner 2026-12-11: like Inicio — [topFadeAlpha] is 0 over the cover at rest
 * and only rises once the header (cover) has scrolled away; once past it, it stays on (row 1064). Row 1037 (owner
 * 2026-12-09): no title comes in on scroll; the page's big heading is its title. Selection mode keeps Aura's own:
 * «N seleccionadas» as the title and the selection's controls.
 */
@Composable
internal fun AuraReleaseTopChrome(
    title: String,
    onBack: () -> Unit,
    topFadeHaze: HazeState?,
    modifier: Modifier = Modifier,
    inSelectMode: Boolean = false,
    selectionCount: Int = 0,
    selectionActions: (@Composable () -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    /** True while the page has no header to carry the name (a list loading, or its error): the bar shows it from the start. */
    showTitle: Boolean = false,
    /** 0 over the cover at rest; 1 once the header has scrolled away (caller: [rememberAuraTopChromeScroll]). */
    topFadeAlpha: () -> Float,
) {
    val currentShowTitle by rememberUpdatedState(showTitle)
    Box(modifier.fillMaxWidth()) {
        AuraTopFadeBlur(hazeState = topFadeHaze, pageColor = { AuraPalette.PageGroundDrawn }, topFadeAlpha = topFadeAlpha, phoneDetail = auraDetailTopFadeOn())
        val shownActions = if (inSelectMode) selectionActions else actions
        val barActions: (@Composable RowScope.() -> Unit)? = if (shownActions != null) {
            { shownActions() }
        } else null
        AuraFrostedTopBar(
            title = if (inSelectMode) pluralStringResource(R.plurals.n_selected, selectionCount, selectionCount) else title,
            scrolled = { inSelectMode || currentShowTitle },
            onBack = { ActionLog.tap(ActionId.ALBUM_BACK); onBack() },
            actions = barActions,
        )
    }
}

/**
 * BitChord's `SongRowContent` on a release page, with what Aura's rows add kept in its trailing cluster (the «ya
 * reproducida» tick, in library, liked, the download tick, the quality badge) and Aura's selection checkbox:
 * the number in a 24 × 52 box (or the 52 dp art, 8 dp corners, 16:9 for a video), 16 / 14 dp, the title in titleMedium
 * (in the accent on the current row, as BitChord's), the subtitle in bodyMedium, the duration in labelMedium, ⋮ hanging into the gutter.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraBitChordTrackRow(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    number: Int? = null,
    thumbnailUrl: String? = null,
    seed: String? = null,
    artworkRatio: Float = 1f,
    generated: AuraGeneratedCover? = null,
    typeChip: String? = null,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    dimmed: Boolean = false,
    playedCheck: Boolean = false,
    liked: Boolean = false,
    inLibrary: Boolean = false,
    explicit: Boolean = false,
    downloadId: String? = null,
    format: FormatEntity? = null,
    showQualityBadge: Boolean = false,
    durationLabel: String? = null,
    titleMaxLines: Int = 1,
    selected: Boolean? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    menuContentDescription: String = title,
    leading: (@Composable () -> Unit)? = null,
) {
    // BitChord tints the current row's title with its accent (SongRowContent: `if (isCurrent) palette.accent`).
    val titleColor = when {
        isActive -> AuraPalette.Teal
        dimmed -> AuraPalette.OnGround.copy(alpha = 0.6f)
        else -> AuraPalette.OnGround
    }
    val subtitleColor = AuraPalette.OnGroundMuted.copy(alpha = AuraPalette.OnGroundMuted.alpha * (if (dimmed) 0.6f else 1f))
    val clickable = onClick != null || onLongClick != null
    // Row 1030 review: the playing bars say nothing to TalkBack; the current row says «Reproduciendo».
    val nowPlaying = stringResource(R.string.now_playing)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .then(if (isActive && isPlaying) Modifier.semantics { stateDescription = nowPlaying } else Modifier)
            .then(
                if (clickable) {
                    Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick, role = Role.Button)
                } else Modifier,
            )
            .padding(vertical = 4.dp),
    ) {
        leading?.invoke()
        if (number != null) {
            Box(Modifier.width(TrackNumberWidth).height(RowArt), contentAlignment = Alignment.Center) {
                if (isActive) {
                    AuraPlayingBars(isPlaying = isPlaying)
                } else {
                    Text(
                        text = number.toString(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = subtitleColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
        } else {
            AuraCover(
                thumbnailUrl = thumbnailUrl,
                size = RowArt * artworkRatio,
                seed = seed ?: title,
                shape = RowArtShape,
                ratio = artworkRatio,
                fillBleed = true,
                // BitChord's 0.5 dp rim: AuraCover already paints its hairline after the image (auraArtworkEdge).
                generated = generated,
            ) {
                if (isActive) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(24.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.52f)),
                    ) { AuraPlayingBars(isPlaying = isPlaying) }
                } else if (!typeChip.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(3.dp)
                            .clip(AuraShapes.Pill)
                            .drawBehind { drawRect(AuraPalette.PageGroundDrawn.copy(alpha = 0.78f)) }
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = typeChip,
                            style = AuraType.QualityBadge,
                            color = AuraPalette.Teal,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                        )
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            AuraBadgedTitle(
                text = title,
                badge = if (explicit) ({ AuraExplicitBadge() }) else null,
                style = MaterialTheme.typography.titleMedium,
                color = titleColor,
                maxLines = titleMaxLines,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 8.dp),
        ) {
            if (playedCheck) {
                AuraIconGlyph(
                    icon = AuraIcons.Check,
                    contentDescription = stringResource(R.string.cd_shuffle_already_played),
                    size = 16.dp,
                    tint = AuraPalette.Teal,
                )
            }
            if (inLibrary) AuraIconGlyph(icon = AuraIcons.Library, contentDescription = null, size = 15.dp, tint = AuraPalette.OnGroundDisabled)
            if (liked) AuraIconGlyph(icon = AuraIcons.HeartFilled, contentDescription = null, size = 15.dp, tint = AuraPalette.Teal)
            if (downloadId != null) AuraDownloadTick(songId = downloadId)
            if (showQualityBadge) AuraQualityBadge(format = format)
            if (!durationLabel.isNullOrBlank()) {
                Text(
                    text = durationLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
        }
        if (selected != null) {
            Checkbox(
                checked = selected,
                onCheckedChange = onSelectedChange,
                colors = CheckboxDefaults.colors(
                    checkedColor = AuraPalette.Teal,
                    uncheckedColor = AuraPalette.OnGroundDisabled,
                    checkmarkColor = AuraPalette.OnAccent,
                ),
            )
        } else if (onMenuClick != null) {
            // BitChord's 36 dp ⋮ hangs 14 dp into the gutter; Aura keeps the 48 dp touch box and hangs it the whole 16 dp
            // gutter, no further (row 1030 review: 20 dp pushed the box 4 dp off the screen's edge).
            AuraIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = menuContentDescription,
                onClick = onMenuClick,
                size = 20.dp,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.offset(x = AuraReleaseRowGutter),
            )
        }
    }
}

/** [AuraAppleListRowFrame]'s BitChord grid: 16 dp gutters, a 60 dp row, a 0.5 dp hairline under the text. */
@Composable
internal fun AuraReleaseRowFrame(
    showDivider: Boolean,
    numbered: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AuraReleaseRowMinHeight)
                .padding(horizontal = AuraReleaseRowGutter),
        ) { content() }
        if (showDivider) {
            Box(
                Modifier
                    .padding(
                        start = AuraReleaseRowGutter + if (numbered) AuraReleaseNumberDividerInset else AuraReleaseArtDividerInset,
                        end = AuraReleaseRowGutter,
                    )
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(AuraPalette.Divider),
            )
        }
    }
}
