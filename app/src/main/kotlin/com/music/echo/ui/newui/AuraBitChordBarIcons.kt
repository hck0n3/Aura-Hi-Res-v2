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
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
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
     * Apple Music Library tab: stacked album cards with a beamed ♫ cutout (owner 2026-12-11).
     * Solid fill so the nav tint (active / inactive) colours the whole glyph; EvenOdd punches the notes.
     */
    val Library: ImageVector by lazy {
        ImageVector.Builder(
            name = "aura_apple_tab_library",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // Owner 2026-12-11: the stack was narrower than the other tab glyphs. Scale about the centre so the
            // cards and the ♫ fill more of the 24 dp cell without changing the drawing.
            group(name = "libraryWide", pivotX = 12f, pivotY = 12f, scaleX = 1.28f, scaleY = 1.06f) {
                path(
                    fill = ink,
                    pathFillType = PathFillType.EvenOdd,
                ) {
                    // Top short bar (y≈2).
                    libraryRoundedRect(8f, 1.8f, 8f, 2.15f, 1.05f)
                    // Mid bar (y≈4.5).
                    libraryRoundedRect(6.2f, 4.25f, 11.6f, 2.25f, 1.1f)
                    // Main card (x=5..19, y=7..22).
                    libraryRoundedRect(5f, 7f, 14f, 15f, 2.4f)
                    // Beamed eighth notes (♫), tilted slightly up-right — transparent hole.
                    libraryBeamedNotesHole()
                }
            }
        }.build()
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

    private fun PathBuilder.libraryRoundedRect(x: Float, y: Float, w: Float, h: Float, r: Float) {
        moveTo(x + r, y)
        horizontalLineTo(x + w - r)
        arcToRelative(r, r, 0f, false, true, r, r)
        verticalLineTo(y + h - r)
        arcToRelative(r, r, 0f, false, true, -r, r)
        horizontalLineTo(x + r)
        arcToRelative(r, r, 0f, false, true, -r, -r)
        verticalLineTo(y + r)
        arcToRelative(r, r, 0f, false, true, r, -r)
        close()
    }

    /** Solid ♫ silhouette for EvenOdd cutout inside the main card (viewBox 24). */
    private fun PathBuilder.libraryBeamedNotesHole() {
        // Left note head (oval).
        moveTo(8.35f, 17.35f)
        arcToRelative(1.65f, 1.25f, 0f, true, true, 3.3f, 0f)
        arcToRelative(1.65f, 1.25f, 0f, true, true, -3.3f, 0f)
        close()
        // Right note head (higher / further right — slight tilt).
        moveTo(13.0f, 16.05f)
        arcToRelative(1.65f, 1.25f, 0f, true, true, 3.3f, 0f)
        arcToRelative(1.65f, 1.25f, 0f, true, true, -3.3f, 0f)
        close()
        // Left stem.
        moveTo(11.2f, 16.4f)
        lineTo(11.85f, 10.05f)
        horizontalLineToRelative(0.85f)
        lineTo(12.05f, 16.55f)
        close()
        // Right stem.
        moveTo(15.85f, 15.1f)
        lineTo(16.55f, 8.85f)
        horizontalLineToRelative(0.85f)
        lineTo(16.7f, 15.25f)
        close()
        // Beam joining the stems.
        moveTo(11.85f, 10.05f)
        lineTo(16.55f, 8.85f)
        lineTo(16.7f, 10.25f)
        lineTo(12.0f, 11.45f)
        close()
    }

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
