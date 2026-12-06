package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWND2 (owner 2026-12-06, data saving): the covers' disk cache lives in filesDir/coil, because Android
 * empties cacheDir when storage runs low and every cover was then downloaded again. The old cacheDir/coil is moved
 * once, never on the main thread at startup; the recognizer widget, the lyrics card and the shared lyrics image use the app's loader.
 */
class ImageDiskCacheDirGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun src(path: String) = File(root, path).also { assertTrue("$path se movió — actualiza este test", it.isFile) }.readText()

    private val app by lazy { src("app/src/main/kotlin/com/music/echo/App.kt") }

    @Test
    fun `the image disk cache lives in filesDir and is opened lazily`() {
        val loader = app.substringAfter("override fun newImageLoader(").substringBefore("companion object {")
        assertTrue(loader.contains("diskCache {\n                    DiskCache.Builder()\n                        .directory(imageDiskCacheDir())"))
        assertFalse("cacheDir is emptied by Android under storage pressure", loader.contains("cacheDir.resolve(\"coil\")"))
        // the user's size and 0 = disabled are untouched
        assertTrue(loader.contains(".maxSizeBytes(cacheSize * 1024 * 1024L)"))
        assertTrue(loader.contains("if (cacheSize == 0) {\n                diskCachePolicy(CachePolicy.DISABLED)"))
    }

    @Test
    fun `the old cacheDir folder is renamed once, and deleted off the main thread if it cannot be`() {
        val fn = app.substringAfter("private fun imageDiskCacheDir(): java.io.File {").substringBefore("\n    }\n")
        assertTrue(fn.contains("val dir = filesDir.resolve(\"coil\")"))
        assertTrue(fn.contains("if (imageDiskCacheDirMoved) return dir"))
        assertTrue(fn.contains("synchronized(imageDiskCacheDirLock)"))
        assertTrue(fn.contains("val legacy = cacheDir.resolve(\"coil\")"))
        assertTrue(fn.contains("if (legacy.exists() && (dir.exists() || !legacy.renameTo(dir))) {"))
        assertTrue(fn.contains("applicationScope.launch(Dispatchers.IO) { runCatching { legacy.deleteRecursively() } }"))
        assertFalse("a copy of up to 2 GB is not a cheap move", fn.contains("copyRecursively"))
    }

    @Test
    fun `the startup move runs off the main thread and only in the main process`() {
        val call = "applicationScope.launch(Dispatchers.IO) { if (imageCacheSizeMb() != 0) imageDiskCacheDir() }"
        assertTrue(app.contains(call))
        // row 98: after the `if (!isDefaultProcess()) return` guard
        assertTrue(app.indexOf("if (!isDefaultProcess()) return") in 0 until app.indexOf(call))
    }

    @Test
    fun `the cover cache never travels in a cloud backup or a device transfer`() {
        val backup = src("app/src/main/res/xml/backup_rules.xml")
        val extraction = src("app/src/main/res/xml/data_extraction_rules.xml")
        val exclude = "domain=\"file\"\n        path=\"./coil\" />"
        assertTrue(backup.contains(exclude))
        assertEquals(2, Regex("""domain="file"\s+path="\./coil" />""").findAll(extraction).count())
    }

    @Test
    fun `the recognizer widget, the lyrics card and the shared lyrics image use the app's shared loader`() {
        val recognizer = src("app/src/main/kotlin/com/music/echo/widget/MusicRecognizerWidgetService.kt")
        assertTrue(recognizer.contains("private val imageLoader\n        get() = applicationContext.imageLoader"))
        assertFalse(recognizer.contains("ImageLoader.Builder("))
        val card = src("app/src/main/kotlin/com/music/echo/ui/component/LyricsImageCard.kt")
        assertTrue(card.contains("val loader = context.imageLoader"))
        assertFalse(card.contains("ImageLoader(context)"))
        // the shared image itself (Lyrics.kt createLyricsImage) reuses the cover the preview already loaded
        val share = src("app/src/main/kotlin/com/music/echo/utils/ComposeToImage.kt")
        assertTrue(share.contains("val imageLoader = context.imageLoader"))
        assertFalse(share.contains("ImageLoader(context)"))
        assertTrue("the shared loader may hand out a hardware bitmap otherwise", share.contains(".allowHardware(false)"))
        assertFalse("the cover belongs to the shared memory cache", share.contains("coverArtBitmap?.recycle()") || share.contains("coverArtBitmap.recycle()"))
        // both run in the main process: nothing in the manifest moves them elsewhere
        val manifest = src("app/src/main/AndroidManifest.xml")
        val service = manifest.substringAfter("android:name=\".widget.MusicRecognizerWidgetService\"").substringBefore("/>")
        assertFalse(service.contains("android:process"))
    }
}
