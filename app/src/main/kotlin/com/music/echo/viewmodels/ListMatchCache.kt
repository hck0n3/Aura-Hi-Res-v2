package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Album
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import java.io.File
import java.io.FileOutputStream

/**
 * Owner 2026-12-03: «Necesito que todas esas cargas estén muy bien optimizadas… lo más rápido posible». The YouTube Music song each
 * Spotify/Apple track of an artist-page list was matched to, so the same track in another list, or the same list opened again (also
 * after a restart), costs no search. At most [MAX_ENTRIES], least recently used dropped first; kept in the app's no-backup folder (it is
 * a cache, not the user's data). Tracks found to be missing are remembered for [MISSING_FOR_MS] and for the process only: then they
 * are looked for again. Thread-safe; [load]/[flush] do file I/O (call them off the main thread). Nothing is logged. [nowMs]: a
 * monotonic clock in milliseconds.
 */
internal class ListMatchCache(private val file: File?, private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 }) {

    private val lock = Any()
    private val fileLock = Any()
    private val matches = LinkedHashMap<String, SongItem>(256, 0.75f, true)

    /** Key → when it was found missing, oldest first. */
    private val missing = LinkedHashMap<String, Long>()

    /**
     * Keys of [missing] found missing by a search with users' uploads allowed ([isMissingThorough]) → whether one was a release's (its
     * uploads may be titled as the album: a wider search than a playlist's).
     */
    private val thorough = HashMap<String, Boolean>()
    private var loaded = false
    private var dirty = false

    fun get(key: String): SongItem? = synchronized(lock) { matches[key] }

    fun put(key: String, song: SongItem) = synchronized(lock) {
        matches[key] = song
        missing.remove(key)
        thorough.remove(key)
        trim()
        dirty = true
    }

    fun isMissing(key: String): Boolean = synchronized(lock) {
        val since = missing[key] ?: return false
        if (nowMs() - since < MISSING_FOR_MS) return true
        missing.remove(key)
        thorough.remove(key)
        false
    }

    /** [isMissing], and one of its searches had users' uploads allowed (in any list; for a [release], in a release). */
    fun isMissingThorough(key: String, release: Boolean): Boolean = synchronized(lock) {
        isMissing(key) && thorough[key].let { if (release) it == true else it != null }
    }

    /**
     * [thorough]: the search had users' uploads allowed, in a [release] or not; a later search without them keeps that while the mark
     * lasts.
     */
    fun markMissing(key: String, thorough: Boolean = false, release: Boolean = false) = synchronized(lock) {
        val since = missing.remove(key)
        if (since == null || nowMs() - since >= MISSING_FOR_MS) this.thorough.remove(key)
        missing[key] = nowMs()
        if (thorough) this.thorough[key] = this.thorough[key] == true || release
        while (missing.size > MAX_MISSING) {
            val oldest = missing.keys.first()
            missing.remove(oldest)
            this.thorough.remove(oldest)
        }
    }

    fun forgetMissing(keys: Collection<String>) = synchronized(lock) {
        val gone = keys.toSet()
        missing.keys.removeAll(gone)
        thorough.keys.removeAll(gone)
    }

    private fun trim() {
        val oldestFirst = matches.keys.iterator()
        while (matches.size > MAX_ENTRIES && oldestFirst.hasNext()) {
            oldestFirst.next()
            oldestFirst.remove()
        }
    }

