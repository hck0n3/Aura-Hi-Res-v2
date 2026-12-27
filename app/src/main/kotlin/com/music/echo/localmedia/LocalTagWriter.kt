package iad1tya.echo.music.localmedia

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.MediaStore
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.utils.coil.LocalAudioArtFetcher
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Why a correction was not saved; the file is what it was before, or Aura keeps it as it was ([LocalTagWriter.putBack]). */
enum class TagWriteProblem { MISSING, FORMAT, NOT_ALLOWED, DISK }

class TagWriteException(val problem: TagWriteProblem, cause: Throwable? = null) : IOException(problem.name, cause)

/**
 * Row 2321: writes corrected details into the phone's own files. The new file is built and read back in Aura's cache
 * first; only then is it copied over the song. Until the song reads back as written, the song as it was stays in
 * [rescues], also through a crash or a full card: it is put back on the spot, when Aura opens, or when the person
 * corrects that song again.
 */
@Singleton
class LocalTagWriter
@Inject
constructor(@ApplicationContext private val context: Context) {

    suspend fun read(id: String): Map<TagField, String> = withContext(Dispatchers.IO) {
        inScratch { scratch ->
            val file = File(scratch, "song").also { copyOut(Uri.parse(id), it) }
            asProblems { AudioTags.read(file) }
        }
    }

    /**
     * What the system has to ask the person before [ids] can be written, null when nothing is missing. Android 11+ asks
     * once for all of them; Android 10, for the first one that is refused.
     */
    suspend fun consentFor(ids: List<String>): IntentSender? = withContext(Dispatchers.IO) {
        val media = ids.map(Uri::parse).filter { it.authority == MediaStore.AUTHORITY }
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val refused = media.filter {
                    context.checkUriPermission(it, Process.myPid(), Process.myUid(), android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) !=
                        PackageManager.PERMISSION_GRANTED
                }
                if (refused.isEmpty()) null else runCatching { MediaStore.createWriteRequest(context.contentResolver, refused).intentSender }.getOrNull()
            }
            Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> media.firstNotNullOfOrNull { uri ->
                try {
                    context.contentResolver.openFileDescriptor(uri, "rw")?.close()
                    null
                } catch (e: RecoverableSecurityException) {
                    e.userAction.actionIntent.intentSender
                } catch (_: Exception) {
                    null
                }
            }
            else -> null
        }
    }

    /** @throws TagWriteException when the song was left as it was. */
    suspend fun write(id: String, changes: Map<TagField, String>, cover: TagCover?): Unit =
        withContext(Dispatchers.IO + NonCancellable) { oneAtATime.withLock { writeNow(id, changes, cover) } }

    // [putBack] must not take the song being written for one a crash left.
    private val oneAtATime = Mutex()

    private suspend fun writeNow(id: String, changes: Map<TagField, String>, cover: TagCover?) {
        val uri = Uri.parse(id)
        inScratch { scratch ->
            val before = File(scratch, "before").also { copyOut(uri, it) }
            val after = File(scratch, "after")
            asProblems {
                AudioTags.rewrite(before, after, changes, cover)
                val now = AudioTags.read(after)
                val lost = changes.any { (field, value) -> value.isNotBlank() && now[field].isNullOrBlank() }
                if (lost || !sameMusic(before, after, scratch)) throw UnsupportedTagsException("read back differently")
            }
            val rescue = rescueOf(uri)
            // A crash left the song half written: this copy is the only whole one, whatever happens now.
            val halfWritten = rescue.isFile
            if (!halfWritten) keep(before, uri, rescue)
            try {
                copyIn(after, uri)
            } catch (e: Exception) {
                // Refused before the first byte: there is nothing to put back.
                val untouched = !halfWritten && (e is SecurityException || e is FileNotFoundException)
                if (untouched || runCatching { copyIn(rescue, uri) }.isSuccess) forget(rescue)
                throw TagWriteException(
                    when (e) {
                        is SecurityException -> TagWriteProblem.NOT_ALLOWED
                        is FileNotFoundException -> TagWriteProblem.MISSING
                        else -> TagWriteProblem.DISK
                    },
                    e,
                )
            }
            forget(rescue)
        }
        rescan(uri)
        forgetCover(id)
    }

    // noBackupFilesDir: the song's address is of this phone. One folder per song, by its address.
    private val rescues: File get() = File(context.noBackupFilesDir, "tag_rescue")

    private fun rescueOf(uri: Uri): File =
        File(rescues, java.util.UUID.nameUUIDFromBytes(uri.toString().toByteArray()).toString() + "/song")

    private fun keep(before: File, uri: Uri, rescue: File) {
        try {
            val folder = rescue.parentFile!!.apply { mkdirs() }
            File(folder, "uri").writeText(uri.toString())
            val coming = File(folder, "coming")
            before.inputStream().use { from -> java.io.FileOutputStream(coming).use { from.copyTo(it, BufferBytes); it.fd.sync() } }
            // It is there whole or it is not there.
            if (!coming.renameTo(rescue)) throw IOException("not kept")
        } catch (e: IOException) {
            forget(rescue)
            throw TagWriteException(TagWriteProblem.DISK, e)
        }
    }

    private fun forget(rescue: File) {
        rescue.delete()
        rescue.parentFile?.deleteRecursively()
    }

    /** When Aura opens: the songs a crash left half written get back what they were. */
    suspend fun putBack(): Unit = withContext(Dispatchers.IO + NonCancellable) { oneAtATime.withLock { putBackNow() } }

    private suspend fun putBackNow() {
        rescues.listFiles().orEmpty().forEach { folder ->
            val song = File(folder, "song")
            val uri = runCatching { Uri.parse(File(folder, "uri").readText()) }.getOrNull()
            if (!song.isFile || uri == null) {
                folder.deleteRecursively()
            } else {
                // Not allowed any more, or its card is out: kept, and [copyOut] reads it from here.
                val back = runCatching { copyIn(song, uri) }.isSuccess
                if (back) { forget(song); rescan(uri) }
                timber.log.Timber.w("LOCAL_TAGS half-written song put back=%b", back)
            }
        }
    }

    /**
     * ffmpeg, which knows nothing of [AudioTags], finds the same music in both: every packet of it, by its hash. True
     * where ffmpeg itself does not start on this phone.
     */
    private fun sameMusic(before: File, after: File, scratch: File): Boolean = try {
        fun music(file: File): String? {
            val out = File(scratch, file.name + ".hash")
            val session = com.antonkarpenko.ffmpegkit.FFmpegKit.executeWithArguments(
                arrayOf("-v", "error", "-i", file.path, "-map", "0:a:0", "-c", "copy", "-f", "streamhash", "-hash", "md5", out.path),
            )
            return if (com.antonkarpenko.ffmpegkit.ReturnCode.isSuccess(session.returnCode)) out.readText().trim().ifEmpty { null } else null
        }
        music(before).let { it != null && it == music(after) }
    } catch (_: LinkageError) {
        true
    }

    private fun copyOut(uri: Uri, to: File) {
        try {
            rescueOf(uri).takeIf(File::isFile)?.let { it.copyTo(to); return }
            val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
            input.use { from -> to.outputStream().use { from.copyTo(it, BufferBytes) } }
            val whole = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1
            if (whole >= 0 && whole != to.length()) throw IOException("cut short")
        } catch (e: FileNotFoundException) {
            throw TagWriteException(TagWriteProblem.MISSING, e)
        } catch (e: SecurityException) {
            throw TagWriteException(TagWriteProblem.NOT_ALLOWED, e)
        } catch (e: IOException) {
            throw TagWriteException(TagWriteProblem.DISK, e)
        }
    }

    /** "rw" and a cut at the end, not "rwt": a file is never empty while its new bytes are on their way. */
    private fun copyIn(from: File, uri: Uri) {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "rw") ?: throw FileNotFoundException()
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { out ->
            out.channel.position(0)
            from.inputStream().use { it.copyTo(out, BufferBytes) }
            out.channel.truncate(from.length())
            out.fd.sync()
        }
        val written = try {
            context.contentResolver.openInputStream(uri)?.use(::hashOf)
        } catch (e: Exception) {
            // Its card came out, or the permission went, once written: not the refusal [writeNow] takes for an untouched song.
            throw IOException("not there to read back", e)
        }
        if (!written.contentEquals(from.inputStream().use(::hashOf))) throw IOException("written differently")
    }

    private fun hashOf(input: java.io.InputStream): ByteArray {
        val hash = java.security.MessageDigest.getInstance("MD5")
        val part = ByteArray(BufferBytes)
        while (true) {
            val read = input.read(part)
            if (read < 0) return hash.digest()
            hash.update(part, 0, read)
        }
    }

    private suspend fun rescan(uri: Uri) {
        if (uri.authority != MediaStore.AUTHORITY) return
        @Suppress("DEPRECATION")
        val path = runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: return
        withTimeoutOrNull(ScanWaitMs) {
            suspendCancellableCoroutine { done ->
                MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ -> if (done.isActive) done.resume(Unit) }
            }
        }
    }

    /** The picture is kept under the song's address, which does not change with the picture. */
    private fun forgetCover(id: String) {
        runCatching {
            val model = LocalAudioArtFetcher.uriFor(id)
            val loader = SingletonImageLoader.get(context)
            loader.memoryCache?.let { cache -> cache.keys.filter { it.key == model }.forEach { key: MemoryCache.Key -> cache.remove(key) } }
            loader.diskCache?.remove(model)
        }
    }

    private inline fun <T> inScratch(work: (File) -> T): T {
        val scratch = File(context.cacheDir, "tags-${System.nanoTime()}")
        if (!scratch.mkdirs()) throw TagWriteException(TagWriteProblem.DISK)
        return try {
            work(scratch)
        } finally {
            scratch.deleteRecursively()
        }
    }

    private inline fun <T> asProblems(work: () -> T): T = try {
        work()
    } catch (e: UnsupportedTagsException) {
        throw TagWriteException(TagWriteProblem.FORMAT, e)
    } catch (e: TagWriteException) {
        throw e
    } catch (e: IOException) {
        throw TagWriteException(TagWriteProblem.DISK, e)
    } catch (e: RuntimeException) {
        // A broken file must be refused, not close Aura.
        throw TagWriteException(TagWriteProblem.FORMAT, e)
    } catch (e: OutOfMemoryError) {
        throw TagWriteException(TagWriteProblem.FORMAT, e)
    }

    companion object {
        private const val BufferBytes = 256 * 1024
        private const val ScanWaitMs = 8_000L

        /** The side of a cover written into a song: sharp on a tablet, and not megabytes in every file. */
        const val CoverSide = 1200

        /** The picked picture as it goes into the files; null when it is not a picture Android can read. */
        fun coverFrom(context: Context, picture: Uri): TagCover? = runCatching {
            val source = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(picture)?.use { android.graphics.BitmapFactory.decodeStream(it, null, source) }
            val longest = maxOf(source.outWidth, source.outHeight)
            if (longest <= 0) return null
            var step = 1
            while (longest / (step * 2) >= CoverSide) step *= 2
            val decoded = context.contentResolver.openInputStream(picture)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = step })
            } ?: return null
            val turned = turned(decoded, context.contentResolver.openInputStream(picture)?.use(::degreesOf) ?: 0)
            val shrink = CoverSide.toFloat() / maxOf(turned.width, turned.height)
            val bitmap = if (shrink < 1f) {
                Bitmap.createScaledBitmap(turned, (turned.width * shrink).toInt().coerceAtLeast(1), (turned.height * shrink).toInt().coerceAtLeast(1), true)
            } else {
                turned
            }
            val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
            TagCover(bytes, png = false, width = bitmap.width, height = bitmap.height)
        }.getOrNull()

        private fun degreesOf(picture: java.io.InputStream): Int =
            when (android.media.ExifInterface(picture).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 0)) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }

        private fun turned(bitmap: Bitmap, degrees: Int): Bitmap =
            if (degrees == 0) {
                bitmap
            } else {
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, android.graphics.Matrix().apply { postRotate(degrees.toFloat()) }, true)
            }
    }
}
