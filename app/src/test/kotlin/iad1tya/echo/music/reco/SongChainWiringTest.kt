package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1676 — the chains the user makes are only worth anything if the service learns them from his own choices on each
 * song change and the infinite queue reads them without dropping any of its rules. Pinned in source, like the other guard tests.
 */
class SongChainWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the service learns at each song change, never from the app's own moves or a session that is not his`() {
        val service = main("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("WaveSeekRuntime.onMediaItemTransition(")
        assertTrue(transition.indexOf("if (onlyShowingMirror) {") < transition.indexOf("learnListening("))
        // Row 1904: the rule is read once and given to the gate and to learnListening alike.
        val call = transition.substringAfter("val learnAllowed = ").substringBefore("// Fila 356")
        val learnCall = transition.substringAfter("learnListening(").substringBefore("\n        )\n")
        assertTrue(learnCall.contains("allowed = learnAllowed,"))
        assertTrue(learnCall.contains("appMovedOn = learnAppMoved,"))
        assertTrue(call.contains("!pauseListenHistoryHint"))
        assertTrue(call.contains("castConnectionHandler?.isCasting?.value != true"))
        assertTrue(call.contains("listenTogetherManager.isInRoom && !listenTogetherManager.isHost"))
        for (appMove in listOf(
            "consecutivePlaybackErr > 0", "consecutiveNoMusicSkips > 0", "player.playerError != null", "PlaybackOfflineSession.isActive",
            "previousMediaId in recentlyFailedSongs", "previousMediaId in dislikeHandledHere",
        )) assertTrue("the app's own move: $appMove", call.contains(appMove))
        assertTrue(service.contains("internal val listenLearning = ListenLearningState()"))

        val learning = main("playback/ListenLearning.kt")
        // «chosen» is read when the song STARTED: a new queue clears the gate's ids before the old song's change arrives.
        assertTrue(learning.contains("s.currentSmart = newId != null && (newId in queueAddedIds || newId in exactStyle.gatedIds)"))
        assertTrue(learning.contains("s.currentRequest = QuickSkipLog.isMusicRequestContext(radioOriginContextId)"))
        assertTrue(learning.contains("userChosen = !endedSmart"))
        // Fresh review: the crossfade swap (no transition arrives) learns too; the same item never restarts the clock; shuffle is chance.
        val autoAdvance = service.substringAfter("internal fun applyAutoAdvanceSideEffects() {").substringBefore("checkSleepTimerAfterSong()")
        assertTrue(autoAdvance.contains("val endedId = listenLearning.current?.id"))
        assertTrue(autoAdvance.contains("Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,"))
        assertTrue(autoAdvance.contains("(endedId != null && (endedId in recentlyFailedSongs || endedId in dislikeHandledHere))"))
        assertTrue(autoAdvance.contains("!pauseListenHistoryHint"))
        val learnBody = learning.substringAfter("internal fun MusicService.learnListening(").substringBefore("\n}\n")
        assertTrue(learnBody.indexOf("if (ended != null && ended.id == newId) return") < learnBody.indexOf("s.startedAt = now"))
        assertTrue(learning.contains("userChosen = !endedSmart && !endedShuffled,"))
        assertTrue(learning.contains("s.currentShuffled = player.shuffleModeEnabled"))
        assertTrue(learning.contains("allowed = allowed && !appMovedOn && !endedRequest"))
        assertTrue(learning.contains("scope.launch(Dispatchers.IO)"))
        val learn = learning.substringAfter("internal fun MusicService.learnListening(").substringBefore("\n}\n")
        assertFalse("ids and names stay in the private store", learn.contains("Timber"))
        assertFalse(main("reco/SongChainMemory.kt").contains("Timber"))
    }

    @Test
    fun `the infinite queue lifts what he chains inside the pull's cap, and every rule stays`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        assertTrue(ordered.contains("val chained = if (!strictNoRepeat || keepOrder) iad1tya.echo.music.reco.SongChainMemory.Learned.EMPTY else"))
        assertTrue(ordered.contains("val chainLift = if (m == null || offGenre || offFaith) 0.0"))
        val lift = ordered.substringAfter("val lift = (").substringBefore("\n            val key =")
        assertTrue(lift.contains("deezerVote * TailRerank.CO_REL_WEIGHT + chainLift"))
        // Row 1711: Deezer and ListenBrainz naming the same artist lift it once; the model still reads how many agreed.
        assertTrue(ordered.contains("val deezerVote = sourceVotes.coerceAtMost(1)"))
        assertTrue(ordered.contains("QueueFeature.VOTES to sourceVotes / 2.0,"))
        assertTrue(lift.contains(".coerceAtMost((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0))"))
        // the no-repeat rule decides apart from the lift: a song heard in the last 90 days stays out whatever it learned
        assertTrue(ordered.contains("(strictNoRepeat && (m.id in persistedNoRepeatIds || dedupKey in persistedNoRepeatKeys))"))
        assertTrue(ordered.contains("Triple(mi, orderKey, heard)"))
        assertTrue(ordered.contains("\"CHAIN learned lift=%d of %d candidates\""))
    }

    @Test
    fun `the lane fill reads the learned artists first, inside the same pages`() {
        val gate = main("playback/ExactStyleGate.kt")
        val fill = gate.substringAfter("private suspend fun MusicService.laneFillPage(").substringBefore("\n}\n")
        assertTrue(fill.contains("SongChainMemory.learnedAfter("))
        assertTrue(fill.contains("id.startsWith(\"UC\") && id !in seedIds && id !in blocked && relatedOk(name)"))
        assertTrue(fill.contains(".take(LANE_FILL_RELATED_ARTISTS)"))
        assertTrue("one budget for every page", fill.contains("if (st.laneFillRequests >= LANE_FILL_REQUEST_BUDGET || spent >= LANE_FILL_REQUESTS_PER_CALL) return null"))
        assertTrue(gate.contains("private const val LANE_FILL_RELATED_ARTISTS = 2"))
    }

    @Test
    fun `it rides in the backup and the history wipe forgets it`() {
        assertTrue("song_chain_memory" in LearnedBackup.PREFS)
        assertTrue(main("reco/SongChainMemory.kt").contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)"))
        val privacy = main("ui/screens/settings/PrivacySettings.kt")
        assertTrue(privacy.substringAfter("database.query {").substringBefore("}").contains("SongChainMemory.clear(context)"))
    }
}
