package iad1tya.echo.music.cloud

import android.app.ActivityManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.SimpleCache
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.R
import iad1tya.echo.music.di.DownloadCache
import iad1tya.echo.music.di.PlayerCache
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Owner 2026-12-21 («que pueda compartir por WhatsApp el archivo de mi nube, y otra red social que me permita compartirlo
 * normal»): «Compartir» on a cloud song sends its FILE through the phone's own share sheet (WhatsApp, Telegram, Gmail…),
 * never a link (row 893 still holds: a cloud song has no catalogue link).
 *
 * The file is taken from what is already on the phone when it is whole there (a download, or a complete copy in the listen
 * cache: no network, [CloudPlayback.cacheChain]), else straight from the cloud through the same local, read-only serve as
 * playback ([CloudLoopbackDataSource], not through the listen cache: a song playing meanwhile keeps its own cache writes),
 * into `cacheDir/shared_audio/` under its own file name; only the last shared file is kept there. It runs in this object's
 * own scope, so closing the menu does not stop it. One at a time. Android lets the app open the share sheet only while it is
 * on screen: when the file is ready with the app in the background, it is kept and the next «Compartir» of that song opens
 * the sheet at once.
 *
 * Logs: the outcome only (rule 4) — never a path, a file name or a title.
 */
object CloudShare {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Caches {
        @PlayerCache
        fun playerCache(): SimpleCache

        @DownloadCache
        fun downloadCache(): SimpleCache
    }

    private const val TAG = "CloudShare"
    private const val DIR = "shared_audio"
    private const val BUFFER = 256 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val busy = AtomicBoolean(false)

    /**
     * A shared file is kept this long (the app it went to may still be reading it), and only the last [KEEP_PREVIOUS] besides
     * the new one: a long FLAC is not left around many times over. The cache folder is the system's to clear too.
     */
    private const val KEEP_MS = 60 * 60 * 1000L
    private const val KEEP_PREVIOUS = 1

    /** The song whose file is ready in [DIR] (shared or waiting for the app to come back), with that file and its type. */
    @Volatile
    private var ready: Triple<String, File, String>? = null

    /** Prepares the file of cloud song [songId] and opens the share sheet. Call from the UI; returns at once. */
    fun share(context: Context, songId: String) {
        val app = context.applicationContext
        ready?.takeIf { it.first == songId && it.second.isFile }?.let {
            open(app, it.second, it.third)
            return
        }
        // One at a time: another song asked meanwhile is told to wait, never dropped in silence.
        if (!busy.compareAndSet(false, true)) {
            Toast.makeText(app, R.string.cloud_share_busy, Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(app, R.string.cloud_share_preparing, Toast.LENGTH_SHORT).show()
        scope.launch {
            try {
                val prepared = prepare(app, songId)
                ready = prepared?.let { Triple(songId, it.first, it.second) }
                withContext(Dispatchers.Main) {
                    when {
                        prepared == null -> Toast.makeText(app, R.string.cloud_share_failed, Toast.LENGTH_LONG).show()
                        onScreen() -> open(app, prepared.first, prepared.second)
                        else -> Toast.makeText(app, R.string.cloud_share_ready, Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                busy.set(false)
            }
        }
    }

    /** The file and its MIME type, or null when the song is not in the index or could not be read. */
    private suspend fun prepare(context: Context, songId: String): Pair<File, String>? {
        val record = CloudLibraryStore.read(context).files.firstOrNull { it.id == songId } ?: return null
        val root = File(context.cacheDir, DIR)
        ready = null
        // Each share in its own folder; the older than [KEEP_MS] go (an app may still be sending the last ones).
        val now = System.currentTimeMillis()
        root.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { index, old ->
            if (index >= KEEP_PREVIOUS || now - old.lastModified() > KEEP_MS) old.deleteRecursively()
        }
        val dir = File(root, now.toString())
        if (!dir.isDirectory && !dir.mkdirs()) return null
        val name = record.fileName.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().ifEmpty { "song" }
        val target = File(dir, name)
        val part = File(dir, "$name.part")
        return try {
            if (!copySong(context, songId, part) || !part.renameTo(target)) {
                part.delete()
                return null
            }
            target to (CloudAudioFiles.mimeOf(record.fileName) ?: "audio/*")
        } catch (e: CancellationException) {
            part.delete()
            throw e
        } catch (e: Exception) {
            part.delete()
            Timber.tag(TAG).w("cloud: share not prepared (%s)", e.javaClass.simpleName)
            null
        }
    }

    /**
     * Writes cloud song [songId]'s own bytes into [target], from the phone when whole there, else from the cloud. False when
     * the cloud can't be asked or the copy is not whole; a read that breaks throws.
     */
    internal suspend fun copySong(
        context: Context,
        songId: String,
        target: File,
        onProgress: (copied: Long, total: Long) -> Unit = { _, _ -> },
    ): Boolean {
        val caches = EntryPointAccessors.fromApplication(context.applicationContext, Caches::class.java)
        val downloads = caches.downloadCache()
        val listen = caches.playerCache()
        val onPhone = CloudPlayback.isComplete(downloads, songId) || CloudPlayback.isComplete(listen, songId)
        val uri = if (onPhone) {
            // Never opened: every byte comes from the cache under the song's id.
            Uri.parse(songId)
        } else {
            when (val t = CloudStreams.target(context, songId, direct = false)) {
                is CloudStreams.Target.Ready -> Uri.parse(t.url)
                else -> return false
            }
        }
        val source = if (onPhone) {
            CloudPlayback.cacheChain(downloads, listen).createDataSource()
        } else {
            CloudLoopbackDataSource.Factory(forPlayer = false).createDataSource()
        }
        try {
            val total = source.open(DataSpec.Builder().setUri(uri).setKey(songId).build())
            var copied = 0L
            FileOutputStream(target).use { out ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = source.read(buffer, 0, buffer.size)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    copied += n
                    if (total > 0) onProgress(copied, total)
                }
            }
            return copied > 0 && (total <= 0 || copied == total)
        } finally {
            runCatching { source.close() }
        }
    }

    /** The app has an activity on screen (the share sheet can be opened from it). */
    private fun onScreen(): Boolean {
        val state = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(state)
        return state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private fun open(context: Context, file: File, mimeType: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, R.string.cloud_share_failed, Toast.LENGTH_LONG).show()
        }
    }
}
