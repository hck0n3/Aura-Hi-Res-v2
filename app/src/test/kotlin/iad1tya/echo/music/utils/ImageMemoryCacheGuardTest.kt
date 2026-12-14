package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1278 (owner 2026-12-14, «verifica que la app está bien optimizada en batería, temperatura… y que funcione lo mejor
 * posible en gama baja, media o alta»): Coil's 40% in-memory cover cache was computed on largeMemoryClass (largeHeap=true), it
 * never shrank with the app in the background, and the perf-mode comment promised RGB_565 for covers that are hardware bitmaps.
 */
class ImageMemoryCacheGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun loader(): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/App.kt")
        assertTrue("App.kt se movió — actualiza este test", f.isFile)
        return f.readText().substringAfter("override fun newImageLoader(").substringBefore("companion object {")
    }

    @Test
    fun `the cover cache share is taken of the normal heap class, not the large one`() {
        val l = loader()
        assertTrue(l.contains("val heapClassMb = runCatching { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).memoryClass }.getOrDefault(256)"))
        assertTrue(l.contains(".maxSizeBytes((memCachePercent * heapClassMb * 1024L * 1024L).toLong())"))
        assertFalse("maxSizePercent reads largeMemoryClass under largeHeap", l.contains(".maxSizePercent("))
        assertFalse(l.contains("largeMemoryClass)"))
        // The shares themselves (rows 395, 932) are unchanged.
        assertTrue(l.contains("val memCachePercent = if (perfMode || iad1tya.echo.music.utils.DeviceForm.isTelevision(this)) 0.15 else 0.40"))
    }

    @Test
    fun `with the activity gone the memory cache drops to half and comes back on the next start`() {
        assertTrue(loader().contains("memoryCacheMaxSizePercentWhileInBackground(0.5)"))
    }

    @Test
    fun `the perf-mode comment no longer promises RGB_565 for hardware covers`() {
        val l = loader()
        assertFalse(l.contains("RGB_565 (16-bit) bitmaps = HALF the memory per image"))
        assertTrue(l.contains("RGB_565 (half the memory) only reaches the software decodes"))
        assertTrue("hardware bitmaps stay on", l.contains("allowHardware(true)"))
    }
}
