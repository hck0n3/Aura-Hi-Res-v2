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
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.PhotoRetryGate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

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
 * [AURA_BRAND_COVER_DELAY_MS] while no picture is [drawn] yet. Once shown it stays through the retries (no blinking), and for
 * [fadeMs] more under a picture that fades in over it.
 */
@Composable
internal fun rememberAuraBrandCoverDue(key: Any?, missing: Boolean, drawn: Boolean, fadeMs: Long = 0L): Boolean {
    var shown by remember(key) { mutableStateOf(false) }
    var covered by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, missing, drawn) {
        when {
            missing -> {
                shown = true
                covered = false
            }
            !drawn -> {
                covered = false
                if (!shown) delay(AURA_BRAND_COVER_DELAY_MS)
                shown = true
            }
            shown -> {
                delay(fadeMs)
                covered = true
            }
        }
    }
    return missing || (shown && !(drawn && (covered || fadeMs == 0L)))
}

/**
 * Waits until a song's cover whose every address failed on network [epoch] is worth asking again: the network changed or became
 * validated (true), or the time for its [timed]th try without that went by (false): 1, 2, 4, 8 and 16 minutes, then only the network.
 */
internal suspend fun awaitAuraCoverRetry(epoch: Long, timed: Int): Boolean {
    val gains = NetworkState.validatedGains.value
    val changed = combine(NetworkState.epoch, NetworkState.validatedGains) { e, g -> e != epoch || g != gains }
    if (timed >= AURA_COVER_TIMED_RETRIES) return changed.first { it }
    return withTimeoutOrNull(PhotoRetryGate.RETRY_AFTER_MS shl timed) { changed.first { it } } != null
}

private const val AURA_COVER_TIMED_RETRIES = 5
