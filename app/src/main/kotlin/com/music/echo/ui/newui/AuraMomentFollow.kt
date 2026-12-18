package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import iad1tya.echo.music.playback.SessionMoment
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Row 1690 — the queue says which moment the smart queue follows («Momento: Ejercicio»), the same chip and menu as «Siguiendo: …»
 * ([AuraStyleFollowRow]): tap to pick another moment or «Quitar». Shown only while a moment is active.
 */
@Composable
internal fun AuraMomentRow(
    active: SessionMoment.Active?,
    onPick: (SessionMoment.Moment?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (active == null) return
    var expanded by remember { mutableStateOf(false) }
    val description = stringResource(R.string.moment_cd)
    Box(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .tvFocusable(rememberAuraTvFocus(), AuraShapes.Pill)
                .clip(AuraShapes.Pill)
                .background(AuraPalette.SurfaceFill)
                .auraClickableInternal(onClick = { ActionLog.tap(ActionId.MOMENT_OPEN); expanded = true }, contentDescription = description)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.moment_label, momentName(active.moment)),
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
            @Composable
            fun option(label: String, selected: Boolean, onClick: () -> Unit) {
                val check: (@Composable () -> Unit)? = if (selected) {
                    { AuraIconGlyph(icon = AuraIcons.Check, contentDescription = null, size = 16.dp) }
                } else {
                    null
                }
                DropdownMenuItem(
                    text = { Text(label, color = AuraPalette.OnGround, style = AuraType.Chip) },
                    trailingIcon = check,
                    onClick = {
                        ActionLog.tap(ActionId.MOMENT_PICK)
                        expanded = false
                        onClick()
                    },
                )
            }
            SessionMoment.Moment.values().forEach { moment ->
                option(momentName(moment), active.moment == moment) { onPick(moment) }
            }
            HorizontalDivider(color = AuraPalette.OnGround.copy(alpha = 0.12f))
            option(stringResource(R.string.moment_remove), false) { onPick(null) }
        }
    }
}

@Composable
private fun momentName(moment: SessionMoment.Moment): String = when (moment) {
    SessionMoment.Moment.EXERCISE -> stringResource(R.string.moment_exercise)
    SessionMoment.Moment.FOCUS -> stringResource(R.string.moment_focus)
    SessionMoment.Moment.PARTY -> stringResource(R.string.moment_party)
    SessionMoment.Moment.RELAX -> stringResource(R.string.moment_relax)
}
