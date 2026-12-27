package iad1tya.echo.music.localmedia

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2321: what keeps a person's file safe while its details are written, which only a device can run. */
class LocalTagWriterGuardTest {
    private val main = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/kotlin/com/music/echo") }.first(File::isDirectory)
    private val writer = File(main, "localmedia/LocalTagWriter.kt").readText()

    @Test
    fun `the song as it was is kept before the first byte is written, until the new one reads back`() {
        val write = writer.substringAfter("private suspend fun writeNow(").substringBefore("\n    private ")
        val steps = listOf("sameMusic(before, after", "keep(before, uri, rescue)", "copyIn(after, uri)", "copyIn(rescue, uri)", "forget(rescue)\n        }").map(write::indexOf)
        assertTrue(steps.toString(), steps.all { it >= 0 } && steps == steps.sorted())
        assertTrue(writer.contains("written differently"))
        // Lost after writing it is not «refused before the first byte», which would drop the kept song.
        assertTrue(writer.contains("throw IOException(\"not there to read back\", e)"))
        assertFalse(writer.contains("\"rwt\")"))
    }

    @Test
    fun `a crash halfway is put right when Aura opens`() {
        assertTrue(File(main, "localmedia/LocalLibraryAutoScan.kt").readText().substringAfter("fun ensureStarted()").substringBefore("cloudIndexer").contains("tagWriter.putBack()"))
        assertTrue(writer.substringAfter("private fun copyOut(").contains("rescueOf(uri).takeIf(File::isFile)"))
        // Refused while a crash's copy is all there is of the song: that copy stays.
        val write = writer.substringAfter("private suspend fun writeNow(").substringBefore("\n    private ")
        assertTrue(write.indexOf("val halfWritten = rescue.isFile") in 0 until write.indexOf("keep(before, uri, rescue)"))
        assertTrue(write.contains("val untouched = !halfWritten && (e is SecurityException || e is FileNotFoundException)"))
    }

    @Test
    fun `not the songs of a folder, and not the one playing`() {
        val vm = File(main, "viewmodels/LocalTagEditViewModel.kt").readText()
        assertTrue(vm.contains("takeIf { name.isNotEmpty() }"))
        assertTrue(vm.contains("targets.any(inUse::contains)"))
    }
}
