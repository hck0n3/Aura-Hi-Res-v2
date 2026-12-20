package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1715 (owner 2026-12-20, «cuando está descargando después de tocar el me gusta y está por Bluetooth hay cortes»;
 * he chose «Descargar al acabar la canción»): a like of the song playing downloads nothing over the network while it plays, and
 * an adopted download never rewrites the format row of the bytes it adopted.
 */
class LikeDownloadWhilePlayingGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the song playing waits, the rest goes once it stops or changes`() {
        val util = main("playback/DownloadUtil.kt")
        val now = util.substringAfter("private suspend fun likeDownloadNow(").substringBefore("fun releaseHeldLikeDownloads()")
        val hold = now.indexOf("if (!deferWhileLiveVideo && songId == playingNowId && !metered && (!adopted || isVideoSong)) {")
        assertTrue("held after the adoption, before any network enqueue", now.indexOf("ListenCacheAdoption.adopt(") in 0 until hold)
        assertTrue(hold < now.indexOf("enqueueSongDownloads(\n"))
        assertTrue(now.contains("if (adopted) enqueueSongDownloads(appContext, songId, title, isVideoSong = false, wifiOnly = false)"))
        val release = util.substringAfter("fun releaseHeldLikeDownloads(repeatedId: String? = null) {").substringBefore("\n    }\n")
        assertTrue(release.contains("if (id == playing && id != repeatedId) continue"))
        assertTrue(release.contains("if (audio) likeDownloadNow(id, title, video, deferWhileLiveVideo = false)"))
        val service = main("playback/MusicService.kt")
        // Row 1715 review: a pause keeps the song (owner: «descargar al acabar la canción»); stopped or ended clears it.
        assertTrue(service.contains("downloadUtil.playingNowId = if (player.playbackState == Player.STATE_ENDED) null else player.currentMediaItem?.mediaId"))
        assertTrue("repeat one ends the song", service.contains("downloadUtil.releaseHeldLikeDownloads(repeatedId = it)"))
        assertTrue("the video alone never while its song is on", release.contains("else if (video && id == playingNowId) heldWhilePlaying.putIfAbsent(id, Triple(title, true, false))"))
        val advance = service.substringAfter("internal fun applyAutoAdvanceSideEffects() {").substringBefore("\n    }\n")
        assertTrue("the crossfade swap fires no onMediaItemTransition", advance.contains("noteDownloadPlaying() // row 1715"))
        assertTrue("a race with the song change is released", now.contains("if (songId != playingNowId) releaseHeldLikeDownloads()"))
        assertTrue("unliked while held", release.contains("if (database.getSongById(id)?.song?.liked != true) return@launch"))
        assertTrue("on every song change", service.contains("runCatching { flushAllPendingSongDownloads(this) }\n        noteDownloadPlaying() // row 1715"))
        val pwr = service.substringAfter("override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {").substringBefore("\n    }\n")
        assertTrue("on play", pwr.contains("noteDownloadPlaying() // row 1715"))
    }

    @Test
    fun `an adopted download keeps the format row that describes its bytes`() {
        val util = main("playback/DownloadUtil.kt")
        assertTrue(util.contains("if (mediaId !in adoptedIds || existingFmt == null) upsert("))
        assertTrue(util.contains("if (adopted) adoptedIds += songId else adoptedIds -= songId"))
        assertTrue(util.contains("if (ListenCacheAdoption.adopt(downloadCache, playerCache, songId, itag)) adoptedIds += songId else adoptedIds -= songId"))
    }
}
