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
import androidx.compose.ui.text.style.TextOverflow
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
 * Its glass is the mini player's own recipe (AuraShell's pill: `liquidGlassInteractive`, 1.04 press, glass only — row 1560's
 * scrim), with the bars' policy ([auraBarsGlass], row 1051: always, save the Modo alto rendimiento; also on the «efectos ligeros»
 * devices, as the mini player, because the owner asked for it «siempre»). It samples [backdrop], the page's OWN recorded layer, of
 * which the pill is a sibling (row 289; never a descendant of the layer it samples, row 281). Without liquid glass (below API 31,
 * or the Modo alto rendimiento) the glass of what floats on these pages ([auraTopControlGlass]), and no layer is recorded
 * ([auraRequestPillLiquid]).
 */
@Composable
internal fun AuraMusicRequestOpenPlayerPill(
    backdrop: LayerBackdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.music_request_open_player)
    val config = LocalGlassEffectConfig.current.auraBarsGlass()
    val glass = if (auraRequestPillLiquid()) {
        Modifier.liquidGlassInteractive(
            config = config,
            shape = AuraShapes.Pill,
            pressedScale = 1.04f,
            backgroundLuminance = rememberShellBackdropLuminance(),
            minScrim = config.surfaceOpacity,
            backdrop = backdrop,
        )
    } else {
        Modifier.auraTopControlGlass(AuraShapes.Pill)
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
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Whether the pill draws the liquid glass (and so whether its page records a layer for it): the mini player's rule. */
@Composable
internal fun auraRequestPillLiquid(): Boolean {
    val config = LocalGlassEffectConfig.current.auraBarsGlass()
    return isGlassSupported() && config.globalEnabled && config.interactive
}
