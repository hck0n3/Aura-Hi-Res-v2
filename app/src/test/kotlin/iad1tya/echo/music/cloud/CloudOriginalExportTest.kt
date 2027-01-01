package iad1tya.echo.music.cloud

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2415 (owner 2027-01-01): downloading a song of the cloud to the phone's folder saves the file the cloud has, never an
 * MP3 made from it nor anything asked to YouTube.
 */
class CloudOriginalExportTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private val service = main("playback/AudioExportService.kt")
    private val cloud = service.substringAfter("private suspend fun exportCloudSong(").substringBefore("private fun exportTapIntent()")

    @Test
    fun `a cloud song leaves before anything of YouTube`() {
        val song = service.substringAfter("private suspend fun exportSong(").substringBefore("private fun finishJob(")
        val out = song.indexOf("if (songId.isCloudMediaId()) {\n            exportCloudSong(songId, songTitle, targetDirectoryUri)\n            return")
        assertTrue(out >= 0 && out < song.indexOf("YTPlayerUtils") && out < song.indexOf("addExportingSongId("))
        for (never in listOf("YTPlayerUtils", "YouTube.", "FFmpeg", "\"audio/mpeg\"", ".mp3\"")) {
            assertFalse("the original file, without $never", cloud.contains(never))
        }
    }

    @Test
    fun `it is saved in the exports folder with the name of any other export and the cloud's extension`() {
        assertTrue(cloud.contains("CloudShare.copySong(this, songId, tempFile)"))
        assertTrue(cloud.contains("DocumentFile.fromTreeUri(this, Uri.parse(targetDirectoryUri))"))
        assertTrue(cloud.contains("CloudAudioFiles.extensionOf(fileName)") && cloud.contains("\"\$safeTitle.\$extension\""))
        assertTrue("a half written file goes", cloud.contains("outputRef?.let { half -> runCatching { half.delete() } }"))
        assertTrue("the queue goes on", cloud.trimEnd().substringAfter("removeExportingSongId(songId)").contains("finishJob(failed)"))
        assertEquals("flac", CloudAudioFiles.extensionOf("01 - Song.FLAC"))
    }

    @Test
    fun `the menus say it is the original file`() {
        val sheet = main("ui/newui/AuraDownloadSheet.kt")
        assertTrue(sheet.contains("songs.isNotEmpty() && songs.all { it.id.isCloudMediaId() }"))
        assertTrue(sheet.contains("if (cloudOnly) R.string.export_cloud_original else R.string.export_as_mp3"))
        assertTrue(main("ui/menu/SongMenu.kt").contains("if (enableExportAsMp3 && isCloudTrack) {"))
        assertTrue(main("ui/newui/AuraPlayerMenu.kt").contains("if (enableExportAsMp3 && mediaMetadata.id.isCloudMediaId() && !fromPlayer) row("))
    }

    @Test
    fun `a saved file is not counted as playable offline`() {
        assertTrue(main("playback/MusicService.kt").contains("!mediaId.isCloudMediaId() && exportedUris[mediaId]?.takeIf"))
        assertTrue(main("ui/newui/AuraOfflineSearch.kt").contains("!song.id.isCloudMediaId() && uris[song.id]?.let"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("takeIf { !it.isCloudMediaId() }?.let { parseExportedFileUriMap(exportedFileUris)[it] }"))
    }
}
