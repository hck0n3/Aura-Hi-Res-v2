package iad1tya.echo.music.devicesync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Row 534/537 — the other device's playback, shown and controlled by THIS device's own player, the way Cast and Spotify Connect do
 * (owner 2026-10-30: *«que arriba de la portada aparezca continuar desde aquí… que en la misma barra de tiempo vaya avanzando… y que
 * los controles de mi reproductor controlen a donde se está reproduciendo, para que no haya redundancia, como lo hace Spotify»*).
 *
 * The player already knows how to be a remote: for Cast it swaps its position, duration and play/pause state for the cast ones and
 * routes the transport buttons to the cast device. This object offers the SAME shape ([position], [duration], [playing], and
 * commands), so the player treats "playing on another of my devices" exactly like "casting", with no second set of controls.
 *
 * It is active only while another paired device is playing (or was just controlled from here) and THIS device is silent; the engine
 * decides ([shouldBeActive]) and keeps the flows moving. No flow runs while it is inactive (AGENTS rule 7).
 */
object RemotePlayback {
    /** How long a PAUSED remote stays «ours» after the last order sent from here, so it can be resumed from here. */
    const val CONTROL_HOLD_MS = 10 * 60_000L

    /** A playing remote must have spoken within this long (it heartbeats every 20 s); three missed beats and it is gone. */
    const val FRESH_MS = 70_000L

    /**
     * How long the remote stays shown while the link to the room is down. Covers the client's first reconnect (a 4 s backoff plus the
     * handshake; on coming back to the app there is no backoff). Chosen for this fix, not measured; confirmed by the owner 2026-11-24 (H24).
     */
    const val LINK_DROP_HOLD_MS = 10_000L

    /** The device being shown and controlled, with its last published state; null = this device plays for itself. */
    val target = MutableStateFlow<NowState?>(null)
    val position = MutableStateFlow(0L)
    val duration = MutableStateFlow(0L)
    val playing = MutableStateFlow(false)

    /** The other device's app volume as the slider here shows it (0..1). Follows what it publishes unless the user is dragging. */
    val volume = MutableStateFlow(1f)

    /** The other device's shuffle as the switch here shows it; follows what it publishes. */
    val shuffle = MutableStateFlow(false)

    @Volatile
    private var lastControlAt = 0L

    /** When (device clock) this device last sent an order to the other one. */
    val lastControlAtMs: Long get() = lastControlAt

    @Volatile
    private var lastVolumeAt = 0L
    private var lastVolumeSentAt = 0L
    private var volumeTrailing: Job? = null
    private val volumeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The volume slider while another device plays: sends at most ~8 times a second while dragging and always the last value.
     * Returns false when nothing is being controlled (the caller then moves its own volume).
     */
    fun setVolume(level: Float): Boolean {
        val t = target.value ?: return false
        val v = level.coerceIn(0f, 1f)
        val now = System.currentTimeMillis()
        lastControlAt = now
        lastVolumeAt = now
        volume.value = v
        volumeTrailing?.cancel()
        if (now - lastVolumeSentAt >= VOLUME_SEND_EVERY_MS) {
            lastVolumeSentAt = now
            DeviceSyncHub.controller?.control(t.deviceId, "volume", levelPermille = (v * 1000).toInt())
        } else {
            volumeTrailing = volumeScope.launch {
                delay(VOLUME_SEND_EVERY_MS)
                lastVolumeSentAt = System.currentTimeMillis()
                DeviceSyncHub.controller?.control(t.deviceId, "volume", levelPermille = (v * 1000).toInt())
            }
        }
        return true
    }

    private const val VOLUME_SEND_EVERY_MS = 120L

    /**
     * Row 2112: what was asked of the other device and its report cannot show yet (it answers about a second later). Until then every
     * recalculation put the bar, the play button and the shuffle switch back to the old report, and they jumped twice.
     */
    private class Asked(val deviceId: String, val reportAtMs: Long, val atMs: Long, val playing: Boolean?, val positionMs: Long?, val shuffle: Boolean?)

    @Volatile
    private var asked: Asked? = null

    private fun ask(t: NowState, playing: Boolean? = null, positionMs: Long? = null, shuffle: Boolean? = null) {
        val now = System.currentTimeMillis()
        val open = openAsk(t, now)
        asked = Asked(
            t.deviceId, t.atMs, now,
            playing ?: open?.playing,
            positionMs ?: open?.positionMs?.let { position.value },
            shuffle ?: open?.shuffle,
        )
    }

