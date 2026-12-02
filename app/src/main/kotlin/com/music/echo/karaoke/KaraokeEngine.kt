package iad1tya.echo.music.karaoke

import android.app.ActivityManager
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.utils.PrefsBridge
import kotlinx.coroutines.CancellationException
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
import java.util.concurrent.atomic.AtomicInteger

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
 * half the cores; a song already prepared, or being prepared, is never started again when the queue moves on. Memory:
 * a model the phone cannot hold is refused, and a song is only started when the heap has room for it.
 * Logs carry the video id and counts, never a title.
 */
object KaraokeEngine {
    private const val TAG = "Karaoke"

    sealed interface Status {
        data class Preparing(val percent: Int) : Status
        data object Ready : Status
        data class Failed(val reason: Reason) : Status
    }

    enum class Reason { NO_MODEL, TOO_LONG, NO_MEMORY, NO_AUDIO, OTHER }

    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    /** The song the player is playing WITHOUT its vocals right now (set by the audio thread when that changes). */
    private val _substituting = MutableStateFlow<String?>(null)
    val substituting: StateFlow<String?> = _substituting.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    @Volatile private var worker: Job? = null
    private val wanted = ArrayList<String>()

    /** Read on the audio thread. */
    @Volatile var enabled = false
        private set
    @Volatile private var model: KaraokeModel? = null

    /**
     * The switch is on AND a model is picked and on the phone: only then does the audio processor take part in the chain
     * (rule 7). Owner 2026-12-02 («si lo del karaoke no se puede integrar… quítalo, a menos que se pueda dejar»): with the
     * switch off the chain is exactly the one without karaoke, whatever is downloaded. The chain is set up per song, so
     * turning it on mid-song takes effect from the next one (the lyrics say so).
     */
    @Volatile var armed = false
        private set
    @Volatile private var loaded: Triple<String, KaraokeModel, KaraokeCache.Instrumental>? = null
    @Volatile private var appContext: Context? = null

    private val version = AtomicInteger(0)

    /** Bumped each time what may be played changes: the audio thread looks again only then, never per buffer. */
    val readyVersion: Int get() = version.get()

    /**
     * The player moved to [current] (with [next] after it), or the switch or the model changed: prepare what is missing,
     * current first. Main thread; reads the settings from the in-memory snapshot (no blocking read).
     */
    fun onQueue(service: MusicService, current: String?, next: String?, settings: Pair<Boolean, String?>? = null) {
        appContext = service.applicationContext
        // [settings] comes straight from the settings store when it changed; otherwise the in-memory snapshot.
        val nowEnabled = settings?.first ?: PrefsBridge.peek(KaraokeEnabledKey) ?: false
        val nowModel = KaraokeModel.fromKey(if (settings != null) settings.second else PrefsBridge.peek(KaraokeModelKey))
        if (nowEnabled != enabled || nowModel != model) {
            enabled = nowEnabled
            model = nowModel
            loaded = null
            version.incrementAndGet()
        }
        armed = nowEnabled && nowModel != null && KaraokeModelStore.isReady(service, nowModel)
        val ids = if (nowEnabled) listOfNotNull(current, next).distinct() else emptyList()
        synchronized(wanted) {
            wanted.clear()
            wanted.addAll(ids)
        }
        if (ids.isEmpty()) return
        val m = nowModel
        if (m == null || !KaraokeModelStore.isReady(service, m)) {
            current?.let { id -> _status.update { it + (id to Status.Failed(Reason.NO_MODEL)) } }
            return
        }
        if (!m.fitsMemory(totalRamMb(service))) {
            current?.let { id -> _status.update { it + (id to Status.Failed(Reason.NO_MEMORY)) } }
            return
        }
        // A status left by an earlier model (or by «no model yet») is not this model's answer.
        _status.update { map -> map.filterValues { it !is Status.Failed || it.reason != Reason.NO_MODEL } }
        // One worker walks whatever is wanted at each step: a song already being prepared keeps going when the queue moves
        // on to it (only a song no longer wanted is dropped).
        if (worker?.isActive == true) return
        worker = scope.launch {
            while (true) {
                val active = model ?: break
                val id = synchronized(wanted) {
                    wanted.firstOrNull { id ->
                        val s = _status.value[id]
                        !(s is Status.Ready && KaraokeCache.has(service, active, id)) && s !is Status.Failed
                    }
                } ?: break
                if (KaraokeCache.has(service, active, id)) {
                    _status.update { it + (id to Status.Ready) }
                    version.incrementAndGet()
                    continue
                }
                prepare(service, active, id)
            }
        }
    }

