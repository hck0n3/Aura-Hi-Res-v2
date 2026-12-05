package iad1tya.echo.music.viewmodels

import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifyTrack
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Owner 2026-12-04: «Las listas que ya cargué por completo que sus resultados queden en caché y si algo se actualiza de esas listas solo
 * pon la diferencia». An artist-page list read whole and looked for to the end, as kept on the phone: its source's tracks in order and,
 * for each, its YouTube Music song or null when it was not found. [checkedAtMs]: when the source was last read (wall clock). [settled]:
 * the indexes of the tracks not found whose search settled (none in a copy written before it). [fromEmbed]: the tracks came from the
 * playlist's public embed page, so its checks may read that page again (false in a copy written before it). Pure, for JVM tests.
 */
internal data class ListSnapshot(
    val checkedAtMs: Long,
    val tracks: List<SpotifyTrack>,
    val songs: List<SongItem?>,
    val settled: List<Int> = emptyList(),
    val fromEmbed: Boolean = false,
) {

    @Serializable
    private class Stored(
        val v: Int,
        val key: String,
        val checkedAt: Long,
        val tracks: List<SpotifyTrack>,
        val songs: List<SongItem?>,
        val settled: List<Int>? = null,
        val embed: Boolean? = null,
    )

    companion object {
        private const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(key: String, snapshot: ListSnapshot): String =
            json.encodeToString(
                Stored.serializer(),
                Stored(VERSION, key, snapshot.checkedAtMs, snapshot.tracks, snapshot.songs, snapshot.settled, snapshot.fromEmbed.takeIf { it }),
            )

        /** [key]'s snapshot, or null for a text that is not a whole one of it (another list, another version, an empty list). */
        fun decode(key: String, text: String): ListSnapshot? {
            val stored = runCatching { json.decodeFromString(Stored.serializer(), text) }.getOrNull() ?: return null
            if (stored.v != VERSION || stored.key != key || stored.tracks.isEmpty() || stored.tracks.size != stored.songs.size) return null
            val settled = stored.settled.orEmpty().filter { it in stored.songs.indices && stored.songs[it] == null }
            return ListSnapshot(stored.checkedAt, stored.tracks, stored.songs, settled, stored.embed == true)
        }

        /**
         * The difference between a list as kept ([storedKeys], [ListMatchCache.keyOf] of each track) and as its source gives it now
         * ([freshKeys]): for each fresh track, the index of the same track kept (its row is reused: no search), or -1 for a new one (to
         * be looked for, in its place). Kept tracks the source no longer has are in no answer: they go. A track listed twice is matched
         * to the kept ones in order.
         */
        fun carryOver(storedKeys: List<String>, freshKeys: List<String>): IntArray {
            val byKey = HashMap<String, ArrayDeque<Int>>()
            storedKeys.forEachIndexed { index, key -> byKey.getOrPut(key) { ArrayDeque() }.addLast(index) }
            return IntArray(freshKeys.size) { i -> byKey[freshKeys[i]]?.removeFirstOrNull() ?: -1 }
        }
    }
}
