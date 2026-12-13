/*
 * Row 1122 (owner 2026-12-13, Inicio «D · Revista», the new design on a phone): the top of Inicio as a magazine cover — the
 * chips as text tabs, «Pedir música» as a quote, and the rule, hairline and kicker the other pieces share (the quick access is
 * [AuraMagazineQuickAccess], beside the pills it replaces). The same data, actions, logs and conditions as before.
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import java.util.Locale

/**
 * One of Inicio's mood chips ([AuraChip]); [tab] (row 1122, «D · Revista», phone): the same chip as a text tab, underlined while
 * [selected]. Same tap, same selected state for TalkBack.
 */
@Composable
internal fun AuraHomeMoodChip(text: String, selected: Boolean, onClick: () -> Unit, tab: Boolean) {
    if (!tab) {
        AuraChip(text = text, selected = selected, onClick = onClick)
        return
    }
    val ink = AuraPalette.OnGround
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .widthIn(min = AuraSpacing.MinTouchTarget)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 4.dp),
    ) {
        Text(
            text = text,
            style = AuraType.Chip.copy(fontWeight = FontWeight.Bold),
            color = if (selected) ink else ink.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .drawBehind {
                    if (selected) {
                        val line = 2.dp.toPx()
                        drawRect(color = ink, topLeft = Offset(0f, size.height - line), size = Size(size.width, line))
                    }
                }
                .padding(top = 8.dp, bottom = 8.dp),
        )
    }
}

/** The magazine's thick white rule over a section (the mock-up's 3 px). */
@Composable
internal fun AuraMagazineRule(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().height(3.dp).background(AuraPalette.OnGround))
}

/** A hairline between figures and rows, in the user's edge colour. */
@Composable
internal fun AuraMagazineHairline(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().height(1.dp).background(AuraPalette.SurfaceLine))
}

/** A section's kicker: small letter-spaced capitals in the accent; [isHeading] for TalkBack when it opens a section. */
@Composable
internal fun AuraMagazineKicker(text: String, modifier: Modifier = Modifier, isHeading: Boolean = false) {
    Text(
        text = text.uppercase(Locale.ROOT),
        style = AuraType.Chip.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp),
        color = AuraPalette.Teal,
        maxLines = 2,
        overflow = AuraDefaultOverflow,
        modifier = if (isHeading) modifier.semantics { heading() } else modifier,
    )
}

/**
 * «Pedir música» as a quote: the rule, the «PEDIR MÚSICA» kicker, «Describe un momento y empieza a sonar» big, and the round
 * sparkle button (the spinner while it searches). The whole block opens the same sheet ([AuraMusicRequestCard]).
 */
@Composable
internal fun AuraMagazineRequestQuote(loading: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.music_request_label)
    val quote = stringResource(R.string.home_request_quote, stringResource(R.string.music_request_card_subtitle))
    Column(modifier.fillMaxWidth()) {
        AuraMagazineRule(Modifier.padding(top = 14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .auraClickableInternal(onClick = onClick, contentDescription = label)
                .padding(top = 8.dp, bottom = 4.dp),
        ) {
            Column(Modifier.weight(1f)) {
                AuraMagazineKicker(label, Modifier.padding(bottom = 4.dp))
                Text(
                    text = quote,
                    style = AuraType.RowTitle.copy(fontSize = 21.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
                    color = AuraPalette.OnGround,
                    maxLines = 3,
                    overflow = AuraDefaultOverflow,
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(AURA_MAGAZINE_ROUND)
                    .border(1.5.dp, AuraPalette.OnGround.copy(alpha = 0.5f), CircleShape),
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
        }
    }
}

private val AURA_MAGAZINE_ROUND = 44.dp
