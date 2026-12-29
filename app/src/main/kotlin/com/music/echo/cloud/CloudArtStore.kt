package iad1tya.echo.music.cloud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Owner 2026-12-21 («todo el apartado de importación por nube estético y pro al estilo de Aura») — the covers of the cloud
 * library, so a cloud song shows its album art in lists, the player and the notification instead of a blank square.
 *
 * Where a cover comes from: the picture embedded in the file (read with its tags, [CloudTagReader] — the header bytes the
 * tags already need), or else the folder's own cover image (cover.jpg, folder.jpg…, [CloudIndexPolicy.folderArtRank]).
 * One small JPEG per album folder in `filesDir/cloud_art/<key>.jpg` ([keyOf]: the cloud, the folder and the album tag,
 * hashed: no name or path can be read from it). Covers are not private data: they live in filesDir, not next to the
 * encrypted config. A key whose file exists is never decoded or written again.
 */
object CloudArtStore {
    private const val DIR = "cloud_art"

    /** The longest side of a stored cover: sharp in the full-screen player, small on disk (tens of KB). */
    private const val MAX_SIDE = 720
    private const val JPEG_QUALITY = 88

    /** The cover key of a file: one per cloud, folder and album (files of one album folder share it). */
    fun keyOf(remote: String, folder: String, album: String?): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$remote\u0000$folder\u0000${album.orEmpty().trim().lowercase()}".toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    /** The profile's own, like the index [prune] goes by. */
    private fun dir(context: Context): File = File(iad1tya.echo.music.utils.GuestProfile.dir(context.filesDir), DIR)

    fun file(context: Context, key: String): File = File(dir(context), "$key.jpg")

    fun exists(context: Context, key: String): Boolean = file(context, key).isFile

    /** The `file://` URI the library rows carry, or null when [key] has no stored cover. */
    fun uriOf(context: Context, key: String?): String? {
        if (key == null) return null
        val f = file(context, key)
        return if (f.isFile) "file://" + f.absolutePath else null
    }

    /**
     * Deletes every stored cover (and any temporary file a stopped save left) whose key is not in [keep]. Called only
     * after a run that listed every cloud completely, with the keys of the whole index, so a cover still in use never goes.
     */
    fun prune(context: Context, keep: Set<String>) {
        val files = dir(context).listFiles() ?: return
        for (f in files) {
            val name = f.name
            val stale = name.endsWith(".tmp") || (name.endsWith(".jpg") && name.removeSuffix(".jpg") !in keep)
            if (stale) f.delete()
        }
    }

    /**
     * Decodes [bytes] (JPEG/PNG/WebP), scales it down to [MAX_SIDE] and stores it under [key]. False when the bytes are
     * not an image. Written to a temporary file and renamed, so a reader never sees half a cover.
     */
    fun save(context: Context, key: String, bytes: ByteArray): Boolean {
        val target = file(context, key)
        if (target.isFile) return true
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 1 || bounds.outHeight <= 1) return false
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return false
        val longest = maxOf(decoded.width, decoded.height)
        val scaled = if (longest > MAX_SIDE) {
            val ratio = MAX_SIDE.toFloat() / longest
            Bitmap.createScaledBitmap(decoded, (decoded.width * ratio).toInt().coerceAtLeast(1), (decoded.height * ratio).toInt().coerceAtLeast(1), true)
        } else {
            decoded
        }
        return try {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "$key.${Thread.currentThread().id}.tmp")
            FileOutputStream(tmp).use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
            tmp.renameTo(target) || target.isFile.also { tmp.delete() }
        } catch (e: java.io.IOException) {
            false
        } finally {
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }
}
