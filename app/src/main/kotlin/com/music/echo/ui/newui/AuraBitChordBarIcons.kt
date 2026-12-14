/*
 * Row 1027 (owner 2026-12-09): «el mini reproductor y la barra de abajo exactamente igual al de BitChord, clonarlo hasta con sus
 * mismos iconos y comportamiento».
 * Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0): sharedUi/.../ui/icons/BitChordIcons.kt (Home, TabExplore,
 * TabLibrary, TabSearch — the last three are outlines of Flutter's cupertino_icons font, MIT, as BitChord notes) and
 * sharedUi/.../composeResources/drawable/ic_player_next.xml / ic_player_previous.xml (the mini player's skip glyphs).
 * BitChord's Radio tab glyph and its Listen Together icon are Apple SF Symbols, which Aura cannot use: Escuchar juntos takes
 * Material's Rounded Groups (Apache-2.0), the closest solid glyph.
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.screens.Screens

/**
 * BitChord's tab bar and mini player glyphs. Selection is carried by tint alone (the same glyph white or at 65 %), as in
 * BitChord: there are no outlined / filled pairs. Black on purpose; the `Icon` tint colours them.
 */
internal object AuraBitChordBarIcons {
    private val ink = SolidColor(Color.Black)

    /** BitChord's one solid house: filled and stroked with the same round-joined path, which rounds every corner. */
    val Home: ImageVector by lazy {
        ImageVector.Builder(
            name = "aura_bc_home",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(
                fill = ink,
                stroke = ink,
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4.05f)
                lineTo(19.75f, 11.35f)
                lineTo(19.75f, 19.65f)
                lineTo(14.95f, 19.65f)
                lineTo(14.95f, 15.6f)
                lineTo(9.05f, 15.6f)
                lineTo(9.05f, 19.65f)
                lineTo(4.25f, 19.65f)
                lineTo(4.25f, 11.35f)
                close()
            }
        }.build()
    }

    /** cupertino_icons square_grid_2x2 with its counters dropped (BitChord's Explore). */
    val Explore: ImageVector by lazy {
        fontGlyph(
            "aura_bc_tab_explore",
            "M99.5 230.24Q58.5 230.24 58.5 188.24V93.24Q58.5 51.24 99.5 51.24H197.5Q238.5 51.24 238.5 93.24V188.24Q238.5 230.24 197.5 230.24Z" +
                "M314.5 230.24Q273.5 230.24 273.5 188.24V93.24Q273.5 51.24 314.5 51.24H412.5Q453.5 51.24 453.5 93.24V188.24Q453.5 230.24 412.5 230.24Z" +
                "M99.5 445.24Q58.5 445.24 58.5 403.24V307.24Q58.5 266.24 99.5 266.24H197.5Q238.5 266.24 238.5 307.24V403.24Q238.5 445.24 197.5 445.24Z" +
                "M314.5 445.24Q273.5 445.24 273.5 403.24V307.24Q273.5 266.24 314.5 266.24H412.5Q453.5 266.24 453.5 307.24V403.24Q453.5 445.24 412.5 445.24Z",
        )
    }

    /**
     * cupertino_icons square_stack_fill (BitChord's Library) with a beamed note cut out of its square, drawn for Aura: owner
     * 2026-12-12, «el botón de biblioteca exacto igual al que tiene Apple Music» (his capture: the stack with ♫ on its front).
     */
    val Library: ImageVector by lazy {
        fontGlyph(
            "aura_bc_tab_library",
            "M154 27.24Q156 0.24 185 0.24H322Q352 0.24 353 27.24Z" +
                "M116 87.24Q121 56.24 150 56.24H356Q385 56.24 390 87.24Z" +
                "M133 500.24Q66 500.24 66 434.24V187.24Q66 121.24 133 121.24H378Q446 121.24 446 187.24V434.24Q446 500.24 385 500.24Z" +
                "M236 387L236 267L336 246L336 341A40 30 0 1 0 356 367L356 200L216 229L216 361A40 30 0 1 0 236 387Z",
            PathFillType.EvenOdd,
        )
    }

    /** cupertino_icons search (BitChord's Search). */
    val Search: ImageVector by lazy {
        fontGlyph(
            "aura_bc_tab_search",
            "M219 374.24Q151 374.24 102.5 325.74Q54 277.24 54 209.24Q54 141.24 102.5 92.74Q151 44.24 219 44.24Q287 44.24 335.5 92.74Q384 141.24 384 209.24Q384 264.24 350 309.24L451 410.24Q458 417.24 458 427.24Q458 438.24 451 445.24Q444 452.24 434 452.24Q423 452.24 416 445.24L315 343.24Q271 374.24 219 374.24Z" +
                "M128 300.24Q166 338.24 219 338.24Q272 338.24 310 300.24Q348 262.24 348 209.24Q348 156.24 310 118.24Q272 80.24 219 80.24Q166 80.24 128 118.24Q90 156.24 90 209.24Q90 262.24 128 300.24Z",
        )
    }

    /** BitChord's `ic_player_next`: two rounded arrowheads (drawn at 25 dp). */
    val SkipNext: ImageVector by lazy {
        skipGlyph(
            "aura_bc_next",
            "M144.5,207.9 L462.0,434.4 A56,56 0 0 1 462.0,525.6 L144.5,752.1 A56,56 0 0 1 55.9,706.5 L55.9,253.5 A56,56 0 0 1 144.5,207.9 Z " +
                "M563.7,207.9 L881.3,434.4 A56,56 0 0 1 881.3,525.6 L563.7,752.1 A56,56 0 0 1 475.2,706.5 L475.2,253.5 A56,56 0 0 1 563.7,207.9 Z",
        )
    }

    /** BitChord's `ic_player_previous`, the same arrowheads facing back. */
    val SkipPrevious: ImageVector by lazy {
        skipGlyph(
            "aura_bc_previous",
            "M814.2,207.9 L496.7,434.4 A56,56 0 0 0 496.7,525.6 L814.2,752.1 A56,56 0 0 0 902.7,706.5 L902.7,253.5 A56,56 0 0 0 814.2,207.9 Z " +
                "M398.3,207.9 L80.7,434.4 A56,56 0 0 0 80.7,525.6 L398.3,752.1 A56,56 0 0 0 486.8,706.5 L486.8,253.5 A56,56 0 0 0 398.3,207.9 Z",
        )
    }

    /** A filled glyph outline in the font's 512-unit em box (BitChord's `fontGlyph`). */
    private fun fontGlyph(name: String, pathData: String, fillType: PathFillType = PathFillType.NonZero): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 512f, viewportHeight = 512f,
        ).addPath(pathData = addPathNodes(pathData), pathFillType = fillType, fill = ink).build()

    /** Squashed to 0.85 of its height about the centre, as BitChord's `MiniPlayerNextGlyph` draws it. */
    private fun skipGlyph(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 40.dp, defaultHeight = 40.dp,
            viewportWidth = 960f, viewportHeight = 960f,
        ).addGroup(pivotY = 480f, scaleY = 0.85f)
            .addPath(pathData = addPathNodes(pathData), fill = ink)
            .clearGroup()
            .build()
}

/**
 * The new design's tab glyphs: BitChord's glyph for the equivalent tab — Inicio its Home, Novedades its Explore (the new
 * releases live there), Biblioteca its Library, Buscar its Search — and, for Escuchar juntos, which BitChord has no tab for,
 * Material's Rounded Groups. Exhaustive like [auraNavIcon]: a new destination without a glyph does not compile.
 */
internal fun auraNewDesignNavIcon(screen: Screens): ImageVector = when (screen) {
    Screens.Home -> AuraBitChordBarIcons.Home
    Screens.Novedades -> AuraBitChordBarIcons.Explore
    Screens.Radio -> AuraIcons.Radio
    Screens.Library -> AuraBitChordBarIcons.Library
    Screens.Search -> AuraBitChordBarIcons.Search
    Screens.ListenTogether -> Icons.Rounded.Groups
}
