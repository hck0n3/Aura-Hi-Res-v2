package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Registry row 2082: «Mezcla inteligente» of «Me gusta» keeps every rule of an own list's mix. Source-text guard (no Android SDK here). */
class LikedSmartMixGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `only the liked songs open the choice, and both header buttons go through it`() {
        val choice = main("ui/newui/AuraCollectionShuffleChoice.kt")
        assertTrue(choice.contains("if (contextId != ShuffleContexts.LIKED) {\n        button(onShuffleClick, false, modifier)\n        return\n    }"))
        assertEquals("AP:liked", ShuffleContexts.LIKED)
        val header = main("ui/newui/AuraCollectionScreens.kt").substringAfter("internal fun AuraCollectionHeader(")
            .substringBefore("internal fun AuraCollectionCover(")
        assertEquals(2, Regex("""AuraCollectionShuffleChoice\(""").findAll(header).count())
        assertFalse(header.contains("onClick = onShuffleClick,"))
        // Row 897: busy, never disabled.
        assertTrue(choice.contains("if (!building) {"))
        assertFalse(choice.contains("enabled ="))
        assertTrue(choice.contains("if (!introShown && !tvShell) {"))
    }

    @Test
    fun `the queue plays in its own order, in the liked songs' memory`() {
        val queue = main("playback/SmartMix.kt").substringAfter("fun likedQueue(").substringBefore("/** Row 2080")
        for (part in listOf("contextId = ShuffleContexts.LIKED,", "startShuffled = false,", "playsInOwnOrder = true,", "sourceItems = listItems,")) {
            assertTrue(part, queue.contains(part))
        }
        val choice = main("ui/newui/AuraCollectionShuffleChoice.kt")
        assertTrue(choice.contains("if (playerConnection.service.queueGeneration != generationAtTap || RemotePlayback.active) return@build"))
        assertTrue(choice.indexOf("if (RemotePlayback.active) {") in 0 until choice.indexOf("viewModel.build("))
    }

    @Test
    fun `the lookups are bounded and nothing owned, heard, turned down or disliked is suggested`() {
        val vm = main("viewmodels/LikedSmartMixViewModel.kt")
        assertTrue(vm.contains("const val ONLINE_SEEDS = 3"))
        assertTrue(vm.contains("withTimeoutOrNull(ONLINE_TIMEOUT_MS) {"))
        assertTrue(vm.contains("if (_building.value) return"))
        assertEquals(2, Regex(Regex.escape("if (picked.size >= limit) return picked")).findAll(vm).count())
        assertTrue(vm.contains("SuggestionMemory.rejected(SuggestionMemory.read(context), PlaylistEntity.LIKED_PLAYLIST_ID)"))
        assertTrue(vm.contains("isOwned = { it.song.liked || it.song.inLibrary != null || it.song.totalPlayTime > 0 },"))
        assertTrue(vm.contains("it.liked || it.inLibrary != null || it.totalPlayTime > 0"))
        assertEquals(2, Regex("""isDisliked = \{""").findAll(vm).count())
        assertFalse("no database writes", vm.contains("database.insert(") || vm.contains("database.query"))
    }

    @Test
    fun `the plus likes the song by the common road, and the coverage counts the liked ones`() {
        val mix = main("playback/SmartMix.kt").substringAfter("suspend fun likeSuggestion(").substringBefore("private suspend fun addToSourcePlaylistLocked(")
        assertTrue(mix.contains("addLock.withLock {"))
        assertTrue(mix.indexOf("if (stored.liked) return@withContext false") in 0 until mix.indexOf("stored.toggleLike()"))
        assertTrue(mix.contains("syncUtils.likeSong(liked)"))
        assertTrue(main("ui/newui/AuraSmartMix.kt").contains("SmartMix.likeSuggestion(database, syncUtils, meta)"))
        val watch = main("playback/MusicService.kt").substringAfter("private fun watchSmartMixCoverage(").substringBefore("\n    }\n")
        assertTrue(watch.contains("if (queue.contextId == ShuffleContexts.LIKED) {\n            database.likedSongIds()"))
        for (dir in listOf("values", "values-es")) {
            val strings = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (name in listOf("smart_mix_started_short", "smart_mix_all_heard_short")) assertTrue("$dir lacks $name", strings.contains("<string name=\"$name\">"))
        }
    }
}
