/*
 * Row 1123 (owner 2026-12-13, Inicio «B · Portada y negro», the new design on a phone; mock16 `inicio.png`): under the day's photo
 * everything sits straight on the black ground, with thin separators and no cards — glass only on what floats (the account pill,
 * the mini, the bar) and on two round buttons (Pedir música's sparkle, the ✕ of «Tu año en Aura»). Here: the mood chips as solid
 * pills, «Pedir música» as a row and the row they share with Sorpréndeme (the colour tiles, Sorpréndeme and the pins are
 * [AuraHomePortadaQuickAccess], beside the pills they replace). The same data, actions, logs and conditions as before.
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R

/**
 * One of Inicio's mood chips ([AuraChip]); [solid] (row 1123, «B · Portada y negro», phone): the same chip as a solid dark pill
 * (no glass) — the accent while [selected]. Same tap, same selected state for TalkBack, 48 dp to touch. Row 1130 (Novedades
 * «A · Portada y negro»): the solid pill may lead with an [icon] (a drawable), as the type filters do.
 */
@Composable
internal fun AuraHomeMoodChip(text: String, selected: Boolean, onClick: () -> Unit, solid: Boolean, icon: Int? = null) {
    if (!solid) {
        AuraChip(text = text, selected = selected, onClick = onClick)
        return
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .widthIn(min = AuraSpacing.MinTouchTarget)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 5.dp)
            .clip(AuraShapes.Pill)
            .background(if (selected) AuraPalette.Teal else auraGlassTint())
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        val ink = if (selected) AuraPalette.OnAccent else AuraPalette.OnGround
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(painter = painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ink,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/**
 * «Pedir música» as a row on the ground between two separators: the round glass sparkle (the floating controls' own glass,
 * [auraTopControlGlass], 44 dp — the spinner while it searches), the name, what it does and ›. The whole row opens the same
 * sheet ([AuraMusicRequestCard]).
 */
@Composable
internal fun AuraHomePortadaRequestRow(loading: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.music_request_label)
    Column(modifier.fillMaxWidth()) {
        AuraDivider()
        AuraHomePortadaRow(
            title = label,
            detail = stringResource(R.string.music_request_card_subtitle),
            clickLabel = label,
            onClick = onClick,
            badge = Modifier.auraTopControlGlass(CircleShape),
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.OnGround)
            } else {
                Icon(
                    painter = painterResource(R.drawable.auto_awesome),
                    contentDescription = null,
                    tint = AuraPalette.OnGround,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        AuraDivider()
    }
}

/** One row of the ground: the round [badge] with its [icon], the [title] and its [detail], and ›; the row is the button. */
@Composable
internal fun AuraHomePortadaRow(
    title: String,
    detail: String,
    clickLabel: String,
    onClick: () -> Unit,
    badge: Modifier,
    icon: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .auraClickableInternal(onClick = onClick, contentDescription = clickLabel)
            .padding(vertical = 12.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(AuraTopControlSize).then(badge)) { icon() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = detail,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 3,
                overflow = AuraDefaultOverflow,
            )
        }
        Spacer(Modifier.width(8.dp))
        AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 16.dp, tint = AuraPalette.OnGroundMuted)
    }
}
