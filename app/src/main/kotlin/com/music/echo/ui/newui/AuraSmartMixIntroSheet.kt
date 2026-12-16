package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.playback.SmartMixWeave
import iad1tya.echo.music.ui.component.AuraModalBottomSheet
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Owner 2026-12-16, design B («Comparación la primera vez», registry 1391): the FIRST tap on a list's «Aleatorio» shows
 * «Aleatorio» and «Mezcla inteligente» side by side, with what each one plays. A card picks its mode (then its lap
 * question, as from the short menu); «Entendido» opens the short menu. The caller shows it once
 * ([iad1tya.echo.music.constants.SmartMixIntroShownKey]); never on the TV shell, which keeps its menu panel.
 *
 * [total] = the list's songs; [unheard] = those not heard in the mix's current lap. The number of new songs is the most the
 * mix weaves in ([SmartMixWeave.suggestionCount]); fewer may be found, hence «hasta». Below one slot the texts carry no numbers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuraSmartMixIntroSheet(
    total: Int,
    unheard: Int,
    onPickShuffle: () -> Unit,
    onPickSmartMix: () -> Unit,
    onUnderstood: () -> Unit,
    onDismiss: () -> Unit,
) {
    val newSongs = SmartMixWeave.suggestionCount(unheard)
    val shuffleText = if (total > 0) {
        pluralStringResource(R.plurals.smart_mix_intro_shuffle, total, total)
    } else {
        stringResource(R.string.smart_mix_intro_shuffle_plain)
    }
    val mixText = if (newSongs > 0) {
        pluralStringResource(R.plurals.smart_mix_intro_mix, newSongs, unheard, newSongs)
    } else {
        stringResource(R.string.smart_mix_intro_mix_plain)
    }

    // The same host as the download sheet: in-window glass over a dark ground with the overlay host, else the Material sheet.
    val skin = rememberAuraPanelSkin()
    val inWindowGlass = skin.darkGround && LocalOverlayHazeState.current != null && auraOverlayHostAvailable()

    val body: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.smart_mix_intro_title),
                style = AuraType.SheetTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SmartMixIntroCard(
                    title = stringResource(R.string.shuffle),
                    text = shuffleText,
                    accent = false,
                    onClick = onPickShuffle,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                SmartMixIntroCard(
                    title = stringResource(R.string.smart_mix),
                    text = mixText,
                    accent = true,
                    onClick = onPickSmartMix,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
            AuraDetailActionButton(
                icon = AuraIcons.Check,
                label = stringResource(R.string.smart_mix_intro_ok),
                accent = true,
                onClick = {
                    ActionLog.tap(ActionId.LPL_SMART_MIX_INTRO_OK)
                    onUnderstood()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.smart_mix_intro_note),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (inWindowGlass) {
        AuraInWindowDialog(
            visible = true,
            onDismiss = onDismiss,
            center = false,
            fullHeight = false,
        ) { body() }
    } else {
        AuraModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) { body() }
    }
}

/** One mode: its name and what it plays; the smart mix's card in the accent colour (the mockup's teal card). */
@Composable
private fun SmartMixIntroCard(
    title: String,
    text: String,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (accent) AuraPalette.Teal.copy(alpha = 0.08f) else AuraPalette.SurfaceFill)
            .border(1.dp, if (accent) AuraPalette.Teal.copy(alpha = 0.40f) else AuraPalette.SurfaceLine, shape)
            .auraClickableInternal(onClick = onClick, contentDescription = title)
            .padding(12.dp),
    ) {
        Text(
            text = title,
            style = AuraType.RowTitle,
            color = if (accent) AuraPalette.Teal else AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = text,
            style = AuraType.MiniArtist,
            color = if (accent) AuraPalette.OnGround else AuraPalette.OnGroundMuted,
        )
    }
}
