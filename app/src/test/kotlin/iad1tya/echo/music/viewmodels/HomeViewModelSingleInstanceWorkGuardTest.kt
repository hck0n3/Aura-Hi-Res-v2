package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1652 (battery, AGENTS.md rule 7): MainActivity (and the accounts screen) hold their own HomeViewModel only for the
 * account name and photo. The library auto-sync and the Speed Dial cover refresh run only in the instance a screen draws
 * (the one whose shelves are collected), like the shelf load (`shelvesShown`); the avatar collector is untouched.
 */
class HomeViewModelSingleInstanceWorkGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private val vm by lazy { File(root, "app/src/main/kotlin/com/music/echo/viewmodels/HomeViewModel.kt").readText() }

    @Test
    fun `every auto-sync waits for a drawn screen`() {
        val calls = Regex("""syncUtils\.tryAutoSync\(\)""").findAll(vm).count()
        val gated = Regex("""quickPicks\.subscriptionCount\.first \{ it > 0 \}\n\s+syncUtils\.tryAutoSync\(\)""").findAll(vm).count()
        assertEquals(2, calls)
        assertEquals("an auto-sync runs in the avatar-only instance again", calls, gated)
    }

    @Test
    fun `the speed dial refresh waits for a drawn screen`() {
        val body = vm.substringAfter("private fun refreshSpeedDialThumbnails() {").substringBefore("runCatching {")
        assertTrue(body.contains("quickPicks.subscriptionCount.first { it > 0 }"))
    }

    @Test
    fun `the shelf load keeps its own gate and the activity keeps its instance for the avatar`() {
        assertTrue(vm.contains("if (!shelvesShown) {\n            quickPicks.subscriptionCount.first { it > 0 }"))
        val activity = File(root, "app/src/main/kotlin/com/music/echo/MainActivity.kt").readText()
        assertTrue(activity.contains("val homeViewModel: HomeViewModel = hiltViewModel()"))
        assertTrue(activity.contains("homeViewModel.accountImageUrl.collectAsState()"))
    }
}
