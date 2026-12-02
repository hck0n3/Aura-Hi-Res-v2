package iad1tya.echo.music.karaoke

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/** The karaoke switch (under the lyrics) and the model the user picked in Ajustes. */
val KaraokeEnabledKey = booleanPreferencesKey("karaokeEnabled")
val KaraokeModelKey = stringPreferencesKey("karaokeModel")

/**
 * Karaoke (owner 2026-12-02), the way limusic does it: with the switch on, the song that plays and the next one are
 * prepared in the background — read through the player's own data source, decoded, resampled to the model's 44.1 kHz,
 * separated by the MDX-Net model the user downloaded, resampled back to the song's own rate and kept in [KaraokeCache].
 * [KaraokeAudioProcessor] plays the instrumental in place of the song, frame for frame, the moment it is ready.
 *
 * Battery (rule 7): nothing runs with the switch off; one song at a time on a single background thread, ONNX limited to
 * half the cores; a song already prepared is never prepared again. Logs carry the video id and counts, never a title.
 */
object KaraokeEngine {
    private const val TAG = "Karaoke"

    sealed interface Status {
        data class Preparing(val percent: Int) : Status
        data object Ready : Status
        data class Failed(val reason: Reason) : Status
    }

    enum class Reason { NO_MODEL, TOO_LONG, NO_AUDIO, OTHER }

    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private var job: Job? = null
    private val wanted = ArrayList<String>()

    /** Read on the audio thread: the switch, and the one instrumental the player may be playing. */
    @Volatile var enabled = false
        private set
    @Volatile private var loaded: Pair<String, KaraokeCache.Instrumental>? = null
    @Volatile private var appContext: Context? = null

    /** Bumped each time an instrumental becomes ready: the audio thread looks again only then, never per buffer. */
    @Volatile var readyVersion = 0
        private set

    /**
     * The player moved to [current] (with [next] after it) or the switch changed: prepare what is missing, current
     * first. Main thread; cheap.
     */
    fun onQueue(service: MusicService, current: String?, next: String?) {
        appContext = service.applicationContext
        val wasEnabled = enabled
        enabled = service.dataStore.get(KaraokeEnabledKey, false)
        if (enabled != wasEnabled) readyVersion++
        val model = KaraokeModel.fromKey(service.dataStore[KaraokeModelKey])
        val ids = if (enabled) listOfNotNull(current, next).distinct() else emptyList()
        synchronized(wanted) {
            if (wanted == ids) return
            wanted.clear()
            wanted.addAll(ids)
        }
        job?.cancel()
        if (ids.isEmpty()) return
        if (model == null || !KaraokeModelStore.isReady(service, model)) {
            current?.let { id -> _status.update { it + (id to Status.Failed(Reason.NO_MODEL)) } }
            return
        }
        job = scope.launch {
            for (id in ids) {
                if (KaraokeCache.has(service, model, id)) {
                    _status.update { it + (id to Status.Ready) }
                    continue
                }
                prepare(service, model, id)
            }
        }
    }

    private fun prepare(service: MusicService, model: KaraokeModel, mediaId: String) {
        val myJob = job
        val cancelled = { myJob?.isActive == false || synchronized(wanted) { mediaId !in wanted } }
        _status.update { it + (mediaId to Status.Preparing(0)) }
        val started = System.currentTimeMillis()
        try {
            // A song is millions of samples per array: each step lets go of what it no longer needs (largeHeap still has a
            // ceiling), so at most the mix and one result are alive at a time.
            var pcm: KaraokePcm? = KaraokeAudioSource.read(service, mediaId, KaraokeCache.workDir(service), cancelled)
            val sourceRate = pcm!!.sampleRate
            val seconds = pcm.frames / sourceRate
            var left: FloatArray? = KaraokeResampler.resample(pcm.left, sourceRate, MODEL_RATE)
            var right: FloatArray? = KaraokeResampler.resample(pcm.right, sourceRate, MODEL_RATE)
            pcm = null
            val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            var (instL, instR) = KaraokeOnnxNetwork(KaraokeModelStore.file(service, model), threads).use { network ->
                MdxSeparator(model.params, network).separate(left!!, right!!, cancelled) { done, total ->
                    _status.update { it + (mediaId to Status.Preparing(done * 100 / total.coerceAtLeast(1))) }
                }
            }
            if (model.outputsVocals) {
                instL = instrumentalFromVocals(left!!, instL)
                instR = instrumentalFromVocals(right!!, instR)
            }
            left = null
            right = null
            val outL = KaraokeResampler.resample(instL, MODEL_RATE, sourceRate)
            val outR = KaraokeResampler.resample(instR, MODEL_RATE, sourceRate)
            KaraokeCache.write(service, model, mediaId, sourceRate, outL, outR, KaraokeCache.DEFAULT_MAX_BYTES)
            readyVersion++
            _status.update { it + (mediaId to Status.Ready) }
            Timber.tag(TAG).i(
                "KARAOKE ready id=%s model=%s seconds=%d took=%dms",
                mediaId, model.key, seconds, System.currentTimeMillis() - started,
            )
        } catch (e: KaraokeCancelled) {
            _status.update { it - mediaId }
        } catch (e: OutOfMemoryError) {
            _status.update { it + (mediaId to Status.Failed(Reason.OTHER)) }
            Timber.tag(TAG).w("KARAOKE out of memory id=%s model=%s", mediaId, model.key)
        } catch (e: Exception) {
            val reason = when (e.message) {
                "too long" -> Reason.TOO_LONG
                "no audio track" -> Reason.NO_AUDIO
                else -> Reason.OTHER
            }
            _status.update { it + (mediaId to Status.Failed(reason)) }
            Timber.tag(TAG).w("KARAOKE failed id=%s model=%s (%s)", mediaId, model.key, e.javaClass.simpleName)
        }
    }

    /**
     * The instrumental of [mediaId] at [sampleRate], for the audio thread: null unless the switch is on and it is ready.
     * The file is mapped once per song.
     */
    fun instrumentalFor(mediaId: String?, sampleRate: Int): KaraokeCache.Instrumental? {
        if (!enabled || mediaId == null) return null
        loaded?.let { (id, inst) -> if (id == mediaId) return inst.takeIf { it.sampleRate == sampleRate } }
        val context = appContext ?: return null
        val model = KaraokeModel.fromKey(context.dataStore[KaraokeModelKey]) ?: return null
        val inst = KaraokeCache.open(context, model, mediaId) ?: return null
        loaded = mediaId to inst
        return inst.takeIf { it.sampleRate == sampleRate }
    }

    /** The rate the MDX-Net models were trained at. */
    private const val MODEL_RATE = 44_100
}