    private fun openAsk(state: NowState, nowMs: Long = System.currentTimeMillis()): Asked? =
        asked?.takeIf { it.deviceId == state.deviceId && stillAsked(it.reportAtMs, state.atMs, nowMs - it.atMs) }

    /** Pure: an order still waits for its answer while the report shown is the one it was given on, for [ANSWER_WAIT_MS] at most. */
    fun stillAsked(reportAtOrder: Long, reportAt: Long, sinceOrderMs: Long): Boolean =
        !answered(reportAtOrder, reportAt) && sinceOrderMs in 0 until ANSWER_WAIT_MS

    private fun shownPosition(state: NowState, open: Asked?, serverNowMs: Long): Long {
        val from = open?.positionMs ?: return state.estimatedPositionMs(serverNowMs).coerceIn(0L, if (state.durationMs > 0) state.durationMs else Long.MAX_VALUE)
        val moved = if (open.playing ?: state.playing) System.currentTimeMillis() - open.atMs else 0L
        return (from + moved).coerceIn(0L, if (state.durationMs > 0) state.durationMs else Long.MAX_VALUE)
    }

    val active: Boolean get() = target.value != null

    fun controllingRecently(nowMs: Long = System.currentTimeMillis()): Boolean =
        lastControlAt > 0L && nowMs - lastControlAt < CONTROL_HOLD_MS

    // ── commands (what the player's buttons call while [active]) ─────────────────────────────────────────────────────────────

    fun play(): Boolean = send("play", optimisticPlaying = true)
    fun pause(): Boolean = send("pause", optimisticPlaying = false)
    fun toggle(): Boolean = if (playing.value) pause() else play()
    fun next(): Boolean = send("next")
    fun previous(): Boolean = send("prev")

    /** «No me gusta» / «Me gusta» on the song shown here, done by the device that really plays it (see DeviceSyncEngine.runCommand). */
    /** The shuffle switch while another device plays: THAT device shuffles (false = nothing is controlled, the caller shuffles its own). */
    fun setShuffle(on: Boolean): Boolean {
        val t = target.value ?: return false
        lastControlAt = System.currentTimeMillis()
        shuffle.value = on
        ask(t, shuffle = on)
        DeviceSyncHub.controller?.control(t.deviceId, "shuffle", flag = on)
        return true
    }

    /**
     * The one door of every shuffle switch (row 577): while another device is controlled the switch drives THAT device, from its own
     * state; otherwise it flips the local player through [setLocal]. [localCurrent] is what the switch shows when nothing is controlled.
     */
    fun toggleShuffle(localCurrent: Boolean, setLocal: (Boolean) -> Unit) {
        if (active) setShuffle(!shuffle.value) else setLocal(!localCurrent)
    }

    /**
     * Row 603 (owner 2026-10-31: «en remoto intento cambiar la canción desde mi cel, el cel hace el intento y se devuelve a la que suena»):
     * the mini player's previous/next, the swipes on it and on the cover, and the ambient screen moved THIS device's own player, which only
     * mirrors the other one, so it snapped back. While another device is controlled the order goes to IT; otherwise [local] runs as before.
     */
    fun nextOrLocal(local: () -> Unit) { if (!next()) local() }

    fun previousOrLocal(local: () -> Unit) { if (!previous()) local() }

    fun dislike(): Boolean = sendForCurrentSong("dislike")
    fun like(): Boolean = sendForCurrentSong("like")

    /**
     * Row 564 — a row tapped in the queue list while another device is controlled: THAT device jumps to the song and plays it, as
     * the buttons already do. Before, the tap sought this device's own player and this device started playing — the remote was
     * left behind (owner 2026-10-31: «si cambio una canción desde mi cel y estoy mandando a la tablet se quita la conexión y me
     * empieza a reproducir desde el cel»).
     */
    fun playItem(trackId: String): Boolean {
        val t = target.value ?: return false
        if (trackId.isBlank()) return false
        lastControlAt = System.currentTimeMillis()
        playing.value = true
        ask(t, playing = true)
        DeviceSyncHub.controller?.control(t.deviceId, "playitem", trackId = trackId)
        return true
    }

