package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1684 / 1685 — fresh-eyes review (2026-12-18): «Olvidar» also clears the smart queue's per-artist memories, a pin
 * a dislike overrides is dropped, and a double tap on «Continuar» in the welcome stacks no second artist step.
 */
class MyTasteReviewWiringTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `forget clears the queue's skip ban and learned chain of the artist`() {
        val vm = main("viewmodels/MyTasteViewModel.kt")
        val forget = vm.substringAfter("fun forget(row: MyTaste.ArtistRow) {").substringBefore("\n    }\n")
        assertTrue(forget.contains("ArtistTasteEdits.forgot(it, row.id, row.name, System.currentTimeMillis())"))
        assertTrue(forget.contains("ContinuationSkipMemory.forgive(context, iad1tya.echo.music.reco.ArtistStyleMemory.key(row.name))"))
        assertTrue(forget.contains("SongChainMemory.forgetArtist(context, row.name)"))
        val chain = main("reco/SongChainMemory.kt").substringAfter("fun forgetArtist(context: Context, artistName: String?) {").substringBefore("\n    }\n")
        assertTrue(chain.contains("if (k == ARTIST + artist) { editor.remove(k); continue }"))
        assertTrue(chain.contains("val kept = list.filterNot { it.key == artist }"))
        assertTrue(chain.contains("synchronized(lock)"))
    }

    @Test
    fun `a pin a dislike overrides is dropped, never shown as pinned`() {
        val read = main("viewmodels/MyTasteViewModel.kt").substringAfter("private suspend fun read(): UiState {")
        assertTrue(read.contains("val stalePins = edits.pins.filter { profile.learnedArtistWeight(it.id, it.name) <= 0.0 }"))
        assertTrue(read.contains("val pins = edits.pins - stalePins.toSet()"))
        assertTrue(read.contains("pins.map { MyTaste.Candidate(it.id, it.name, null) }"))
        assertTrue(read.contains("isPinned = { c -> pins.any { it.matches(c.id, c.name) } },"))
    }

    @Test
    fun `a double tap on Continuar runs it once`() {
        val screen = main("ui/screens/OnboardingGenresScreen.kt").substringAfter("fun persistAndContinue() {").substringBefore("scope.launch {")
        assertTrue(screen.contains("if (continuing) return"))
        assertTrue(screen.contains("continuing = true"))
    }
}
