package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

// ──────────────────────────────────────────────────────────────────────────────────────────────────
// T9 (owner 2026-12-06): «Modo TV: la de Pedir música en modo TV tiene que estar adecuada a la interfaz de TV». The TV's Inicio
// drew the phone's «Pedir música» card under its last shelf and opened the phone's sheet over it, with the TV keyboard up at
// once. Its entrance is now Inicio's quick tile and its sheet the TV menu panel ([TvMenuPanel]); what it does
// (`AuraMusicRequestCard`: the request, the pause while it searches, the music that comes in) is the phone's, untouched.
// ──────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * «Pedir música» on the TV's Inicio: Inicio's quick tile ([TvQuickTile]) the whole row wide, as the Aura Inicio's card spans the
 * row above its four tiles. The sparkle on the dark plate, the title in bold and the line under it; while it searches, the
 * spinner. Focused: the white outline and the tiles' pop.
 */
@Composable
internal fun TvMusicRequestTile(
    title: String,
    subtitle: String,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TvShapes.Card
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(TvQuickTileHeight)
            .tvFocusScale(focused, 1.04f)
            .clip(shape)
            .background(TvColors.GroundRaised)
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = { ActionLog.tap(ActionId.TV_HOME_REQUEST); onClick() },
            ),
    ) {
        TvIconPlate(
            icon = ImageVector.vectorResource(R.drawable.auto_awesome),
            size = TvQuickTileHeight,
            shape = RoundedCornerShape(0.dp),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                text = title,
                style = TvType.CardTitle.copy(fontWeight = FontWeight.Bold),
                color = TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = TvType.CardSubtitle,
                color = TvColors.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.padding(end = 16.dp).size(18.dp),
                strokeWidth = 2.dp,
                color = AuraPalette.Teal,
            )
        }
    }
}

/**
 * On a read-only text field of a TV panel: OK on the remote (or Enter) — or a touch — makes it editable, which raises the
 * keyboard; reaching the field with the remote never does. The TV's Buscar field does the same (`TvSearchField`).
 */
internal fun Modifier.tvKeyboardOnOk(editing: Boolean, onEdit: () -> Unit): Modifier = this
    .onPreviewKeyEvent { event ->
        if (editing || !(event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)) {
            return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyUp) onEdit()
        true
    }
    .pointerInput(editing) {
        if (!editing) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                onEdit()
            }
        }
    }
