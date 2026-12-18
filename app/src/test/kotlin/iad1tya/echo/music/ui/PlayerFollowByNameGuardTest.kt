package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1666 (owner 2026-12-18: «algunos artistas que ya estoy suscrito me salen en la pantalla del reproductor como si
 * no lo estuviera… y el botón no cambia de color»). An artist the song carries without its channel id reads the FOLLOWED artist
 * of exactly that name. The «Suscrito» chips then turn teal on their own (`AuraChip(selected = followed)`); the cover's ⭐ keeps
 * its white icon (owner 2026-12-18: «no quiero que la estrella cambie»).
 */
class PlayerFollowByNameGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    @Test
    fun `an artist without a channel id reads the followed artist of that exact name`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val start = player.indexOf("// Row 1666")
        assertTrue("the player has the row 1666 lookup", start >= 0)
        val block = player.substring(start, player.indexOf("val followInFlight", start))
        assertTrue(block.contains("LaunchedEffect(mediaMetadata?.id) {"))
        // Live (review: the account sync can mark it followed while the song plays), only a FOLLOWED channel of that exact name
        // (never a namesake: row 646), never over a channel the tap already resolved.
        assertTrue(block.contains("database.followedChannelIdByName(artist.name.trim()).collect { followedId ->"))
        assertTrue(block.contains("if (followedId != null && followChannelIds[key] == null) followChannelIds[key] = followedId"))
        val dao = main("db/DatabaseDao.kt")
        assertTrue(dao.contains("@Query(\"SELECT id FROM artist WHERE name = :name COLLATE NOCASE AND followedByUserAt IS NOT NULL AND (id LIKE 'UC%' OR id LIKE 'MPLAUC%') ORDER BY followedByUserAt DESC LIMIT 1\")"))
        assertTrue(dao.contains("fun followedChannelIdByName(name: String): Flow<String?>"))
        // The chips that show it: «Suscrito» is the selected (teal) chip.
        assertTrue(player.contains("selected = followed,"))
        val parts = main("ui/newui/AuraNewDesignPlayerParts.kt")
        assertTrue(parts.contains("Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))"))
    }
}
