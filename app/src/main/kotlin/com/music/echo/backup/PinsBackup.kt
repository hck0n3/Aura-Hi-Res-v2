package iad1tya.echo.music.backup

import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.LibraryPins

/**
 * Row 1830 (owner 2026-12-21, «todo es importante»): Biblioteca ▸ Fijados lives in the settings DataStore, which a backup never
 * carries whole (row 15), so a restore on a new phone lost every pin. The copy now carries that one preference ([merged] applies it).
 */
object PinsBackup {
    /**
     * The pins after a restore: the backup's first, then this device's own that the backup lacks. When the restore replaced the
     * database ([dbReplaced]), a pin of this device's own LOCAL playlist named a row id of the library that is gone, so it is dropped
     * (the backup's ones name the rows of the restored library). Never more than [LibraryPins.MAX_PINS]. An unreadable backup entry
     * leaves the device's pins as they are.
     */
    fun merged(deviceJson: String?, backupJson: String, dbReplaced: Boolean): String {
        val backup = LibraryPins.parse(backupJson)
        val device = LibraryPins.parse(deviceJson)
        if (backup.isEmpty()) return deviceJson ?: LibraryPins.encode(device)
        val keys = backup.mapTo(HashSet()) { it.key }
        val kept = device.filter { it.key !in keys && !(dbReplaced && it.isLocalPlaylist()) }
        return LibraryPins.encode((backup + kept).take(LibraryPins.MAX_PINS))
    }

    private fun LibraryPin.isLocalPlaylist() = kind == LibraryPinKind.PLAYLIST && local
}
