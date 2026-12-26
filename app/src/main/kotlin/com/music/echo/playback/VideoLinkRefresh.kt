package iad1tya.echo.music.playback

import androidx.media3.common.C
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import timber.log.Timber

/**
 * Row 2300 (owner 2026-12-26, TV: the video stops about halfway until the next part downloads): a video link YouTube refuses
 * in the middle of the file is replaced by a fresh link of the SAME file while the buffered part keeps playing, as rows 1572
 * and 1612 already do for the audio. Before, media3 asked the refused link again until the buffer ran dry, and only then was
 * the video resolved again. Everything is keyed by the link of the playing item, which never changes.
 */
internal class VideoLinkRefresh(private val freshLink: (videoId: String, itag: Int) -> String?) {
    /** The refused links and the replacements of the last videos, by the item's link. Playback and load threads. */
    private val state = object : LinkedHashMap<String, Link>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, Link>) = size > MAX_KEPT
    }

    private data class Link(val current: String, val refused: Boolean = false, val noOther: Boolean = false)

    /** [itemUrl] (or its replacement) was refused: the next [linkFor] looks for another. False = there is no other to look for. */
    fun refused(itemUrl: String): Boolean = synchronized(state) {
        if (VideoFile.of(itemUrl) == null) return false
        val link = state.remove(itemUrl) ?: Link(itemUrl)
        if (link.noOther) return false // [linkFor] just looked; forgotten, so a later play of the item looks again
        state[itemUrl] = link.copy(refused = true)
        true
    }

    /**
     * The link to read [itemUrl]'s file from; null = it was refused and there is no other, so the load must fail (the same
     * link is never asked twice, row 210). Asks YouTube only after a refusal, so it blocks: a load's own thread.
     */
    fun linkFor(itemUrl: String, videoId: String): String? {
        val link = synchronized(state) { state[itemUrl] } ?: return itemUrl
        if (!link.refused) return link.current
        val file = VideoFile.of(itemUrl) ?: return itemUrl
        val fresh = freshLink(videoId, file.itag)?.takeIf { it != link.current && VideoFile.of(it) == file }
        synchronized(state) { state[itemUrl] = if (fresh != null) Link(fresh) else Link(link.current, noOther = true) }
        return fresh
    }

    /** What makes two links the same bytes: a load goes on from the middle, so another file there would be a broken splice. */
    private data class VideoFile(val itag: Int, val length: Long, val modified: String?) {
        companion object {
            fun of(url: String): VideoFile? {
                val values = url.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
                return VideoFile(
                    itag = values["itag"]?.toIntOrNull() ?: return null,
                    length = values["clen"]?.toLongOrNull() ?: return null,
                    modified = values["lmt"],
                )
            }
        }
    }

    private companion object {
        const val MAX_KEPT = 32
    }
}

/** The load policy of the picture: a refused link (403/410) is retried at once on a fresh one, bounded as the audio's is. */
internal class VideoLoadErrorPolicy(private val links: VideoLinkRefresh) : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val refusal = StreamLoadErrorPolicy.deadResponseCodeIn(loadErrorInfo.exception) {
            (it as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        } ?: return super.getRetryDelayMsFor(loadErrorInfo)
        val itemUrl = loadErrorInfo.loadEventInfo.dataSpec.uri.toString()
        val refreshes = StreamLoadErrorPolicy.refreshesDeadUrl(loadErrorInfo.errorCount, itemUrl, links::refused)
        Timber.tag("VideoLink").i("VIDEO_LINK_REFUSED code=%d try=%d refresh=%b", refusal, loadErrorInfo.errorCount, refreshes)
        return if (refreshes) 0L else C.TIME_UNSET
    }
}