    /** Reads the file once; entries matched meanwhile win over the file's. */
    fun load() {
        val target = file ?: return
        synchronized(lock) { if (loaded) return }
        val read = runCatching { if (target.exists()) target.useLines { lines -> lines.mapNotNull(::decode).toList() } else emptyList() }
            .getOrDefault(emptyList())
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val fresh = LinkedHashMap(matches)
            matches.clear()
            for ((key, song) in read) matches[key] = song
            matches.putAll(fresh)
            trim()
        }
    }

    /**
     * Writes the matches when something changed since the last write: a temporary file, synced, then renamed over the old one (an atomic
     * replace), one write at a time. When the write or the rename fails the old file stays as it was and the next flush tries again.
     */
    fun flush() {
        val target = file ?: return
        synchronized(fileLock) {
            // Under the lock only a copy of the entries (get/put/isMissing never wait for the encoding); each line is encoded and written
            // as it goes, so no whole copy of the file is held in memory.
            val entries = synchronized(lock) {
                if (!dirty || !loaded) return
                dirty = false
                matches.entries.map { it.key to it.value }
            }
            val written = runCatching {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, target.name + ".tmp")
                FileOutputStream(tmp).use { out ->
                    val writer = out.bufferedWriter(Charsets.UTF_8)
                    entries.forEachIndexed { index, (key, song) ->
                        if (index > 0) writer.write("\n")
                        writer.write(encode(key, song))
                    }
                    writer.flush()
                    out.fd.sync()
                }
                tmp.renameTo(target) || run {
                    tmp.delete()
                    false
                }
            }.getOrDefault(false)
            if (!written) synchronized(lock) { dirty = true }
        }
    }

    companion object {
        /** One artist page's own lists can hold well over 1,000 tracks; a typical line takes ~380 bytes: the file stays under 2 MB. */
        const val MAX_ENTRIES = 5_000
        private const val MAX_MISSING = 4_000
        const val MISSING_FOR_MS = 20 * 60_000L
        private const val SEP = '\u001F'

        /** The same track in any list: its Spotify id, else (Apple) its title, first artist and length in seconds. */
        fun keyOf(track: SpotifyTrack): String =
            if (track.id.isNotBlank()) {
                "sp:${track.id}"
            } else {
                "t:${ArtistDiscography.fold(track.name)}|${ArtistDiscography.fold(track.artists.firstOrNull()?.name.orEmpty())}|${track.durationMs / 1000}"
            }

        private val SEPARATORS = Regex("[\\t\\r\\n\\u001F]")

        private fun clean(text: String?): String = text.orEmpty().replace(SEPARATORS, " ")

        internal fun encode(key: String, song: SongItem): String = listOf(
            clean(key),
            clean(song.id),
            clean(song.title),
            song.artists.joinToString(SEP.toString()) { clean(it.name) },
            song.artists.joinToString(SEP.toString()) { clean(it.id) },
            clean(song.album?.name),
            clean(song.album?.id),
            song.duration?.toString().orEmpty(),
            clean(song.thumbnail),
            clean(song.musicVideoType),
            if (song.explicit) "1" else "0",
        ).joinToString("\t")

        /** [keyOf]'s two shapes ([ArtistDiscography.fold] leaves only letters, digits and single spaces), and a YouTube video id. */
        private val KEY = Regex("sp:[0-9A-Za-z]{1,64}|t:[\\p{L}\\p{N} ]*\\|[\\p{L}\\p{N} ]*\\|\\d{1,7}")
        private val VIDEO_ID = Regex("[0-9A-Za-z_-]{11}")

        /** A line of the file, or null for one that is not whole and well formed: a damaged line is dropped, never read as another's. */
        internal fun decode(line: String): Pair<String, SongItem>? {
            val f = line.split('\t')
            if (f.size != 11 || !KEY.matches(f[0]) || !VIDEO_ID.matches(f[1]) || f[2].isBlank()) return null
            if ((f[7].isNotEmpty() && f[7].toIntOrNull() == null) || (f[8].isNotEmpty() && !f[8].startsWith("http"))) return null
            if (f[10] != "0" && f[10] != "1") return null
            val names = f[3].split(SEP)
            val ids = f[4].split(SEP)
            return f[0] to SongItem(
                id = f[1],
                title = f[2],
                artists = names.mapIndexedNotNull { i, name ->
                    name.takeIf { it.isNotBlank() }?.let { Artist(name = it, id = ids.getOrNull(i)?.takeIf { id -> id.isNotBlank() }) }
                },
                album = if (f[5].isNotBlank() && f[6].isNotBlank()) Album(name = f[5], id = f[6]) else null,
                duration = f[7].toIntOrNull(),
                thumbnail = f[8],
                musicVideoType = f[9].ifBlank { null },
                explicit = f[10] == "1",
            )
        }
    }
}
