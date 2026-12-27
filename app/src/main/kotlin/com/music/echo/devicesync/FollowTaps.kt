package iad1tya.echo.music.devicesync

import iad1tya.echo.music.utils.GuestProfile
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Row 2315 — the artists followed or unfollowed with a tap, on any of the user's devices, as they travel between them: `fo:` key →
 * the register's value, `"0"` included. The `artist` table cannot say this: its follows also come and go with the YouTube account's
 * own list, which can lag behind a tap, so an artist that is not followed there is not something the user took away.
 */
class FollowTaps(private val file: File) {
    fun load(): Map<String, String> = synchronized(LOCK) {
        val lines = if (file.isFile) file.readLines() else emptyList()
        lines.mapNotNull { line -> line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
    }

    /** What another device said. */
    fun remember(taps: Map<String, String>) = synchronized(LOCK) {
        if (taps.isEmpty()) return@synchronized
        val lines = (load() + taps).entries.joinToString("\n") { "${it.key}\t${it.value}" }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(lines)
        if (!tmp.renameTo(file)) file.writeText(lines)
    }

    /** A tap here: [follow] null = unfollowed. [channel] is the one the button subscribes. */
    fun tapped(channel: String, follow: LibrarySyncCore.FollowMeta?) {
        // The owner's devices hear nothing of the guest.
        if (GuestProfile.active || !channel.startsWith("UC") || !LibrarySyncCore.syncableId(channel)) return
        remember(mapOf(LibrarySyncCore.followKey(channel) to (follow?.let(LibrarySyncCore::encodeFollow) ?: LibrarySyncCore.OFF)))
        _tapsHere.value++
    }

    companion object {
        private val LOCK = Any()
        private val _tapsHere = MutableStateFlow(0)

        /** Grows with each tap made here, for the sync to look at once. */
        val tapsHere: StateFlow<Int> = _tapsHere

        /** Set when the app starts, for the taps, which have no context at hand. */
        @Volatile var here: FollowTaps? = null
            private set

        fun of(filesDir: File) = FollowTaps(File(filesDir, "device_sync/follow_taps"))

        fun install(filesDir: File) {
            here = of(filesDir)
        }
    }
}
