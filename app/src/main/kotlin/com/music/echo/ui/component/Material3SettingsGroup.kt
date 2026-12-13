

package iad1tya.echo.music.ui.component

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraDialOnFill
import iad1tya.echo.music.ui.newui.AuraDialOnInk
import iad1tya.echo.music.ui.newui.AuraDialSquareColors
import iad1tya.echo.music.ui.newui.AuraGlassCorner
import iad1tya.echo.music.ui.newui.AuraIconDial
import iad1tya.echo.music.ui.newui.AuraSearchSolidFill
import kotlin.math.abs
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.rememberSettingsJumpAnchor
import iad1tya.echo.music.ui.utils.scrollToOnHighlight
import iad1tya.echo.music.ui.utils.tvFocusableItem


// ──────────────────────────────────────────────────────────────────────────────────────────────────
// The Aura settings seam
// ──────────────────────────────────────────────────────────────────────────────────────────────────
//
// [Material3SettingsGroup] is the single owner of every settings row and group card in the app: 341
// call sites across 18 sub-screens (Apariencia, Contenido, Reproductor, Sonido, Privacidad,
// Almacenamiento, Cuentas, Copias, Rendimiento, IA, Romanización, Escuchar juntos, Actualización,
// Scrobbling, Qobuz, Sincronización, Descifrado, Acerca de) plus the settings dialogs, the Axion EQ,
// the migration screen and the Spotify import. The redesigned index (`ui/newui/AuraSettingsScreen`)
// was rebuilt, but everything BEHIND it still looked classic — restyling this one file is what makes
// all of them adopt the new design without rewriting a single screen.
//
// The rules this seam exists to keep — the same three `ui/component/Items.kt` follows:
//  · ONE resolution point. [rememberAuraSettingsSkin] is read exactly once PER GROUP (not per row,
//    and certainly not per glyph) and handed down as a plain parameter, because the only consumer is
//    the private row below. That is ZERO extra `rememberPreference` per row — a group of eight rows
//    still holds exactly one DataStore subscription.
//  · The redesign is a DARK design — `AuraPalette` has no light variant and every rebuilt screen
//    paints `AuraPalette.Ground`. These rows, unlike those screens, are drawn on whatever background
//    the sub-screen has, which follows the user's theme. So the skin resolves its ink against
//    the ambient surface: on a dark ground it is the render's `#EAF2FF` / teal; on a light one it
//    keeps Material's ink and only the type, the rhythm, the radii and the flat sheet change.
//    Painting `OnGround` unconditionally would have put near-white text on a near-white surface for
//    anyone running the beta in light mode.
//
// What the render (`8-DISENO-REAL-con-iconos.html`, the "Ajustes" cell) asks for, and what this file
// therefore does:
//  · a FLAT sheet instead of stacked grey cards — the row no longer paints a plate of its own, so it
//    sits directly on the page exactly as `.mrow` does, with a hairline between consecutive rows;
//  · a bare teal glyph — no `primary @ 0.1` rounded icon plate, while the painter
//    keeps its own size and alignment so nothing shifts;
//  · `AuraType` for the label and the description, `AuraType.MenuGroupLabel` for the group header;
//  · the render's `.mrow` chevron on rows that lead somewhere and carry no control of their own.
//
// ## Why the flat row paints NOTHING instead of an opaque `surface`
// The obvious way to build a flat sheet is to fill the row with the screen's own `surface`, which on
// every scheme in `ui/theme` equals `background` — so on the 18 settings SCREENS the row would vanish
// into the page, correctly. It is wrong everywhere else: `ui/screens/SettingDialoge.kt` hosts three of
// these groups inside a `Card` filled with `surfaceContainerHigh`, and an opaque `surface` row would
// stamp five mismatched rectangles across that dialog. A `surface` fill therefore buys nothing on the
// hosts where it is right and breaks the one host where it is wrong.
//
// Not painting is safe HERE, specifically, and the check was done rather than assumed: a settings row
// never drags and never reorders (that was the hazard in `Items.kt`, whose rows are dragged in a
// playlist and in the queue), and nothing translucent is composited over moving content. The
// highlight wash is likewise left translucent — `AuraPalette.NowPlayingFill` is a `.10` alpha in the
// render too — so it composites correctly over the page background AND over that dialog card, instead
// of being pre-composited over a `surface` that is only sometimes what is actually behind it.

/**
 * Everything a redesigned settings row needs, resolved once per group.
 *
 * [darkGround] says whether the ambient surface can carry the render's own palette.
 */
