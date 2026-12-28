package iad1tya.echo.music.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2335 (owner 2026-12-28, a Pixel): «la barra de abajo y el mini reproductor me pierde el líquido glas». The sheet was
 * built while the bar was hidden (rest 96 dp) and the bar came back (rest 159 dp): resting there, it still measured from 96.
 */
class BottomSheetRestTest {
    private fun sheet(value: Dp, builtWith: Dp) = BottomSheetState(
        draggableState = DraggableState { },
        coroutineScope = CoroutineScope(Dispatchers.Unconfined),
        animatable = Animatable(value, Dp.VectorConverter).apply { updateBounds(0.dp, 952.dp) },
        onAnchorChanged = { },
        initialCollapsedBound = builtWith,
        readAnchor = { collapsedAnchor },
    )

    @Test
    fun `a sheet at its new rest is collapsed, with the mini fully drawn and the bar in place`() {
        val state = sheet(value = 159.dp, builtWith = 96.dp)
        assertFalse(state.isCollapsed)

        state.collapsedBound = 159.dp

        assertTrue(state.isCollapsed)
        assertEquals(0f, state.progress, 0.0001f)
        assertEquals(1f, BottomSheetVisuals.miniAlpha(state.progress), 0.0001f)
        assertEquals(0f, BottomSheetVisuals.slideOffsetPx(state.progress, 264f), 0.01f)
    }

    @Test
    fun `a rest that goes down measures from the new one too`() {
        val state = sheet(value = 159.dp, builtWith = 159.dp)
        assertTrue(state.isCollapsed)

        state.collapsedBound = 96.dp

        assertFalse(state.isCollapsed)
        assertTrue(state.progress > 0f)
    }
}
