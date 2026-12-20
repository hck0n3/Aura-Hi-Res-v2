package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1688 — «Medir si acierta»: only the queue's own songs count, with the lifts its batch gave them, under the same rules
 * as what Aura already learns (history paused, casting, Listen Together guest), counts only, in the backup and on «Mi gusto».
 */
class QueueHitStatsWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `orderedByTaste keeps what lifted each smart song, bounded, never logged`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        val block = ordered.substringAfter("// Row 1681: what decided this song").substringBefore("Triple(mi, orderKey, heard)")
        assertTrue(block.contains("val liftFlags = iad1tya.echo.music.reco.QueueHitStats.flags("))
        assertTrue(block.contains("hour = hourLift > 0.0, chain = chainLift > 0.0 && lift > 0.0, route = routeLift > 0.0 && lift > 0.0,"))
        assertTrue(block.contains("outcome = learned > 0.0 && lift > 0.0, taste = !keepOrder && pull > 0.0, genre = !keepOrder && ctx < 0.0,"))
        assertTrue(block.contains("batchLifts[mi.mediaId] = liftFlags"))
        val stamps = ordered.substringAfter("if (strictNoRepeat) {\n            if (smartOrderStartedAt.size").substringBefore("return if (unheard.isNotEmpty()")
        assertFalse("never wipes the flags of songs still queued at the normal limit", stamps.contains("if (smartLiftFlags.size > PERSISTED_NO_REPEAT_LIMIT) smartLiftFlags.clear()"))
        val tail = service.substringAfter("internal fun rememberSmartTail(").substringBefore("\n    /** Row 1218: a song the user dragged")
        assertTrue(tail.contains("smartLiftFlags.keys.retainAll(live)"))
        assertTrue(stamps.contains("val flags = if (unheard !== shaped && shaped.getOrNull(i)?.mediaId != mi.mediaId) f or energy else f"))
        // third fresh review: each song's batch and place go with it; pending is keyed by batch and evicts its oldest, never cleared
        // Row 1708 (owner 2026-12-20): the batch's arm is now the model test's (drawn only when the model could move the batch).
        assertTrue(stamps.contains("batchPending[mi.mediaId] = SmartLift(flags, orderStartedAt, i, tuneUpMask, modelDrawn)"))
        assertTrue(stamps.contains("synchronized(smartLiftPending) { smartLiftPending[orderStartedAt] = batchPending }"))
        assertFalse(service.contains("smartLiftPending.clear()"))
        assertTrue(service.contains("override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, HashMap<String, SmartLift>>?) = size > SMART_LIFT_BATCHES"))
        assertTrue(service.contains("internal const val SMART_LIFT_BATCHES = 8"))
        // second fresh review: the live flags are written only where the batch is appended (player thread), before the trim
        assertFalse(stamps.contains("smartLiftFlags["))
        assertTrue(tail.contains("batch.value.remove(mi.mediaId)?.let { smartLiftFlags[mi.mediaId] = it }"))
        assertTrue(tail.indexOf("batch.value.remove(mi.mediaId)") < tail.indexOf("smartLiftFlags.keys.retainAll(live)"))
        assertFalse(Regex("Timber[^\\n]*(smartLiftFlags|batchLifts)").containsMatchIn(service))
    }

    @Test
    fun `a queue song counts when it ends, heard or skipped early, under the learning rules`() {
        val learning = main("playback/ListenLearning.kt")
        val learn = learning.substringAfter("internal fun MusicService.learnListening(").substringBefore("\n}\n")
        assertTrue(learn.contains("s.currentLift = (if (newId != null) smartLiftFlags.remove(newId) else null)?.takeIf { s.currentSmart }"))
        assertTrue(learn.contains("val endedLift = s.currentLift"))
        assertTrue(learn.indexOf("val endedLift = s.currentLift") < learn.indexOf("s.currentLift = "))
        assertTrue(learn.contains("if (endedSmart && (SongChainMemory.heard(step) || early)) {"))
        assertTrue(learn.indexOf("if (!step.allowed) return") < learn.indexOf("QueueHitStats.record("))
        assertTrue(learn.contains("scope.launch(Dispatchers.IO) { runCatching { QueueHitStats.record(this@learnListening, hit, endedLift?.flags ?: 0, endedReason) } }"))
        assertFalse("counts only, nothing logged here", learn.contains("Timber"))
    }

    @Test
    fun `a private store per profile, in the backup, with no names in it`() {
        val store = main("reco/QueueHitStats.kt")
        assertTrue(store.contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)"))
        assertTrue(store.contains("const val WEEKS_KEPT = 26"))
        assertFalse(store.contains("Timber"))
        assertTrue("queue_hit_stats" in LearnedBackup.PREFS)
    }

    @Test
    fun `«Mi gusto» shows the weeks, read-only, in English and Spanish`() {
        val vm = main("viewmodels/MyTasteViewModel.kt")
        assertTrue(vm.contains("QueueHitStats.rows(QueueHitStats.weeks(context), java.time.LocalDate.now())"))
        val screen = main("ui/screens/settings/MyTasteScreen.kt")
        assertTrue(screen.contains("QueueHitsGroup(state.queueHits)"))
        assertTrue(screen.indexOf("QueueHitsGroup(state.queueHits)") < screen.indexOf("title = stringResource(R.string.my_taste_artists)"))
        for (loc in listOf("values", "values-es")) {
            val res = File(root, "app/src/main/res/$loc/strings.xml").readText()
            for (k in listOf("my_taste_queue_hits", "my_taste_queue_hits_note", "my_taste_week_this", "my_taste_week_last", "my_taste_weeks_ago", "my_taste_queue_hits_count")) {
                assertTrue("$loc $k", res.contains("name=\"$k\""))
            }
        }
    }
}
