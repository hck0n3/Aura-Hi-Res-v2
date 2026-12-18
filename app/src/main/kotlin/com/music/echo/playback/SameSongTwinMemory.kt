package iad1tya.echo.music.playback

import java.io.File

/**
 * Row 1651: the twin found for a dead id ([SameSongTwin]) outlives a restart, so the same broken song does not search
 * again after every start. Only ids are kept (dead video id → twin video id), at most [LIMIT], the newest last, in a small
 * text file in the app's private files dir. A line that does not parse is skipped and an unreadable file starts empty.
 * [load] and [save] touch the disk: call them off the main thread.
 */
class SameSongTwinMemory(private val file: File) {
    private val lock = Any()
    private val writeLock = Any()
    private val twins = LinkedHashMap<String, String>()
    @Volatile private var loaded = false
    @Volatile private var dirty = false

    fun load() {
        if (loaded) return
        val stored = runCatching { if (file.isFile) parse(file.readText()) else LinkedHashMap() }
            .getOrElse { LinkedHashMap() }
        synchronized(lock) {
            if (loaded) return
            // Twins found before the file was read are newer: they stay, after the stored ones.
            val fresh = LinkedHashMap(twins)
            twins.clear()
            twins.putAll(stored)
            fresh.forEach { (id, twin) -> twins.remove(id); twins[id] = twin }
            trim(twins)
            loaded = true
        }
    }

    operator fun get(id: String): String? = synchronized(lock) { twins[id] }

    fun put(id: String, twinId: String) {
        if (!ID.matches(id) || !ID.matches(twinId) || id == twinId) return
        synchronized(lock) {
            twins.remove(id)
            twins[id] = twinId
            trim(twins)
            dirty = true
        }
    }

    /** A twin that turned out dead too is forgotten wherever it was saved, so no later start hands it back. True if any was. */
    fun forgetTwin(twinId: String): Boolean = synchronized(lock) {
        val dead = twins.filterValues { it == twinId }.keys
        dead.forEach { twins.remove(it) }
        if (dead.isNotEmpty()) dirty = true
        dead.isNotEmpty()
    }

    fun save() {
        load()
        // One writer at a time: two saves never share the temp file, so an older snapshot cannot land last.
        synchronized(writeLock) {
            val text = synchronized(lock) {
                if (!dirty) return
                dirty = false
                format(twins)
            }
            runCatching {
                val temp = File(file.parentFile, file.name + ".tmp")
                temp.writeText(text)
                if (!temp.renameTo(file)) {
                    temp.delete()
                    file.writeText(text)
                }
            }.onFailure { synchronized(lock) { dirty = true } }
        }
    }

    companion object {
        const val LIMIT = 300
        const val FILE_NAME = "same_song_twins.txt"
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")

        private fun trim(map: LinkedHashMap<String, String>) {
            while (map.size > LIMIT) map.remove(map.keys.first())
        }

        fun parse(text: String): LinkedHashMap<String, String> {
            val out = LinkedHashMap<String, String>()
            text.lineSequence().forEach { line ->
                val parts = line.split('\t')
                if (parts.size == 2 && ID.matches(parts[0]) && ID.matches(parts[1]) && parts[0] != parts[1]) {
                    out.remove(parts[0])
                    out[parts[0]] = parts[1]
                }
            }
            trim(out)
            return out
        }

        fun format(twins: Map<String, String>): String =
            twins.entries.joinToString(separator = "") { "${it.key}\t${it.value}\n" }
    }
}