@Immutable
data class AuraSettingsSkin(
    val darkGround: Boolean = false,
    /** Row title ink. */
    val ink: Color = Color.Unspecified,
    /** Description / secondary ink — the render's `opacity:.55`. */
    val inkMuted: Color = Color.Unspecified,
    /** Group header ink — the render's `.mh { opacity:.42 }`. */
    val inkFaint: Color = Color.Unspecified,
    /** Teal on a dark ground, the theme's primary on a light one. The leading glyph. */
    val accent: Color = Color.Unspecified,
    /**
     * Resting row fill. The render's settings list is a FLAT sheet with no per-row plate at all, and
     * this row is drawn on two different backgrounds (the page on the 18 settings screens, a
     * `surfaceContainerHigh` card in `SettingDialoge`), so it paints NOTHING and lets whichever one is
     * behind it show. See the note at the top of the file for why an opaque `surface` is wrong here.
     */
    val fill: Color = Color.Transparent,
    /** `isHighlighted` wash + hairline. Translucent on purpose, so it lands on either background. */
    val highlightFill: Color = Color.Transparent,
    val highlightLine: Color = Color.Transparent,
    /** Separator between two consecutive rows — the render's `rgba(255,255,255,.09)`. */
    val hairline: Color = Color.Transparent,
    /** The render's `.mrow` chevron: `opacity:.3`. */
    val chevron: Color = Color.Transparent,
)

/**
 * Resolves the skin, once per GROUP whatever the group's row count.
 */
@Composable
private fun rememberAuraSettingsSkin(): AuraSettingsSkin {
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    return remember(surface, onSurface, onSurfaceVariant, primary) {
        val darkGround = surface.luminance() < 0.4f
        val accent = if (darkGround) AuraPalette.Teal else primary
        AuraSettingsSkin(
            darkGround = darkGround,
            ink = if (darkGround) AuraPalette.OnGround else onSurface,
            inkMuted = if (darkGround) AuraPalette.OnGroundMuted else onSurfaceVariant,
            inkFaint = if (darkGround) AuraPalette.OnGroundGhost else onSurfaceVariant.copy(alpha = 0.75f),
            accent = accent,
            fill = Color.Transparent,
            highlightFill = accent.copy(alpha = 0.10f),
            highlightLine = accent.copy(alpha = 0.25f),
            hairline = if (darkGround) AuraPalette.Divider else onSurface.copy(alpha = 0.09f),
            chevron = if (darkGround) AuraPalette.OnGroundDisabled else onSurface.copy(alpha = 0.30f),
        )
    }
}


@Composable
fun Material3SettingsGroup(
    title: String? = null,
    compact: Boolean = false,
    scrollState: ScrollState? = null,
    /**
     * Row 502: draw the rows as ONE glass slab (20 dp corners, translucent plate and hairline) like the ⋯ menus. Opt-in,
     * for the account menu; every settings screen keeps the flat sheet. Only on the dark premium ground.
     */
    glass: Boolean = false,
    items: List<Material3SettingsItem>,
    /** Row 1113: the group's name in the page's jump dial when [title] is too long for a cell («Datos» for «Ahorro de datos»). */
    dialLabel: String? = null,
    /** Row 1113: false keeps a titled group out of the page's jump dial (the «Más ajustes de letras» links). */
    inDial: Boolean = true,
) {
    val skin = rememberAuraSettingsSkin()
    val glassSlab = glass && skin.darkGround
    // Row 1113 («C · Dial», owner 2026-12-12): on an Ajustes page (the frame provides the page, never on the TV or the car)
    // the group is a small-capitals label over one opaque plate. Dialogs, the equalizer, glass slabs and every other screen
    // keep the sheet below.
    val dialPage = LocalAuraSettingsDialPage.current
    if (dialPage != null && skin.darkGround && !glass) {
        AuraSettingsDialGroup(page = dialPage, title = title, dialLabel = dialLabel, inDial = inDial, scrollState = scrollState, skin = skin, items = items)
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
    ) {

        title?.let {
            Text(
                text = it,
                // The render's `.mh`: tracked monospace at low opacity. The STRING is never touched —
                // no `.uppercase()`, no retype — so the Spanish (and its accents) stays exactly what
                // the screen already passes, resource or hardcoded literal.
                style = AuraType.MenuGroupLabel,
                color = skin.inkFaint,
                // Settings-search jump target (P22D): identity unless a search result was just tapped.
                modifier = rememberSettingsJumpAnchor(settingsJumpWash(skin)).padding(
                    bottom = if (compact) 5.dp else 7.dp,
                    top = if (compact) 9.dp else 15.dp
                )
            )
        }


        val slabShape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (glassSlab) {
                        Modifier
                            .clip(slabShape)
                            .background(AuraPalette.SurfaceFill)
                            .border(1.dp, AuraPalette.SurfaceLine, slabShape)
                    } else Modifier,
                ),
            // The redesign is a continuous sheet: a gutter between rows would cut it back into slices.
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            items.forEachIndexed { index, item ->
                // Flat, except a highlighted row, which the render draws as a rounded wash.
                val shape = if (item.isHighlighted) AuraShapes.Highlight else RectangleShape

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                    shape = shape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (item.isHighlighted) skin.highlightFill else skin.fill
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    border = if (item.isHighlighted) BorderStroke(1.dp, skin.highlightLine) else null
                ) {
                    Material3SettingsItemRow(item = item, compact = compact, scrollState = scrollState, skin = skin)
                }

                // Hairline between two consecutive rows. Never drawn against a highlighted neighbour (it
                // would collide with that row's rounded wash) and never after the last row.
                if (index < items.size - 1 &&
                    !item.isHighlighted &&
                    !items[index + 1].isHighlighted
                ) {
                    Spacer(
                        Modifier
                            .padding(start = if (compact) 14.dp else 20.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(skin.hairline)
                    )
                }
            }
        }
    }
}


