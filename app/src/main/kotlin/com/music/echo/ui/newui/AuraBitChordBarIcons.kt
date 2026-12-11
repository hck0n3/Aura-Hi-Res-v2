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
     * Biblioteca with the corchea on a stack (owner 2026-12-10): same silhouette as
     * `R.drawable.library_music_filled` — two stacked frames + the eighth note — not BitChord's empty
     * square_stack_fill.
     */
    val Library: ImageVector by lazy {
        ImageVector.Builder(
            name = "aura_bc_tab_library",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(fill = ink) {
                // Back frame (Material library_music filled).
                moveTo(18f, 21f)
                horizontalLineTo(3f)
                verticalLineTo(6f)
                horizontalLineToRelative(1f)
                verticalLineToRelative(14f)
                horizontalLineToRelative(14f)
                verticalLineTo(21f)
                close()
            }
            path(fill = ink) {
                // Front frame + note stem/head.
                moveTo(21f, 3f)
                verticalLineToRelative(15f)
                horizontalLineTo(6f)
                verticalLineTo(3f)
                horizontalLineTo(21f)
                close()
                moveTo(16f, 6f)
                horizontalLineToRelative(-3f)
                verticalLineToRelative(5.28f)
                curveTo(12.7f, 11.11f, 12.37f, 11f, 12f, 11f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
                reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
                verticalLineTo(8f)
                horizontalLineToRelative(2f)
                verticalLineTo(6f)
                close()
            }
        }.build()
    }

    /** BitChord's TabRadio: filled concentric broadcast arcs + centre dot. */
    val Radio: ImageVector by lazy {
        ImageVector.Builder(
            name = "aura_bc_tab_radio",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).addPath(
            pathData = addPathNodes(
                "M0,12C0,14.94 1.09,17.67 3.02,19.7C3.4,20.11 3.98,20.1 4.31,19.71C4.64,19.36 4.58,18.84 4.21,18.44C2.6,16.75 1.73,14.48 1.73,12C1.73,9.52 2.6,7.25 4.21,5.56C4.58,5.16 4.64,4.64 4.31,4.28C3.98,3.9 3.4,3.89 3.02,4.3C1.09,6.34 0,9.06 0,12Z" +
                    "M3.26,12C3.26,14.1 4,16.08 5.35,17.55C5.74,17.98 6.34,17.99 6.68,17.59C7.01,17.22 6.94,16.73 6.56,16.31C5.53,15.14 4.98,13.65 4.98,12C4.98,10.36 5.53,8.86 6.56,7.69C6.94,7.27 7.01,6.79 6.68,6.41C6.34,6.01 5.74,6.01 5.35,6.45C4,7.92 3.26,9.9 3.26,12Z" +
                    "M6.51,12C6.51,13.19 6.91,14.33 7.62,15.24C7.98,15.71 8.62,15.72 8.98,15.32C9.31,14.96 9.21,14.51 8.88,14.04C8.46,13.48 8.24,12.79 8.24,12C8.24,11.21 8.46,10.52 8.88,9.96C9.21,9.49 9.31,9.04 8.98,8.68C8.62,8.28 7.98,8.29 7.62,8.76C6.91,9.66 6.51,10.81 6.51,12Z" +
                    "M17.49,12C17.49,10.81 17.09,9.66 16.38,8.76C16.02,8.29 15.38,8.28 15.02,8.68C14.69,9.04 14.78,9.49 15.12,9.96C15.54,10.52 15.76,11.21 15.76,12C15.76,12.79 15.54,13.48 15.12,14.04C14.78,14.51 14.69,14.96 15.02,15.32C15.38,15.72 16.02,15.71 16.38,15.24C17.09,14.33 17.49,13.19 17.49,12Z" +
                    "M20.74,12C20.74,9.9 20,7.92 18.65,6.45C18.26,6.01 17.66,6.01 17.32,6.41C16.98,6.79 17.05,7.27 17.43,7.69C18.47,8.86 19.02,10.36 19.02,12C19.02,13.65 18.47,15.14 17.43,16.31C17.05,16.73 16.98,17.22 17.32,17.59C17.66,17.99 18.26,17.98 18.65,17.55C20,16.08 20.74,14.1 20.74,12Z" +
                    "M24,12C24,9.06 22.91,6.34 20.98,4.3C20.6,3.89 20.02,3.9 19.69,4.28C19.36,4.64 19.41,5.16 19.79,5.56C21.39,7.25 22.27,9.52 22.27,12C22.27,14.48 21.39,16.75 19.79,18.44C19.41,18.84 19.36,19.36 19.69,19.71C20.02,20.1 20.6,20.11 20.98,19.7C22.91,17.67 24,14.94 24,12Z" +
                    "M10.24,12.02C10.24,12.96 11.06,13.75 12.02,13.75C12.97,13.75 13.76,12.96 13.76,12C13.76,11.03 12.99,10.23 12.02,10.23C11.04,10.23 10.24,11.05 10.24,12.02Z",
            ),
            fill = ink,
        ).build()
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
    private fun fontGlyph(name: String, pathData: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 512f, viewportHeight = 512f,
        ).addPath(pathData = addPathNodes(pathData), fill = ink).build()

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
 * releases live there), Radio its broadcast arcs, Biblioteca the corchea-on-stack (owner), Buscar its Search — and, for
 * Escuchar juntos, which BitChord has no tab for, Material's Rounded Groups. Exhaustive like [auraNavIcon]: a new
 * destination without a glyph does not compile.
 */
internal fun auraNewDesignNavIcon(screen: Screens): ImageVector = when (screen) {
    Screens.Home -> AuraBitChordBarIcons.Home
    Screens.Novedades -> AuraBitChordBarIcons.Explore
    Screens.Radio -> AuraBitChordBarIcons.Radio
    Screens.Library -> AuraBitChordBarIcons.Library
    Screens.Search -> AuraBitChordBarIcons.Search
    Screens.ListenTogether -> Icons.Rounded.Groups
}