    /**
     * Pure (row 809): the songs of one «Reproducir a continuación» / «Añadir a la cola» sent to the controlled device, in chunks of at
     * most [size], in their own order. The receiver puts them back together ([QueueOrderAssembler]) and applies the order whole.
     */
    fun <T> queueChunks(items: List<T>, size: Int): List<List<T>> = items.chunked(size)

    /**
     * Pure (row 809): the receiver's side of [queueChunks]. Chunks applied one by one broke the order: on an empty or IDLE player the
     * first chunk to arrive built a new queue and started on it. [offer] returns the whole order once chunk [index] of [count] is the
     * last one, null before; a chunk out of turn (another order, a gap) drops what was gathered, so a broken order is never applied.
     */
    class QueueOrderAssembler<T> {
        private var order: String? = null
        private var expected = 0
        private val gathered = mutableListOf<T>()

        fun offer(order: String, index: Int, count: Int, items: List<T>): List<T>? {
            if (count <= 1) {
                reset()
                return items
            }
            if (index == 0) {
                reset()
                this.order = order
            } else if (order != this.order || index != expected) {
                reset()
                return null
            }
            gathered += items
            expected = index + 1
            if (expected < count) return null
            return gathered.toList().also { reset() }
        }

        private fun reset() {
            order = null
            expected = 0
            gathered.clear()
        }
    }

    private fun sendForCurrentSong(command: String): Boolean {
        val t = target.value ?: return false
        val id = t.current?.id ?: return false
        lastControlAt = System.currentTimeMillis()
        DeviceSyncHub.controller?.control(t.deviceId, command, trackId = id)
        return true
    }

    fun seekTo(positionMs: Long): Boolean {
        val t = target.value ?: return false
        lastControlAt = System.currentTimeMillis()
        position.value = positionMs.coerceAtLeast(0L)
        ask(t, positionMs = position.value)
        DeviceSyncHub.controller?.control(t.deviceId, "seek", positionMs)
        return true
    }

    /** «Continuar aquí»: bring the playback to THIS device from the same second, and the other one pauses. */
    fun continueHere(): Boolean {
        val t = target.value ?: return false
        lastControlAt = 0L
        DeviceSyncHub.controller?.takeOverFrom(t.deviceId)
        return true
    }

    private fun send(command: String, optimisticPlaying: Boolean? = null): Boolean {
        val t = target.value ?: return false
        lastControlAt = System.currentTimeMillis()
        // The button answers at once; the other device's real state arrives within a second and overwrites this.
        if (optimisticPlaying != null) {
            playing.value = optimisticPlaying
            ask(t, playing = optimisticPlaying, positionMs = position.value)
        }
        DeviceSyncHub.controller?.control(t.deviceId, command)
        watchAnswer(t) // Row 602: next/previous too — a command nobody obeys is no longer silent.
        return true
    }

    private var answerWatch: Job? = null

    /**
     * Row 597 (owner 2026-10-31: «me decía que estaba sonando en la tablet y la tablet no sonaba hasta que la desbloqueé… y empezó a
     * reproducir en mi cel»): a sleeping device (locked screen, app dozed) never receives the order, yet the button had already said
     * «sonando». Every order a device obeys is answered by a fresh report from it within a second ([DeviceSyncEngine] republishes after each
     * command); if none arrives, the button goes back to the real state and the user is told, instead of pressing play again and again
     * until the controller falls back to playing here.
     */
    private fun watchAnswer(sent: NowState) {
        answerWatch?.cancel()
        answerWatch = volumeScope.launch {
            delay(ANSWER_WAIT_MS)
            val now = target.value ?: return@launch
            if (!answered(sent.atMs, now.atMs)) {
                playing.value = now.playing
                DeviceSyncHub.notice("${sent.deviceName.ifBlank { "El otro dispositivo" }} no responde: puede tener la pantalla bloqueada o la app dormida. Desbloquéalo, o toca «Continuar aquí» para seguir en este.")
            }
        }
    }

    const val ANSWER_WAIT_MS = 5_000L

    /** True when the other device has published something NEWER than the report we acted on. Pure. */
    fun answered(reportAtSent: Long, latestReportAt: Long): Boolean = latestReportAt > reportAtSent

