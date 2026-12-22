package iad1tya.echo.music.devicesync

import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Row 2113 — the listens the user took out of the History screen here (one, or all of them), waiting for [LibrarySync] to tell the
 * other devices. The library sync finds every other removal by comparing the database with its ledger, but a listen also leaves the
 * synced window just by getting old, so a deletion has to be said. One line per removal: the listen's `hv:` key, or `all:<second>`.
 * Call it AFTER the database row is gone: a line read by the sync is always a finished deletion.
 */
class RemovedPlays(private val file: File) {
    fun one(songId: String, at: LocalDateTime) = add(LibrarySyncCore.playKey(songId, at.toEpochSecond(ZoneOffset.UTC)))

    fun all(at: LocalDateTime) = add(ALL + at.toEpochSecond(ZoneOffset.UTC))

    private fun add(line: String) = synchronized(LOCK) {
        // The guest has a History of their own; the owner's devices hear nothing of it.
        if (iad1tya.echo.music.utils.GuestProfile.active) return@synchronized
        val lines = if (line.startsWith(ALL)) listOf(line) else (load() + line).distinct().takeLast(MAX_LINES)
        save(lines)
    }

    fun load(): List<String> = synchronized(LOCK) {
        if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList()
    }

    /** [lines] are in the ledger now: they go out from there. */
    fun forget(lines: List<String>) = synchronized(LOCK) { save(load() - lines.toSet()) }

    private fun save(lines: List<String>) {
        if (lines.isEmpty()) {
            file.delete()
            return
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(lines.joinToString("\n"))
        if (!tmp.renameTo(file)) file.writeText(lines.joinToString("\n"))
    }

    companion object {
        const val ALL = "all:"
        private const val MAX_LINES = 5_000
        private val LOCK = Any()

        fun of(filesDir: File) = RemovedPlays(File(filesDir, "device_sync/removed_plays"))
    }
}
