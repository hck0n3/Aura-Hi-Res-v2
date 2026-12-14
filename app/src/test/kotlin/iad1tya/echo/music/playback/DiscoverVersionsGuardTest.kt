package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1220 (owner 2026-12-14, «Solo en Descubrir»): only with «Descubrir» chosen, a live or remix version of a song
 * already heard is not a repeat for the smart queue; in Conocidas / Equilibrado the queue key folds them as before (row 650 /
 * 1015, owner 2026-12-08). The same video id is a repeat in every mode. Source-text checks: these paths need a real player.
 */
class DiscoverVersionsGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    private val service by lazy { main("playback/MusicService.kt") }

    @Test
    fun `outside Descubrir the compared key is the folded queue key`() {
        assertTrue(
            service.contains(
                "internal fun MediaItem.noRepeatLookupKey(versionsApart: Boolean = queueFocusHint == SmartQueueFocus.DISCOVER): String? =\n" +
                    "        (if (versionsApart) versionKeyOrNull() else null) ?: dedupKeyOrNull()",
            ),
        )
        // the folded key itself is untouched
        assertTrue(service.contains("return NoRepeatKey.queueOf(md.title, md.artists.firstOrNull()?.name)"))
        assertTrue(service.contains("val versionsApart = strictNoRepeat && queueFocusHint == SmartQueueFocus.DISCOVER"))
        assertTrue(service.contains("val dedupKey = if (versionsApart) mi.noRepeatLookupKey(versionsApart = true)\n            else m?.let { NoRepeatKey.queueOf(it.title, it.artists.firstOrNull()?.name) }"))
        assertTrue(service.contains("val playedVersionHistory = if (versionsApart) everPlayedVersionKeys() else emptySet()"))
        assertTrue(service.contains("(versionsApart && dedupKey in playedVersionHistory) ||"))
        assertTrue(service.contains("(versionsApart && cachedEverPlayedVersionKeys?.contains(key) == true)"))
    }

    @Test
    fun `the same id is a repeat in every mode`() {
        // ids are checked before and apart from the key, in both the batch and the player-thread check
        assertTrue(service.contains("inSessionMemory(m.id) || m.id in recentSnapshot || m.id in playedHistory || m.id in everPlayed ||"))
        val heard = service.substringAfter("internal fun MediaItem.isHeardForSmartQueue(queued: LiveQueueSnapshot?): Boolean {").substringBefore("\n    }\n")
        assertTrue(heard.indexOf("id in sessionPlayedIds") in 0 until heard.indexOf("val key = noRepeatLookupKey(versionsApart) ?: return false"))
    }

    @Test
    fun `both keys are remembered in every mode, so switching mode never forgets a version`() {
        val remember = service.substringAfter("private fun rememberQueuedItems(items: List<MediaItem>) {").substringBefore("\n    }\n")
        assertTrue(remember.contains("sessionPlayedDedupKeys.addAll(items.mapNotNull { it.versionKeyOrNull() }) // Row 1220"))
        val appended = Regex("""sessionPlayedDedupKeys\.addAll\((\w+(?:\.\w+)?)\.mapNotNull \{ it\.dedupKeyOrNull\(\) \}\)""")
        val versioned = Regex("""sessionPlayedDedupKeys\.addAll\((\w+(?:\.\w+)?)\.mapNotNull \{ it\.versionKeyOrNull\(\) \}\) // Row 1220""")
        for (src in listOf(service, main("playback/RadioContinuationEngine.kt"))) {
            val a = appended.findAll(src).map { it.groupValues[1] }.toList()
            val v = versioned.findAll(src).map { it.groupValues[1] }.toList()
            assertTrue("every folded record has its version record: $a vs $v", a == v)
        }
        assertTrue(service.contains("rememberHeardVersion(mediaItem?.metadata ?: player.currentMetadata) // Row 1220"))
        assertTrue(service.contains("player.currentMediaItem?.let { if (it.mediaId.isNotBlank()) rememberHeardVersion(it.metadata) } // Row 1220"))
        assertTrue(service.contains("mi.versionKeyOrNull()?.let { keys.add(it) } // Row 1220"))
    }
}
