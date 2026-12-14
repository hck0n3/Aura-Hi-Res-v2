package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Registry row 1225 — owner 2026-12-14: «en los estados del año en Aura cuando le doy compartir me comparte otra cosa, no lo
 * que estoy viendo; parte se ve cortada». Share used to draw a separate text poster ([iad1tya.echo.music.utils.WrappedImage]:
 * the card's title and lines on a fixed 1080 x 1920 violet gradient, lines dropped or cut to fit), never the story itself.
 * Now the story is the picture: the drawing behind each card (its echo word) and the card itself are drawn through a
 * [GraphicsLayer] each (the same drawing the screen shows, recorded as it is drawn — no extra drawing per frame), and only
 * when Share is tapped they are read back and put together on the card's colour at the size of the stories on screen: the
 * card whole, even when it is taller than the screen and scrolls there. The buttons and the song line are not in it.
 */
internal class AuraWrappedLayer(val layer: GraphicsLayer) {
    /** Where the recorded drawing sits (set on placement), so the pieces line up as on the screen. */
    var at: LayoutCoordinates? = null

    /** The recorded drawing itself (set on placement): what [unshared] is measured against. */
    var drawn: LayoutCoordinates? = null

    /**
     * Review: a part of the drawing left out of the shared picture (the final card's «Compartir como imagen» pill, read back
     * the moment it is tapped, with its press highlight or the TV's focus ring on it); what is behind it shows there.
     */
    var unshared: LayoutCoordinates? = null
}

@Composable
internal fun rememberAuraWrappedLayer(): AuraWrappedLayer {
    val layer = rememberGraphicsLayer()
    return remember(layer) { AuraWrappedLayer(layer) }
}

/** Where the stories' column sits (set on placement): the shared picture takes its size. */
internal class AuraWrappedFrame {
    var at: LayoutCoordinates? = null
}

/**
 * One story page: what is drawn behind its card ([back], the size of the page), its card ([card]: drawn whole; its `at` is
 * the card's room on the screen) and the card's flat colour ([ground]).
 */
internal class AuraWrappedPageShot(val back: AuraWrappedLayer, val card: AuraWrappedLayer, val ground: Int)

/** Draws the content through [layer] and keeps it there: what the screen shows is that very drawing. */
internal fun Modifier.auraWrappedRecord(layer: GraphicsLayer): Modifier = this.drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/**
 * The story of [page] as a picture, at the size of the stories' column on the screen ([frame]; the page itself if it is not
 * placed): the card's colour (the bar and the song line sit on it too), what is behind the card, and the card, whole
 * ([AuraWrappedShotLayout.fit]) and without its [AuraWrappedLayer.unshared] part. Null when the page was never drawn (the
 * caller then falls back to the text picture). Main thread for the read-back, the rest off it.
 */
internal suspend fun auraWrappedShot(page: AuraWrappedPageShot, frame: LayoutCoordinates?): Bitmap? {
    val pageAt = page.back.at?.takeIf { it.isAttached } ?: return null
    val roomAt = page.card.at?.takeIf { it.isAttached } ?: return null
    if (page.back.layer.size == IntSize.Zero || page.card.layer.size == IntSize.Zero) return null
    val frameAt = frame?.takeIf { it.isAttached && it.size != IntSize.Zero } ?: pageAt
    val pageOffset = frameAt.localPositionOf(pageAt, Offset.Zero)
    val room = frameAt.localPositionOf(roomAt, Offset.Zero)
    val roomSize = roomAt.size
    val size = frameAt.size
    val hole = page.card.drawn?.takeIf { it.isAttached }?.let { drawn ->
        page.card.unshared?.takeIf { it.isAttached }?.let { drawn.localBoundingBoxOf(it, clipBounds = false) }
    }
    val back = page.back.layer.toImageBitmap().asAndroidBitmap()
    val shown = page.card.layer.toImageBitmap().asAndroidBitmap()
    return withContext(Dispatchers.Default) {
        val card = if (hole == null) {
            shown
        } else {
            shown.copy(Bitmap.Config.ARGB_8888, true).also {
                val clear = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
                Canvas(it).drawRect(hole.left, hole.top, hole.right, hole.bottom, clear)
            }
        }
        val out = createBitmap(size.width, size.height)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(page.ground)
        canvas.drawBitmap(back.software(), pageOffset.x, pageOffset.y, paint)
        val place = AuraWrappedShotLayout.fit(
            room.x, room.y, roomSize.width.toFloat(), roomSize.height.toFloat(),
            card.width.toFloat(), card.height.toFloat(),
        )
        canvas.save()
        canvas.translate(place.left, place.top)
        canvas.scale(place.scale, place.scale)
        canvas.drawBitmap(card.software(), 0f, 0f, paint)
        canvas.restore()
        out
    }
}

/**
 * Row 1225 (review 2): returns once what was just changed (the page at rest, its entrances at their end) has been drawn, so
 * the layers hold it when they are read back. The change is sent at once; it is composed on the next frame, and its effects
 * (the entrances' snap) run before the frame after, which draws it; the third frame comes after that draw. Three frames,
 * only when Share is tapped: no loop.
 */
internal suspend fun auraWrappedAfterDraw() {
    Snapshot.sendApplyNotifications()
    withFrameNanos { }
    withFrameNanos { }
    withFrameNanos { }
}

/** A read-back layer is a hardware bitmap on most phones; a plain canvas can only draw a software copy. */
private fun Bitmap.software(): Bitmap = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this

/** Pure: where the recorded card goes in the picture. */
internal object AuraWrappedShotLayout {
    data class Placement(val left: Float, val top: Float, val scale: Float)

    /**
     * The card ([contentWidth] x [contentHeight], its whole drawing) inside its room on the screen: as it is when it fits
     * (scale 1, at the room's corner — the picture is the screen), smaller and centred when it is taller or wider than the
     * room (a card that scrolls on the screen is shared whole, never cut).
     */
    fun fit(
        roomLeft: Float,
        roomTop: Float,
        roomWidth: Float,
        roomHeight: Float,
        contentWidth: Float,
        contentHeight: Float,
    ): Placement {
        if (contentWidth <= 0f || contentHeight <= 0f || roomWidth <= 0f || roomHeight <= 0f) {
            return Placement(roomLeft, roomTop, 1f)
        }
        val scale = minOf(1f, roomWidth / contentWidth, roomHeight / contentHeight)
        return Placement(
            left = roomLeft + (roomWidth - contentWidth * scale) / 2f,
            top = roomTop + (roomHeight - contentHeight * scale) / 2f,
            scale = scale,
        )
    }
}
