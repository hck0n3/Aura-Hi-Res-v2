package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1690 — «Detectar el momento»: each song that ends (heard or skipped early) feeds the session's moment from what
 * «Transición DJ» already knows; the infinite queue's own batches lift a song that fits it inside the existing cap, never a song
 * held back by genre, faith or «Menos de esto»; the queue shows «Momento: …» with the same chip as «Siguiendo: …». No setting
 * turns it off (owner 2026-12-18: everything new always on). Pinned in source, like the other guard tests.
 */
class SessionMomentWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `each ended song feeds the moment, from facts already known, session memory only`() {
        val learning = main("playback/ListenLearning.kt")
        assertTrue(learning.contains("val moment = SessionMoment.Tracker()"))
        val learn = learning.substringAfter("internal fun MusicService.learnListening(").substringBefore("\n}\n")
        assertTrue(learn.indexOf("if (!step.allowed) return") < learn.indexOf("noteMomentSong("))
        assertTrue(learn.contains("if (step.endedNaturally || early) noteMomentSong(ended.id, step.endedNaturally, endedRoute, now)"))
        assertTrue(learn.indexOf("noteMomentSong(") < learn.indexOf("if (!SongChainMemory.heard(step)) return"))
        val runtime = main("playback/SessionMomentRuntime.kt")
        val note = runtime.substringAfter("internal fun MusicService.noteMomentSong(").substringBefore("\n}\n")
        assertTrue(note.contains("val genre = djMix.genreClass[id]"))
        assertTrue(note.contains("djMix.facts[id]?.let { QueueEnergy.tempoOf(it.bpmA, it.bpmZ) }"))
        for (forbidden in listOf("launch", "Dispatchers", "database", "arm(", "title", "artists")) {
            assertFalse("no I/O, no measuring, nothing of the song logged: $forbidden", note.contains(forbidden))
        }
        assertTrue(note.contains("\"QUEUE moment %s -> %s votes=%d\""))
        val pure = main("playback/SessionMoment.kt")
        assertFalse(pure.contains("import android"))
        assertFalse(pure.contains("Timber"))
        assertFalse("session only, nothing stored", pure.contains("SharedPreferences") || pure.contains("filesDir"))
    }

    @Test
    fun `the infinite queue's own batches lift what fits, inside the existing cap, never held-back songs`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        assertTrue(ordered.contains("val moment = if (!strictNoRepeat || keepOrder) null else listenLearning.moment.moment"))
        assertTrue(ordered.contains("val momentArtistTempos = if (momentTempos.isEmpty()) emptyMap() else artistTypicalTempos(momentTempos)"))
        val keyed = ordered.substringAfter("val keyed = filtered.mapIndexed { index, mi ->").substringBefore("Triple(mi, orderKey, heard)")
        val lift = keyed.substringAfter("val momentLift = ").substringBefore("if (momentLift > 0.0) momentLifted++")
        assertTrue(lift.contains("if (moment == null || m == null || offGenre || offFaith || soft > 0.0) 0.0"))
        assertTrue(lift.contains("SessionMoment.fit(moment,"))
        assertTrue(lift.contains(".coerceAtMost(((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift - hourLift).coerceAtLeast(0.0))"))
        assertTrue(keyed.indexOf("val hourLift = ") < keyed.indexOf("val momentLift = "))
        assertTrue(keyed.contains("QueueOutcomes.OUTCOME_RANKS * tune.outcome - momentLift"))
        // a lift only: never a filter, and keepOrder's own key never reads it
        assertFalse(ordered.substringAfter("val filtered = this.filter {").substringBefore("val p = tasteProfile()").contains("moment"))
        assertTrue(keyed.contains("val orderKey = if (keepOrder) index.toDouble() + soft + sunk + skipDemotion + versionDemotion else key"))
        assertTrue(ordered.contains("\"QUEUE moment=%s lift=%d of %d candidates\", moment.key, momentLifted, filtered.size"))
        val pass = ordered.substringAfter("val energyTempos = queued?.tempos.orEmpty()").substringBefore("// No fresh candidates left?")
        assertTrue(pass.contains("val night = (QueueEnergy.isNight(java.time.LocalTime.now().hour) && moment?.fast != true) || moment?.fast == false"))
    }

    @Test
    fun `the queue shows the chip like «Siguiendo», correctable, never to a guest, with no switch anywhere`() {
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("val sessionMoment by playerConnection.sessionMoment.collectAsState()"))
        val footer = queue.substringAfter("if (!isListenTogetherGuest) {\n                                                AuraStyleFollowRow(").substringBefore("// Row 1219 (owner 2026-12-14)")
        assertTrue(footer.contains("AuraMomentRow(\n                                                    active = sessionMoment,"))
        assertTrue(footer.contains("onPick = { playerConnection.setSessionMoment(it) },"))
        val chip = main("ui/newui/AuraMomentFollow.kt")
        assertTrue(chip.contains("if (active == null) return"))
        assertTrue(chip.contains("ActionLog.tap(ActionId.MOMENT_OPEN)"))
        assertTrue(chip.contains("ActionLog.tap(ActionId.MOMENT_PICK)"))
        assertTrue(chip.contains("option(stringResource(R.string.moment_remove), false) { onPick(null) }"))
        val connection = main("playback/PlayerConnection.kt")
        assertTrue(connection.contains("service.chooseSessionMoment(moment)"))
        for (loc in listOf("values", "values-es")) {
            val res = File(root, "app/src/main/res/$loc/echo_strings.xml").readText()
            for (name in listOf("moment_label", "moment_exercise", "moment_focus", "moment_party", "moment_relax", "moment_remove", "moment_cd")) {
                assertTrue("$loc $name", res.contains("name=\"$name\""))
            }
        }
        assertTrue(File(root, "app/src/main/res/values-es/echo_strings.xml").readText().contains("<string name=\"moment_label\">Momento: %1\$s</string>"))
        assertFalse("always on: no preference key", main("constants/PreferenceKeys.kt").contains("Moment"))
    }

    @Test
    fun `review fixes - public API, genre class without crossfade, long pause`() {
        val conn = main("playback/PlayerConnection.kt")
        assertTrue(conn.contains("internal val sessionMoment: kotlinx.coroutines.flow.StateFlow<SessionMoment.Active?>"))
        assertTrue(conn.contains("internal fun setSessionMoment(moment: SessionMoment.Moment?)"))
        val svc = main("playback/MusicService.kt")
        assertTrue(svc.contains("listenLearning.moment.touch(android.os.SystemClock.elapsedRealtime())"))
        assertTrue(svc.contains("djMixLearnGenresForMoment()"))
        assertTrue(main("playback/DjMixEngine.kt").contains("internal fun MusicService.djMixLearnGenresForMoment() = djMixLearnGenres(player)"))
    }
}
