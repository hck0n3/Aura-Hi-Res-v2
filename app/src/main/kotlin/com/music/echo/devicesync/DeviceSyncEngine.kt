package iad1tya.echo.music.devicesync

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import iad1tya.echo.music.db.entities.EnhancedShuffleContextEntity
import iad1tya.echo.music.db.entities.EnhancedShufflePlayedEntity
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.commitPendingManualChange
import iad1tya.echo.music.playback.seekToNextSongManually
import iad1tya.echo.music.playback.seekToPreviousSongManually
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import timber.log.Timber

/**
 * Row 528 — the user's devices, in step. Lives inside the playback service (it needs the player and the database) and only does
 * anything while the app is PAIRED: by the license (purchase email typed at activation — nothing to configure) or by a code typed in Ajustes ▸ Sincronizar dispositivos.
 *
 *  · Shuffle progress: the songs already played in each shuffled list are reported to the room and the other devices' reports are
 *    merged into the local `enhanced_shuffle_played` memory ([ShuffleMerge]).
 *  · Hand-over (like Spotify Connect): the device that plays publishes what it plays; another one can take it over from the same
 *    second, send its own playback away, or press play / pause / next / previous on it.
 *  · A like or a list change here makes the others refresh at once.
 *
 * What goes to the room: song ids, titles, artists and cover URLs of the queue window, the position, device names. Nothing about the
 * account. The log carries counts and kinds only (AGENTS.md rule 4).
 */
class DeviceSyncEngine(private val service: MusicService) : DeviceSyncHub.Controller {
    private val appContext: Context = service.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = DeviceSyncClient(scope)
    private val statePrefs = appContext.getSharedPreferences("device_sync_state", Context.MODE_PRIVATE)

