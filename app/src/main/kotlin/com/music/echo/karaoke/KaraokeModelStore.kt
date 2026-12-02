package iad1tya.echo.music.karaoke

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The downloaded karaoke models, in the app's private storage. A model is only ever used whole and verified: it is written
 * to a `.part` file, checked against its pinned size and SHA-256 ([KaraokeModel]), and only then renamed into place — a
 * download cut short or tampered with never reaches ONNX Runtime. Logs say which model and how it ended, nothing else.
 */
object KaraokeModelStore {
    private const val TAG = "Karaoke"

    /** The download in progress (model, percent), or null. App-wide: leaving Ajustes or turning the phone does not stop it. */
    private val _downloading = MutableStateFlow<Pair<KaraokeModel, Int>?>(null)
    val downloading: StateFlow<Pair<KaraokeModel, Int>?> = _downloading.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Starts downloading [model] unless one is already running; [onDone] runs on the main thread with the result. */
    fun startDownload(context: Context, model: KaraokeModel, onDone: (Boolean) -> Unit) {
        if (_downloading.value != null) return
        val app = context.applicationContext
        _downloading.value = model to 0
        scope.launch {
            val result = download(app, model) { done, total ->
                val percent = (done * 100 / total.coerceAtLeast(1)).toInt()
                if (_downloading.value?.second != percent) _downloading.value = model to percent
            }
            _downloading.value = null
            kotlinx.coroutines.withContext(Dispatchers.Main) { onDone(result.isSuccess) }
        }
    }

    private fun dir(context: Context): File = File(context.filesDir, "karaoke/models").apply { mkdirs() }

    fun file(context: Context, model: KaraokeModel): File = File(dir(context), model.fileName)

    /** Downloaded and verified (only a verified file is ever renamed into place). */
    fun isReady(context: Context, model: KaraokeModel): Boolean = file(context, model).length() == model.sizeBytes

    fun delete(context: Context, model: KaraokeModel) {
        file(context, model).delete()
        File(dir(context), model.fileName + ".part").delete()
    }

    /**
     * Downloads [model], reporting (bytes so far, total). Returns the verified file, or an error; a cancelled coroutine
     * stops it and leaves nothing behind.
     */
    suspend fun download(
        context: Context,
        model: KaraokeModel,
        progress: (Long, Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val target = file(context, model)
        if (isReady(context, model)) return@withContext Result.success(target)
        val part = File(dir(context), model.fileName + ".part")
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(model.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("HTTP ${connection.responseCode}")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (done + n > model.sizeBytes) error("larger than expected")
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        progress(done, model.sizeBytes)
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (done != model.sizeBytes || hash != model.sha256) error("verification failed")
            if (!part.renameTo(target)) error("could not store the model")
            Timber.tag(TAG).i("KARAOKE model %s downloaded", model.key)
            Result.success(target)
        } catch (e: Exception) {
            part.delete()
            if (e is kotlinx.coroutines.CancellationException) throw e
            Timber.tag(TAG).w("KARAOKE model %s download failed (%s)", model.key, e.javaClass.simpleName)
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }
}
