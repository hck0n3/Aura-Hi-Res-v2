package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import iad1tya.echo.music.R
import kotlinx.coroutines.delay

/** A cover that arrives sooner than this never shows Aura's first: no logo flash on every song change. */
internal const val AURA_BRAND_COVER_DELAY_MS = 400L

/**
 * Row 1970 (owner 2026-12-21): the image he gave, for a song whose cover is still loading on a slow connection or that has none.
 * The full player draws the original file (2048 px); [small] covers draw a closer crop of it, so the rings read at 40 dp.
 * Coil decodes it off the main thread at the size drawn and keeps it in memory.
 */
@Composable
internal fun AuraBrandCover(modifier: Modifier = Modifier, small: Boolean = false) {
    AsyncImage(
        model = if (small) R.drawable.aura_cover_small else R.drawable.aura_cover,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

/**
 * Whether [AuraBrandCover] stands in for the cover of [key]: at once when there is none to ask for ([missing]), and after
 * [AURA_BRAND_COVER_DELAY_MS] while no picture is [drawn] yet.
 */
@Composable
internal fun rememberAuraBrandCoverDue(key: Any?, missing: Boolean, drawn: Boolean): Boolean {
    var slow by remember(key) { mutableStateOf(false) }
    if (!missing && !drawn && !slow) {
        LaunchedEffect(key) {
            delay(AURA_BRAND_COVER_DELAY_MS)
            slow = true
        }
    }
    return missing || (slow && !drawn)
}
