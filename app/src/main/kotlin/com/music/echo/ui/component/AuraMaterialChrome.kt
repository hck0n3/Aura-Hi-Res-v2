package iad1tya.echo.music.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import iad1tya.echo.music.ui.newui.AuraSpacing
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.auraGroundDepthPlate
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin

// ──────────────────────────────────────────────────────────────────────────────────────────────────
// SAME CHROME ON EVERY SCREEN (owner 2026-09-13: "muchas inconsistencias de diseño"). Screens that are
// still classic composables drew Material's own top bar and cards on top of the new UI. These drop-ins
// keep Material's parameters, so a call site only changes its name; with the new UI on they render the
// Aura bar (transparent over the Aura ground, Aura title type, Aura icon tints) and the Aura card
// (surface fill + hairline, no elevation). With the new UI off they are the exact Material components.
// ──────────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun auraPremium(): Boolean = rememberAuraPanelSkin().darkGround

/**
 * Row 1296 (review): the gate of [AuraTopAppBar]'s drawn plate (`perFrame`: the new design's dark, flat ground). A page that
 * paints its own flat ground, or stands on the theme's, paints it with [auraDrawnGround] under this gate, so it is the same
 * colour as that plate — also while the split player's two cards are darkened, when the composed [AuraPalette.Ground] is not.
 */
@Composable
internal fun auraDrawnGroundOn(): Boolean = auraPremium() && AuraPalette.GroundDrawnPerFrame

/** Row 1296 (review): [AuraPalette.GroundDrawn], read while drawing, behind this node when [on]; the modifier as it was otherwise. */
internal fun Modifier.auraDrawnGround(on: Boolean): Modifier = if (on) drawBehind { drawRect(AuraPalette.GroundDrawn) } else this

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun auraTopBarColors(perFrame: Boolean): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
    // Opaque ground, not transparent: no call site passes a scroll behavior, so a transparent pinned
    // bar let the scrolled content run under the title (seen on the equalizer, 2026-09-14).
    // Row 1065 (review 2): on the new design's flat ground only, the ground is painted behind the bar while drawing
    // ([AuraTopAppBar]), so it eases with the page; the old design and TV keep their fill.
    containerColor = if (perFrame) Color.Transparent else AuraPalette.Ground.copy(alpha = 0.94f),
    scrolledContainerColor = AuraPalette.GroundRaised,
    navigationIconContentColor = AuraPalette.OnGround,
    titleContentColor = AuraPalette.OnGround,
    actionIconContentColor = AuraPalette.OnGroundMuted,
)

