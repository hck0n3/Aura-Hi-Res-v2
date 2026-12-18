package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1689 — «Que esos números se ajusten solos a ti»: the multipliers are read once per batch, only by the infinite queue's
 * own batches, applied where each weight is read (the factory constants stay, the pull's cap stays the cap), always on, reset from
 * «Mi gusto», in the backup.
 */
class QueueTuningWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `read once per batch and applied to the four weights, inside the existing cap`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        assertTrue(ordered.contains("val tuneProbed = strictNoRepeat && !keepOrder"))
        assertTrue(ordered.contains("val tuneBase = if (!tuneProbed) iad1tya.echo.music.reco.QueueTuning.FACTORY else runCatching {"))
        // fresh review: a randomised arm per weight per batch, not a with-vs-without comparison
        assertTrue(ordered.contains("QueueTuning.Weight.entries.filterTo(HashSet()) { kotlin.random.Random.nextBoolean() }"))
        assertTrue(ordered.contains("val tune = if (!tuneProbed) tuneBase else iad1tya.echo.music.reco.QueueTuning.probed(tuneBase, tuneUp)"))
        // the moment lift still takes what the applied hour lift left of the cap
        assertTrue(ordered.contains("- lift - hourLift).coerceAtLeast(0.0))"))
        assertTrue(ordered.contains("withContext(Dispatchers.IO) { iad1tya.echo.music.reco.QueueTuning.current(this@MusicService) }"))
        val keyed = ordered.substringAfter("val keyed = filtered.mapIndexed { index, mi ->").substringBefore("Triple(mi, orderKey, heard)")
        assertFalse("never a read per song", keyed.contains("QueueTuning."))
        assertTrue(keyed.contains("SongChainMemory.ranks(chained, m.id, m.artists.map { it.name }) * tune.chain"))
        assertTrue(keyed.contains("RouteTaste.QUEUE_RANKS * tune.route"))
        assertTrue(keyed.contains("(iad1tya.echo.music.reco.TimeOfDayTaste.QUEUE_RANKS * tune.hour)"))
        assertTrue(keyed.contains("val lift = (learned.coerceAtLeast(0.0) * iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_RANKS * tune.outcome +"))
        assertTrue(keyed.contains("learned.coerceAtMost(0.0) * iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_RANKS * tune.outcome"))
        assertTrue(keyed.contains("chainLift + routeLift).coerceAtMost((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0))"))
    }

    @Test
    fun `at most once a week, per profile, in the backup, no switch`() {
        val store = main("reco/QueueTuning.kt")
        assertTrue(store.contains("if (p.getString(KEY_WEEK, null) != week) {"))
        val stepped = store.substringAfter("fun stepped(").substringBefore("\n    )\n")
        assertTrue(stepped.contains("window.arms[QueueHitStats.armKey(w.lift, up = true)]"))
        assertFalse("never with-vs-without", store.contains("window.lifts"))
        // second fresh review: significance, and only the evidence after the last move or reset
        assertTrue(store.contains("z >= Z_MIN -> clamp(current + STEP)"))
        assertTrue(store.contains("val since = Weight.entries.associateWith { p.getString(SINCE + it.name, null) }"))
        assertTrue(store.contains("moved.forEach { (w, k) -> editor.putString(SINCE + w.name, k) }"))
        assertTrue(store.contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)"))
        val reset = store.substringAfter("fun reset(").substringBefore("\n    }\n")
        assertTrue(reset.contains("prefs(context).edit().clear().putString(KEY_WEEK, week)"))
        assertTrue(reset.contains("Weight.entries.forEach { editor.putString(SINCE + it.name, week) }"))
        assertFalse("always on", store.contains("dataStore") || store.contains("Enabled"))
        assertTrue("queue_tuning" in LearnedBackup.PREFS)
    }

    @Test
    fun `«Mi gusto» resets them with one tap, in English and Spanish`() {
        val vm = main("viewmodels/MyTasteViewModel.kt")
        assertTrue(vm.contains("runCatching { QueueTuning.reset(context) }"))
        val screen = main("ui/screens/settings/MyTasteScreen.kt")
        assertTrue(screen.contains("ActionLog.tap(ActionId.MYTASTE_RESET_TUNING)"))
        assertTrue(screen.contains("viewModel.resetTuning {"))
        for (loc in listOf("values", "values-es")) {
            val res = File(root, "app/src/main/res/$loc/strings.xml").readText()
            for (k in listOf("my_taste_reset_tuning", "my_taste_reset_tuning_note", "my_taste_reset_tuning_done")) assertTrue("$loc $k", res.contains("name=\"$k\""))
        }
        assertTrue(File(root, "app/src/main/res/values-es/strings.xml").readText()
            .contains("<string name=\"my_taste_reset_tuning\">Volver a los valores de fábrica</string>"))
    }
}