    // ── state, fed by the engine ─────────────────────────────────────────────────────────────────────────────────────────────

    /** Make [state] (or nothing) the remote being shown. Keeps the optimistic play state while the user is mid-command. */
    fun update(state: NowState?, serverNowMs: Long) {
        target.value = state
        if (state == null) {
            asked = null
            playing.value = false
            position.value = 0L
            duration.value = 0L
            return
        }
        val open = openAsk(state)
        playing.value = open?.playing ?: state.playing
        duration.value = state.durationMs
        (open?.shuffle ?: state.shuffle)?.let { shuffle.value = it }
        // Do not fight the slider while the user is moving it: the device's own report catches up a couple of seconds later.
        if (state.volume >= 0f && System.currentTimeMillis() - lastVolumeAt > 2_500L) volume.value = state.volume
        position.value = shownPosition(state, open, serverNowMs)
    }

    /** One tick of the timeline (the engine calls it once a second, only while the remote plays). */
    fun tick(serverNowMs: Long) {
        val s = target.value ?: return
        if (!playing.value) return
        position.value = shownPosition(s, openAsk(s), serverNowMs)
    }

    /**
     * Pure (row 563): true when showing the other device would REPLACE the song this one was just playing with an old one. That is only the
     * case for a remote that is not playing (it is shown only because this device controlled it recently, so its state is stale), while this
     * device is silent after playing within [graceMs] and is not already controlling it. A remote that is PLAYING is always shown.
     */
    fun holdBack(localPlaying: Boolean, remotePlaying: Boolean, remoteActive: Boolean, sinceLocalPlayedMs: Long, graceMs: Long): Boolean =
        !localPlaying && !remotePlaying && !remoteActive && sinceLocalPlayedMs in 0 until graceMs

    /**
     * Row 595 (owner 2026-10-31: «cuando le di pausa a los dos, los dos dispositivos volvieron a la cola anterior… se puso otra canción en
     * pausa»): the other device's queue replaces this device's own only while what it published is NEWER than the last order sent from here
     * ([lastControlServerMs], the same moment on the room's clock) or while it is actually playing. A paused report published before our last
     * order is the old queue; mirroring it swapped the queues of two paused devices. Pure.
     */
    fun shouldMirrorQueue(remote: NowState, lastControlServerMs: Long, slackMs: Long = MIRROR_SLACK_MS): Boolean =
        remote.playing || lastControlServerMs <= 0L || remote.atMs + slackMs >= lastControlServerMs

    const val MIRROR_SLACK_MS = 1_500L

    /** What a player needs before `play()` can make it sound. */
    enum class ResumeStep { NONE, PREPARE, RESTART }

    /**
     * Row 596 (owner 2026-10-31: «después de la pausa le di play varias veces y la canción nunca volvió a sonar»): `play()` only sets
     * play-when-ready. A player left IDLE (a restored queue is never prepared, and a device whose queue was replaced by the other's report
     * is exactly that) or ENDED stays silent however many times it is pressed. [playbackState] is media3's `Player.STATE_*` (1 idle,
     * 4 ended). Pure.
     */
    fun resumeStep(playbackState: Int): ResumeStep = when (playbackState) {
        1 -> ResumeStep.PREPARE
        4 -> ResumeStep.RESTART
        else -> ResumeStep.NONE
    }

    /** An order from another device that arrived this recently explains why this device just started playing: it is not a user's tap here. */
    const val COMMAND_GRACE_MS = 5_000L

    @Volatile
    private var localStartGrantedAt = 0L

    /**
     * This device has been told to play HERE (an order from another device, a take-over, a queue that could not be sent away): for
     * [COMMAND_GRACE_MS] a local start is allowed even while another device is still shown.
     */
    fun grantLocalStart(nowMs: Long = System.currentTimeMillis()) {
        localStartGrantedAt = nowMs
    }

    /**
     * Pure (owner 2026-11-22: «la música que sonaba en el dispositivo 2 se pasó sola al 1, y Aura se abrió sola»): while another device is
     * shown and controlled from here, this player only holds its mirror. Anything that starts it locally without a grant — Bluetooth
     * resume, audio focus coming back, the network coming back, an error skip — is not a reason for the music to move here, the same
     * way a cast session keeps the local player silent.
     */
    fun blocksLocalStart(remoteActive: Boolean, msSinceGrant: Long): Boolean =
        remoteActive && msSinceGrant !in 0..COMMAND_GRACE_MS

