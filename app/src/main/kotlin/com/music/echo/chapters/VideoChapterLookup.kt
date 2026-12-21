package iad1tya.echo.music.chapters

import com.music.innertube.YouTube
import com.music.innertube.models.VideoChapter
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.utils.isLocalMediaId

/**
 * Owner 2026-12-21 («capítulos en vídeos y mezclas largas»): the chapters of the song playing, asked once per song and only
 * for long catalogue items (a DJ set or a whole album uploaded as one video). Kept in memory for the session.
 */
object VideoChapterLookup {
    /** Shorter than this, a song is never asked for chapters. */
    const val MIN_DURATION_SECONDS = 600

    private const val CACHE_SIZE = 64
    private val cache = object : LinkedHashMap<String, List<VideoChapter>>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<VideoChapter>>?) = size > CACHE_SIZE
    }

    /** Whether [mediaId] of [durationSeconds] may have chapters to ask for (a catalogue video, long enough). */
    fun asks(mediaId: String?, durationSeconds: Int): Boolean =
        mediaId != null && durationSeconds >= MIN_DURATION_SECONDS &&
            !mediaId.isLocalMediaId() && !mediaId.isCloudSongId() &&
            !mediaId.startsWith("http://", ignoreCase = true) && !mediaId.startsWith("https://", ignoreCase = true)

    /** The chapters of [mediaId] (empty when it has none, is too short, or the request failed: a failure is asked again later). */
    suspend fun chaptersFor(mediaId: String?, durationSeconds: Int): List<VideoChapter> {
        if (mediaId == null || !asks(mediaId, durationSeconds)) return emptyList()
        synchronized(cache) { cache[mediaId] }?.let { return it }
        val result = YouTube.chapters(mediaId, durationSeconds).getOrNull() ?: return emptyList()
        synchronized(cache) { cache[mediaId] = result }
        return result
    }

    /** The index of the chapter [positionMs] is in, or -1 before the first one or with no chapters. */
    fun currentIndex(chapters: List<VideoChapter>, positionMs: Long): Int {
        val seconds = positionMs / 1000L
        var found = -1
        for (i in chapters.indices) {
            if (chapters[i].startSeconds <= seconds) found = i else break
        }
        return found
    }
}
