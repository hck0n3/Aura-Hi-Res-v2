package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1904 (owner 2026-12-21: «siempre vigilantes que hagan que se cumpla sí o sí la cola y sus aprendizajes»). The learning
 * watchdog: every memory Aura keeps of the user is written from something the user did, read by what decides (the queue, Inicio,
 * «Para ti», «Mi gusto»), carried in the backup and kept apart for the guest. A memory added without its row here fails the build,
 * so none can be added half-connected again (row 1900: the faith corrections never reached the backup).
 */
class LearningContractGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }
    private val mainDir = File(root, "app/src/main/kotlin/com/music/echo")
    private val sources: Map<String, String> by lazy {
        mainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.associate { it.relativeTo(mainDir).invariantSeparatorsPath to it.readText() }
    }

    /** One memory: where it lives, its store, the call that writes it and the call that reads it, each outside its own file. */
    private data class Memory(val file: String, val store: String, val write: String, val read: String)

    private val memories = listOf(
        Memory("reco/ContinuationSkipMemory.kt", "continuation_skip_memory", "ContinuationSkipMemory.recordSkip(", "ContinuationSkipMemory.rejectedArtists("),
        Memory("reco/ArtistStyleMemory.kt", "artist_style_memory", "ArtistStyleMemory.learn(", "ArtistStyleMemory.styleOf("),
        Memory("reco/ArtistLanguageMemory.kt", "artist_language_memory", "ArtistLanguageMemory.learn(", "ArtistLanguageMemory.languageOf("),
        Memory("reco/SeedArtistStudy.kt", "seed_artist_study", "SeedArtistStudy.record(", "SeedArtistStudy.secularSnapshot("),
        Memory("reco/SongGraphCache.kt", "song_graph", "SongGraphCache.enrich(", "SongGraphCache.snapshot("),
        Memory("reco/SongChainMemory.kt", "song_chain_memory", "SongChainMemory.record(", "SongChainMemory.learnedAfter("),
        Memory("reco/RouteTaste.kt", "route_taste", "RouteTaste.record(", "RouteTaste.biasNow("),
        Memory("reco/HomeImpressions.kt", "home_impressions", "HomeImpressions.shown(", "HomeImpressions.sunkNow("),
        Memory("reco/ArtistTasteEdits.kt", "artist_taste_edits", "ArtistTasteEdits.update(", "ArtistTasteEdits.read("),
        Memory("reco/QueueHitStats.kt", "queue_hit_stats", "QueueHitStats.record(", "QueueHitStats.rows("),
        Memory("reco/QueueTuning.kt", "queue_tuning", "QueueTuning.recordFirstPlay(", "QueueTuning.modelTest("),
        Memory("reco/QueueModel.kt", "queue_model", "QueueModel.learn(", "QueueModel.ranks("),
        Memory("reco/ListenBrainzTracks.kt", "listenbrainz_similar_tracks", "ListenBrainzTracks.store(", "ListenBrainzTracks.similarTo("),
        Memory("reco/UserFaith.kt", "user_artist_faith", "UserFaith.record(", "UserFaith.snapshot("),
        Memory("reco/SearchMemory.kt", "search_memory", "SearchMemory.searched(", "SearchMemory.learned("),
        // Files in the profile's folder.
        Memory("reco/QuickSkipLog.kt", "quick_skip_log.tsv", "QuickSkipLog.record(", "QuickSkipLog.read("),
        Memory("reco/SoftLikeLog.kt", "soft_like_log.tsv", "SoftLikeLog.record(", "SoftLikeLog.read("),
        Memory("reco/SuggestionMemory.kt", "suggestion_memory.tsv", "SuggestionMemory.reject(", "SuggestionMemory.rejected("),
        Memory("sound/SoundStore.kt", "sound_taste_log.tsv", "SoundStore.recordTaste(", "SoundStore.readTaste("),
        Memory("reco/SongMap.kt", "song_map.bin", "SongMap.store(", "SongMap.current("),
    )

    private fun usedOutside(call: String, own: String) = sources.any { (path, text) -> path != own && text.contains(call) }

    @Test
    fun `every memory is written from what the user does and read by what decides`() {
        for (m in memories) {
            assertTrue("${m.store}: no writer outside ${m.file}", usedOutside(m.write, m.file))
            assertTrue("${m.store}: nobody reads it outside ${m.file}", usedOutside(m.read, m.file))
        }
    }

    @Test
    fun `every memory travels in the backup and the guest keeps their own`() {
        for (m in memories) {
            val text = sources.getValue(m.file)
            assertTrue("${m.store} in the backup", m.store in LearnedBackup.PREFS || m.store in LearnedBackup.FILES)
            assertTrue("${m.store}: the guest's apart", text.contains("GuestProfile.prefsName(") || text.contains("GuestProfile.dir("))
        }
    }

    @Test
    fun `a new memory cannot be added without its row here`() {
        // Every store of the user kept apart for the guest under reco/ and sound/ is one of the memories above.
        val known = memories.map { it.file }.toSet()
        val guestStores = sources.filter { (path, text) ->
            (path.startsWith("reco/") || path.startsWith("sound/")) &&
                (text.contains("GuestProfile.prefsName(") || text.contains("GuestProfile.dir("))
        }.keys
        assertEquals("add the new memory to this watchdog (writer, reader, backup)", emptySet<String>(), guestStores - known)
        // And every learned prefs store in the backup is listed here or is an outside source kept for the queue (no guest copy).
        val outside = setOf(
            "artist_itunes_record_genre", "artist_itunes_id", "artist_genres", "listenbrainz_similar", "musicbrainz_artist_style",
            "musicbrainz_artist_faith", "artist_lastfm_listeners", "artist_lastfm_style", "artist_lastfm_christian", "artist_lastfm_lane",
            "deezer_related", "release_alerts",
        )
        assertEquals(emptySet<String>(), LearnedBackup.PREFS.toSet() - memories.map { it.store }.toSet() - outside)
    }

    @Test
    fun `nothing that lasts is learned with the history paused, as a guest, casting or from the app's own moves`() {
        val service = sources.getValue("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("WaveSeekRuntime.onMediaItemTransition(")
        val allowed = transition.substringAfter("val learnAllowed = ").substringBefore("val learnAppMoved")
        for (rule in listOf("!pauseListenHistoryHint", "castConnectionHandler?.isCasting?.value != true", "listenTogetherManager.isInRoom && !listenTogetherManager.isHost")) {
            assertTrue(rule, allowed.contains(rule))
        }
        val moved = transition.substringAfter("val learnAppMoved = ").substringBefore("// Fila 356")
        for (rule in listOf("consecutivePlaybackErr > 0", "player.playerError != null", "previousMediaId in recentlyFailedSongs", "previousMediaId in dislikeHandledHere")) {
            assertTrue(rule, moved.contains(rule))
        }
        // Row 1904: the gate's 30-day skip memory obeys the same rule.
        assertTrue(transition.contains("if (learnAppMoved) Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED else learnReason,"))
        assertTrue(transition.contains("keepsMemory = learnAllowed,"))
        val gate = sources.getValue("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("if (keepsMemory && !browsing) scope.launch(Dispatchers.IO) { iad1tya.echo.music.reco.ContinuationSkipMemory.recordSkip("))
        assertTrue(gate.contains("if (keepsMemory) scope.launch(Dispatchers.IO) { iad1tya.echo.music.reco.ContinuationSkipMemory.forgive("))
        val advance = service.substringAfter("internal fun applyAutoAdvanceSideEffects() {").substringBefore("checkSleepTimerAfterSong()")
        val gateCall = advance.substringAfter("val gateEndedId = ").substringBefore("learnListening(")
        assertTrue(gateCall.contains("keepsMemory = !pauseListenHistoryHint"))
        for (rule in listOf("consecutivePlaybackErr > 0", "player.playerError != null", "PlaybackOfflineSession.isActive", "gateEndedId in recentlyFailedSongs", "gateEndedId in dislikeHandledHere", "gateEndedId in notRecommendedSkipped")) {
            assertTrue("auto-advance gate: $rule", gateCall.contains(rule))
        }
        assertTrue(gateCall.contains("if (gateAppMoved) Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED else Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,"))
        // The long-term skip log and the soft likes keep their own rule.
        assertTrue(sources.getValue("reco/QuickSkipLog.kt").contains("historyPaused"))
        assertTrue(sources.getValue("reco/SoftLikeLog.kt").contains("PauseListenHistoryKey"))
    }
}
