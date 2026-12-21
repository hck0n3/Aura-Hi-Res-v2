package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.releaseradar.NovedadesDot
import iad1tya.echo.music.ui.screens.Screens

/** Owner 2026-12-21: the Novedades tab's dot ([NovedadesDot]) — new releases found since the last visit, not seen yet. */
@Composable
internal fun rememberNovedadesDot(): Boolean {
    val context = LocalContext.current.applicationContext
    val database = LocalDatabase.current
    val flow = remember(database) { NovedadesDot.flow(context, database) }
    // The guest never runs the radar (its state is the owner's).
    return flow.collectAsState(initial = false).value && !iad1tya.echo.music.utils.GuestProfile.active
}

/** Whether [screen]'s cell carries the dot: Novedades only, and not while it is the tab on screen. */
internal fun auraNavShowsDot(screen: Screens, selected: Boolean, novedadesDot: Boolean): Boolean =
    novedadesDot && !selected && screen == Screens.Novedades

/** A small accent dot at the glyph's top-end corner; drawn only (no layout change), nothing when [show] is false. */
internal fun Modifier.auraNavDot(show: Boolean): Modifier = if (!show) this else drawWithContent {
    drawContent()
    val radius = 3.5.dp.toPx()
    drawCircle(color = AuraPalette.Teal, radius = radius, center = Offset(size.width - radius, radius))
}
