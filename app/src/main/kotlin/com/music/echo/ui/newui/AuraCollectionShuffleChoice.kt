package iad1tya.echo.music.ui.newui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.SmartMixIntroShownKey
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.devicesync.RemotePlayback
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.SmartMix
import iad1tya.echo.music.playback.SmartMixWeave
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.tv.TvMenuPanel
import iad1tya.echo.music.ui.utils.rememberIsTvShell
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.LikedSmartMixViewModel

/**
 * Registry row 2082: the «Aleatorio» of a collection's header. In «Me gusta» a tap opens the choice of an own list
 * («Aleatorio» / «Mezcla inteligente», with the one-time comparison sheet); every other collection shuffles straight away.
 *
 * [button] draws the caller's own button. While the mix builds it stays enabled and ignores taps (row 897).
 */
@Composable
internal fun AuraCollectionShuffleChoice(
    contextId: String?,
    queueTitle: String,
    songs: List<Song>,
    played: Set<String>,
    onShuffleClick: () -> Unit,
    startShuffle: (resetMemory: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    button: @Composable (onClick: () -> Unit, busy: Boolean, modifier: Modifier) -> Unit,
) {
    if (contextId != ShuffleContexts.LIKED) {
        button(onShuffleClick, false, modifier)
        return
    }
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val viewModel: LikedSmartMixViewModel = hiltViewModel()
    val building by viewModel.building.collectAsState()
    val tvShell = rememberIsTvShell()
    var menu by remember { mutableStateOf(false) }
    var intro by rememberSaveable { mutableStateOf(false) }
    val (introShown, setIntroShown) = rememberPreference(SmartMixIntroShownKey, false)

    val onSmartMixClick = rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = songs.count { it.id in played },
        totalCount = songs.size,
    ) { resetMemory ->
        // While this device controls another one the queue goes there without its own order: the ordinary shuffle (as in an own list).
        if (RemotePlayback.active) {
            startShuffle(resetMemory)
            return@rememberShuffleMemoryPrompt
        }
        val heard = ShuffleContexts.seedPlayedIds(
            resetMemory = resetMemory,
            songIds = songs.map { it.id },
            shufflePlayed = played,
            playTimeMs = { 0L },
        )
        // A queue the user starts while the mix builds wins, and the late mix is dropped.
        val generationAtTap = playerConnection.service.queueGeneration
        val tapNotice = Toast.makeText(context, R.string.smart_mix_desc, Toast.LENGTH_SHORT).also { it.show() }
        viewModel.build(songs, heard, playerConnection.service::isSongFullyCached) { items, suggestions ->
            if (playerConnection.service.queueGeneration != generationAtTap || RemotePlayback.active) return@build
            tapNotice.cancel()
            val notice = when {
                suggestions == 0 -> {
                    val nothingLooked = if (items.isEmpty()) !songs.all { it.id in heard } else SmartMixWeave.suggestionCount(items.size) == 0
                    if (nothingLooked) R.string.smart_mix_too_few else R.string.smart_mix_none
                }
                suggestions == items.size -> R.string.smart_mix_all_heard_short
                else -> R.string.smart_mix_started_short
            }
            if (suggestions == 0) {
                startShuffle(resetMemory)
            } else {
                playerConnection.playQueue(SmartMix.likedQueue(queueTitle, items, songs.map { it.toMediaItem() }))
            }
            Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
        }
    }

    val pickShuffle = {
        ActionLog.tap(ActionId.LPL_SHUFFLE)
        menu = false
        intro = false
        onShuffleClick()
    }
    val pickSmartMix = {
        ActionLog.tap(ActionId.LPL_SMART_MIX)
        menu = false
        intro = false
        onSmartMixClick()
    }

    Box(modifier) {
        button(
            {
                if (!building) {
                    ActionLog.tap(ActionId.LPL_SMART_MIX_MENU)
                    if (!introShown && !tvShell) {
                        setIntroShown(true)
                        intro = true
                    } else {
                        menu = true
                    }
                }
            },
            building,
            Modifier.fillMaxWidth(),
        )
        if (intro) {
            AuraSmartMixIntroSheet(
                total = songs.size,
                unheard = songs.count { it.id !in played },
                onPickShuffle = pickShuffle,
                onPickSmartMix = pickSmartMix,
                onUnderstood = { intro = false; menu = true },
                onDismiss = { intro = false },
            )
        }
        val options = listOf(
            Triple(R.string.shuffle, R.string.shuffle_plain_desc, pickShuffle),
            Triple(R.string.smart_mix, R.string.smart_mix_desc, pickSmartMix),
        )
        if (tvShell) {
            TvMenuPanel(
                visible = menu,
                onDismiss = { menu = false },
                content = {
                    Material3MenuGroup(
                        options.map { (title, desc, pick) ->
                            Material3MenuItemData(
                                title = { Text(stringResource(title), maxLines = 1, overflow = AuraDefaultOverflow) },
                                description = { Text(stringResource(desc), maxLines = 2, overflow = AuraDefaultOverflow) },
                                onClick = pick,
                            )
                        },
                    )
                },
            )
        } else {
            AuraGlassMenu(expanded = menu, onDismissRequest = { menu = false }) {
                options.forEach { (title, desc, pick) ->
                    AuraShuffleChoiceCard(
                        title = stringResource(title),
                        description = stringResource(desc),
                        accent = title == R.string.smart_mix,
                        onClick = pick,
                    )
                }
            }
        }
    }
}
