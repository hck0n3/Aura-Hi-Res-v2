package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * One option of the «Aleatorio» window (registry 2003, owner 2026-12-22: «que se muestre como dos opciones a elegir y no
 * que solo aparezca información»): its own card with its icon, its name and the whole description, never cut. The whole card
 * is the button. [accent] = «Mezcla inteligente», in the colours of its card on the first-time sheet.
 */
@Composable
internal fun AuraShuffleChoiceCard(
    title: String,
    description: String,
    accent: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val ink = if (accent) AuraPalette.Teal else AuraPalette.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            // A fixed width: the menu is as wide as its widest line, and a description on one line would fill the screen.
            .width(296.dp)
            .clip(shape)
            .background(if (accent) AuraPalette.Teal.copy(alpha = 0.08f) else AuraPalette.SurfaceFill)
            .border(1.dp, if (accent) AuraPalette.Teal.copy(alpha = 0.40f) else AuraPalette.SurfaceLine, shape)
            .auraClickableInternal(onClick = onClick, contentDescription = title)
            .padding(12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).clip(CircleShape).background(ink.copy(alpha = 0.12f)),
        ) {
            AuraIconGlyph(
                icon = if (accent) AuraIcons.SmartMix else AuraIcons.Shuffle,
                contentDescription = null,
                size = 20.dp,
                tint = ink,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(text = title, style = AuraType.RowTitle, color = ink)
            Spacer(Modifier.height(2.dp))
            Text(text = description, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted)
        }
    }
}