    @Volatile private var deviceId = ""
    @Volatile private var deviceName = ""
    @Volatile private var serverOffsetMs = 0L
    @Volatile private var shuffleEnabled = true
    @Volatile private var handoffEnabled = true
    @Volatile private var libraryEnabled = true
    @Volatile private var library: LibrarySync? = null
    private var libraryGroup: String? = null
    @Volatile private var helloLib = 0
    /** Row 745: the room keeps one «now» per device (its `hello_ok` says so with `nows`): the last one heard from each device. */
    @Volatile private var perDeviceNow = false
    private val remoteNows = java.util.concurrent.ConcurrentHashMap<String, NowState>()
    /**
     * Row 603: `hello_ok` keeps its turn behind the library while reports (`now`) are handled at once, on another coroutine. Every
     * change to what was heard ([remoteNows], [perDeviceNow], [serverOffsetMs], [DeviceSyncHub.remoteNow]) holds this lock, so a
     * stale report can never overwrite a newer one between the two.
     */
    private val nowLock = Any()
    private var remoteTick: Job? = null
    @Volatile private var listenedPlayer: androidx.media3.exoplayer.ExoPlayer? = null
    private val playWhenReadyListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            scope.launch { runCatching { evaluateRemote() } }
        }

        // Owner 2026-12-03 («reacciona muy lento»): the device that controls this one learned of a new song only from the report sent
        // RESPOND_AFTER_COMMAND_MS after its order, or at the next tick (TICK_MS); and of its length at the next heartbeat. Now the
        // song is told the moment it changes, and its length the moment the stream is ready ([NowSync.durationLearned]).
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publishSoon()

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) publishSoon()
        }
    }

    private fun publishSoon() {
        if (DeviceSyncHub.connection.value !is DeviceSyncHub.Connection.Connected) return
        scope.launch { runCatching { publishNow(force = false) } }
    }
    @Volatile private var everPlayed = false
    /** The local player holds the other device's queue only as a mirror, and has not played it here since. */
    @Volatile private var mirrorHeld = false

    /** Row 2255: «held back» is written once per hold, not on every report (303 equal lines in one shared log). */
    private var heldBackLogged = false
    private var lastSignature = ""
    private var lastPublishedAt = 0L
    private var lastPublishedPosition = 0L
    private var lastPublishedPlaying = false
    private var lastPublishedDuration = 0L
    @Volatile private var lastPublishedState: JsonObject? = null
    /**
     * Row 603: several callers publish from the IO pool (a song change or the stream ready, the report after an order, the tick, a
     * connection). Each builds, compares and sends under this lock, so the state built last is the one sent last: the room stamps
     * `at` on arrival, and an older song sent after a newer one would make the other device jump back.
     */
    private val publishLock = Mutex()
    private var pendingTake: Job? = null
    private var libraryPing: Job? = null
    private val pushedEpoch = java.util.concurrent.ConcurrentHashMap<String, Int>()
    @Volatile private var lastPushedAt = statePrefs.getLong("lastPushedAt", 0L)

    fun start() {
        DeviceSyncHub.controller = this
        loadPushedEpochs()
        scope.launch {
            client.state.collect {
                DeviceSyncHub.connection.value = it
                if (it !is DeviceSyncHub.Connection.Connected) library?.onDisconnected()
                when (it) {
                    DeviceSyncHub.Connection.Connected -> {
                        dropHold?.cancel()
                        dropHold = null
                    }
                    // Switched off or re-configured: nothing is controlled any more.
                    DeviceSyncHub.Connection.Off -> {
                        dropHold?.cancel()
                        dropHold = null
                        RemotePlayback.update(null, 0L)
                    }
                    else -> holdRemoteThroughDrop()
                }
            }
        }
        // Owner 2026-12-03 («en la TV… cambiar la canción desde el cel reacciona muy lento»): every message waited its turn behind the
        // library pages (database work, seconds each on a TV that just paired and pulls the whole library). Orders and reports are now
        // handled as they arrive ([RemotePlayback.handledAtOnce]); everything else keeps its order, as before, in its own queue.
        val inTurn = Channel<JsonObject>(Channel.UNLIMITED)
        scope.launch { for (msg in inTurn) handleSafely(msg) }
        scope.launch { client.messages.collect { if (RemotePlayback.handledAtOnce(it.str("t"))) handleSafely(it) else inTurn.send(it) } }
        scope.launch { configLoop() }
        scope.launch { tickLoop() }
        // With crossfade on (the default) an automatic song change swaps the player instance and skips onMediaItemTransition
        // (performCrossfadeSwap, CrossfadeEngine.kt), so the listener stayed on the outgoing player until the next tick: it moves to
        // the new one the moment the service publishes it (playerFlow), and the new song is told at once.
        scope.launch {
            service.playerFlow.collect { p ->
                if (p == null || DeviceSyncHub.connection.value !is DeviceSyncHub.Connection.Connected) return@collect
                runCatching { attachPlayerListener() }
                publishSoon()
            }
        }
    }

    /**
     * The app came back to the foreground (MusicService.onAppForegrounded). Owner 2026-11-22: «controlo el dispositivo 2 desde el 1, vuelvo
     * a la app y el 1 pierde el control; el mini reproductor muestra lo de aquí». A link that dropped in the background waited out its
     * backoff (up to 60 s) with the remote cleared: reconnect now, and decide again at once what the player shows.
     */
    fun onAppForegrounded() {
        client.reconnectNow()
        scope.launch {
            runCatching { if (DeviceSyncHub.connection.value is DeviceSyncHub.Connection.Connected) evaluateRemote() }
        }
    }

    private var dropHold: Job? = null

    /**
     * Owner 2026-11-22 («vuelvo a la app y el 1 pierde el control; el mini reproductor muestra lo de aquí»): a link that drops for a moment
     * (the app going to the background, a network switch) cleared the remote at once, so the player fell back to showing the local mirror
     * as if it were this device's own. The remote now stays shown for [RemotePlayback.LINK_DROP_HOLD_MS]; a reconnect in that time keeps
     * it (and the next report decides), a link that stays down clears it.
     */
    private fun holdRemoteThroughDrop() {
        if (!RemotePlayback.active || dropHold?.isActive == true) return
        dropHold = scope.launch {
            delay(RemotePlayback.LINK_DROP_HOLD_MS)
            if (DeviceSyncHub.connection.value !is DeviceSyncHub.Connection.Connected && RemotePlayback.active) {
                RemotePlayback.update(null, 0L)
                Timber.tag(TAG).i("DEVICE_SYNC remote control off: the link stayed down")
            }
        }
    }

    fun stop() {
        if (DeviceSyncHub.controller === this) DeviceSyncHub.controller = null
        library?.stop()
        library = null
        RemotePlayback.update(null, 0L)
        sayStopped()
        client.stop()
        DeviceSyncHub.devices.value = emptyList()
        synchronized(nowLock) {
            DeviceSyncHub.remoteNow.value = null
            remoteNows.clear()
        }
        scope.cancel()
    }

    /** Row 2112: the player is going away while the room thinks it plays: without this the other devices kept showing it for 70 s. */
    private fun sayStopped() {
        val state = lastPublishedState?.takeIf { lastPublishedPlaying } ?: return
        val position = lastPublishedPosition + (System.currentTimeMillis() - lastPublishedAt).coerceAtLeast(0L)
        client.send(buildJsonObject {
            put("t", "now")
            put("state", JsonObject(state + mapOf("playing" to JsonPrimitive(false), "positionMs" to JsonPrimitive(if (lastPublishedDuration > 0L) position.coerceAtMost(lastPublishedDuration) else position))))
        })
    }

    // ── configuration ──────────────────────────────────────────────────────────────────────────────

    private suspend fun configLoop() {
        kotlinx.coroutines.flow.combine(appContext.dataStore.data, DeviceSyncHub.pairingRefresh) { prefs, _ -> prefs }
            .map {
                val identity = iad1tya.echo.music.license.LicenseManager.syncIdentity(appContext)
                listOf(
                    it[DeviceSyncServerKey].orEmpty(),
                    it[DeviceSyncCodeKey].orEmpty(),
                    it[DeviceSyncDeviceNameKey].orEmpty(),
                    (it[DeviceSyncShuffleKey] ?: true).toString(),
                    (it[DeviceSyncHandoffKey] ?: true).toString(),
                    (it[DeviceSyncAutoKey] ?: true).toString(),
                    SyncCode.autoGroupId(identity?.first, identity?.second, SyncCode.accountOf(it)).orEmpty(),
                    (it[DeviceSyncLibraryKey] ?: true).toString(),
                )
            }
            .distinctUntilChanged()
            .collectLatest { cfg ->
                val server = cfg[0]; val code = cfg[1]; val name = cfg[2]
                val shuffle = cfg[3]; val handoff = cfg[4]; val auto = cfg[5]; val autoGroup = cfg[6]
                libraryEnabled = cfg[7].toBoolean()
                if (!libraryEnabled) {
                    DeviceSyncHub.libraryOwnedByDevices = false
                    DeviceSyncHub.libraryStatus.value = DeviceSyncHub.LibraryStatus.Off
                }
                // Another room, no room or «Biblioteca» off: the pulls ask the disk until a library sync says it again.
                DeviceSyncHub.removedOnDevices = null
                shuffleEnabled = shuffle.toBoolean()
                handoffEnabled = handoff.toBoolean()
                deviceName = name.ifBlank { Build.MODEL.orEmpty().ifBlank { "Aura" } }.take(40)
                client.stop()
                DeviceSyncHub.devices.value = emptyList()
                synchronized(nowLock) {
                    DeviceSyncHub.remoteNow.value = null
                    remoteNows.clear()
                }
                // A typed code wins; otherwise the license pairs the buyer's devices on its own.
                val normalized = SyncCode.normalize(code)
                val (groupId, by) = when {
                    // Guest mode: never paired, so nothing the guest does reaches the owner's other devices.
                    iad1tya.echo.music.utils.GuestProfile.active -> null to DeviceSyncHub.PairedBy.None
                    normalized != null -> SyncCode.groupId(normalized) to DeviceSyncHub.PairedBy.Code
                    auto.toBoolean() && autoGroup.isNotEmpty() -> autoGroup to DeviceSyncHub.PairedBy.License
                    else -> null to DeviceSyncHub.PairedBy.None
                }
                DeviceSyncHub.pairedBy.value = by
                val url = groupId?.let { SyncCode.socketUrl(server.ifBlank { DEVICE_SYNC_DEFAULT_SERVER }, it) }
                if (url == null) return@collectLatest
                if (groupId != null && groupId != libraryGroup) {
                    library?.stop()
                    val dislikeStore = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(appContext)
                    library = LibrarySyncAndroid.create(appContext, service.database, dislikeStore, dislikeStore.disliked, scope, { client.send(it) }, { libraryEnabled }, by == DeviceSyncHub.PairedBy.License, groupId)
                        .also { it.start() }
                    libraryGroup = groupId
                }
                deviceId = ensureDeviceId()
                DeviceSyncHub.thisDeviceId.value = deviceId
                client.start(url) { hello() }
                Timber.tag(TAG).i("DEVICE_SYNC paired by=%s, connecting", by.name)
            }
    }

    private suspend fun ensureDeviceId(): String {
        val stored = appContext.dataStore.data.first()[DeviceSyncDeviceIdKey]
        // Row 540: the id comes from this hardware. A stored id that is different was COPIED here (backup, device transfer) or is the old
        // random one: replace it, so two devices can never share one.
        val hardware = DeviceIdentity.fromHardware(
            runCatching { android.provider.Settings.Secure.getString(appContext.contentResolver, android.provider.Settings.Secure.ANDROID_ID) }.getOrNull(),
        )
        if (hardware != null) {
            if (stored != hardware) {
                appContext.dataStore.edit { it[DeviceSyncDeviceIdKey] = hardware }
                if (!stored.isNullOrBlank()) Timber.tag(TAG).i("DEVICE_SYNC device id re-derived from this hardware (it was copied or old)")
            }
            return hardware
        }
        if (!stored.isNullOrBlank()) return stored
        val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
        val random = SecureRandom()
        val fresh = "d" + buildString { repeat(19) { append(alphabet[random.nextInt(alphabet.length)]) } }
        appContext.dataStore.edit { it[DeviceSyncDeviceIdKey] = fresh }
        return fresh
    }

    private fun hello(): JsonObject = buildJsonObject {
        put("t", "hello")
        put("device", buildJsonObject {
            put("id", deviceId)
            put("name", deviceName)
            put("kind", if (appContext.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone")
        })
    }

    // ── incoming ───────────────────────────────────────────────────────────────────────────────────

    private suspend fun handleSafely(msg: JsonObject) {
        runCatching { handle(msg) }.onFailure { e -> Timber.tag(TAG).w("handle failed: %s", e.javaClass.simpleName) }
    }

    private suspend fun handle(msg: JsonObject) {
        if (library?.handle(msg) == true) return
        when (msg.str("t")) {
            "hello_ok" -> {
                helloLib = msg.int("lib") ?: 0
                DeviceSyncHub.devices.value = parseDevices(msg["devices"])
                synchronized(nowLock) {
                    msg.long("serverTime")?.let { serverOffsetMs = it - System.currentTimeMillis(); DeviceSyncHub.serverOffsetMs = serverOffsetMs; DeviceSyncHub.serverClockKnown = true }
                    // Row 745: a room that keeps one «now» per device lists them all (`nows`); an older room only has its single `now`.
                    perDeviceNow = msg["nows"] is JsonArray
                    val heard = remoteNows.values.toList() + listOfNotNull(DeviceSyncHub.remoteNow.value)
                    remoteNows.clear()
                    val nows = (msg["nows"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { o -> parseNow(o) } }
                    val kept = RemotePlayback.nowsAfterHello(nows, heard, msg.long("serverTime"))
                    if (kept.isNotEmpty()) {
                        remoteNows.putAll(kept)
                        showRemoteNow(RemotePlayback.pickRemote(remoteNows.values, deviceId, serverNow()))
                    } else (msg["now"] as? JsonObject)?.let { setRemoteNow(it) }
                }
                Timber.tag(TAG).i("DEVICE_SYNC connected devices=%d", DeviceSyncHub.devices.value.size)
                onConnected()
            }
            "devices" -> DeviceSyncHub.devices.value = parseDevices(msg["devices"])
            "now" -> (msg["state"] as? JsonObject)?.let { setRemoteNow(it) }
            "shuffle" -> {
                val ctx = msg.str("ctx") ?: return
                applyShuffle(ctx, msg.int("epoch") ?: 0, msg.strings("add"), msg.str("last"))
            }
            "shuffle_full" -> {
                var contexts = 0
                (msg["items"] as? JsonArray)?.forEach { item ->
                    val o = item as? JsonObject ?: return@forEach
                    val ctx = o.str("ctx") ?: return@forEach
                    applyShuffle(ctx, o.int("epoch") ?: 0, o.strings("ids"), o.str("last"))
                    contexts++
                }
                Timber.tag(TAG).i("DEVICE_SYNC shuffle pulled contexts=%d", contexts)
            }
            "cmd" -> runCommand(msg.str("from").orEmpty(), msg.str("cmd").orEmpty(), msg["args"] as? JsonObject ?: JsonObject(emptyMap()))
            "cmd_fail" -> {
                // Row 809: the room already said the device is not there; the queue order's own fallback notice would say it twice.
                // A long order is one `cmd` per chunk and the room refuses each: one notice per order, while its watch still waits.
                if (msg.str("cmd") == CMD_QUEUE) { val watch = queueAckWatch; if (watch?.isActive != true) return; watch.cancel() }
                DeviceSyncHub.notice("Ese dispositivo no está conectado ahora.")
            }
            "library" -> {
                // Row 536: with the library synced through the room there is nothing to ask YouTube for.
                if (libraryEnabled) return
                // Row 678: a pull from YouTube, so it honours the download-sync switch (off on a fresh install).
                if (appContext.dataStore.data.first()[iad1tya.echo.music.constants.YtmSyncKey] == false) {
                    Timber.tag(TAG).i("DEVICE_SYNC library ping ignored: YouTube download sync is off")
                    return
                }
                Timber.tag(TAG).i("DEVICE_SYNC library ping kind=%s", msg.str("what").orEmpty())
                val what = msg.str("what").orEmpty()
                withContext(Dispatchers.Main) {
                    runCatching {
                        when (what) {
                            "likes" -> service.syncUtils.syncLikedSongs()
                            "playlists" -> service.syncUtils.syncSavedPlaylists()
                            else -> {
                                service.syncUtils.syncLikedSongs()
                                service.syncUtils.syncSavedPlaylists()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun setRemoteNow(state: JsonObject) {
        val now = parseNow(state) ?: return
        synchronized(nowLock) {
            // Kept per device even before the first hello says the room does so: that hello keeps every one heard after it.
            remoteNows[now.deviceId] = now
            if (perDeviceNow) {
                showRemoteNow(RemotePlayback.pickRemote(remoteNows.values, deviceId, serverNow()))
            } else showRemoteNow(if (now.deviceId == deviceId) null else now)
        }
    }

    private fun showRemoteNow(now: NowState?) {
        DeviceSyncHub.remoteNow.value = now
        scope.launch { runCatching { evaluateRemote() } }
    }

    // ── remote control: this device's own player shows and controls the other one (row 537) ───────────────────────────────────

    /**
     * Row 603: one evaluation per report runs on the IO pool, and each hops to the main thread before it applies what it read. One at a
     * time (each reads [DeviceSyncHub.remoteNow] once it holds this lock), so an older report is never applied after a newer one.
     */
    private val evaluateLock = Mutex()

    /** Decide whether the player is in «remote» mode, and keep the mirror and the timeline moving while it is. */
    private suspend fun evaluateRemote() { evaluateLock.withLock {
        val remote = DeviceSyncHub.remoteNow.value
        val localPlaying = onMain {
            val p = playerOrNull()
            p != null && p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED
        }
        val nowMs = System.currentTimeMillis()
        if (localPlaying) {
            lastLocalPlayingAt = nowMs
            mirrorHeld = false
        }
        // Row 594: only ONE device sounds. The one the user just started playing on wins; the other is asked to pause.
        val startedNow = localPlaying && !wasLocalPlaying
        wasLocalPlaying = localPlaying
        val sinceUserStart = if (startedNow) RemotePlayback.consumeUserStart(nowMs) else Long.MAX_VALUE
        if (RemotePlayback.shouldPauseOther(
                localStartedNow = startedNow,
                remote = remote,
                thisDeviceId = deviceId,
                handoffEnabled = handoffEnabled,
                connected = DeviceSyncHub.connection.value is DeviceSyncHub.Connection.Connected,
                msSinceOrderHere = nowMs - lastOrderHereAt,
                serverNowMs = serverNow(),
                msSinceUserStart = sinceUserStart,
            )
        ) {
            Timber.tag(TAG).i("DEVICE_SYNC started playing here while another device was playing: asked it to pause")
            remote?.let { control(it.deviceId, "pause") }
        } else if (startedNow && remote?.playing == true && sinceUserStart !in 0..RemotePlayback.USER_START_WINDOW_MS) {
            Timber.tag(TAG).i("DEVICE_SYNC started playing here without an in-app tap: the other device is left playing")
        }
        // Owner 2026-10-31: «cuando le puse pausa, de la nada me cambió la canción y me puso lo que se escuchaba en la Galaxy Tab, yo no
        // le dije que hiciera eso». Pausing HERE made this device look «silent», so it switched to showing the other device and replaced
        // its own queue with that one. A device that was playing a moment ago and was paused keeps its own song: the remote is shown
        // only to a device that has been idle (or after the user acts on a device from here).
        // Row 563 (owner 2026-10-31, beta 8: «el control remoto ya no funciona… no me sale Continuar desde aquí, la línea de tiempo no se registra, no aparece
        // el volumen»): beta 8 held the remote back after ANY pause here, which also switched off «Continuar aquí», the timeline and the volume while
        // the other device was PLAYING. The hold-back is only for the case that hurt: a remote that is NOT playing (shown only because this device
        // controlled it a while ago, so what it published is stale) must not replace the song this device was just playing.
        val heldBack = RemotePlayback.holdBack(
            localPlaying = localPlaying,
            remotePlaying = remote?.playing == true,
            remoteActive = RemotePlayback.active,
            sinceLocalPlayedMs = nowMs - lastLocalPlayingAt,
            graceMs = LOCAL_PAUSE_GRACE_MS,
        )
        val holding = heldBack && remote != null
        if (holding && !heldBackLogged) Timber.tag(TAG).i("DEVICE_SYNC remote control held back: stale paused remote, paused here a moment ago")
        heldBackLogged = holding
        val active = !heldBack && RemotePlayback.shouldBeActive(
            remote = remote,
            thisDeviceId = deviceId,
            handoffEnabled = handoffEnabled,
            connected = DeviceSyncHub.connection.value is DeviceSyncHub.Connection.Connected,
            localPlaying = localPlaying,
            controllingRecently = RemotePlayback.controllingRecently(),
            serverNowMs = serverNow(),
            inListenRoom = runCatching { service.listenTogetherManager.isInRoom }.getOrDefault(false),
        )
        if (!active || remote == null) {
            if (RemotePlayback.active) {
                RemotePlayback.update(null, serverNow())
                remoteTick?.cancel()
                remoteTick = null
                Timber.tag(TAG).i("DEVICE_SYNC remote control off")
            }
            return
        }
        if (!RemotePlayback.active) Timber.tag(TAG).i("DEVICE_SYNC remote control on")
        RemotePlayback.update(remote, serverNow())
        // Review C1: a player left ENDED (end of the queue, radio seed pending) keeps play-when-ready = true, and the mirror's seek or a
        // late radio append then made it sound here with no play-when-ready transition for the guard to see. Showing another device
        // drops play-when-ready and any pending radio auto-resume here — unless this device was just told to play (take-over).
        onMain { if (playerOrNull() != null && !RemotePlayback.localStartGranted()) service.standLocalDownForRemote() }
        // Row 595: a stale paused report must not replace this device's own queue (see RemotePlayback.shouldMirrorQueue).
        if (RemotePlayback.shouldMirrorQueue(remote, RemotePlayback.lastControlAtMs + serverOffsetMs)) {
            mirrorRemote(remote)
        } else {
            Timber.tag(TAG).i("DEVICE_SYNC mirror skipped: the paused report is older than our last order")
        }
        if (remote.playing && remoteTick?.isActive != true) {
            // One tick a second, only while the other device plays and this player is showing it.
            remoteTick = scope.launch {
                while (isActive && RemotePlayback.active && RemotePlayback.playing.value) {
                    delay(1_000L)
                    RemotePlayback.tick(serverNow())
                }
            }
        }
    } }

    /**
     * So this device's player has something to show — the other device's song, with its cover, title and lyrics — load its queue
     * window WITHOUT preparing or playing it (the same «restore» path the app uses at boot): nothing is downloaded and nothing sounds.
     */
    private suspend fun mirrorRemote(state: NowState) {
        val current = state.current ?: return
        onMain {
            val p = playerOrNull() ?: return@onMain
            mirrorHeld = true
            // A mirror is never left prepared: a READY player lets Bluetooth resume (or an error skip) start it here, and
            // every song change on the other device would download it again. The first request to play here prepares it.
            fun keepIdle() {
                if (p.playWhenReady) return
                if (p.playbackState != Player.STATE_IDLE) p.stop()
                service.mirrorUnprepared = true
            }
            if (p.currentMediaItem?.mediaId == current.id) {
                keepIdle()
                followQueue(p, state)
                return@onMain
            }
            for (i in 0 until p.mediaItemCount) {
                if (p.getMediaItemAt(i).mediaId == current.id) {
                    keepIdle()
                    p.seekTo(i, 0L)
                    followQueue(p, state)
                    return@onMain
                }
            }
            val items = state.items.map { it.toMirrorItem() }
            service.playQueue(
                ListQueue(title = state.deviceName.ifBlank { null }, items = items, startIndex = state.index, position = 0L),
                playWhenReady = false,
                isRestore = true,
                prepareRestore = false,
            )
            // Row 2112: the window comes in the order it will sound. The user's own shuffle, left on from his last list, would show it in
            // another one and [followQueue] could not keep it up to date; a new list here turns it off anyway unless he chose to keep it.
            if (p.shuffleModeEnabled && !appContext.dataStore.get(iad1tya.echo.music.constants.PersistentShuffleAcrossQueuesKey, false)) {
                service.setShuffleForRoom(false)
            }
        }
    }

    private fun NowItem.toMirrorItem(): MediaItem = MediaMetadata(
        id = id,
        title = title,
        artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
        duration = 0,
        thumbnailUrl = cover.ifBlank { null },
    ).toMediaItem()

    /**
     * Row 2112: the queue seen here follows what the other device will play next. It was loaded once, so a song added or moved there
     * (from here too) and what its smart queue brought never showed up, and tapping a stale row did nothing. Main thread only.
     */
    private fun followQueue(p: Player, state: NowState) {
        // Told in the order it will sound; a queue shuffled HERE has another order of its own.
        if (p.playWhenReady || p.shuffleModeEnabled) return
        val report = state.items.drop(state.index + 1)
        val from = p.currentMediaItemIndex + 1
        val edit = NowSync.mirrorEdit((from until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId }, report.map { it.id }, state.complete) ?: return
        val at = from + edit.keep
        if (edit.remove > 0) p.removeMediaItems(at, at + edit.remove)
        p.addMediaItems(at, report.drop(edit.keep).map { it.toMirrorItem() })
    }

    /** Starts playing for real: prepares an idle player and rewinds an ended one before `play()` (see [RemotePlayback.resumeStep]). */
    private fun resumePlayback(p: androidx.media3.exoplayer.ExoPlayer) {
        when (RemotePlayback.resumeStep(p.playbackState)) {
            RemotePlayback.ResumeStep.PREPARE -> p.prepare()
            RemotePlayback.ResumeStep.RESTART -> p.seekTo(p.currentMediaItemIndex.coerceAtLeast(0), 0L)
            RemotePlayback.ResumeStep.NONE -> Unit
        }
        p.play()
    }

    /** Re-evaluate the instant THIS device starts or stops playing, not at the next 4 s tick. */
    private suspend fun attachPlayerListener() {
        if (playerOrNull().let { it == null || it === listenedPlayer }) return
        onMain {
            val p = playerOrNull() ?: return@onMain
            if (p === listenedPlayer) return@onMain
            listenedPlayer?.removeListener(playWhenReadyListener)
            p.addListener(playWhenReadyListener)
            listenedPlayer = p
        }
    }

    private fun parseDevices(el: JsonElement?): List<SyncDevice> =
        (el as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            SyncDevice(id, o.str("name").orEmpty().ifBlank { "Dispositivo" }, o.str("kind").orEmpty())
        }

    private fun parseNow(o: JsonObject): NowState? {
        val items = (o["items"] as? JsonArray).orEmpty().mapNotNull { e ->
            val i = e as? JsonObject ?: return@mapNotNull null
            NowItem(i.str("id") ?: return@mapNotNull null, i.str("t").orEmpty(), i.str("a").orEmpty(), i.str("c").orEmpty())
        }
        if (items.isEmpty()) return null
        return NowState(
            items = items,
            index = (o.int("index") ?: 0).coerceIn(0, items.lastIndex),
            positionMs = o.long("positionMs") ?: 0L,
            playing = o["playing"]?.let { (it as? JsonPrimitive)?.booleanOrNull } ?: false,
            deviceId = o.str("deviceId").orEmpty(),
            deviceName = o.str("deviceName").orEmpty(),
            atMs = o.long("at") ?: serverNow(),
            durationMs = o.long("durationMs") ?: 0L,
            volume = o.int("vol")?.let { it.coerceIn(0, 1000) / 1000f } ?: -1f,
            shuffle = (o["shuf"] as? JsonPrimitive)?.booleanOrNull,
            contextId = o.str("ctx")?.takeIf { it.length <= 120 },
            complete = (o["more"] as? JsonPrimitive)?.booleanOrNull == false,
        )
    }

    // ── commands ───────────────────────────────────────────────────────────────────────────────────

    private suspend fun runCommand(from: String, cmd: String, args: JsonObject) {
        // Row 809: the controlled device confirms a queue order. It is an answer, not an order to this device: nothing below applies.
        if (cmd == CMD_QUEUE_OK) {
            val watch = queueAckWatch
            // An answer after the «not sent» notice already showed: a «done» toast now would contradict it.
            val late = watch != null && watch.isCompleted && !watch.isCancelled
            watch?.cancel()
            Timber.tag(TAG).i("DEVICE_SYNC queue order confirmed items=%d late=%b", args.int("n") ?: 0, late)
            // The menu and the row swipe withhold their own confirmation (row 733) while another device is controlled: it comes now, once that device did it.
            if (!late) {
                val label = if ((args["next"] as? JsonPrimitive)?.booleanOrNull == true) iad1tya.echo.music.R.string.play_next else iad1tya.echo.music.R.string.add_to_queue
                onMain { android.widget.Toast.makeText(appContext, label, android.widget.Toast.LENGTH_SHORT).show() }
            }
            return
        }
        // Row 2112: likewise the answer to a queue this device handed over: the other one did not take it.
        if (cmd == CMD_TAKE_NO) {
            val gave = gaveAway?.takeIf { (to, at) -> to == from && System.currentTimeMillis() - at in 0..GAVE_AWAY_MS }
            gaveAway = null
            Timber.tag(TAG).i("DEVICE_SYNC hand-over refused by the other device resumes=%b", gave != null)
            DeviceSyncHub.notice("Ese dispositivo no puede recibir la música ahora: está de invitado en una sala de Escuchar juntos o tiene apagado «Continuar en otro dispositivo».")
            if (gave != null) onMain {
                RemotePlayback.grantLocalStart()
                if (!service.player.playWhenReady) resumePlayback(service.player)
            }
            return
        }
        // An answer or an order of a newer app that this one does not know changes nothing here.
        if (cmd !in KNOWN_ORDERS) return
        Timber.tag(TAG).i("DEVICE_SYNC command %s", cmd)
        lastOrderHereAt = System.currentTimeMillis()
        // The other device is addressing THIS one as the player: what it orders may start playback here.
        RemotePlayback.grantLocalStart()
        // A crossfade swaps the player instance every song and the tick moves the listener only every TICK_MS: the song this order
        // brings must be heard by the listener that tells it at once.
        attachPlayerListener()
        if (cmd == "play" || cmd == "pause" || cmd == "next" || cmd == "prev" || cmd == "seek" || cmd == "dislike" || cmd == "like" || cmd == "playitem" || cmd == "volume" || cmd == "shuffle" || cmd == CMD_QUEUE) {
            // The device that sent the order is showing OUR timeline: tell it the new state as soon as the player has settled,
            // not at the next heartbeat (row 534).
            scope.launch {
                delay(RESPOND_AFTER_COMMAND_MS)
                runCatching { publishNow(force = true) }
            }
        }
        // Row 2112: the room owns this player. Obeying moved the music for a moment and the room moved it back; the report above tells the
        // controller where it really is. Play and pause stay: a guest may pause and come back.
        if (cmd in ROOM_OWNED_COMMANDS && runCatching { service.listenTogetherManager.shouldBlockPlaybackChanges() }.getOrDefault(false)) {
            Timber.tag(TAG).i("DEVICE_SYNC command %s ignored: guest of a Listen Together room", cmd)
            if (cmd == "take") {
                pendingTake?.cancel()
                refuseTake(from)
            }
            return
        }
        if (cmd == "play" || cmd == "pause" || cmd == "playitem") Timber.tag(TAG).i("START_CAUSE=remote_command cmd=%s", cmd)
        when (cmd) {
            // Row 596: a paused player may be IDLE (a restored/mirrored queue is never prepared) or ENDED, and play() alone does nothing then.
            "play" -> onMain { resumePlayback(service.player) }
            "pause" -> onMain { service.player.pause() }
            "next" -> onMain {
                val p = service.player
                service.commitPendingManualChange() // row 1341
                if (p.hasNextMediaItem()) service.seekToNextSongManually() else armPendingNext(p) // row 1307
            }
            "prev" -> onMain { if (!service.seekToSongBeforeQueue(restartsPastThreshold = true)) service.seekToPreviousSongManually() } // Rows 988, 1307
            "seek" -> args.long("positionMs")?.let { p -> onMain { service.player.seekTo(p) } }
            // Owner 2026-10-31: «toqué el no me gusta en mi cel mientras sonaba en la tablet… la tablet registró el no me gusta pero no
            // hizo lo que hace». The song is judged where it PLAYS: this device does the whole thing (remember it, drop it from the
            // queue, skip), but only if it is still the song the other device was looking at.
            "dislike" -> args.str("trackId")?.let { id ->
                onMain {
                    if (service.player.currentMediaItem?.mediaId == id) service.dislikeCurrentSong()
                    else Timber.tag(TAG).i("DEVICE_SYNC command dislike ignored: the song is no longer the current one")
                }
            }
            // The volume slider of the device that CONTROLS reaches the one that plays (owner 2026-10-31). It is this app's own volume
            // (the same one the in-app slider sets), 0..1000 per mille.
            // Owner 2026-10-31: the shuffle switch pressed on the controlling phone only reshuffled the PHONE's queue. It is the playing
            // device that shuffles (row 577).
            "shuffle" -> (args["on"] as? JsonPrimitive)?.booleanOrNull?.let { on -> onMain { service.player.shuffleModeEnabled = on } }
            "volume" -> args.int("level")?.let { level ->
                if (service.playerVolumeInitialized) service.playerVolume.value = (level.coerceIn(0, 1000) / 1000f)
            }
            // A row tapped in the other device's queue list: jump to that song here and play it.
            "playitem" -> args.str("trackId")?.let { id ->
                onMain {
                    val p = service.player
                    var found = false
                    for (i in 0 until p.mediaItemCount) {
                        if (p.getMediaItemAt(i).mediaId == id) {
                            p.seekTo(i, 0L)
                            resumePlayback(p)
                            found = true
                            break
                        }
                    }
                    if (!found) Timber.tag(TAG).i("DEVICE_SYNC command playitem ignored: the song is not in this queue")
                }
            }
            "like" -> args.str("trackId")?.let { id ->
                onMain {
                    if (service.player.currentMediaItem?.mediaId == id) service.toggleLike()
                    else Timber.tag(TAG).i("DEVICE_SYNC command like ignored: the song is no longer the current one")
                }
            }
            // Row 809 (owner 2026-11-24, H24): «Reproducir a continuación» / «Añadir a la cola» tapped on the device that controls this one.
            CMD_QUEUE -> {
                val chunk = (args["items"] as? JsonArray).orEmpty().mapNotNull { e ->
                    val i = e as? JsonObject ?: return@mapNotNull null
                    val id = i.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    MediaMetadata(
                        id = id,
                        title = i.str("t").orEmpty(),
                        artists = listOf(MediaMetadata.Artist(id = null, name = i.str("a").orEmpty())),
                        duration = 0,
                        thumbnailUrl = i.str("c")?.ifBlank { null },
                    ).toMediaItem()
                }
                // A long order comes in chunks: it is applied whole, in its own order, once its last chunk is here.
                val items = queueOrders.offer("$from/${args.str("q").orEmpty()}", args.int("i") ?: 0, args.int("of") ?: 1, chunk)
                val guest = runCatching { service.listenTogetherManager.let { it.isInRoom && !it.isHost } }.getOrDefault(false)
                // This device shows yet another one, or a Listen Together room owns its queue: not done, and not confirmed, so the
                // controller tells its user instead.
                if (items == null) {
                    Timber.tag(TAG).i("DEVICE_SYNC command queue chunk %d of %d", (args.int("i") ?: 0) + 1, args.int("of") ?: 1)
                } else if (items.isEmpty() || RemotePlayback.active || guest) {
                    Timber.tag(TAG).i("DEVICE_SYNC command queue ignored items=%d remote=%b guest=%b", items.size, RemotePlayback.active, guest)
                } else {
                    val next = (args["next"] as? JsonPrimitive)?.booleanOrNull == true
                    onMain { if (next) service.playNext(items) else service.addToQueue(items) }
                    client.send(buildJsonObject {
                        put("t", "cmd"); put("to", from); put("cmd", CMD_QUEUE_OK); put("args", buildJsonObject { put("n", items.size); put("next", next) })
                    })
                }
            }
            "handoff" -> if (handoffEnabled) {
                val to = args.str("to") ?: from
                val state = buildNow(TAKE_AHEAD, TAKE_ITEMS_CHARS)
                if (state != null && to.isNotBlank()) {
                    val sent = client.send(buildJsonObject {
                        put("t", "cmd"); put("to", to); put("cmd", "take"); put("args", buildJsonObject { put("state", state) })
                    })
                    // Row 569 (owner 2026-10-31: «la tablet me dijo sin conexión y paró la canción y no la volvió a reproducir»): this device paused
                    // itself even when the hand-over never left (the sync link was down), so the song stopped on BOTH devices. It only gives way
                    // when the other one has really been told to take over; otherwise it keeps playing.
                    if (sent) {
                        Timber.tag(TAG).i("START_CAUSE=handoff_pause")
                        giveWayTo(to)
                    } else Timber.tag(TAG).w("DEVICE_SYNC hand-over not sent (no link) — keeps playing here")
                }
            }
            // One this device asked for itself («Continuar aquí») is taken also with the switch off.
            "take" -> if (handoffEnabled || pendingTake?.isActive == true) {
                pendingTake?.cancel()
                // A state that is old is not a request to start playing NOW (a delayed or misrouted message must never make a device
                // start by itself — owner 2026-10-30: «de la nada me empezó a reproducir»).
                (args["state"] as? JsonObject)?.let { parseNow(it) }
                    ?.takeIf { serverNow() - it.atMs <= TAKE_MAX_AGE_MS }
                    ?.let { play(it) }
            } else refuseTake(from)
        }
    }

    /** Row 2112: who was handed the music that was sounding here, and when: if it answers that it cannot take it, it goes on here. */
    @Volatile private var gaveAway: Pair<String, Long>? = null

    /** The other device was told to take over: this one stops. */
    private suspend fun giveWayTo(deviceId: String) = onMain {
        gaveAway = if (service.player.playWhenReady) deviceId to System.currentTimeMillis() else null
        service.player.pause()
    }

    /** Tells [to] its music does not play here (an older app ignores an order it does not know). */
    private fun refuseTake(to: String) {
        client.send(buildJsonObject { put("t", "cmd"); put("to", to); put("cmd", CMD_TAKE_NO); put("args", buildJsonObject { }) })
    }

    // Owner log 2026-10-30 (tablet): «toqué siguiente y la tablet no cambiaba». At the end of the queue the smart queue takes ~10 s to
    // find the next songs, and a `next` in that gap did nothing — six taps in a row, only the seventh (after the refill) skipped. A
    // `next` that finds no next song now waits for the refill and skips as soon as one arrives (row 554). Taps while waiting count
    // (up to 3), the wait gives up after 30 s.
    @Volatile private var lastLocalPlayingAt = 0L
    @Volatile private var wasLocalPlaying = false
    @Volatile private var lastOrderHereAt = 0L

    private var pendingNexts = 0
    private var pendingNextListener: Player.Listener? = null
    private var pendingNextTimeout: Job? = null

    private fun armPendingNext(p: androidx.media3.exoplayer.ExoPlayer) {
        pendingNexts = (pendingNexts + 1).coerceAtMost(3)
        if (pendingNextListener == null) {
            val l = object : Player.Listener {
                override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                    if (pendingNexts > 0 && p.hasNextMediaItem()) {
                        pendingNexts--
                        p.seekToNext()
                        Timber.tag(TAG).i("DEVICE_SYNC next applied after the queue grew")
                        scope.launch { delay(RESPOND_AFTER_COMMAND_MS); runCatching { publishNow(force = true) } }
                    }
                    if (pendingNexts == 0) disarmPendingNext(p)
                }
            }
            pendingNextListener = l
            p.addListener(l)
        }
        pendingNextTimeout?.cancel()
        pendingNextTimeout = scope.launch {
            delay(30_000L)
            onMain { disarmPendingNext(p) }
        }
        Timber.tag(TAG).i("DEVICE_SYNC next waits for the queue (pending=%d)", pendingNexts)
    }

    private fun disarmPendingNext(p: androidx.media3.exoplayer.ExoPlayer) {
        pendingNexts = 0
        pendingNextListener?.let { p.removeListener(it) }
        pendingNextListener = null
        pendingNextTimeout?.cancel()
        pendingNextTimeout = null
    }

    private suspend fun play(state: NowState) {
        val items = state.items.map { item ->
            MediaMetadata(
                id = item.id,
                title = item.title,
                artists = listOf(MediaMetadata.Artist(id = null, name = item.artist)),
                duration = 0,
                thumbnailUrl = item.cover.ifBlank { null },
            ).toMediaItem()
        }
        val position = state.estimatedPositionMs(serverNow()).coerceAtLeast(0L)
        Timber.tag(TAG).i("DEVICE_SYNC taking over items=%d index=%d", items.size, state.index)
        Timber.tag(TAG).i("START_CAUSE=take")
        RemotePlayback.grantLocalStart()
        onMain {
            service.remoteRedirectBypass = true
            try {
                // Row 995: no «Reproduciendo desde» page here — the title is the other device's name and a `PL:` id is that device's own
                // (row 602); the context still files the no-repeat memory as before (row 593).
                service.playQueue(ListQueue(title = state.deviceName.ifBlank { null }, items = items, startIndex = state.index, position = position, contextId = state.contextId, sourceRoute = ListQueue.NO_SOURCE_ROUTE), playWhenReady = true)
            } finally {
                service.remoteRedirectBypass = false
            }
        }
    }

    override fun control(deviceId: String, command: String, positionMs: Long?, trackId: String?, levelPermille: Int?, flag: Boolean?) {
        scope.launch {
            val sent = client.send(buildJsonObject {
                put("t", "cmd"); put("to", deviceId); put("cmd", command)
                if (positionMs != null || trackId != null || levelPermille != null || flag != null) put("args", buildJsonObject {
                    if (flag != null) put("on", flag)
                    if (positionMs != null) put("positionMs", positionMs.coerceAtLeast(0L))
                    if (trackId != null) put("trackId", trackId)
                    if (levelPermille != null) put("level", levelPermille.coerceIn(0, 1000))
                })
            })
            if (!sent) {
                DeviceSyncHub.notice("Sin conexión con la sincronización.")
            }
        }
    }

    override fun takeOverFrom(deviceId: String) {
        scope.launch {
            // Row 2112: a guest's player belongs to the room: the other device would stop and nothing would start here.
            if (runCatching { service.listenTogetherManager.shouldBlockPlaybackChanges() }.getOrDefault(false)) {
                DeviceSyncHub.notice("Estás de invitado en una sala de Escuchar juntos. Sal de la sala para continuar aquí la música de otro dispositivo.")
                return@launch
            }
            // Owner 2026-10-31: after the link between two devices dropped, «Continuar aquí» brought back the OLD queue and played
            // what the other one had before. What we last heard from a device that was PLAYING and then went quiet is not what it
            // plays now: only a state that is still fresh may stand in for an answer that never comes (row 553).
            val fallback = DeviceSyncHub.remoteNow.value
                ?.takeIf { it.deviceId == deviceId }
                ?.takeIf { !it.playing || serverNow() - it.atMs <= RemotePlayback.FRESH_MS }
            val sent = client.send(buildJsonObject {
                put("t", "cmd"); put("to", deviceId); put("cmd", "handoff"); put("args", buildJsonObject { put("to", this@DeviceSyncEngine.deviceId) })
            })
            if (!sent) {
                DeviceSyncHub.notice("Sin conexión con la sincronización.")
                return@launch
            }
            pendingTake?.cancel()
            pendingTake = launch {
                // The other device answers in a blink with its exact position; if it never does (asleep, killed), carry on from the
                // last thing it published, moved on by the time that has passed.
                delay(TAKE_FALLBACK_MS)
                if (fallback != null) {
                    play(fallback)
                    // The other device never answered the hand-over: make sure it stops if it IS reachable, so both do not play.
                    client.send(buildJsonObject { put("t", "cmd"); put("to", deviceId); put("cmd", "pause") })
                } else {
                    DeviceSyncHub.notice("Ese dispositivo no responde. Cuando vuelva a conectarse, inténtalo de nuevo.")
                }
            }
        }
    }

    /**
     * A queue the user started on THIS device while it controls another one: the other device plays it (as a hand-over in the other
     * direction, without pausing anything here — nothing plays here). False when there is nothing to send or no one to send it to.
     */
    suspend fun sendQueueToRemote(status: iad1tya.echo.music.playback.queues.Queue.Status, contextId: String? = null): Boolean {
        val target = RemotePlayback.target.value ?: return false
        if (status.items.isEmpty()) return false
        val first = (status.mediaItemIndex - WINDOW_BEHIND).coerceAtLeast(0)
        val window = nowItems(status.items.drop(first).asSequence().take(WINDOW_BEHIND + TAKE_AHEAD + 1), TAKE_ITEMS_CHARS)
        val state = buildJsonObject {
            put("items", window)
            put("index", (status.mediaItemIndex - first).coerceIn(0, window.lastIndex))
            put("positionMs", status.position)
            put("playing", true)
            put("at", serverNow())
            // Row 593: the list this queue came from, so the device that plays it files it under that list (its «Ir a la lista» chip and
            // its no-repeat memory) instead of an anonymous queue.
            contextId?.takeIf { it.isNotBlank() && it.length <= 120 }?.let { put("ctx", it) }
        }
        val sent = client.send(buildJsonObject {
            put("t", "cmd"); put("to", target.deviceId); put("cmd", "take"); put("args", buildJsonObject { put("state", state) })
        })
        if (sent) {
            Timber.tag(TAG).i("DEVICE_SYNC queue sent to the controlled device items=%d", window.size)
            RemotePlayback.playing.value = true
        } else {
            // It will play here instead (MusicService.playQueue): the other device is no longer the one being controlled.
            RemotePlayback.update(null, serverNow())
            RemotePlayback.grantLocalStart()
            Timber.tag(TAG).i("DEVICE_SYNC remote control off: the queue could not be sent, it plays here")
            DeviceSyncHub.notice("Sin conexión con la sincronización.")
        }
        return sent
    }

    @Volatile private var queueAckWatch: Job? = null

    /** Row 809: the chunks of a queue order received here (touched only by the one collector of [client] messages). */
    private val queueOrders = RemotePlayback.QueueOrderAssembler<MediaItem>()
    private val queueSendLock = Any()

    /**
     * Row 809 (owner 2026-11-24, H24): «Reproducir a continuación» ([insertNext]) / «Añadir a la cola» while another device is controlled
     * from here: the songs go to THAT device as a `queue` order (ids plus what it needs to show them). The Worker forwards any `cmd` kind as
     * it is, so it needs no change. A device that does it answers `queue_ok`; an older app ignores an order it does not know (its
     * `runCommand` has no branch for it), so without that answer within [RemotePlayback.ANSWER_WAIT_MS] the user gets the notice of
     * before. False when nothing is controlled (the caller then edits its own queue as always).
     */
    fun queueOnRemote(items: List<MediaItem>, insertNext: Boolean): Boolean {
        val target = RemotePlayback.target.value ?: return false
        val sendable = items.filter { it.mediaId.isNotBlank() }
        if (sendable.isEmpty()) return false
        // The same size as the window a `take` carries, so one order stays far under the room's message limit.
        val chunks = RemotePlayback.queueChunks(sendable, WINDOW_BEHIND + WINDOW_AHEAD + 1)
        // Which order a chunk belongs to: the receiver applies an order only once all its chunks are there, in turn.
        val order = System.currentTimeMillis().toString()
        // One order at a time on the wire: two taps in a row on the IO pool would interleave their chunks and the receiver drop both.
        scope.launch { synchronized(queueSendLock) {
            // Armed before the first send, so an answer that comes back very fast still finds it to cancel.
            queueAckWatch?.cancel()
            val watch = scope.launch {
                delay(RemotePlayback.ANSWER_WAIT_MS)
                Timber.tag(TAG).i("DEVICE_SYNC queue order not confirmed: the controlled device does not know it")
                DeviceSyncHub.notice(appContext.getString(iad1tya.echo.music.R.string.device_sync_queue_edit_not_sent, target.deviceName.ifBlank { "—" }))
            }
            queueAckWatch = watch
            for ((index, chunk) in chunks.withIndex()) {
                val sent = client.send(buildJsonObject {
                    put("t", "cmd"); put("to", target.deviceId); put("cmd", CMD_QUEUE)
                    put("args", buildJsonObject {
                        put("items", buildJsonArray { chunk.forEach { add(nowItem(it)) } })
                        put("next", insertNext)
                        put("q", order); put("i", index); put("of", chunks.size)
                    })
                })
                if (!sent) {
                    watch.cancel()
                    DeviceSyncHub.notice("Sin conexión con la sincronización.")
                    return@launch
                }
            }
            Timber.tag(TAG).i("DEVICE_SYNC queue order sent items=%d next=%b", sendable.size, insertNext)
        } }
        return true
    }

    override fun sendTo(deviceId: String) {
        scope.launch {
            val state = buildNow(TAKE_AHEAD, TAKE_ITEMS_CHARS)
            if (state == null) {
                DeviceSyncHub.notice("No hay nada sonando para enviar.")
                return@launch
            }
            val sent = client.send(buildJsonObject {
                put("t", "cmd"); put("to", deviceId); put("cmd", "take"); put("args", buildJsonObject { put("state", state) })
            })
            if (sent) {
                Timber.tag(TAG).i("START_CAUSE=sent_away_pause")
                giveWayTo(deviceId)
            } else DeviceSyncHub.notice("Sin conexión con la sincronización.")
        }
    }

    override fun syncLibraryNow() {
        library?.resync()
    }

    override fun resolveHeldRemovals(apply: Boolean) {
        val lib = library ?: return
        scope.launch {
            runCatching { lib.resolveHeld(apply) }.onFailure { Timber.tag(TAG).w("LIB_SYNC held removals not resolved: %s", it.javaClass.simpleName) }
        }
    }

    override fun libraryChanged(what: String) {
        // Row 536: the room carries the change itself; the old «go and ask YouTube» ping is only for when this is switched off.
        val lib = library
        if (libraryEnabled && lib != null) {
            lib.kick(fast = true)
            return
        }
        if (what == "history") return // the ping makes the others read YouTube, which has nothing to do with Aura's own history
        libraryPing?.cancel()
        libraryPing = scope.launch {
            delay(LIBRARY_DEBOUNCE_MS)
            client.send(buildJsonObject { put("t", "library"); put("what", what) })
        }
    }

    // ── what this device plays ─────────────────────────────────────────────────────────────────────

    private suspend fun onConnected() {
        library?.onConnected(helloLib)
        lastSignature = ""
        publishNow(force = true)
        if (shuffleEnabled) {
            client.send(buildJsonObject { put("t", "shuffle_get") })
            pushShuffle()
        }
    }

    private suspend fun tickLoop() {
        while (scope.isActive) {
            delay(TICK_MS)
            if (DeviceSyncHub.connection.value !is DeviceSyncHub.Connection.Connected) continue
            runCatching {
                attachPlayerListener()
                evaluateRemote()
                publishNow(force = false)
                if (shuffleEnabled) pushShuffle()
            }.onFailure { Timber.tag(TAG).w("tick failed: %s", it.javaClass.simpleName) }
        }
    }

    /** As many [items] as fit in [maxChars] of JSON (the room drops a longer message without a word), never fewer than the first ones up to the current song. */
    private fun nowItems(items: Sequence<MediaItem>, maxChars: Int): JsonArray {
        var chars = 0
        return JsonArray(
            items.map { nowItem(it) }.withIndex()
                .takeWhile { (i, item) -> chars += item.toString().length + 1; i <= WINDOW_BEHIND || chars <= maxChars }
                .map { it.value }.toList(),
        )
    }

    /** The queue window around the current song, in the order it will sound, with the position — null when nothing is loaded. */
    private suspend fun buildNow(ahead: Int = WINDOW_AHEAD, maxChars: Int = NOW_ITEMS_CHARS): JsonObject? = onMain {
        val p = playerOrNull() ?: return@onMain null
        if (p.mediaItemCount == 0) return@onMain null
        val index = p.currentMediaItemIndex.coerceAtLeast(0)
        val timeline = p.currentTimeline
        val shuffled = p.shuffleModeEnabled
        val (order, at) = NowSync.playOrder(
            p.mediaItemCount, index, WINDOW_BEHIND, ahead,
            next = { timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffled) },
            previous = { timeline.getPreviousWindowIndex(it, Player.REPEAT_MODE_OFF, shuffled) },
        )
        val items = nowItems(order.asSequence().map { p.getMediaItemAt(it) }, maxChars)
        buildJsonObject {
            put("items", items)
            put("index", at)
            put("positionMs", p.currentPosition)
            p.duration.takeIf { it > 0L }?.let { put("durationMs", it) }
            put("playing", p.playWhenReady && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED)
            put("at", serverNow())
            if (service.playerVolumeInitialized) put("vol", (service.playerVolume.value.coerceIn(0f, 1f) * 1000).toInt())
            put("shuf", p.shuffleModeEnabled)
            // Row 2112: whether something sounds after these, so songs taken out of the end leave the others' view of it too.
            put("more", items.size < order.size || timeline.getNextWindowIndex(order.last(), Player.REPEAT_MODE_OFF, shuffled) != androidx.media3.common.C.INDEX_UNSET)
            service.shuffleContextId?.takeIf { it.isNotBlank() }?.let { put("ctx", it) }
        }
    }

    /** The service builds its player a moment after it starts; a request in that gap simply has nothing to say yet. */
    private fun playerOrNull(): androidx.media3.exoplayer.ExoPlayer? =
        try {
            service.player
        } catch (e: UninitializedPropertyAccessException) {
            null
        }

    private fun nowItem(mi: MediaItem): JsonObject {
        val meta = mi.metadata
        return buildJsonObject {
            put("id", mi.mediaId)
            put("t", (meta?.title ?: mi.mediaMetadata.title?.toString().orEmpty()).take(120))
            put("a", (meta?.artists?.joinToString { it.name } ?: mi.mediaMetadata.artist?.toString().orEmpty()).take(120))
            put("c", (meta?.thumbnailUrl ?: mi.mediaMetadata.artworkUri?.toString().orEmpty()).take(220))
        }
    }

    /** Publish while this device plays, once more when it stops, and never before it has played anything (a restored queue says nothing). */
    private suspend fun publishNow(force: Boolean) { publishLock.withLock {
        // While this player is only SHOWING the other device's playback it must not announce it as its own (it would overwrite
        // the real state in the room and the two devices would fight over who is playing).
        if (RemotePlayback.active) return
        val state = buildNow() ?: return
        val playing = (state["playing"] as? JsonPrimitive)?.booleanOrNull == true
        if (playing) {
            everPlayed = true
            mirrorHeld = false
        }
        // Owner 2026-11-22 (back in the app, the mini player showed the local queue): after a reconnect this device announced the
        // other one's mirrored queue, paused, as ITS own - the room keeps one «now», so the device that really plays was hidden until
        // its next heartbeat (up to 20 s). A mirror that never played here is not this device's playback.
        if (mirrorHeld) return
        if (!everPlayed && !force) return
        val currentId = ((state["items"] as? JsonArray)?.getOrNull(state.int("index") ?: 0) as? JsonObject)?.str("id").orEmpty()
        // Row 2112: the songs, the shuffle and the volume too: a change of those alone reached the others up to 20 s late.
        val signature = "$currentId|$playing|${state["shuf"]}|${state["more"]}|${state["vol"]}|${(state["items"] as? JsonArray)?.map { (it as? JsonObject)?.str("id") }.hashCode()}"
        val now = System.currentTimeMillis()
        val position = state.long("positionMs") ?: 0L
        val duration = state.long("durationMs") ?: 0L
        // A seek (here or from another device) changes neither the song nor play/pause, so it would only reach the others at the
        // next heartbeat: compare the position with where it should be by now.
        val changed = signature != lastSignature || NowSync.jumped(lastPublishedPosition, lastPublishedAt, lastPublishedPlaying, position, now) ||
            NowSync.durationLearned(lastPublishedDuration, duration)
        val due = playing && now - lastPublishedAt >= HEARTBEAT_MS
        if (!force && !changed && !due) return
        if (!everPlayed) return
        lastSignature = signature
        lastPublishedAt = now
        lastPublishedPosition = position
        lastPublishedPlaying = playing
        lastPublishedDuration = duration
        lastPublishedState = state
        client.send(buildJsonObject { put("t", "now"); put("state", state) })
    } }

    // ── shuffle progress ───────────────────────────────────────────────────────────────────────────

    /**
     * Row 602 — a YouTube-linked playlist has a DIFFERENT local id on every device (each one generates its own when the list arrives), and the
     * no-repeat memory is filed under `PL:<local id>`, so the same list was two unrelated contexts and its shuffle progress never met. Over the
     * wire a playlist context travels under the playlist's SYNC key (its browseId, or its own id) and is mapped back to the local id on arrival.
     * Albums, online lists and the library tabs already share one id everywhere.
     */
    private suspend fun contextToWire(ctx: String): String {
        if (!ctx.startsWith("PL:")) return ctx
        val localId = ctx.substring(3)
        val key = service.database.syncPlaylistRows().firstOrNull { it.id == localId }?.let { it.browseId ?: it.id } ?: localId
        return "PL:$key"
    }

    private suspend fun contextFromWire(ctx: String): String {
        if (!ctx.startsWith("PL:")) return ctx
        val key = ctx.substring(3)
        return "PL:" + (service.database.syncPlaylistIdFor(key) ?: key)
    }

    private suspend fun applyShuffle(wireCtx: String, epoch: Int, ids: List<String>, last: String?) {
        if (!shuffleEnabled || wireCtx.isBlank()) return
        val ctx = contextFromWire(wireCtx)
        val db = service.database
        val local = db.getEnhancedContext(ctx)
        val plan = ShuffleMerge.plan(local?.cycleCount ?: 0, db.playedSongIdsForContext(ctx).toHashSet(), epoch, ids)
        // The rows written here carry a stamp the outbox has already passed, so they are not echoed back.
        val stamp = maxOf(lastPushedAt, 1L)
        when (plan) {
            ShuffleMerge.Plan.Ignore -> return
            is ShuffleMerge.Plan.Reset -> {
                db.clearEnhancedContext(ctx)
                db.upsertEnhancedContext(
                    EnhancedShuffleContextEntity(ctx, last ?: local?.lastSongId, local?.lastPositionMs ?: 0L, plan.epoch, System.currentTimeMillis()),
                )
                plan.ids.forEach { db.insertEnhancedPlayed(EnhancedShufflePlayedEntity(ctx, it, stamp)) }
                pushedEpoch[ctx] = plan.epoch
            }
            is ShuffleMerge.Plan.Add -> plan.ids.forEach { db.insertEnhancedPlayed(EnhancedShufflePlayedEntity(ctx, it, stamp)) }
        }
        Timber.tag(TAG).i("DEVICE_SYNC shuffle applied %s", plan::class.simpleName.orEmpty())
        savePushedEpochs()
    }

    private suspend fun pushShuffle() {
        val db = service.database
        var since = lastPushedAt
        var sent = 0
        while (true) {
            val rows = db.enhancedPlayedSince(since, PUSH_BATCH)
            val contexts = db.allEnhancedContexts().associateBy { it.contextId }
            val byContext = rows.groupBy { it.contextId }
            val moved = contexts.values.filter { c -> pushedEpoch[c.contextId].let { it == null && c.cycleCount > 0 || it != null && c.cycleCount > it } }
                .map { it.contextId }
            val ids = byContext.keys + moved
            for (ctx in ids) {
                val epoch = contexts[ctx]?.cycleCount ?: 0
                val pushed = pushedEpoch[ctx]
                val all = if (pushed == null || epoch > pushed) db.playedSongIdsForContext(ctx) else emptyList()
                val (outEpoch, outIds) = ShuffleMerge.outgoing(epoch, pushed, all, byContext[ctx].orEmpty().map { it.songId }) ?: continue
                val chunks = if (outIds.isEmpty()) listOf(emptyList()) else outIds.chunked(CHUNK_IDS)
                val wireCtx = contextToWire(ctx)
                for (chunk in chunks) {
                    val ok = client.send(buildJsonObject {
                        put("t", "shuffle"); put("ctx", wireCtx); put("epoch", outEpoch)
                        put("add", JsonArray(chunk.map { JsonPrimitive(it) }))
                        contexts[ctx]?.lastSongId?.let { put("last", it) }
                    })
                    if (!ok) return
                    sent += chunk.size
                }
                pushedEpoch[ctx] = outEpoch
            }
            val newest = rows.maxOfOrNull { it.playedAt } ?: break
            since = maxOf(since, newest)
            lastPushedAt = since
            if (rows.size < PUSH_BATCH) break
        }
        if (sent > 0) Timber.tag(TAG).i("DEVICE_SYNC shuffle pushed ids=%d", sent)
        statePrefs.edit().putLong("lastPushedAt", lastPushedAt).apply()
        savePushedEpochs()
    }

    private fun loadPushedEpochs() {
        statePrefs.getString("epochs", null)?.split('\n')?.forEach { line ->
            val i = line.lastIndexOf('\t')
            if (i > 0) line.substring(i + 1).toIntOrNull()?.let { pushedEpoch[line.substring(0, i)] = it }
        }
    }

    private fun savePushedEpochs() {
        statePrefs.edit().putString("epochs", pushedEpoch.entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()
    }

    // ── small helpers ──────────────────────────────────────────────────────────────────────────────

    private fun serverNow() = System.currentTimeMillis() + serverOffsetMs

    private suspend fun <T> onMain(block: () -> T): T = withContext(Dispatchers.Main) { block() }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.strings(key: String): List<String> =
        (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

    private companion object {
        const val TAG = "DeviceSync"
        const val TICK_MS = 4_000L
        const val HEARTBEAT_MS = 20_000L
        const val TAKE_FALLBACK_MS = 2_500L
        const val TAKE_MAX_AGE_MS = 30_000L
        const val RESPOND_AFTER_COMMAND_MS = 600L
        const val LIBRARY_DEBOUNCE_MS = 3_000L
        /** After pausing here, the other device is not shown (and this queue is not replaced) for this long. */
        const val LOCAL_PAUSE_GRACE_MS = 10 * 60_000L
        const val WINDOW_BEHIND = 5
        const val WINDOW_AHEAD = 60
        /** Row 2112: a queue handed over travels whole up to here (60 songs cut long lists short), within the room's 128 K per message. */
        const val TAKE_AHEAD = 1_000
        const val TAKE_ITEMS_CHARS = 100_000
        /** The room keeps a report of 24 K at most; the rest of it is well under 2 K. */
        const val NOW_ITEMS_CHARS = 22_000
        /** What a guest of a Listen Together room does not take from the device that controls it. */
        val ROOM_OWNED_COMMANDS = setOf("next", "prev", "seek", "playitem", "shuffle", "take")
        const val PUSH_BATCH = 2_000
        const val CHUNK_IDS = 1_000
        /** Row 809: a queue edit sent to the controlled device, and its answer (an older app ignores both). */
        const val CMD_QUEUE = "queue"
        /** Every order [runCommand] can carry out. */
        val KNOWN_ORDERS = setOf(
            "play", "pause", "next", "prev", "seek", "dislike", "like", "playitem", "volume", "shuffle", CMD_QUEUE, "handoff", "take",
        )
        const val CMD_QUEUE_OK = "queue_ok"

        /** Row 2112: the answer to a `take` this device cannot do. */
        const val CMD_TAKE_NO = "take_no"
        const val GAVE_AWAY_MS = 10_000L
    }
}