    fun blocksLocalStartNow(nowMs: Long = System.currentTimeMillis()): Boolean =
        blocksLocalStart(active, nowMs - localStartGrantedAt)

    /** True while a [grantLocalStart] is still fresh (a take-over or an order to play here is in flight). */
    fun localStartGranted(nowMs: Long = System.currentTimeMillis()): Boolean =
        !blocksLocalStart(remoteActive = true, msSinceGrant = nowMs - localStartGrantedAt)

    /**
     * Pure: is a player with this state actually sounding (or about to: buffering with play-when-ready)? The same test the engine
     * uses for «this device plays». A player ENDED or IDLE with play-when-ready still set is NOT sounding — but a seek or a radio
     * append makes it sound without play-when-ready ever changing. [playbackState] is media3's `Player.STATE_*` (1 idle, 4 ended).
     */
    fun sounding(playWhenReady: Boolean, playbackState: Int): Boolean =
        playWhenReady && playbackState != 1 && playbackState != 4

    /** Pure (review C1): the local player is about to SOUND (whatever moved it) while another device is shown, with no grant. */
    fun blocksSounding(remoteActive: Boolean, msSinceGrant: Long, playWhenReady: Boolean, playbackState: Int): Boolean =
        sounding(playWhenReady, playbackState) && blocksLocalStart(remoteActive, msSinceGrant)

    fun blocksSoundingNow(playWhenReady: Boolean, playbackState: Int, nowMs: Long = System.currentTimeMillis()): Boolean =
        blocksSounding(active, nowMs - localStartGrantedAt, playWhenReady, playbackState)

    /** What an external PLAY (notification, lock screen, Bluetooth, watch, Android Auto) does. */
    enum class ExternalPlay { LOCAL, REMOTE, IGNORE }

    /**
     * Pure. Without a remote it plays here as always. With one, the button the controller shows is THIS player's (paused), so a press
     * is a play, and it goes to the device that really plays — except a PLAY from another app within [shieldMs] of an audio route
     * connecting, which is the Bluetooth stack's reconnect echo (registry 422), not a person: it is dropped instead of starting
     * the other device.
     */
    fun externalPlay(remoteActive: Boolean, fromOwnPackage: Boolean, sinceRouteConnectedMs: Long, shieldMs: Long): ExternalPlay = when {
        !remoteActive -> ExternalPlay.LOCAL
        !fromOwnPackage && sinceRouteConnectedMs in 0..shieldMs -> ExternalPlay.IGNORE
        else -> ExternalPlay.REMOTE
    }

    /**
     * Row 594 (owner 2026-10-31: «si está en remoto solo uno de los dos dispositivos debe mandar audio y obedecer al otro»): the device the
     * user just started playing on is the one that sounds. True when THIS device has just started playing by its own user's action while
     * ANOTHER device was audibly playing (fresh report), so the other must be told to pause. Orders that arrived from the other device a
     * moment ago ([msSinceOrderHere] under [COMMAND_GRACE_MS]: «continuar aquí», a queue sent here, a play) are not a tap and never trigger
     * it, so two devices cannot pause each other. Pure.
     */
    fun shouldPauseOther(
        localStartedNow: Boolean,
        remote: NowState?,
        thisDeviceId: String,
        handoffEnabled: Boolean,
        connected: Boolean,
        msSinceOrderHere: Long,
        serverNowMs: Long,
        /**
         * Owner 2026-11-22 («la música del dispositivo 2 se pasó sola al 1»): only a start the user asked for IN THIS APP moves the
         * music here. A start nobody asked for (Bluetooth resume, focus or network coming back, an error skip, an external PLAY) no
         * longer pauses the other device. Time since that in-app request ([noteUserStart]); out of [USER_START_WINDOW_MS] it does not count.
         */
        msSinceUserStart: Long,
    ): Boolean =
        localStartedNow && handoffEnabled && connected && remote != null &&
            remote.deviceId.isNotBlank() && remote.deviceId != thisDeviceId && remote.playing &&
            serverNowMs - remote.atMs <= FRESH_MS && msSinceOrderHere > COMMAND_GRACE_MS &&
            msSinceUserStart in 0..USER_START_WINDOW_MS

