package iad1tya.echo.music.devicesync

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow

/** Another of the user's devices, as the room lists it. */
data class SyncDevice(val id: String, val name: String, val kind: String)

/** One song of a queue that travels between devices: enough to show it and to play it from the id. */
data class NowItem(val id: String, val title: String, val artist: String, val cover: String)

/** What a device is playing, as published to the room. [atMs] is the SERVER clock when it was published. */
data class NowState(
    val items: List<NowItem>,
    val index: Int,
    val positionMs: Long,
    val playing: Boolean,
    val deviceId: String,
    val deviceName: String,
    val atMs: Long,
    /** Length of the current song, or 0 when the player does not know it yet. */
    val durationMs: Long = 0L,
    /** The device's own app volume, 0..1, or -1 when it did not say (an older build). */
    val volume: Float = -1f,
    /** Whether the device's shuffle is on, or null when it did not say (an older build). */
    val shuffle: Boolean? = null,
    /** The list the device is playing from (`PL:…`, `OL:…`, `AL:…`), or null — so the controlling player can offer «Ir a la lista». */
    val contextId: String? = null,
    /** [items] reach the end of the device's queue: nothing else sounds after them. False when it did not say (an older build). */
    val complete: Boolean = false,
) {
    val current: NowItem? get() = items.getOrNull(index)

    /** Where the song is NOW if it kept playing since it was published (the clocks are the room's, so no skew between devices). */
    fun estimatedPositionMs(serverNowMs: Long): Long =
        if (playing) positionMs + (serverNowMs - atMs).coerceAtLeast(0L) else positionMs
}

/**
 * The window between the screens and the engine that lives in the playback service (row 528). The screens only read the flows and
 * call the functions; [DeviceSyncEngine] fills the flows and answers the calls. When no engine is running (not paired, service
 * down) every call is a no-op and [connection] says why.
 */
object DeviceSyncHub {
    sealed interface Connection {
        data object Off : Connection
        data object Connecting : Connection
        data object Connected : Connection
        data class Retrying(val inSeconds: Int) : Connection

        /** Row 1276: no network when the attempt failed; the next one waits for one (or the user, or the same backoff). */
        data object WaitingForNetwork : Connection
    }

    val connection = MutableStateFlow<Connection>(Connection.Off)
    val devices = MutableStateFlow<List<SyncDevice>>(emptyList())
    val remoteNow = MutableStateFlow<NowState?>(null)
    val thisDeviceId = MutableStateFlow("")

    /** Server clock minus this device's clock, from the last `hello_ok`; lets a screen tell how old a published state is. */
    @Volatile
    var serverOffsetMs: Long = 0L

    fun serverNow(): Long = System.currentTimeMillis() + serverOffsetMs

    /** True once a `hello_ok` in THIS process carried the server's time: before that [serverNow] is the raw phone clock. */
    @Volatile
    var serverClockKnown: Boolean = false

    /**
     * True while the library (likes, dislikes, playlists) is kept equal between the user's devices through the Worker and the room
     * has answered once: YouTube's PULL syncs of likes and playlists stay out of the way then (row 536). Pushes of the user's own
     * actions to their YouTube account are not affected.
     */
    @Volatile
    var libraryOwnedByDevices: Boolean = false

    /**
     * Row 2113: what the user removed on one of the devices. A removal that arrives here is not sent to THIS device's YouTube account
     * (row 835), so that account may still have it: its pull, which runs before the room answers, must not bring it back.
     * Null = no library sync has its ledger open in this process: read it with [LibrarySyncAndroid.removedOnDevices].
     */
    @Volatile
    var removedOnDevices: RemovedOnDevices? = null

    /** What the library sync (likes, dislikes, playlists) is doing, for Ajustes — so «nunca funciona» is never a mystery (row 536). */
    sealed interface LibraryStatus {
        data object Off : LibraryStatus
        data object Waiting : LibraryStatus

        /** The deployed Worker does not speak the library protocol (older than this app): it must be deployed again. */
        data object ServerOutdated : LibraryStatus
        data object Syncing : LibraryStatus
        data class Synced(val atMs: Long, val known: Int, val pending: Int) : LibraryStatus
        data class Failed(val reason: String) : LibraryStatus
    }

    val libraryStatus = MutableStateFlow<LibraryStatus>(LibraryStatus.Off)

    /** Row 807: the removals the mass-deletion brake holds here, by key family (`lk`, `dk`, `pl`, `pm`, `ab`, `pn`) → how many. */
    val heldRemovals = MutableStateFlow<Map<String, Int>>(emptyMap())

    /**
     * Row 807: one batch the brake just held ([token] grows by one each time), so the app offers «Revisar» once per batch. Row 901:
     * [newHere] = removals of things this device has and the room never heard from it (a new pairing), told in their own words.
     */
    data class HeldTrip(val token: Int, val count: Int, val newHere: Boolean = false)

    val heldTrip = MutableStateFlow<HeldTrip?>(null)

    /** How this device got paired: the screens say it in words. */
    enum class PairedBy { None, License, Code }

    val pairedBy = MutableStateFlow(PairedBy.None)

    /** Bumped when the license changes (activation) so the engine re-reads who it is paired with. */
    val pairingRefresh = MutableStateFlow(0)

    /** Short messages for the screen to show once (a device that is not there, a hand-over that did not arrive). */
    val notices: SharedFlow<String> get() = _notices
    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    fun notice(text: String) {
        _notices.tryEmit(text)
    }

    interface Controller {
        /**
         * play / pause / next / prev / seek (with [positionMs]) / like / dislike (with [trackId]: the song the user is looking at,
         * so an order that arrives after the song changed is ignored instead of landing on the wrong one) to [deviceId].
         */
        fun control(deviceId: String, command: String, positionMs: Long? = null, trackId: String? = null, levelPermille: Int? = null, flag: Boolean? = null)

        /** Bring what [deviceId] is playing to THIS device and carry on from where it was. */
        fun takeOverFrom(deviceId: String)

        /** Send what THIS device is playing to [deviceId] and pause here. */
        fun sendTo(deviceId: String)

        /** The library changed here (likes, lists): tell the others so they refresh at once. */
        fun libraryChanged(what: String)

        /** «Sincronizar ahora» of the library: pull what changed, then push what is different here. */
        fun syncLibraryNow()

        /** Row 807: «Aplicar» ([apply] = true) or «Descartar» the removals the brake holds ([heldRemovals]). */
        fun resolveHeldRemovals(apply: Boolean)
    }

    @Volatile
    var controller: Controller? = null
}
