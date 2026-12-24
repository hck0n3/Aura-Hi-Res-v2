package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.LocalGlassEffectConfig
import iad1tya.echo.music.ui.component.backdrop.backdrops.LayerBackdrop
import iad1tya.echo.music.ui.component.isGlassSupported
import iad1tya.echo.music.ui.component.liquidGlassInteractive
import iad1tya.echo.music.ui.utils.auraTvRing

/**
 * Row 2223 (owner 2026-12-24: «solo quiero un flotante que diga ver en el reproductor; que el flotante siempre sea de liquid glass
 * como la barra del reproductor»): after a request starts playing, its page or sheet hides the mini player, and only a tap on the
 * cover led to the player, with nothing saying so. This floating pill says it and opens the player.
 *
 * Its glass is the mini player's: BitChord's liquid glass in the new design, with the bars' policy ([auraBarsGlass]: always, save
 * the Modo alto rendimiento), otherwise the interactive glass; it samples [backdrop], the page's OWN recorded layer, of which the
 * pill is a sibling (row 289; never a descendant of the layer it samples, row 281). Without liquid glass (below API 31, or the
 * Modo alto rendimiento) the glass of what floats on these pages ([auraTopControlGlass]).
 */
@Composable
internal fun AuraMusicRequestOpenPlayerPill(
    backdrop: LayerBackdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.music_request_open_player)
    val config = LocalGlassEffectConfig.current.auraBarsGlass()
    val glass = when {
        !isGlassSupported() || !config.globalEnabled -> Modifier.auraTopControlGlass(AuraShapes.Pill)
        AuraFixedGlass.on -> Modifier.auraFixedLiquidGlass(shape = AuraShapes.Pill, config = config, backdrop = backdrop)
        else -> Modifier.liquidGlassInteractive(
            config = config,
            shape = AuraShapes.Pill,
            backgroundLuminance = rememberShellBackdropLuminance(),
            pressedScale = 1.04f,
            backdrop = backdrop,
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .auraTvRing(AuraShapes.Pill, scaleFocused = 1.04f)
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .clip(AuraShapes.Pill)
            .then(glass)
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .auraButtonName(label)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.music_note),
            contentDescription = null,
            tint = AuraPalette.Teal,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = AuraType.Chip.copy(fontWeight = FontWeight.SemiBold),
            color = AuraPalette.OnGround,
            maxLines = 1,
        )
    }
}
