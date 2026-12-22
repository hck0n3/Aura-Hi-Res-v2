package iad1tya.echo.music.ui.menu

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1092 (owner 2026-12-12): «la app pregunta eliminar de YouTube y le doy que sí, no lo elimina». The request ran
 * in a scope that died with the menu or the list's page, so it was cancelled and the next sync brought the list back.
 */
class DeletePlaylistOnYouTubeGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root")
    }

    private fun main(path: String): String =
        File(repoRoot, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the remote delete outlives the menu and the page`() {
        for (path in listOf("ui/menu/PlaylistMenu.kt", "ui/newui/AuraLocalPlaylistScreen.kt")) {
            val launch = main(path).substringBefore("YouTube.deletePlaylist(ytBrowseId)").substringAfterLast("deletePlaylistLocally(true)")
            assertTrue(path, launch.contains("context.applicationScope.launch(Dispatchers.IO) {"))
            // Row 2101: recorded before the row leaves Aura, so it is retried until the account does it.
            val before = main(path).substringBefore("deletePlaylistLocally(true)\n")
            assertTrue(path, before.contains("Op.PLAYLIST_DELETE to ytBrowseId"))
            assertTrue(path, launch.contains("AccountPush.sendQueued(accountDelete)"))
        }
    }
}
