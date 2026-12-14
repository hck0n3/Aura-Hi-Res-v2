package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1207 (owner 2026-12-14: «filtros interactivos en tiempo real (variar entre canciones conocidas o
 * descubrimientos)»): «Conocidas · Equilibrado · Descubrir» in the queue. Equilibrado (the default) must be EXACTLY the
 * order of before; the other two only order, never filter.
 */
class SmartQueueFocusTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    @Test
    fun `equilibrado adds nothing to any song, and is what a missing or unknown choice reads as`() {
        for (known in listOf(true, false)) assertEquals(0.0, SmartQueueFocus.term(SmartQueueFocus.BALANCED, known), 0.0)
        assertEquals(SmartQueueFocus.BALANCED, SmartQueueFocus.of(null))
        assertEquals(SmartQueueFocus.BALANCED, SmartQueueFocus.of("something else"))
        assertEquals(SmartQueueFocus.DISCOVER, SmartQueueFocus.of("DISCOVER"))
        assertEquals(SmartQueueFocus.FAMILIAR, SmartQueueFocus.of("FAMILIAR"))
    }

    @Test
    fun `conocidas puts unknown artists later, descubrir puts known artists later, nothing more`() {
        assertEquals(0.0, SmartQueueFocus.term(SmartQueueFocus.FAMILIAR, known = true), 0.0)
        assertEquals(SmartQueueFocus.BIAS, SmartQueueFocus.term(SmartQueueFocus.FAMILIAR, known = false), 0.0)
        assertEquals(SmartQueueFocus.BIAS, SmartQueueFocus.term(SmartQueueFocus.DISCOVER, known = true), 0.0)
        assertEquals(0.0, SmartQueueFocus.term(SmartQueueFocus.DISCOVER, known = false), 0.0)
        assertEquals("the «Menos de esto» scale", TailRerank.SOFT_DEMOTION, SmartQueueFocus.BIAS, 0.0)
    }

    @Test
    fun `known is row 411's rule, with the Topic and VEVO forms`() {
        val profile = setOf("Whitecross")
        assertTrue(SmartQueueFocus.isKnown(listOf("Whitecross - Topic"), profile::contains))
        assertTrue(SmartQueueFocus.isKnown(listOf("Other", "WhitecrossVEVO"), profile::contains))
        assertFalse(SmartQueueFocus.isKnown(listOf("Somebody New"), profile::contains))
        assertFalse(SmartQueueFocus.isKnown(emptyList(), profile::contains))
    }

    @Test
    fun `the queue orders with it only in the smart queue's own batches, and equilibrado is the key of before`() {
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("val focus = if (strictNoRepeat && !keepOrder) queueFocusHint else SmartQueueFocus.BALANCED"))
        assertTrue(service.contains("val focusTerm = if (focus == SmartQueueFocus.BALANCED || m == null || p == null) 0.0"))
        assertTrue(service.contains("val key = index.toDouble() - pull + soft + jitter + ctx + sunk + skipDemotion + versionDemotion + focusTerm"))
        // a page ordered by its queue keeps its key without it
        assertTrue(service.contains("val orderKey = if (keepOrder) index.toDouble() + soft + sunk + skipDemotion + versionDemotion else key"))
        assertTrue(service.contains("queueFocusHint = SmartQueueFocus.of(prefs[iad1tya.echo.music.constants.SmartQueueFocusKey])"))
        assertTrue(main("constants/PreferenceKeys.kt").contains("val SmartQueueFocusKey = stringPreferencesKey(\"smartQueueFocus\")"))
        // changing it re-ranks the smart songs already queued (row 1206), without rebuilding the taste
        val watch = service.substringAfter("private fun watchTasteReactions() {").substringBefore("\n    }\n")
        assertTrue(watch.contains("SmartQueueFocus.of(it[iad1tya.echo.music.constants.SmartQueueFocusKey])"))
        assertTrue(watch.contains("val tasteChanged = before.first != now.first || before.second != now.second"))
        assertTrue(service.contains("if (invalidateTaste) tasteInvalidatedAt = System.currentTimeMillis()"))
    }

    @Test
    fun `the control sits in the queue's autoplay footer, in English and Spanish`() {
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("rememberEnumPreference(SmartQueueFocusKey, SmartQueueFocus.BALANCED)"))
        assertTrue(queue.indexOf("item(key = \"aura_smart_queue_focus\"") in queue.indexOf("item(key = \"aura_autoplay_header\"") until queue.indexOf("item(key = \"aura_autoplay_chips\""))
        for (dir in listOf("values", "values-es")) {
            val strings = File(root, "app/src/main/res/$dir/echo_strings.xml").readText()
            for (name in listOf("smart_queue_focus_familiar", "smart_queue_focus_balanced", "smart_queue_focus_discover")) {
                assertTrue("$dir/$name", strings.contains("name=\"$name\""))
            }
        }
    }
}
