package iad1tya.echo.music.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.net.Uri
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Registry row 910 — a card of «Tu año en Aura» as a picture to share. Drawn on the phone from the texts the screen
 * already shows and, since the hub (2026-12-03), the card's own artwork ([render]'s `art`: a cover or an artist photo the
 * screen has already loaded; nothing is sent): the user's share sheet is the only way out. It is kept in the app's private
 * cache ([saveForShare]), never in the public gallery.
 */
object WrappedImage {
    private const val WIDTH = 1080
    private const val HEIGHT = 1920
    private const val MARGIN = 96f
    private const val SHARE_FILE = "aura_wrapped.png"
    private const val ART_SIZE = 480f

    /**
     * Writes [bitmap] to `cacheDir/images` (the FileProvider's `shared_images` path) under ONE fixed name, overwritten on
     * every share, and returns its content URI. Unlike `ComposeToImage.saveBitmapAsFile` on Android 10+, nothing goes to
     * MediaStore: a cancelled share leaves no picture in the gallery, and other apps read it only through the grant.
     */
    fun saveForShare(context: Context, bitmap: Bitmap): Uri {
        val dir = File(context.cacheDir, "images").apply { mkdirs() }
        val file = File(dir, SHARE_FILE)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
    }

    suspend fun render(
        title: String,
        subtitle: String,
        lines: List<String>,
        footer: String,
        topColor: Int,
        bottomColor: Int,
        accentColor: Int,
        art: Bitmap? = null,
        artCircle: Boolean = false,
    ): Bitmap = withContext(Dispatchers.Default) {
        val bitmap = createBitmap(WIDTH, HEIGHT)
        val canvas = Canvas(bitmap)
        val background = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, HEIGHT.toFloat(), topColor, bottomColor, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), background)

        val width = (WIDTH - 2 * MARGIN).toInt()
        var y = 260f
        fun block(text: String, size: Float, color: Int, bold: Boolean, gapAfter: Float) {
            if (text.isBlank()) return
            val paint = TextPaint().apply {
                isAntiAlias = true
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(3)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
            canvas.save()
            canvas.translate(MARGIN, y)
            layout.draw(canvas)
            canvas.restore()
            y += layout.height + gapAfter
        }

        block(title, 96f, 0xFFFFFFFF.toInt(), bold = true, gapAfter = 24f)
        block(subtitle, 64f, accentColor, bold = true, gapAfter = if (art != null) 72f else 120f)
        if (art != null && art.width > 0 && art.height > 0) {
            // Centre-cropped to a square, clipped round (an artist) or with rounded corners (a cover), as on the screen.
            val side = minOf(art.width, art.height)
            val src = Rect((art.width - side) / 2, (art.height - side) / 2, (art.width + side) / 2, (art.height + side) / 2)
            val dst = RectF(MARGIN, y, MARGIN + ART_SIZE, y + ART_SIZE)
            val clip = Path().apply {
                if (artCircle) addOval(dst, Path.Direction.CW) else addRoundRect(dst, 36f, 36f, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawBitmap(art, src, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            canvas.restore()
            y += ART_SIZE + 72f
        }
        for (line in lines) block(line, 52f, 0xFFFFFFFF.toInt(), bold = false, gapAfter = 48f)

        val footerPaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 44f
            color = 0xB3FFFFFF.toInt()
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(footer, MARGIN, HEIGHT - MARGIN, footerPaint)
        bitmap
    }
}
