package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.ui.component.BottomSheetState
import iad1tya.echo.music.ui.player.InlineLyricsView
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/*
 * «Letra bajo la portada» — owner 2026-12-13 (registry row 1196): «que actúe como actúa SimpMusic cuando pone las letras
 * llenándose letra por letra abajo de la portada, así tal cual como lo hace SimpMusic».
 *
 * Adapted from maxrave-dev/SimpMusic@0659635 (GPL-3.0), composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/
 * player/content/NowPlayingContentSpotify.kt: its now-playing page scrolls on below the cover and the controls into a card
 * that holds the lyrics in a box of a fixed 300 dp, with «Lyrics» on the left of its header and a button to the full-screen
 * lyrics on the right. Here the card is the new design's surface (the info cards' fill and hairline, [AuraLyricsFooter]) and
 * its lyrics are the player's own view ([InlineLyricsView]), so they follow the user's lyrics style — the «SimpMusic» one
 * (row 1195) fills letter by letter.
 */

/** SimpMusic's lyrics box: `Modifier.height(300.dp)`. */
internal val AURA_LYRICS_CARD_HEIGHT = 300.dp

/**
 * The card. [live] false keeps its size and draws no lyrics, so nothing ticks while it is scrolled away, the sheet is folded,
 * the queue covers it or the app is paused by the caller's rule.
 */
@Composable
internal fun AuraPlayerLyricsCard(
    live: Boolean,
    mediaMetadata: MediaMetadata?,
    positionProvider: () -> Long?,
    onOpenFullScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AuraShapes.Card)
            .background(AuraPalette.OnGround.copy(alpha = 0.06f))
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .padding(bottom = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.lyrics),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            AuraIconButton(
                icon = AuraIcons.Fullscreen,
                contentDescription = stringResource(R.string.cd_lyrics_full_screen),
                onClick = { ActionLog.tap(ActionId.PLR_LYRICS_CARD_FULL); onOpenFullScreen() },
                tint = AuraPalette.OnGround.copy(alpha = 0.7f),
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(AURA_LYRICS_CARD_HEIGHT)) {
            if (live) {
                AuraLyricsInk(playerFace = true) {
                    InlineLyricsView(
                        mediaMetadata = mediaMetadata,
                        showLyrics = true,
                        positionProvider = positionProvider,
                    )
                }
            }
        }
    }
}

/**
 * The drags the scrolling player cannot use itself. At the top, a pull DOWN still folds the player ([playerSheet], the sheet's
 * own connection, as on the cover); at the bottom, a push UP still opens the queue, the gesture the body had before it scrolled
 * (`openQueueOnSwipeUp` in AuraPlayer.kt, which a scrolling child no longer lets through).
 */
internal class AuraPlayerScrollConnection(
    private val playerSheet: NestedScrollConnection,
    private val queue: BottomSheetState,
    private val queueMayOpen: () -> Boolean,
) : NestedScrollConnection {
    private var queueFollows = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (queueFollows && source == NestedScrollSource.UserInput) {
            queue.dispatchRawDelta(available.y)
            return available
        }
        return playerSheet.onPreScroll(available, source)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && available.y < 0f && queueMayOpen()) {
            queueFollows = true
            queue.dispatchRawDelta(available.y)
            return available
        }
        return playerSheet.onPostScroll(consumed, available, source)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (queueFollows) {
            queueFollows = false
            queue.performFling(-available.y, null)
            return available
        }
        return playerSheet.onPreFling(available)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        playerSheet.onPostFling(consumed, available)
}
