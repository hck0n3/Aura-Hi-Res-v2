package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1383: the «light effects» tier — a MID / HIGH phone whose GPU generation is not proven modern draws the same
 * screens more cheaply; the mini player and the bottom bar keep their glass.
 */
class DeviceLightTierGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `light only for MID or HIGH with neither a modern performance class nor Vulkan 1_3`() {
        // A 2019 8 GB phone: HIGH by RAM, class 0, Vulkan 1.1.
        assertTrue(DeviceCapabilities.classifyLight(DeviceTier.HIGH, perfClass = 0, vulkan13 = false))
        assertTrue(DeviceCapabilities.classifyLight(DeviceTier.MID, perfClass = 30, vulkan13 = false))
        assertFalse("Vulkan 1.3 proves it modern", DeviceCapabilities.classifyLight(DeviceTier.HIGH, perfClass = 0, vulkan13 = true))
        assertFalse("a declared class ≥ S proves it modern", DeviceCapabilities.classifyLight(DeviceTier.HIGH, perfClass = 31, vulkan13 = false))
        assertFalse("LOW is the Modo alto rendimiento's", DeviceCapabilities.classifyLight(DeviceTier.LOW, perfClass = 0, vulkan13 = false))
        assertFalse(DeviceCapabilities.classifyLight(DeviceTier.ULTRA, perfClass = 0, vulkan13 = false))
        assertEquals("VK_MAKE_API_VERSION(0, 1, 3, 0)", (1 shl 22) or (3 shl 12), DeviceCapabilities.VULKAN_1_3)
    }

    @Test
    fun `the cheaper paths are wired and the mini player and the bar are not among them`() {
        assertTrue(main("ui/newui/AuraFrostedTopBar.kt").contains("!iad1tya.echo.music.utils.rememberAuraLightTier()"))
        for (f in listOf("ui/newui/AuraAlbumScreen.kt", "ui/newui/AuraArtistScreen.kt", "ui/newui/AuraOnlinePlaylistScreen.kt")) {
            assertTrue(f, main(f).contains("val heroBlurOff = lean || iad1tya.echo.music.utils.rememberAuraLightTier()"))
        }
        for (f in listOf("ui/newui/AuraLibraryScreen.kt", "ui/screens/HistoryScreen.kt", "ui/screens/artist/ArtistSongsScreen.kt")) {
            assertTrue(f, main(f).contains("!iad1tya.echo.music.utils.rememberAuraLightTier() // row 1383"))
        }
        assertTrue(main("ui/newui/AuraFloatingChrome.kt").contains("!DeviceCapabilities.lightEffects(context)"))
        assertTrue(main("ui/newui/AuraGlass.kt").contains("val lean = iad1tya.echo.music.utils.rememberLeanMode() || iad1tya.echo.music.utils.rememberAuraLightTier()"))
        assertTrue(main("ui/newui/AuraAmbientMotion.kt").contains("DeviceCapabilities.tier(context) == DeviceTier.LOW || DeviceCapabilities.lightEffects(context)"))
        assertTrue(main("ui/newui/AuraTopPickMoodArt.kt").contains("val moving = animate && !iad1tya.echo.music.utils.rememberAuraLightTier()"))
        val depth = main("ui/newui/AuraBloom.kt").substringAfter("internal class AuraGroundDepth {").substringBefore("\n}\n")
        val gate = depth.indexOf("if (iad1tya.echo.music.utils.DeviceCapabilities.lightEffectsCached()) return")
        assertTrue("after the depth, before the light and the grain", gate > depth.indexOf("scope.drawRect(depth!!, alpha = alpha)") &&
            gate < depth.indexOf("val gate = (maxOf(tone.red"))
        assertTrue(main("MainActivity.kt").contains("iad1tya.echo.music.utils.DeviceCapabilities.lightEffects(this)"))
        // The bars and the mini player draw their glass whatever this tier says.
        for (f in listOf("ui/newui/AuraNewDesignBars.kt", "ui/newui/AuraShell.kt")) {
            assertFalse(f, main(f).contains("rememberAuraLightTier") || main(f).contains("lightEffects"))
        }
    }
}