@Composable
private fun Material3SettingsItemRow(
    item: Material3SettingsItem,
    compact: Boolean = false,
    scrollState: ScrollState? = null,
    skin: AuraSettingsSkin
) {
    Row(
        modifier = Modifier
            // Settings-search jump target (P22D): identity unless a search result was just tapped.
            .then(rememberSettingsJumpAnchor(settingsJumpWash(skin)))
            .fillMaxWidth()
            .tvFocusableItem(rememberIsTvOrCar())
            .clickable(
                enabled = item.enabled && item.onClick != null,
                onClick = { item.onClick?.invoke() }
            )
            .then(if (scrollState != null) Modifier.scrollToOnHighlight(scrollState, item.isHighlighted) else Modifier)
            // The redesign's rhythm is tighter than Material's 16 dp, and a compact row with no icon
            // would fall under the 48 dp touch minimum on the way down — so the minimum is asserted
            // here rather than assumed.
            .then(Modifier.sizeIn(minHeight = AuraSpacing.MinTouchTarget))
            .padding(
                horizontal = if (compact) 14.dp else 20.dp,
                vertical = if (compact) 9.dp else 13.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {

        item.icon?.let { icon ->
            // Resolved once instead of twice: the badge and no-badge branches below carried the exact
            // same tint expression. The `!enabled` arm keeps the inventory's 38 % alpha.
            val iconTint = if (!item.enabled)
                skin.ink.copy(alpha = 0.38f)
            else if (item.isHighlighted)
                skin.accent
            else
                skin.accent.copy(alpha = 0.9f)

            Box(
                modifier = Modifier
                    // The frame keeps its Material size: an untinted service logo is drawn to FILL it,
                    // so shrinking it would shrink every Last.fm / ListenBrainz / Spotify mark.
                    .size(if (compact) 34.dp else 40.dp)
                    .clip(item.iconShape ?: RoundedCornerShape(12.dp))
                    .background(
                        if (item.tintIcon) {
                            // The render has no icon plate — just the bare teal glyph.
                            Color.Transparent
                        } else {
                            androidx.compose.ui.graphics.Color.Transparent
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (item.showBadge) {
                    BadgedBox(
                        badge = {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.error
                            )
                        }
                    ) {
                        if (item.tintIcon) {
                            Icon(
                                painter = icon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(if (compact) 20.dp else 24.dp)
                            )
                        } else {
                            Image(
                                painter = icon,
                                contentDescription = null,
                                modifier = Modifier.size(if (compact) 34.dp else 40.dp),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                } else {
                    if (item.tintIcon) {
                        Icon(
                            painter = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(if (compact) 20.dp else 24.dp)
                        )
                    } else {
                        Image(
                            painter = icon,
                            contentDescription = null,
                            modifier = Modifier.size(if (compact) 34.dp else 40.dp),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(if (compact) 12.dp else 16.dp))
        }


        Column(
            modifier = Modifier.weight(1f)
        ) {

            // `AuraType.MenuLabel` is the SAME style the redesigned index (`AuraSettingsScreen`) gives
            // its own rows, which is the whole point: the owner's report was that the index looked new
            // and everything behind it did not.
            ProvideTextStyle(
                AuraType.MenuLabel.copy(
                    color = if (!item.enabled)
                        skin.ink.copy(alpha = 0.38f)
                    else
                        skin.ink
                )
            ) {
                item.title()
            }


            item.description?.let { desc ->
                Spacer(modifier = Modifier.height(2.dp))
                // A disabled row dims its description to the inventory's 38 % alpha along with its
                // title. On a row whose description IS the reason the row is disabled, that alpha is
                // the failure and not the finish: `#EAF2FF` at 38 % over the redesign's ground
                // (`#060A12`) composites to #5D626C — 3.24:1, and 3.13:1 on AMOLED's black — under the
                // 4.5:1 that body text needs. The user gets a greyed row and cannot read WHY.
                // `keepDescriptionLegible` keeps just that one slot at the ENABLED ink (`inkMuted`,
                // 5.67:1 on both grounds) while the title, the icon and the chevron stay at 38 %, so
                // the row still reads as not-tappable and its explanation reads at all.
                val dimDescription = !item.enabled && !item.keepDescriptionLegible
                // `RowSubtitle` rather than the index's 13 sp `CalloutSubtitle`: it is 14 sp, the same
                // size as the `bodyMedium` it replaces, so the long explanatory descriptions on these
                // screens keep their line count instead of reflowing.
                ProvideTextStyle(
                    AuraType.RowSubtitle.copy(
                        color = if (dimDescription)
                            skin.ink.copy(alpha = 0.38f)
                        else
                            skin.inkMuted
                    )
                ) {
                    desc()
                }
            }
        }


        item.trailingContent?.let { trailing ->
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }

        // The render's `.mrow` chevron. Only on a row that LEADS somewhere and owns no control of its
        // own — a row whose trailing slot already holds a switch, a value or a button keeps that, and
        // a row that is pure text gets nothing, so the chevron never promises an action that is not
        // there.
        if (item.trailingContent == null && item.onClick != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = AuraIcons.ChevronRight,
                contentDescription = null,
                tint = if (item.enabled) skin.chevron else skin.chevron.copy(alpha = skin.chevron.alpha * 0.38f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}


/** The wash a settings-search jump flashes on its row: the row's own accent, translucent. */
@Composable
private fun settingsJumpWash(skin: AuraSettingsSkin): Color =
    skin.accent.copy(alpha = 0.22f)


data class Material3SettingsItem(
    val icon: Painter? = null,
    val title: @Composable () -> Unit,
    val description: (@Composable () -> Unit)? = null,
    val trailingContent: (@Composable () -> Unit)? = null,
    val showBadge: Boolean = false,
    val isHighlighted: Boolean = false,
    val tintIcon: Boolean = true,
    val iconShape: Shape? = null,
    val enabled: Boolean = true,
    /**
     * Exempts the [description] from the dimming a disabled row applies to everything else.
     *
     * For the one shape of row whose description is not a subtitle but the EXPLANATION of why the row
     * cannot be used: at 38 % that sentence is the least readable thing on screen, which defeats the
     * point of showing the row instead of hiding it. `false` by default, so every other disabled row
     * in the app keeps the inventory's behaviour exactly.
     */
    val keepDescriptionLegible: Boolean = false,
    val onClick: (() -> Unit)? = null,
    /**
     * Row 1113: a choice drawn inside the row on an Ajustes page in «C · Dial» — two options as an «A | B» control, more as
     * tiles under the row. Ignored everywhere else, where [onClick] opens the page's dialog as before.
     */
    val choices: Material3SettingsChoices? = null,
)

/** Row 1113: the options of a choice shown in its row ([Material3SettingsItem.choices]); [selected] is an index of [options]. */
@Immutable
class Material3SettingsChoices(
    val options: List<String>,
    val selected: Int,
    val onSelect: (Int) -> Unit,
)

// ──────────────────────────────────────────────────────────────────────────────────────────────────
// «C · Dial» for the Ajustes pages (owner 2026-12-12, registry row 1113)
// ──────────────────────────────────────────────────────────────────────────────────────────────────
//
// The template the owner chose for every page behind the Ajustes index: small-capitals group labels over opaque plates, a
// coloured square per setting, the description in grey under the title, the page's switches and sliders in the cover's
// teal (AuraCoverThemeScope already gives every `settings/…` page `primary = Teal`), choices opened INSIDE their plate,
// and, on the phone, a dial with an icon per group under the top bar that jumps to that group.
//
// One seam, like the rest of this file: `AuraSettingsPaneFrame` (AuraSettingsTwoPane.kt) wraps each `settings/…` page in
// [AuraSettingsDialScope], and every group and row below reads it. No page builds its rows differently because of it.
//  · Not on the TV or the car (the frame leaves the scope off there: the D-pad keeps today's rows and focus ring), not on the
//    equalizer's two screens (AGENTS.md rule 6), not in a page's welcome mode, not in dialogs or other screens.
//  · The jump dial only on a phone held upright (Compact width, not a landscape phone) with one page on screen — never in
//    the right pane of the two-pane Ajustes — and only for a page with three groups or more.
//  · Settings search (row 735): the group label keeps its text exactly as the page passes it for TalkBack and the jump
//    (only what is drawn is in capitals), and every row and label still wears `rememberSettingsJumpAnchor`.
//  · Cost (AGENTS.md rule 7): the dial reads where each group is only while the page moves (a scroll or the jump), from the
//    layout callback; nothing runs while it is still. A jump is one walk of the semantics tree, on the tap.

/** The Ajustes page a group sits on in «C · Dial», or null (everything that is not such a page). */
internal val LocalAuraSettingsDialPage = staticCompositionLocalOf<AuraSettingsDialPage?> { null }

/** Row 1113: an [EnumDialog] with more options than this keeps its window instead of opening in its row. */
internal const val AURA_SETTINGS_INLINE_MAX_OPTIONS = 12

/** Semantics tag of a group's label, so a jump finds the label and the scroller it is in. Not an accessibility property. */
private val AuraSettingsDialGroupKey = SemanticsPropertyKey<Any>("AuraSettingsDialGroup")

/** One titled group of a page, as its cell in the jump dial. */
internal class AuraSettingsDialGroupEntry(val label: String, icon: Painter?) {
    /** The icon of the group's first row: it may change (an account picture loading) without moving the group's cell. */
    var icon by mutableStateOf(icon)

    /** Top of the group's label in the window, px; written by the layout callback while the dial is shown. */
    var top: Float = Float.NaN
}

/** What a page in «C · Dial» shares between its groups, its rows and its top bar. */
@Stable
internal class AuraSettingsDialPage {
    /** The page's titled groups, in the order they were composed (the page's own order). */
    internal val groups = mutableStateListOf<AuraSettingsDialGroupEntry>()

    /** May this page show the jump dial (an upright phone, one page on screen)? Set by [AuraSettingsDialScope]. */
    internal var jumpAllowed by mutableStateOf(false)

    /** Is the jump dial on screen? Only then do the groups report where they are. */
    internal var jumpShown by mutableStateOf(false)

    /** The dial's height, px: the page's content starts that much lower (see [AuraSettingsDialScope]). */
    internal var dialHeightPx by mutableIntStateOf(0)

    /** The dial's cell that is lit: the group at the top of the page. */
    internal var current by mutableIntStateOf(0)

    /** Bottom of the dial in the window, px: where a jump puts the group's label. */
    internal var dialBottom: Float = 0f

    /** After a jump the lit cell stays the one tapped until the scroll has run (the last groups cannot reach the top). */
    private var holdUntil = 0L

    /** The options of an [EnumDialog] opened from a row, by the row's token: drawn in the row instead of a window. */
    internal val inline = mutableStateMapOf<Any, AuraSettingsInlineChoice>()

    /** The row tapped last and when: an [EnumDialog] composed right after it opens inside that row. */
    private var armedRow: Any? = null
    private var armedAt = 0L

    internal fun arm(row: Any) {
        armedRow = row
        armedAt = SystemClock.uptimeMillis()
    }

    /** The row whose tap opened the dialog being composed now, or null (it was opened some other way: a window as before). */
    internal fun claimArmedRow(): Any? {
        val row = armedRow
        armedRow = null
        return if (row != null && SystemClock.uptimeMillis() - armedAt <= ARM_WINDOW_MS) row else null
    }

    /** Lights the cell of the group at the top of the page. [linePx] below the dial still counts as the top. */
    internal fun follow(linePx: Float) {
        if (SystemClock.uptimeMillis() < holdUntil) return
        // The cells in the page's order: a group composed late (a conditional one) is put back where it is drawn.
        // Checked without allocating (this runs on every scrolled frame); sorted only when a group is out of place.
        var outOfOrder = false
        for (i in 1 until groups.size) {
            val above = groups[i - 1].top
            val below = groups[i].top
            if (above.isNaN() || below.isNaN()) { outOfOrder = false; break }
            if (above > below) outOfOrder = true
        }
        if (outOfOrder) {
            val byTop = groups.sortedBy { it.top }
            groups.clear()
            groups.addAll(byTop)
        }
        val line = dialBottom + linePx
        var index = 0
        groups.forEachIndexed { i, group -> if (!group.top.isNaN() && group.top <= line) index = i }
        if (index != current) current = index
    }

    /** Scrolls the page so the label of group [index] sits right under the dial. */
    internal fun jumpTo(view: View, index: Int) {
        val group = groups.getOrNull(index) ?: return
        current = index
        holdUntil = SystemClock.uptimeMillis() + JUMP_HOLD_MS
        val root = (view as? RootForTest)?.semanticsOwner?.rootSemanticsNode ?: return
        val node = findGroupNode(root, group) ?: return
        var scroller = node.parent
        while (scroller != null &&
            !(scroller.config.contains(SemanticsActions.ScrollBy) &&
                scroller.config.contains(SemanticsProperties.VerticalScrollAxisRange))
        ) {
            scroller = scroller.parent
        }
        if (scroller == null) return
        val dy = node.positionInRoot.y - dialBottom
        if (abs(dy) >= 1f) scroller.config[SemanticsActions.ScrollBy].action?.invoke(0f, dy)
    }

    private fun findGroupNode(root: SemanticsNode, group: AuraSettingsDialGroupEntry): SemanticsNode? {
        val stack = ArrayDeque<SemanticsNode>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (node.config.getOrNull(AuraSettingsDialGroupKey) === group) return node
            node.children.forEach { stack.addLast(it) }
        }
        return null
    }

    private companion object {
        const val ARM_WINDOW_MS = 1_000L
        const val JUMP_HOLD_MS = 700L
    }
}

/** An [EnumDialog]'s options, drawn in the row that opened it. */
@Immutable
internal class AuraSettingsInlineChoice(
    val labels: List<String>,
    val descriptions: List<String>?,
    val selected: Int,
    val onSelect: (Int) -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * Wraps one Ajustes page ([enabled]: see `auraSettingsDialRoute` and the frame) so its groups, rows and top bar draw
 * «C · Dial». [jumpAllowed]: the jump dial may show (an upright phone, one page on screen). While the dial is shown the
 * page's top inset grows by its height, so the first group starts under it as it starts under the bar today.
 */
@Composable
internal fun AuraSettingsDialScope(enabled: Boolean, jumpAllowed: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val page = remember { AuraSettingsDialPage() }
    SideEffect { page.jumpAllowed = jumpAllowed }
    val base = LocalPlayerAwareWindowInsets.current
    val dialHeight = page.dialHeightPx
    val insets = remember(base, dialHeight) { if (dialHeight > 0) base.add(WindowInsets(top = dialHeight)) else base }
    CompositionLocalProvider(
        LocalAuraSettingsDialPage provides page,
        LocalPlayerAwareWindowInsets provides insets,
    ) {
        content()
    }
}

/** Is this page drawn in «C · Dial»? For a page that lays a row out differently there (a choice shown in its row). */
@Composable
internal fun auraSettingsDialOn(): Boolean =
    LocalAuraSettingsDialPage.current != null && rememberAuraSettingsSkin().darkGround

/** Row 1137: the opaque plate of a «C · Dial» group, for a page that draws its own block (a form, a text, a card). */
internal val AuraSettingsDialPlateShape = RoundedCornerShape(AuraGlassCorner)
internal val AuraSettingsDialPlateFill: Color = AuraSearchSolidFill

/**
 * Row 1137: a group's small-capitals label in «C · Dial», for a page that draws its own blocks. Only the capitals are drawn:
 * TalkBack reads [title] as the page wrote it, as a heading.
 */
@Composable
internal fun AuraSettingsDialPlateLabel(title: String) {
    val skin = rememberAuraSettingsSkin()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 7.dp)
            .clearAndSetSemantics {
                text = AnnotatedString(title)
                heading()
            },
    ) {
        Text(
            text = title.uppercase(),
            style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
            color = skin.inkMuted,
            maxLines = 3,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** Row 1137: a «C · Dial» coloured square around a page's own icon (white glyph), for a page that draws its own rows. */
@Composable
internal fun AuraSettingsDialIconSquare(icon: Painter, fill: Color) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(fill),
    ) {
        Icon(painter = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

/** Row 1137: the square colour for a row keyed by [key] (its title): fixed per row, from the index's palette. */
internal fun auraSettingsDialSquareFill(key: String): Color =
    AuraDialSquareColors[key.hashCode().mod(AuraDialSquareColors.size)]

/** Row 1137: a row a page draws on its own, set on «C · Dial» on a group's opaque plate (unchanged elsewhere). */
@Composable
internal fun Modifier.auraSettingsDialRowPlate(): Modifier =
    if (auraSettingsDialOn()) clip(AuraSettingsDialPlateShape).background(AuraSettingsDialPlateFill) else this

/**
 * Row 1137: the inset inside such a row's plate, set after its click (so the whole plate stays the touch target): long
 * text stops clear of the plate's rounded end. Nothing elsewhere.
 */
@Composable
internal fun Modifier.auraSettingsDialRowInset(): Modifier =
    if (auraSettingsDialOn()) padding(start = 4.dp, end = 14.dp) else this

/** Row 1137: a page's [AuraPanelSkin] on «C · Dial»: every [AuraPanel] of the page becomes a group's opaque plate. */
@Composable
internal fun AuraPanelSkin.dialPlates(): AuraPanelSkin =
    if (auraSettingsDialOn()) copy(fill = AuraSettingsDialPlateFill, line = Color.Transparent) else this

/**
 * Row 1137 (owner 2026-12-13, «todo lo quiero en ese estilo»): a block of a page that is not a list of [Material3SettingsGroup]
 * rows (a form, a long text, a card) wears «C · Dial» on the same opaque plate as a group, under the same small-capitals
 * label ([title], read by TalkBack as written). Off «C · Dial» (the old design, the TV, the car, any other screen) [content]
 * is drawn exactly as before, straight into the caller's layout, and [title] is not drawn.
 */
@Composable
internal fun AuraSettingsDialPlate(
    title: String? = null,
    contentPadding: androidx.compose.foundation.layout.PaddingValues =
        androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    content: @Composable () -> Unit,
) {
    if (!auraSettingsDialOn()) {
        content()
        return
    }
    Column(Modifier.fillMaxWidth()) {
        if (title != null) AuraSettingsDialPlateLabel(title) else Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AuraSettingsDialPlateShape)
                .background(AuraSettingsDialPlateFill)
                .padding(contentPadding),
        ) {
            content()
        }
    }
}

/**
 * The jump dial under a page's top bar (`AuraTopAppBar`): one cell per titled group, icon over name, that scrolls the page
 * to that group; the group at the top is lit. Nothing on a page with fewer than three groups, off the phone, or off
 * «C · Dial».
 */
@Composable
internal fun AuraSettingsJumpDial(modifier: Modifier = Modifier) {
    val page = LocalAuraSettingsDialPage.current ?: return
    val groups = page.groups.toList()
    if (!page.jumpAllowed || groups.size < 3) return
    val view = LocalView.current
    val fallbackIcon = painterResource(R.drawable.settings)
    DisposableEffect(page) {
        page.jumpShown = true
        onDispose {
            page.jumpShown = false
            page.dialHeightPx = 0
        }
    }
    AuraIconDial(
        cells = groups.map { (it.icon ?: fallbackIcon) to it.label },
        selected = page.current.coerceIn(0, groups.lastIndex),
        onSelect = { page.jumpTo(view, it) },
        labelLines = 2,
        modifier = modifier.onGloballyPositioned {
            page.dialBottom = it.positionInRoot().y + it.size.height
            page.dialHeightPx = it.size.height
        },
    )
}

/** «C · Dial»: the group's label in small capitals and its rows on one opaque plate. */
@Composable
private fun AuraSettingsDialGroup(
    page: AuraSettingsDialPage,
    title: String?,
    dialLabel: String?,
    inDial: Boolean,
    scrollState: ScrollState?,
    skin: AuraSettingsSkin,
    items: List<Material3SettingsItem>,
) {
    // The group's cell in the jump dial: its name and the icon of its first row.
    val icon = items.firstOrNull { it.icon != null && it.tintIcon }?.icon
    val entry = if (title != null && inDial) {
        remember(title, dialLabel) { AuraSettingsDialGroupEntry(dialLabel ?: title, icon) }.also { it.icon = icon }
    } else {
        null
    }
    if (entry != null) {
        DisposableEffect(page, entry) {
            page.groups.add(entry)
            onDispose { page.groups.remove(entry) }
        }
    }
    val followLinePx = with(LocalDensity.current) { 24.dp.toPx() }
    // The square's colour: the index's palette, from where the group starts in it (fixed per group, never the cover).
    val colorSeed = title?.hashCode() ?: 0
    Column(Modifier.fillMaxWidth()) {
        title?.let {
            Box(
                // Settings-search jump target (P22D): identity unless a search result was just tapped.
                modifier = rememberSettingsJumpAnchor(settingsJumpWash(skin))
                    .then(
                        if (entry != null) {
                            Modifier
                                .semantics { this[AuraSettingsDialGroupKey] = entry }
                                .then(
                                    if (page.jumpShown) {
                                        Modifier.onGloballyPositioned { c ->
                                            entry.top = c.positionInRoot().y
                                            page.follow(followLinePx)
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                        } else {
                            Modifier
                        },
                    )
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 7.dp)
                    // The capitals are only drawn: TalkBack and the settings search read the title as the page wrote it.
                    .clearAndSetSemantics {
                        text = AnnotatedString(it)
                        heading()
                    },
            ) {
                Text(
                    text = it.uppercase(),
                    style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
                    color = skin.inkMuted,
                    maxLines = 3,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AuraGlassCorner))
                .background(AuraSearchSolidFill),
        ) {
            items.forEachIndexed { index, item ->
                val shape = if (item.isHighlighted) AuraShapes.Highlight else RectangleShape
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(),
                    shape = shape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (item.isHighlighted) skin.highlightFill else Color.Transparent
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    border = if (item.isHighlighted) BorderStroke(1.dp, skin.highlightLine) else null
                ) {
                    AuraSettingsDialRow(
                        page = page,
                        item = item,
                        scrollState = scrollState,
                        skin = skin,
                        squareFill = AuraDialSquareColors[(colorSeed + index).mod(AuraDialSquareColors.size)],
                    )
                }
                if (index < items.size - 1 && !item.isHighlighted && !items[index + 1].isHighlighted) {
                    Spacer(
                        Modifier
                            .padding(start = if (item.icon != null) 54.dp else 12.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(skin.hairline)
                    )
                }
            }
        }
    }
}

/**
 * One setting in «C · Dial»: the coloured square (a service logo keeps its own picture), the title over its grey
 * description, the row's own control on the right, and its choice inside the plate — the row's [Material3SettingsItem.choices],
 * or the options of the page's dialog it opened.
 */
@Composable
private fun AuraSettingsDialRow(
    page: AuraSettingsDialPage,
    item: Material3SettingsItem,
    scrollState: ScrollState?,
    skin: AuraSettingsSkin,
    squareFill: Color,
) {
    val token = remember { Any() }
    val open = page.inline[token]
    val choices = item.choices
    val inlineSegments = choices != null && choices.options.size == 2
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                // Settings-search jump target (P22D): identity unless a search result was just tapped.
                .then(rememberSettingsJumpAnchor(settingsJumpWash(skin)))
                .fillMaxWidth()
                // A row without its own action (its control is inside it, «Alta | Ahorro») is not a disabled button for TalkBack.
                .then(
                    if (item.onClick != null || open != null) {
                        Modifier.clickable(
                            enabled = item.enabled,
                            onClick = {
                                if (open != null) {
                                    open.onDismiss()
                                } else {
                                    page.arm(token)
                                    item.onClick?.invoke()
                                }
                            }
                        )
                    } else {
                        // TalkBack still reads the row's name with the control inside it (the control keeps its own node).
                        Modifier.semantics(mergeDescendants = true) {}
                    }
                )
                .then(if (scrollState != null) Modifier.scrollToOnHighlight(scrollState, item.isHighlighted) else Modifier)
                .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item.icon?.let { icon ->
                val square: @Composable () -> Unit = {
                    if (item.tintIcon) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (item.enabled) squareFill else squareFill.copy(alpha = 0.38f)),
                        ) {
                            Icon(
                                painter = icon,
                                contentDescription = null,
                                tint = if (item.enabled) Color.White else Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        Image(
                            painter = icon,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = if (item.enabled) 1f else 0.38f,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(item.iconShape ?: RoundedCornerShape(8.dp)),
                        )
                    }
                }
                // The novelty dot (Transición suave) sits on the square.
                if (item.showBadge) {
                    BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.error) }) { square() }
                } else {
                    square()
                }
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                ProvideTextStyle(
                    AuraType.RowTitle.copy(color = if (!item.enabled) skin.ink.copy(alpha = 0.38f) else skin.ink)
                ) {
                    item.title()
                }
                item.description?.let { desc ->
                    Spacer(modifier = Modifier.height(2.dp))
                    // Same rule as the sheet: a description that says why the row is off stays legible.
                    val dimDescription = !item.enabled && !item.keepDescriptionLegible
                    ProvideTextStyle(
                        AuraType.RowSubtitle.copy(color = if (dimDescription) skin.ink.copy(alpha = 0.38f) else skin.inkMuted)
                    ) {
                        desc()
                    }
                }
                // Two options: the «Alta | Ahorro» control, always in the row.
                if (inlineSegments && choices != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    AuraSettingsDialSegments(
                        labels = choices.options,
                        selected = choices.selected,
                        enabled = item.enabled,
                        onSelect = choices.onSelect,
                    )
                }
            }

            item.trailingContent?.let { trailing ->
                Spacer(modifier = Modifier.width(8.dp))
                trailing()
            }

            // A row that leads somewhere keeps its chevron; one whose options are open below it points up.
            if (item.trailingContent == null && (item.onClick != null || open != null)) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = if (open != null) AuraIcons.ChevronDown else AuraIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (item.enabled) skin.chevron else skin.chevron.copy(alpha = skin.chevron.alpha * 0.38f),
                    modifier = Modifier
                        .size(20.dp)
                        .then(if (open != null) Modifier.rotate(180f) else Modifier),
                )
            }
        }

        // More than two options: the tiles, under the row and inside its plate.
        when {
            open != null -> AuraSettingsDialOptions(
                labels = open.labels,
                descriptions = open.descriptions,
                selected = open.selected,
                enabled = item.enabled,
                onSelect = open.onSelect,
            )
            choices != null && !inlineSegments -> AuraSettingsDialOptions(
                labels = choices.options,
                descriptions = null,
                selected = choices.selected,
                enabled = item.enabled,
                onSelect = choices.onSelect,
            )
        }
    }
}

/** Two options side by side, the chosen one a white pill (the index's «Alta | Ahorro»); each option a 48 dp radio button. */
@Composable
private fun AuraSettingsDialSegments(
    labels: List<String>,
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val trackShape = RoundedCornerShape(10.dp)
    val cellShape = RoundedCornerShape(8.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(Color.Black.copy(alpha = 0.22f))
            .padding(2.dp)
            .selectableGroup(),
    ) {
        labels.forEachIndexed { index, label ->
            val chosen = index == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(cellShape)
                    .then(if (chosen) Modifier.background(AuraDialOnFill) else Modifier)
                    .selectable(selected = chosen, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(index) })
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Text(
                    text = label,
                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = if (chosen) AuraDialOnInk else AuraPalette.OnGround.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
    }
}

/**
 * A choice's options inside the plate: two options as [AuraSettingsDialSegments], more as tiles — two per line when every
 * name is short and keeps room at the user's font size, otherwise one per line (a long name such as «Cruce natural (una baja
 * mientras la otra sube)» is never cut); the chosen one teal with a check.
 */
@Composable
private fun AuraSettingsDialOptions(
    labels: List<String>,
    descriptions: List<String>?,
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    if (labels.size == 2 && descriptions == null) {
        Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
            AuraSettingsDialSegments(labels = labels, selected = selected, enabled = enabled, onSelect = onSelect)
        }
        return
    }
    val tileShape = RoundedCornerShape(12.dp)
    BoxWithConstraints(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
        val shortNames = labels.all { it.length <= SHORT_OPTION_CHARS }
        val columns = if (descriptions == null && shortNames && (maxWidth - 8.dp) / 2 >= 132.dp * LocalDensity.current.fontScale) 2 else 1
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
        ) {
            labels.indices.chunked(columns).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    line.forEach { index ->
                        val chosen = index == selected
                        val ink = if (chosen) AuraPalette.OnAccent else AuraPalette.OnGround
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clip(tileShape)
                                .background(if (chosen) AuraPalette.Teal else AuraPalette.SurfaceFill)
                                .selectable(selected = chosen, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(index) })
                                .heightIn(min = AuraSpacing.MinTouchTarget)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = labels[index],
                                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                                    color = ink,
                                )
                                descriptions?.getOrNull(index)?.let { description ->
                                    Text(
                                        text = description,
                                        style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 15.sp),
                                        color = ink.copy(alpha = 0.75f),
                                    )
                                }
                            }
                            if (chosen) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = AuraIcons.Check,
                                    contentDescription = null,
                                    tint = ink,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    // A last line with one tile keeps the tile at half width.
                    if (line.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Longest option name (characters) that still shares its line with another tile. */
private const val SHORT_OPTION_CHARS = 16

/**
 * For [EnumDialog]: the row of an Ajustes page in «C · Dial» whose tap opened the dialog being composed, or null — then the
 * dialog opens as a window, as before (any other page, the TV, a dialog not opened by a row tap).
 */
@Composable
internal fun rememberAuraSettingsInlineRow(): Any? {
    val page = LocalAuraSettingsDialPage.current ?: return null
    return remember(page) { page.claimArmedRow() }
}

/**
 * For [EnumDialog]: shows its options in [row] instead of a window while the dialog is open. Back closes them, as it closed
 * the window.
 */
@Composable
internal fun AuraSettingsInlineChoiceHost(
    row: Any,
    labels: List<String>,
    descriptions: List<String>?,
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val page = LocalAuraSettingsDialPage.current ?: return
    val choice = AuraSettingsInlineChoice(labels, descriptions, selected, onSelect, onDismiss)
    SideEffect { page.inline[row] = choice }
    DisposableEffect(page, row) {
        onDispose { page.inline.remove(row) }
    }
    BackHandler(onBack = onDismiss)
}
