package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.CrossfadeDjProKey
import iad1tya.echo.music.constants.CrossfadeDjTransitionKey
import iad1tya.echo.music.constants.DJ_PRO_OFFERED
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference

/**
 * Row 2376 (owner 2026-12-31): how songs are mixed, from the TV player's own button: «Transición DJ» or «DJ Pro», never both (row
 * 2371), the same two preferences as Ajustes ▸ Reproductor. A solid window in the middle; the remote lands on its first switch.
 */
@Composable
internal fun TvDjMenu(onDismiss: () -> Unit) {
    val (djSaved, saveDj) = rememberPreference(CrossfadeDjTransitionKey, false)
    val (djProSaved, saveDjPro) = rememberPreference(CrossfadeDjProKey, false)
    val djPro = djProSaved && DJ_PRO_OFFERED // row 2399
    TvMenuPanel(visible = true, onDismiss = onDismiss, centred = true, width = TvDjMenuWidth, content = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.tv_dj_title),
                style = TvType.TrackTitle,
                color = TvColors.OnGround,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
            )
            TvDjRow(stringResource(R.string.crossfade_dj_transition), stringResource(R.string.tv_dj_transition_line), (djSaved || djProSaved) && !djPro) { on ->
                ActionLog.tap(ActionId.TV_PLR_DJ_TRANSITION); saveDj(on); saveDjPro(false)
            }
            if (DJ_PRO_OFFERED) TvDjRow(stringResource(R.string.crossfade_dj_pro), stringResource(R.string.tv_dj_pro_line), djPro) { on ->
                ActionLog.tap(ActionId.TV_PLR_DJ_PRO); saveDjPro(on); saveDj(false)
            }
            Text(
                text = stringResource(if (DJ_PRO_OFFERED) R.string.tv_dj_one else R.string.tv_dj_when),
                style = TvType.CardSubtitle,
                color = TvColors.OnGroundMuted,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 4.dp),
            )
        }
    })
}

/**
 * The player's button that opens [TvDjMenu]: it says which of the two is on, and is lit then. Its row also holds «Letra», «Cola»,
 * «Vídeo» and «Información»: in a language where those are long, only the round icon fits and nothing is ever cut.
 */
@Composable
internal fun TvDjButton(transition: Boolean, pro: Boolean, onClick: () -> Unit) {
    val name = stringResource(if (pro) R.string.crossfade_dj_pro else R.string.tv_dj_button)
    val beside = intArrayOf(R.string.lyrics, R.string.queue, R.string.video, R.string.information).sumOf { stringResource(it).length }
    if (beside <= TV_DJ_NAMED_MAX_CHARS) {
        TvPillButton(text = name, icon = AuraIcons.Turntable, active = pro || transition, onClick = onClick)
    } else {
        TvCircleButton(icon = AuraIcons.Turntable, contentDescription = name, size = 34.dp, active = pro || transition, onClick = onClick)
    }
}

/** What the four names beside it add up to, at most, for its own to fit: 25 in Spanish leaves about 30 dp with «DJ Pro». */
private const val TV_DJ_NAMED_MAX_CHARS = 28

private val TvDjMenuWidth = 460.dp

@Composable
private fun TvDjRow(title: String, line: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) TvColors.OnFocus else TvColors.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(TvMenuRowShape)
            .background(if (focused) TvColors.OnGround else TvControls.Plate)
            .toggleable(value = on, interactionSource = interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TvType.CardTitle, color = ink)
            Text(line, style = TvType.CardSubtitle, color = ink.copy(alpha = 0.72f))
        }
        TvSwitch(on = on, focused = focused)
    }
}