    private fun prepare(service: MusicService, model: KaraokeModel, mediaId: String) {
        val cancelled = { synchronized(wanted) { mediaId !in wanted } || this.model != model }
        _status.update { it + (mediaId to Status.Preparing(0)) }
        val started = System.currentTimeMillis()
        try {
            // A song is millions of samples per array: each step lets go of what it no longer needs, and a song is only
            // started when the heap has room for its peak (largeHeap still has a ceiling).
            val pcm = KaraokeAudioSource.read(service, mediaId, KaraokeCache.workDir(service), cancelled)
            val sourceRate = pcm.sampleRate
            val seconds = pcm.frames / sourceRate
            val frames44 = pcm.frames.toLong() * MODEL_RATE / sourceRate
            // Peak: the mix and the instrumental at 44.1 kHz (four arrays the length of the song) plus one piece's separator
            // buffers — the song is separated in pieces (separateInSegments), so the piece, not the song, sets that part.
            if (!heapHasRoom(frames44 * 4L * 4L + SEGMENT_HEAP_BYTES)) {
                _status.update { it + (mediaId to Status.Failed(Reason.NO_MEMORY)) }
                Timber.tag(TAG).w("KARAOKE no memory id=%s seconds=%d", mediaId, seconds)
                return
            }
            var left: FloatArray? = KaraokeResampler.resample(pcm.takeLeft(), sourceRate, MODEL_RATE)
            var right: FloatArray? = KaraokeResampler.resample(pcm.takeRight(), sourceRate, MODEL_RATE)
            val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
            val (instL, instR) = KaraokeOnnxNetwork(KaraokeModelStore.file(service, model), threads).use { network ->
                val separator = MdxSeparator(model.params, network)
                separateInSegments(
                    left!!, right!!, SEGMENT_FRAMES, MARGIN_FRAMES, FADE_FRAMES, cancelled,
                    progress = { done, total -> _status.update { it + (mediaId to Status.Preparing(done * 100 / total.coerceAtLeast(1))) } },
                ) { l, r -> separator.separate(l, r, cancelled) { _, _ -> } }
            }
            if (model.outputsVocals) {
                // In place: the instrumental is the mix minus the vocals, without a second pair of arrays.
                val mixL = left!!
                val mixR = right!!
                for (i in instL.indices) instL[i] = mixL[i] - instL[i]
                for (i in instR.indices) instR[i] = mixR[i] - instR[i]
            }
            left = null
            right = null
            val outL = KaraokeResampler.resample(instL, MODEL_RATE, sourceRate)
            val outR = KaraokeResampler.resample(instR, MODEL_RATE, sourceRate)
            KaraokeCache.write(service, model, mediaId, sourceRate, outL, outR, KaraokeCache.DEFAULT_MAX_BYTES)
            _status.update { it + (mediaId to Status.Ready) }
            version.incrementAndGet()
            Timber.tag(TAG).i(
                "KARAOKE ready id=%s model=%s seconds=%d took=%dms",
                mediaId, model.key, seconds, System.currentTimeMillis() - started,
            )
        } catch (e: KaraokeCancelled) {
            _status.update { it - mediaId }
        } catch (e: CancellationException) {
            _status.update { it - mediaId }
            throw e
        } catch (e: OutOfMemoryError) {
            _status.update { it + (mediaId to Status.Failed(Reason.NO_MEMORY)) }
            Timber.tag(TAG).w("KARAOKE out of memory id=%s model=%s", mediaId, model.key)
        } catch (e: Throwable) {
            // Throwable, not Exception: a native library that fails to load (UnsatisfiedLinkError) must not take the app down.
            val reason = when (e.message) {
                "too long" -> Reason.TOO_LONG
                "no audio track" -> Reason.NO_AUDIO
                else -> Reason.OTHER
            }
            _status.update { it + (mediaId to Status.Failed(reason)) }
            Timber.tag(TAG).w("KARAOKE failed id=%s model=%s (%s)", mediaId, model.key, e.javaClass.simpleName)
        }
    }

    private fun heapHasRoom(bytes: Long): Boolean {
        val rt = Runtime.getRuntime()
        val free = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
        return free > bytes + HEAP_RESERVE_BYTES
    }

    private fun totalRamMb(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem / (1024L * 1024L)
    }

    /**
     * The instrumental of [mediaId] at [sampleRate], for the audio thread: null unless the switch is on and it is ready.
     * The file is mapped once per song and model; nothing here reads the settings store.
     */
    fun instrumentalFor(mediaId: String?, sampleRate: Int): KaraokeCache.Instrumental? {
        if (!enabled || mediaId == null) return null
        val m = model ?: return null
        loaded?.let { (id, lm, inst) -> if (id == mediaId && lm == m) return inst.takeIf { it.sampleRate == sampleRate } }
        val context = appContext ?: return null
        val inst = KaraokeCache.open(context, m, mediaId) ?: return null
        loaded = Triple(mediaId, m, inst)
        return inst.takeIf { it.sampleRate == sampleRate }
    }

    /** Called by the audio thread when what it plays changes: the song now heard without vocals, or null. */
    fun reportSubstituting(mediaId: String?) {
        if (_substituting.value != mediaId) _substituting.value = mediaId
    }

    /** The rate the MDX-Net models were trained at. */
    private const val MODEL_RATE = 44_100

    /** What the rest of the app keeps for itself while a song is prepared. */
    private const val HEAP_RESERVE_BYTES = 64L * 1024 * 1024

    /** 30 s pieces with 4 s of the song on each side (the model's own chunks are ~6 s) and a 50 ms crossfade at each seam. */
    private const val SEGMENT_FRAMES = 30 * MODEL_RATE
    private const val MARGIN_FRAMES = 4 * MODEL_RATE
    private const val FADE_FRAMES = MODEL_RATE / 20

    /** One 38 s piece in the separator: about nine arrays of it. */
    private const val SEGMENT_HEAP_BYTES = (SEGMENT_FRAMES + 2L * MARGIN_FRAMES) * 4L * 9L
}
