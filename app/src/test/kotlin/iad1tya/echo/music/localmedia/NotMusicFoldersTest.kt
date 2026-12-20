package iad1tya.echo.music.localmedia

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1724 (owner 2026-12-20: «Cuando está el modo offline me salen los audios de WhatsApp, eso no debería de pasar»): messaging
 * apps' voice notes and received audio, and recordings, are never imported; those imported before leave the library.
 */
class NotMusicFoldersTest {
    @Test
    fun `messaging audio and recordings are not music, music folders are`() {
        assertTrue(NotMusicFolders.isNotMusic("android/media/com.whatsapp/whatsapp/media/whatsapp voice notes/202450"))
        assertTrue(NotMusicFolders.isNotMusic("whatsapp/media/whatsapp audio"))
        assertTrue(NotMusicFolders.isNotMusic("Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Audio"))
        assertTrue(NotMusicFolders.isNotMusic("telegram/telegram audio"))
        assertTrue(NotMusicFolders.isNotMusic("android/media/org.telegram.messenger/telegram/telegram audio"))
        assertTrue(NotMusicFolders.isNotMusic("Recordings/Call"))
        assertTrue(NotMusicFolders.isNotMusic("MIUI/sound_recorder/call_rec"))
        assertFalse(NotMusicFolders.isNotMusic("music/salsa"))
        assertFalse(NotMusicFolders.isNotMusic("download"))
        assertFalse("a whole folder name only", NotMusicFolders.isNotMusic("music/whatsapp hits 2020 compilation"))
        // Review: a folder of the same name inside the user's music is music (an album called «Telegram»).
        assertFalse(NotMusicFolders.isNotMusic("music/björk/telegram"))
        assertFalse(NotMusicFolders.isNotMusic("music/recordings"))
        assertFalse(NotMusicFolders.isNotMusic("music/artist/signal"))
        assertFalse(NotMusicFolders.isNotMusic(null))
        // The walk of a picked folder skips only the apps' own folder names.
        assertTrue(NotMusicFolders.isNotMusicDir("WhatsApp Voice Notes"))
        assertTrue(NotMusicFolders.isNotMusicDir("com.whatsapp"))
        assertFalse(NotMusicFolders.isNotMusicDir("Telegram"))
    }

    @Test
    fun `wired into the device scan, and imported ones leave the library`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        val scanner = File(root, "app/src/main/kotlin/com/music/echo/localmedia/LocalSongScanner.kt").readText()
        val audio = scanner.substringAfter("MediaStore returned no audio cursor").substringBefore("val videoProjection")
        assertTrue(audio.indexOf("if (NotMusicFolders.isNotMusic(normalizedFolderPath)) {") in 0 until audio.indexOf("reuseIfUnchanged(contentUri.toString()"))
        assertTrue("never kept as missing, so the delete takes it", scanner.contains("automatic -> missingOnMountedVolumes.filterNot { it in moved.moves || it in notMusic }"))
        assertTrue("before the include and exclude lists", audio.indexOf("if (NotMusicFolders.isNotMusic(normalizedFolderPath)) {") < audio.indexOf("if (!shouldIncludeFolder(normalizedFolderPath, sanitizedIncludedFolders)) {"))
        assertTrue(scanner.contains("it !in snapshot.notMusicIds }"))
        assertTrue("the first automatic scan after the rule runs", scanner.contains("|notMusic=1\""))
        val walker = File(root, "app/src/main/kotlin/com/music/echo/localmedia/PickedFolderWalker.kt").readText()
        assertTrue(walker.contains("if (NotMusicFolders.isNotMusicDir(name)) continue"))
    }
}
