package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-21: «la cola donde salen todos los géneros… sería bueno que estén colocados de forma alfabética», and the genres Aura
 * learns (row 1670) have to be there too. [MusicStyle.pickerOrder] is what the queue's «Cambiar a» list shows.
 */
class StylePickerOrderTest {

    @Test
    fun everyKnownStyleIsOfferedOnceAndReggaetonIsAmongThem() {
        val order = MusicStyle.pickerOrder()
        assertEquals(MusicStyle.ALL.map { it.id }.toSet(), order.toSet())
        assertEquals(order.size, order.distinct().size)
        assertTrue("reggaeton" in order)
        assertEquals("Reguetón", MusicStyle.displayName("reggaeton"))
    }

    @Test
    fun alphabeticalByShownNameIgnoringAccentsAndCase() {
        val names = MusicStyle.pickerOrder().map { MusicStyle.displayName(it) }
        val collator = java.text.Collator.getInstance(java.util.Locale("es")).apply { strength = java.text.Collator.PRIMARY }
        names.zipWithNext().forEach { (a, b) -> assertTrue("$a before $b", collator.compare(a, b) <= 0) }
        // «Árabe» sits with the A and «Ópera» with the O, not after the Z.
        assertTrue(names.indexOf("Árabe / Raï") < names.indexOf("Bachata"))
        assertTrue(names.indexOf("Ópera") < names.indexOf("Pop"))
        assertTrue(names.indexOf("Ópera") > names.indexOf("Norteño"))
        assertEquals("Afrobeats", names.first())
    }

    @Test
    fun learnedGenresJoinTheListInOrderAndNothingElseDoes() {
        val learned = MusicStyle.learnedFromGenre("Zydeco")!!
        val order = MusicStyle.pickerOrder(listOf(learned, learned, "reggaeton", "not-a-style"))
        assertEquals(1, order.count { it == learned })
        assertFalse("not-a-style" in order)
        assertEquals(MusicStyle.ALL.size + 1, order.size)
        assertEquals(learned, order.last())
    }

    @Test
    fun theQueueListUsesThePickerOrder() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val ui = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraStyleFollow.kt").readText()
        assertTrue(ui.contains("MusicStyle.pickerOrder(follow.detected + follow.applied + listOfNotNull(exact?.style))"))
        assertFalse(ui.contains("MusicStyle.ALL.sortedBy"))
        // Review: a learned genre picked there steers the queue but is never taught to the artist memory (row 1670 keeps it out).
        val gate = File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        assertTrue(gate.contains("if (teach && exact != null && !iad1tya.echo.music.reco.MusicStyle.isLearned(exact.style) && artist != null) {"))
    }
}
