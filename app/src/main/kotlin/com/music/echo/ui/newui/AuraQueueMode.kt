package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.QueueModeKey
import iad1tya.echo.music.reco.QueueMode
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference

/**
 * The queue's «Conocidas / Mezcla / Descubrir» pill: what the infinite queue leans towards. Same look and
 * menu as [AuraStyleFollowRow]. The choice is stored, and [onPick] lets the queue re-judge what it has
 * already added.
 */
@Composable
internal fun AuraQueueModeRow(
    onPick: (QueueMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    var stored by rememberPreference(QueueModeKey, QueueMode.BLEND.pref)
    val mode = QueueMode.fromPref(stored)
    var expanded by remember { mutableStateOf(false) }
    val labels = mapOf(
        QueueMode.FAMILIAR to stringResource(R.string.queue_mode_familiar),
        QueueMode.BLEND to stringResource(R.string.queue_mode_blend),
        QueueMode.DISCOVER to stringResource(R.string.queue_mode_discover),
    )
    val description = stringResource(R.string.queue_mode_cd)
    Box(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .tvFocusable(rememberAuraTvFocus(), AuraShapes.Pill)
                .clip(AuraShapes.Pill)
                .background(AuraPalette.SurfaceFill)
                .auraClickableInternal(onClick = { ActionLog.tap(ActionId.QUEUE_MODE_OPEN); expanded = true }, contentDescription = description)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                text = labels.getValue(mode),
                style = AuraType.Chip,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            AuraIconGlyph(
                icon = AuraIcons.ChevronDown,
                contentDescription = null,
                size = 14.dp,
                tint = AuraPalette.OnGroundMuted,
            )
        }
        AuraGlassMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            QueueMode.entries.forEach { option ->
                val check: (@Composable () -> Unit)? = if (option == mode) {
                    { AuraIconGlyph(icon = AuraIcons.Check, contentDescription = null, size = 16.dp) }
                } else {
                    null
                }
                DropdownMenuItem(
                    text = { Text(labels.getValue(option), color = AuraPalette.OnGround, style = AuraType.Chip) },
                    trailingIcon = check,
                    onClick = {
                        ActionLog.tap(ActionId.QUEUE_MODE_PICK)
                        expanded = false
                        stored = option.pref
                        onPick(option)
                    },
                )
            }
        }
    }
}
