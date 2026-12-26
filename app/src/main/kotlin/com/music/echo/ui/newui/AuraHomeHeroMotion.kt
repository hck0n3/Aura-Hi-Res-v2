package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import iad1tya.echo.music.canvas.CanvasArtwork
import iad1tya.echo.music.ui.player.CanvasArtworkPlayer
import iad1tya.echo.music.ui.player.canvasStorefront
import iad1tya.echo.music.ui.screens.rememberAlbumCanvas
import iad1tya.echo.music.utils.NetworkState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/*
 * Row 2305 (owner 2026-12-26: «en Tu sonido de hoy, si la portada es animada, también allí se anima, para todas las plataformas»):
 * the photo of «Tu sonido de hoy» moves, on the phone (AuraHomeHero.kt) and on the TV (Inicio's backdrop), as it does on the PC.
 * Battery (rule 7): one loop, built only once Inicio has been shown for a moment, let go when it is not shown any more; the caller
 * holds it still under the top blur and behind the player.
 */

/** Once Inicio is shown, the wait before anything is looked up or built (row 1054's clip start). */
private const val AURA_HERO_LOOP_START_DELAY_MS = 400L

/** How long the loop stays mounted, paused, once it is not shown any more (row 1054's clip release). */
private const val AURA_HERO_LOOP_RELEASE_DELAY_MS = 1_000L

/** What the day's artist answered: [motion] null = they have none. */
private class AuraHeroArtistAnswer(val motion: CanvasArtwork?)

/**
 * The hero's moving picture: the day's artist's own motion background (the picture shown is theirs), else the animated cover of the
 * album the mix opens with; null while neither is known. The lookups, their caches and their «none» are the carousel's and the
 * album page's (rows 1038 / 1054).
 */
@Composable
private fun rememberAuraHomeHeroMotion(plan: AuraHomeHeroPlan): CanvasArtwork? {
    val context = LocalContext.current.applicationContext
    val leadId = plan.leadId
    // Asked again when the network changes: a page that could not be read is not remembered.
    val epoch by NetworkState.epoch.collectAsState()
    var answered by remember { mutableStateOf<String?>(null) }
    val answer by produceState(if (leadId == null) AuraHeroArtistAnswer(null) else null, leadId, epoch) {
        if (leadId == null) {
            value = AuraHeroArtistAnswer(null)
            return@produceState
        }
        if (value?.motion != null && answered == leadId) return@produceState
        if (answered != leadId) value = null
        answered = leadId
        value = AuraHeroArtistAnswer(AuraTopPicksSource.dayArtistMotion(context, leadId, plan.leadName.orEmpty(), plan.photo, canvasStorefront()))
    }
    val settled = answer ?: return null
    settled.motion?.let { return it }
    val song = plan.coverSong ?: return null
    return key(epoch) {
        rememberAlbumCanvas(
            albumTitle = song.album?.title ?: song.song.albumName,
            artistName = song.artists.firstOrNull()?.name,
            rememberNone = true,
        )
    }
}

/**
 * The loop over the hero's photo, which stays under it and is all there is until the first frame (or if there is no loop). Nothing
 * without [allowed] (the animated covers' switch, data saver, battery saver, heat: the caller's). [inView]: the hero is worth
 * keeping a player for; [atRest]: it may move now. [onLoop] hears whether the loop is up, from its first frame until it is let go.
 */
@Composable
internal fun AuraHomeHeroLoop(
    plan: AuraHomeHeroPlan,
    allowed: Boolean,
    inView: Boolean,
    atRest: Boolean,
    modifier: Modifier = Modifier,
    onLoop: (Boolean) -> Unit = {},
) {
    if (!allowed) return
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val shown = inView && lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
        !AuraCoverFocus.playerCoversPage
    // Looked up once Inicio has rested on screen; kept afterwards, so coming back asks nothing.
    var looked by remember { mutableStateOf(false) }
    var mounted by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        delay(if (shown) AURA_HERO_LOOP_START_DELAY_MS else AURA_HERO_LOOP_RELEASE_DELAY_MS)
        if (shown) {
            // Never asked for offline: that failure would be remembered as «none» for a while.
            NetworkState.online.first { it }
            looked = true
        }
        mounted = shown
    }
    if (!looked) return
    val loop = rememberAuraHomeHeroMotion(plan)?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() } ?: return
    if (!mounted) return
    val report by rememberUpdatedState(onLoop)
    // Afresh for another loop: the player gives its surface to the first one only.
    key(loop.preferredAnimationUrl) {
        var drawn by remember { mutableStateOf(false) }
        DisposableEffect(drawn) {
            report(drawn)
            onDispose { report(false) }
        }
        CanvasArtworkPlayer(
            primaryUrl = loop.animated,
            fallbackUrl = loop.videoUrl,
            isPlaying = shown && atRest,
            modifier = modifier,
            onFirstFrame = { drawn = true },
        )
    }
}