/** The bar with no back button (the default): «C · Dial» draws its glass circle only around a real one. */
private val AuraNoNavigationIcon: @Composable () -> Unit = {}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = AuraNoNavigationIcon,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    // Review of row 1131: false on a page that paints its own FLAT ground, so its bar stays flat with it (no depth step).
    deepGround: Boolean = true,
) {
    val premium = auraPremium()
    val perFrame = premium && AuraPalette.GroundDrawnPerFrame
    val depthPlate = perFrame && deepGround
    // Row 1113 («C · Dial», owner 2026-12-12): on an Ajustes page the back button sits in a glass circle, as on the index,
    // and the page's jump dial hangs under the bar (on the phone, three groups or more). Every other screen: the bar alone.
    val dialPage = if (premium) LocalAuraSettingsDialPage.current else null
    val bar: @Composable () -> Unit = {
        TopAppBar(
            title = if (premium) {
                { ProvideTextStyle(AuraType.SheetTitle) { title() } }
            } else {
                title
            },
            // Row 1131: and the deep ground's depth over that plate, so the bar ends on the ground it covers.
            modifier = if (perFrame) modifier.drawBehind { drawRect(AuraPalette.GroundDrawn.copy(alpha = 0.94f)) }.then(if (depthPlate) Modifier.auraGroundDepthPlate { AuraPalette.GroundDrawn } else Modifier) else modifier,
            navigationIcon = if (dialPage != null && navigationIcon !== AuraNoNavigationIcon) {
                { AuraGlassBackCircle(navigationIcon) }
            } else {
                navigationIcon
            },
            actions = actions,
            windowInsets = windowInsets,
            colors = if (premium) auraTopBarColors(perFrame) else colors,
            scrollBehavior = scrollBehavior,
        )
    }
    if (dialPage == null) {
        bar()
    } else {
        Column {
            bar()
            AuraSettingsJumpDial(
                modifier = Modifier
                    // The bar's own ground continues behind the dial, so the page scrolls under both alike.
                    .drawBehind { drawRect((if (perFrame) AuraPalette.GroundDrawn else AuraPalette.Ground).copy(alpha = 0.94f)) }
                    .then(if (depthPlate) Modifier.auraGroundDepthPlate { AuraPalette.GroundDrawn } else Modifier)
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
    }
}

/**
 * Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): [AuraTopAppBar]'s plate on the new design's deep ground — the ground
 * at 94 % with its depth — behind a page's own Material bar when the page stands on the Ajustes ground
 * (`auraOnSettingsDeepGround`); the bar's container is transparent then. [on] false: the modifier as it was.
 */
@Composable
internal fun Modifier.auraSettingsBarPlate(on: Boolean): Modifier =
    if (on) drawBehind { drawRect(AuraPalette.GroundDrawn.copy(alpha = 0.94f)) }.auraGroundDepthPlate { AuraPalette.GroundDrawn } else this

/** «C · Dial»: the index's glass circle ([AuraPalette.SurfaceFill] + hairline) around the page's own back button. */
@Composable
private fun AuraGlassBackCircle(content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .padding(start = 4.dp)
            .size(AuraSpacing.MinTouchTarget)
            .clip(CircleShape)
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, CircleShape),
    ) {
        content()
    }
}

/**
 * Outlined action button with Material's parameters. New UI: one pill for every secondary action
 * (the equalizer mixed medium-rounded boxes and pills of random widths, 2026-09-14) — soft surface
 * fill, hairline, Aura ink. New UI off: the exact Material OutlinedButton.
 */
@Composable
fun AuraOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    if (!auraPremium()) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shape = shape,
            colors = colors,
            border = border,
            contentPadding = contentPadding,
            content = content,
        )
        return
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        enabled = enabled,
        shape = AuraShapes.Pill,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AuraPalette.SurfaceFill,
            contentColor = AuraPalette.OnGround,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = AuraPalette.OnGroundDisabled,
        ),
        border = BorderStroke(1.dp, AuraPalette.SurfaceLine),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun AuraCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!auraPremium()) {
        Card(modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border, content = content)
        return
    }
    // Row 1137: on an Ajustes page in «C · Dial» the card is a group's opaque plate.
    val dialPlate = auraSettingsDialOn()
    Card(
        modifier = modifier,
        shape = if (dialPlate) AuraSettingsDialPlateShape else AuraShapes.Card,
        colors = CardDefaults.cardColors(containerColor = if (dialPlate) AuraSettingsDialPlateFill else AuraPalette.SurfaceFill, contentColor = AuraPalette.OnGround),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = if (dialPlate) null else BorderStroke(1.dp, AuraPalette.SurfaceLine),
        content = content,
    )
}

@Composable
fun AuraCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!auraPremium()) {
        Card(onClick = onClick, modifier = modifier, enabled = enabled, shape = shape, colors = colors, elevation = elevation, border = border, content = content)
        return
    }
    // Row 1137: on an Ajustes page in «C · Dial» the card is a group's opaque plate.
    val dialPlate = auraSettingsDialOn()
    Card(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = if (dialPlate) AuraSettingsDialPlateShape else AuraShapes.Card,
        colors = CardDefaults.cardColors(containerColor = if (dialPlate) AuraSettingsDialPlateFill else AuraPalette.SurfaceFill, contentColor = AuraPalette.OnGround),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = if (dialPlate) null else BorderStroke(1.dp, AuraPalette.SurfaceLine),
        content = content,
    )
}
