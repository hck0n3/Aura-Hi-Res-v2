package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1672 (owner 2026-12-18, «Saltos que enseñan más rápido»: «si saltas 2 canciones seguidas del mismo estilo en una cola, la cola
 * deja de poner ese estilo el resto de la sesión»): the wiring of [iad1tya.echo.music.reco.SkipRunStyle] into the smart queue, read in
 * the code (no Android here).
 */
class SkipRunStyleWiringTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private val gate by lazy { File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText() }

    @Test
    fun `the run counts only early skips, any song heard to its end ends it, and a new queue starts clean`() {
        val hook = gate.substringAfter("internal fun MusicService.exactStyleOnTransition(")
        assertTrue(hook.contains("val early = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && (now - startedAt) in 0L until QUICK_SKIP_MS"))
        assertTrue(hook.contains("val run = iad1tya.echo.music.reco.SkipRunStyle.next(st.skipRun, previous, early)"))
        // Every song counts, not only the ones the gate added: before the early return for those.
        assertTrue(hook.indexOf("SkipRunStyle.next(") in 0 until hook.indexOf("previous.id !in st.gatedIds) return"))
        // The styles are read off the main thread, for this queue only.
        assertTrue(hook.contains("scope.launch(Dispatchers.IO + SilentHandler) { excludeSkipRunStyle(generation, run) }"))
        val reset = gate.substringAfter("fun resetForNewQueue() {").substringBefore("\n    }\n")
        assertTrue(reset.contains("skipRun = emptyList()"))
        assertTrue(reset.contains("skipRunStyles.clear()"))
    }

    @Test
    fun `the seed's style and what the user asked for are never put out, and queued songs of the style leave`() {
        val exclude = gate.substringAfter("private suspend fun MusicService.excludeSkipRunStyle(").substringBefore("\n}\n")
        assertTrue(exclude.contains("val seed = listOfNotNull(radioAnchorMetadata) + radioSeedPool"))
        assertTrue(exclude.contains("st.lockedStyles.orEmpty() + seed.mapNotNull { styleOf(it.trackText()) } + requested?.styles.orEmpty() +"))
        assertTrue(exclude.contains("StyleContinuity.applyOverride(StyleContinuity.Target(st.lockedStyles, null, false), st.override).styles.orEmpty() +"))
        assertTrue(exclude.contains("listOfNotNull(st.chipTitle?.takeIf { st.chipSteered }?.let { MusicStyle.fromText(it) })"))
        assertTrue(exclude.contains("st.writeFor(generation) { queueGeneration == generation && st.skipRunStyles.add(style) }"))
        assertTrue(exclude.contains("dropQueuedOffStyle(generation, seed.flatMap { it.artists }.map { it.name.trim().lowercase() }.toHashSet(), skipped = setOf(style))"))
        // A style id and a count only.
        assertTrue(exclude.contains("\"STYLE_GATE two skips in a row: style=%s out for this queue (out=%d)\", MusicStyle.logId(style), st.skipRunStyles.size)"))  // row 1670 review: a learned style logs as «new»
        val drop = gate.substringAfter("private suspend fun MusicService.dropQueuedOffStyle(").substringBefore("\n}\n")
        // For the skips, only the style put out leaves: the session's own off-style rule is not run under a request or a chip.
        assertTrue(drop.contains("val styles = if (skipped != null) null else StyleContinuity.applyOverride("))
        assertTrue(drop.contains("iad1tya.echo.music.reco.SkipRunStyle.queuedOut(queued, skipped.orEmpty())"))
        assertTrue(drop.contains("filter { it.mediaId in st.gatedIds }"))
    }

    @Test
    fun `later batches keep the style out, also where the gate stands down`() {
        assertTrue(gate.contains("(iad1tya.echo.music.reco.SkipRunStyle.keepsOut(known, st.skipRunStyles, target.styles.orEmpty() + chipAsked) &&"))
        assertTrue(gate.contains("return@withContext withoutSkipRunStyles(if (faithOverride == false || seedSecularStandDown) secularOnly() else null)"))
        assertTrue(gate.contains("if (faithOverride == false || seedSecularStandDown) return@withContext withoutSkipRunStyles(secularOnly())"))
        assertTrue(gate.contains("return@withContext withoutSkipRunStyles(null)"))
        // With nothing put out the gate stands down exactly as before (null).
        assertTrue(gate.contains("if (st.skipRunStyles.isEmpty()) return kept"))
        assertTrue(gate.contains("return if (kept == null && left.size == items.size) null else left"))
        assertFalse(gate.contains("Timber.tag(TAG).i(\"STYLE_GATE two skips in a row: style=%s out for this queue (out=%d)\", style, st.skipRunStyles.size, previous"))
    }
}