    /**
     * How long an in-app request to play still explains the start that follows it: a list or a search result can take a few seconds
     * to load before the player starts. Chosen for this fix, not measured; confirmed by the owner 2026-11-24 (H24).
     */
    const val USER_START_WINDOW_MS = 30_000L

    @Volatile
    private var userStartAt = 0L

    /** An in-app tap that asks THIS device to play ([entry] names it in the shared log; no title, artist or id). */
    fun noteUserStart(entry: String, nowMs: Long = System.currentTimeMillis()) {
        userStartAt = nowMs
        timber.log.Timber.tag("DeviceSync").i("START_CAUSE=tap entry=%s", entry)
    }

    /** Time since the last in-app request to play, used up by the start it explains (so a later automatic start does not reuse it). */
    fun consumeUserStart(nowMs: Long = System.currentTimeMillis()): Long {
        val at = userStartAt
        userStartAt = 0L
        return if (at <= 0L) Long.MAX_VALUE else nowMs - at
    }

    /**
     * Pure (row 745): with a room that keeps one «now» per device, the remote shown is the other device that PLAYS (fresh report), the
     * newest if several do; with none playing, the newest report of another device, as when the room kept a single one. Null when every
     * report is this device's own.
     */
    fun pickRemote(states: Collection<NowState>, thisDeviceId: String, serverNowMs: Long): NowState? {
        val others = states.filter { it.deviceId.isNotBlank() && it.deviceId != thisDeviceId }
        return others.filter { it.playing && serverNowMs - it.atMs <= FRESH_MS }.maxByOrNull { it.atMs }
            ?: others.maxByOrNull { it.atMs }
    }

    /**
     * Pure (owner 2026-12-03: «en la TV, cuando se vincula por el QR y quiero cambiar la canción desde el cel, reacciona muy lento»):
     * the messages that are handled the moment they arrive, never behind the library pages or the shuffle merge, which write to the
     * database and keep one queue between them (a freshly paired TV pulls the whole library). An order from the device that
     * controls this one ([type] `cmd`), its refusal by the room, and another device's report of what it plays.
     */
    fun handledAtOnce(type: String?): Boolean = type == "cmd" || type == "cmd_fail" || type == "now"

    /**
     * Pure: the reports kept when the room's `hello_ok` lists [listed]. Reports are handled at once ([handledAtOnce]) while `hello_ok`
     * keeps its turn behind the library, so a report [heard] after this hello ([helloAtMs], the room's clock; null = not said) may
     * already be here, and it is newer than the list: it stays. Anything heard before this hello is dropped, as before. Of several
     * reports of one device, the newest stays, whatever order they come in.
     */
    fun nowsAfterHello(listed: Collection<NowState>, heard: Collection<NowState>, helloAtMs: Long?): Map<String, NowState> {
        val kept = LinkedHashMap<String, NowState>()
        listed.forEach { kept[it.deviceId] = it }
        if (helloAtMs != null) {
            heard.forEach { if (it.atMs >= helloAtMs && it.atMs > (kept[it.deviceId]?.atMs ?: Long.MIN_VALUE)) kept[it.deviceId] = it }
        }
        return kept
    }

    /**
     * Pure: should THIS device show and control [remote]? Another device, that is playing and recently heard — or paused but just
     * controlled from here — while this device is silent, connected, and the user allows handing over.
     */
    fun shouldBeActive(
        remote: NowState?,
        thisDeviceId: String,
        handoffEnabled: Boolean,
        connected: Boolean,
        localPlaying: Boolean,
        controllingRecently: Boolean,
        serverNowMs: Long,
        /**
         * Row 617 (owner 2026-10-31: «parece que un dispositivo en remoto no puede usar Escuchar juntos»): inside a Listen Together room the
         * local player belongs to the room (the host's state is applied to it), so it cannot ALSO be the mirror of another device. The
         * room wins; the remote control comes back when the user leaves it.
         */
        inListenRoom: Boolean = false,
    ): Boolean {
        if (inListenRoom) return false
        if (remote == null || !handoffEnabled || !connected || localPlaying) return false
        if (remote.deviceId.isBlank() || remote.deviceId == thisDeviceId || remote.current == null) return false
        return if (remote.playing) serverNowMs - remote.atMs <= FRESH_MS else controllingRecently
    }
}
