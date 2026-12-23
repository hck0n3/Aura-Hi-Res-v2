package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2140: every place where Aura chooses music by itself leaves AI music out, and none where the user chooses it. */
class AiMusicWiringGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the smart queue leaves it out of its own batches only`() {
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (strictNoRepeat && artistLock == null) withoutAiMusic(kept, \"queue\") else kept"))
        assertTrue(service.contains(".let { radio -> withoutAiMusic(radio, \"tap\", TAP_AI_WAIT_MS) }"))
        assertTrue(service.contains("val pool = withoutAiMusic("))
        // an AI artist the user plays himself goes on, and the music never stops for it
        assertTrue(service.contains("keepIfNothingLeft = playsAi,"))
    }

    @Test
    fun `requests, mixes, lists and Home leave it out`() {
        val request = main("playlistimport/AiPlaylistGenerator.kt")
        assertTrue(request.contains("if (context != null && !artistLocked && soloArtist == null && !iad1tya.echo.music.reco.AiMusic.asksForAi(prompt)) {"))
        assertTrue(request.contains("keepIfNothingLeft = true, spare = { it.id == specificMatchId },"))
        for (site in listOf("request_ai", "request_radio")) assertTrue(site, request.contains("\"$site\""))
        val uses = mapOf(
            "viewmodels/LocalPlaylistViewModel.kt" to 3,
            "viewmodels/LikedSmartMixViewModel.kt" to 2,
            "reco/WeeklyDiscoveryWorker.kt" to 2,
            "reco/AutoRecoPlaylistWorker.kt" to 2,
            "viewmodels/DiscoveryViewModel.kt" to 1,
            "ui/newui/AuraTopPicksSource.kt" to 1,
        )
        for ((file, n) in uses) assertEquals(file, n, Regex("AiMusic\\.without\\(").findAll(main(file)).count())
        val home = main("viewmodels/HomeViewModel.kt")
        assertTrue(home.contains("aiMusic.isAi(item) || when (item) {"))
        assertTrue(home.contains("AiMusic.knowledge(context)"))
    }

    @Test
    fun `what the user searches is not judged`() {
        for (file in listOf("viewmodels/OnlineSearchViewModel.kt", "viewmodels/LiveSearchViewModel.kt", "viewmodels/ArtistViewModel.kt", "viewmodels/AlbumViewModel.kt")) {
            assertFalse(file, main(file).contains("AiMusic"))
        }
    }

    @Test
    fun `the list holds channel ids only, and none of a real artist`() {
        val ids = File(root, "app/src/main/assets/ai_artists.txt").readLines().filter { it.isNotBlank() }
        assertTrue("list lost: ${ids.size}", ids.size >= 3_000)
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { Regex("UC[A-Za-z0-9_-]{22}").matches(it) })
        // Measured 2026-12-23 on YouTube Music: Ed Sheeran, Bad Bunny, Christian Nodal, Marcos Witt, Redimi2, Christine D'Clario, Aventura
        val real = listOf(
            "UClmXPfaYhXOYsNn_QUyheWQ", "UCiY3z8HAGD6BlSNKVn2kSvQ", "UC_nxbep6wWeIEVb1UKn4euw", "UC3mtHD1HICCpqgEfPVN5qoA",
            "UCe7tFgYMzJv5NSzHGLQMemg", "UCqYNJskchMbyNYkr3i86eAw", "UCDaQK4nrsvz27YzufrhJfgg",
        )
        assertEquals(emptyList<String>(), real.filter { it in ids })
        // and the known AI acts are there
        for (ai in listOf("UCi5lJ9LflY1Pn05ArHyQxEA", "UCTH2Iy0erLYQSPRILNaG2sg", "UCg7vw1Vm0kn1PHI8SXpac1A")) assertTrue(ai, ai in ids)
    }
}
