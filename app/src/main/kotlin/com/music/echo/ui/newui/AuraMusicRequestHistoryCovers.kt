package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.playlistimport.MusicRequestHistory
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlinx.coroutines.delay

/** How long «Deshacer» stays after a request is removed from «Pedir de nuevo». */
private const val HISTORY_UNDO_MS = 5_000L

/**
 * Row 2225 (owner 2026-12-24, «que el historial se vaya guardando en tarjetas con las portadas de lo que pido»): a request's
 * covers in [size]: four as a 2×2 mosaic, fewer as the first one, none as the request's own colour.
 */
@Composable
internal fun AuraRequestHistoryCovers(text: String, covers: List<String>, size: Dp, modifier: Modifier = Modifier) {
    val ground = remember(text) { AuraPalette.coverPlaceholder(text) }
    Box(modifier.size(size).background(ground)) {
        when {
            covers.size >= MusicRequestHistory.MAX_COVERS -> Column {
                for (row in 0 until 2) {
                    Row {
                        for (col in 0 until 2) {
                            val url = covers[row * 2 + col]
                            AuraCover(thumbnailUrl = url, size = size / 2, seed = url, shape = RectangleShape, decodeTo = 128)
                        }
                    }
                }
            }
            covers.isNotEmpty() -> AuraCover(thumbnailUrl = covers.first(), size = size, seed = covers.first(), shape = RectangleShape)
        }
    }
}

/** «Petición eliminada · Deshacer» for a few seconds after a ✕; [onGone] when it times out or is used. */
@Composable
internal fun AuraRequestHistoryUndo(entry: MusicRequestHistory.Entry, onGone: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(entry) {
        delay(HISTORY_UNDO_MS)
        onGone()
    }
    val undo = stringResource(R.string.undo)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AuraPalette.OnGroundFaint.copy(alpha = 0.16f))
            .padding(start = 16.dp, end = 4.dp),
    ) {
        Text(
            text = stringResource(R.string.music_request_history_removed),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = undo,
            style = AuraType.Chip.copy(fontWeight = FontWeight.Bold),
            color = AuraPalette.Teal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .heightIn(min = AuraSpacing.MinTouchTarget)
                .clip(AuraShapes.Pill)
                .auraClickableInternal(onClick = {
                    ActionLog.tap(ActionId.REQ_HISTORY_UNDO)
                    MusicRequestHistory.restore(entry)
                    onGone()
                }, contentDescription = undo)
                .auraButtonName(undo)
                .padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}
