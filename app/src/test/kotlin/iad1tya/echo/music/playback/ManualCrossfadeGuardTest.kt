package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1500 (owner, 2.0.76-beta2, crossfade 6 s + «Transición DJ»: «Siempre hay cortes cuando cambio de una canción a
 * otra … solo la cambie si ya tiene algo precargado, para que la transición se cumpla como algo que nunca se acaba»): a manual
 * change while a song sounds keeps that song playing on its player while the new one loads on a second one (the natural
 * crossfade's), and the DJ crossfade runs once the new song sounds. Gates, the hold, and the wiring that keeps the manual
 * bookkeeping on media3's own SEEK / PLAYLIST_CHANGED transition.
 */
class ManualCrossfadeGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private fun gate(
        audible: Boolean = true,
        highPerformance: Boolean = false,
    ) = ManualDjTransition.overlapsPlayers(audible, highPerformance)

    @Test
    fun `two players whenever a song sounds, else the one-player change of row 1360`() {
        assertTrue(gate())
        assertFalse("paused or loading: nothing to keep playing", gate(audible = false))
        assertFalse("«Alto rendimiento»: one decoder", gate(highPerformance = true))
    }

    @Test
    fun `the old song is held until the new one sounds, an idle new song still meant to play does not pause it`() {
        assertFalse(ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = 0L))
        assertTrue(ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = 40L))
        assertTrue(ManualDjTransition.holdsThroughIncomingIdle(held = true, playWhenReady = true, playbackState = ManualDjTransition.STATE_IDLE))
        assertFalse("a real pause pauses both", ManualDjTransition.holdsThroughIncomingIdle(true, false, ManualDjTransition.STATE_IDLE))
        assertFalse("not held: the natural crossfade as before", ManualDjTransition.holdsThroughIncomingIdle(false, true, ManualDjTransition.STATE_IDLE))
        assertFalse(ManualDjTransition.holdsThroughIncomingIdle(true, true, 4 /* STATE_ENDED */))
    }

    @Test
    fun `the entry tries the overlap only for a song that sounds, before the one-player fade`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val entry = engine.substringAfter("internal fun MusicService.tryManualDjChange(").substringBefore("lateinit var self: Job")
        val overlap = entry.indexOf("if (fadesOut && tryManualCrossfade(newQueue = newQueue, action = action)) return true")
        assertTrue(overlap > entry.indexOf("val fadesOut = ManualDjTransition.fadesOut("))
        assertTrue(overlap < entry.indexOf("manualDjJob?.cancel()"))
        assertTrue("after every gate of row 1307", overlap > entry.indexOf("if (!allowed) {") && entry.indexOf("if (!allowed) {") >= 0)
        // Row 1501: every list overlaps, with its song at once or not.
        assertFalse(engine.contains("songAtOnce"))
        // The copy has the same order but other window uids: a queue row falls back to its index only there.
        val row = engine.substringAfter("internal fun MusicService.seekToItemManually(index: Int) {").substringBefore("/**")
        assertTrue(row.contains("?: index.takeIf { player !== tappedOn && isCrossfading && player === manualHold?.incoming && it in 0 until timeline.windowCount }"))
    }

    @Test
    fun `the change runs on the new live player, so media3 reports it to the service as the manual change it is`() {
        val xf = main("playback/ManualCrossfadeEngine.kt")
        val entry = xf.substringAfter("internal fun MusicService.tryManualCrossfade(").substringBefore("\n}\n")
        assertFalse("row 1506: «Transición suave» off does not refuse it", entry.contains("crossfadeOn"))
        assertTrue(entry.contains("highPerformance = highPerformanceModeHint,"))
        assertTrue(entry.contains("MemoryReport.REARM_PERCENT"))
        assertTrue(entry.contains("teardownInstantVideoSwap(\"manual crossfade preparing\")"))
        val hold = entry.indexOf("manualCrossfadeHold = true")
        val swap = entry.indexOf("performCrossfadeSwap()")
        val act = entry.indexOf("runCatching { action() }")
        assertTrue(entry.indexOf("secondaryPlayer = incoming") in 0 until hold)
        assertTrue(hold in 0 until swap)
        assertTrue("the change after the service listens to the new player", swap in 0 until act)
        assertTrue("a skip loads what it landed on; a new list prepares itself",
            entry.indexOf("if (!newQueue && player === incoming && incoming.playbackState == Player.STATE_IDLE && incoming.mediaItemCount > 0) incoming.prepare()") > act)
        // The new player is a copy at the song and position that play now, not prepared, meant to play.
        val build = xf.substringAfter("private fun MusicService.buildManualIncomingPlayer(out: ExoPlayer): ExoPlayer {").substringBefore("\n}\n")
        assertTrue(build.contains("sec.setMediaItems(items, out.currentMediaItemIndex, out.currentPosition)"))
        assertTrue(build.contains("sec.volume = 0f"))
        assertTrue(build.contains("sec.playWhenReady = true"))
        assertFalse("nothing loads before the change", build.contains("prepare()"))
        assertFalse("never registered on the service before the swap", build.contains("addListener"))
        assertTrue(build.contains("djUserPlaybackParameters(out.playbackParameters)"))
    }

    @Test
    fun `the swap holds the old song, unfiltered, until the new one sounds, and the natural crossfade is unchanged`() {
        val engine = main("playback/CrossfadeEngine.kt")
        val swap = engine.substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("var outHeld = manualCrossfadeHold\n    manualCrossfadeHold = false"))
        assertTrue(swap.contains("if (!outHeld && (if (manualSwap) fp?.playWhenReady == true && player.isPlaying else fp?.isPlaying == true)) outElapsed += step")) // row 2397: dt at the speed of the old song
        assertTrue(swap.contains("if (outHeld && (outDone || ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = inElapsed) && !djMixHearing(djOn))) {"))
        assertTrue(swap.contains(") && !ManualDjTransition.holdsThroughIncomingIdle(outHeld, player.playWhenReady, player.playbackState) // row 1500"))
        assertTrue("the change's own transition does not end the incoming sweep", swap.contains("if (djInReleased || outHeld) return"))
        // The natural crossfade never sets the flag.
        assertFalse(engine.contains("manualCrossfadeHold = true"))
        assertTrue(main("playback/MusicService.kt").contains("internal var manualCrossfadeHold = false"))
    }

    @Test
    fun `row 1501 - a list without its song at once loads behind the old song, an empty one leaves it playing`() {
        val xf = main("playback/ManualCrossfadeEngine.kt")
        val entry = xf.substringAfter("internal fun MusicService.tryManualCrossfade(").substringBefore("\n}\n")
        assertTrue("the guard listens before the list lands",
            entry.indexOf("if (newQueue) incoming.addListener(manualCopyGuard(hold))") in 0 until entry.indexOf("runCatching { action() }"))
        val guard = xf.substringAfter("private fun MusicService.manualCopyGuard(hold: ManualHold): Player.Listener")
            .substringBefore("\n}\n")
        assertTrue(guard.contains("if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {"))
        assertTrue("the copy is shown, never played", guard.contains("runCatching { hold.incoming.stop() }"))
        val held = xf.substringAfter("internal fun MusicService.manualQueueLoadHeld(): Boolean {").substringBefore("\n}\n")
        assertTrue(held.contains("initialLoadPendingGeneration == queueGeneration"))
        val settled = xf.substringAfter("internal fun MusicService.manualCrossfadeQueueSettled(generation: Int) {").substringBefore("\n}\n")
        assertTrue(settled.contains("if (!hold.newQueue || hold.copyReplaced || hold.blending || queueGeneration != generation) return"))
        assertTrue(settled.contains("revertManualCrossfade(\"queue-empty\")"))
        val service = main("playback/MusicService.kt")
        val completion = service.substringAfter("initialLoadJob.invokeOnCompletion {").substringBefore("\n        }\n")
        assertTrue(completion.contains("if (scope.isActive) scope.launch { manualCrossfadeQueueSettled(myGeneration) }"))
        val dj = main("playback/ManualDjTransitionEngine.kt")
        val entryDj = dj.substringAfter("internal fun MusicService.tryManualDjChange(").substringBefore("val p = player")
        assertTrue("a skip on the copy is not run", entryDj.contains("if (!newQueue && manualQueueLoadHeld()) return true"))
        // A play after a pause during the load plays the old song again while it is held.
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("if (player.isPlaying || (outHeld && player.playWhenReady)) {"))
    }

    @Test
    fun `row 1502 - the manual mix is planned when the new song sounds, with an echo only at the old song's end`() {
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("var djFade = if (outHeld) DjFadePlan() else djMixOnFadeStart(djOn)"))
        val release = swap.substringAfter("if (outHeld && (outDone || ManualDjTransition.releasesHeldOutgoing(").substringBefore("traceCrossfade(\"manual-blend\"")
        assertTrue(release.contains("djFade = djMixManualFadePlan(djOn, tailReached = ManualDjTransition.reachesTail(leftNow, configured), matched = matched, fadeMs = durOut)")) // row 2391: its own length
        val plan = main("playback/DjMixEngine.kt")
            .substringAfter("internal fun MusicService.djMixManualFadePlan(djOn: Boolean, tailReached: Boolean, matched: Boolean = false, fadeMs: Long = manualCrossfadeMs.toLong()): DjFadePlan {")
            .substringBefore("\n}\n")
        assertTrue("with Volumen seguro nothing is trimmed ([djMixLevels])", plan.contains("val (trimDb, dropDb) = djMixLevels(outId, inId)"))
        assertTrue(plan.contains("val hard = tailReached && outFacts != null && outFacts.hard == 1 &&"))
        assertFalse("no tempo work here (row 2338: djMixManualCue does it): a stretch easing on the old song keeps easing", plan.contains("djMixStartTempo"))
        assertTrue(ManualDjTransition.reachesTail(remainingMs = 5_000L, fadeMs = 6_000L))
        assertFalse("left mid-song: no echo", ManualDjTransition.reachesTail(remainingMs = 90_000L, fadeMs = 6_000L))
        assertFalse("unknown length: no echo", ManualDjTransition.reachesTail(remainingMs = null, fadeMs = 6_000L))
    }

    @Test
    fun `row 1503 - a new song that never sounded during the crossfade fades in when it does, never at full volume`() {
        assertTrue(ManualDjTransition.keepsIncomingSilent(manual = true, incomingSounded = false, stillIncoming = true))
        assertFalse(ManualDjTransition.keepsIncomingSilent(manual = true, incomingSounded = true, stillIncoming = true))
        assertFalse("a natural crossfade as before", ManualDjTransition.keepsIncomingSilent(false, false, true))
        assertFalse("undone: the old song is the live one", ManualDjTransition.keepsIncomingSilent(true, false, false))
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        val fin = swap.substringAfter("} finally {").substringBefore("runCatching { cleanupCrossfade() }")
        assertTrue(fin.contains("fadeInManualIncomingWhenItSounds(player) // row 1503"))
        assertTrue(fin.indexOf("fadeInManualIncomingWhenItSounds(player)") < fin.indexOf("player.volume = sleepFadeGain * when {"))
        assertTrue(swap.contains("if (manualSwap && !outHeld && outP >= 1f && !inSounded) break"))
        assertTrue("the bail counts from the end of the hold", swap.contains("if (!outHeld && safety - heldMs > durIn + durOut + 30_000L) break"))
        val late = main("playback/ManualCrossfadeEngine.kt")
            .substringAfter("internal fun MusicService.fadeInManualIncomingWhenItSounds(p: ExoPlayer) {")
        assertTrue(late.contains("p.volume = 0f"))
        assertTrue(late.contains("fadeInOnManualChange()"))
    }

    @Test
    fun `row 1504 - the old song's fade length is planned when the hold ends, on what is left of it then`() {
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("var durOut = CrossfadePlanning.outgoingFadeDurationMs(configured, fpRemaining)"))
        val release = swap.substringAfter("if (outHeld && (outDone || ManualDjTransition.releasesHeldOutgoing(").substringBefore("traceCrossfade(\"manual-blend\"")
        assertTrue(release.contains("durOut = CrossfadePlanning.outgoingFadeDurationMs(configured, leftNow)"))
        assertTrue(release.indexOf("val leftNow") < release.indexOf("durOut = "))
    }

    @Test
    fun `row 1505 - previous while a skip waits goes on with the song still playing, while a list loads it waits`() {
        assertTrue(ManualDjTransition.previousRevertsHeldSkip(newQueue = false, previousIsPlaying = true))
        assertFalse("another previous song: runs on the new player", ManualDjTransition.previousRevertsHeldSkip(false, false))
        assertFalse("a new list: row 988 once it lands", ManualDjTransition.previousRevertsHeldSkip(true, true))
        val service = main("playback/MusicService.kt")
        val door = service.substringAfter("fun seekToSongBeforeQueue(restartsPastThreshold: Boolean): Boolean {").substringBefore("val candidates")
        val revert = door.indexOf("if (previousDuringManualHold(restartsPastThreshold)) return true")
        assertTrue("after the pending skip, before every gate", revert in door.indexOf("commitPendingManualChange()") until door.indexOf("RemotePlayback.active"))
        val xf = main("playback/ManualCrossfadeEngine.kt")
        val back = xf.substringAfter("internal fun MusicService.revertManualCrossfade(why: String): Boolean {").substringBefore("\n}\n")
        for (line in listOf("player = back", "fadingPlayer = copy", "back.addListener(this)", "(mediaSession as MediaSession).player = back",
            "back.pauseAtEndOfMediaItems = false", "NormalizationGainAudioProcessor.gain = hold.gain", "job?.cancel()", "runCatching { scheduleCrossfade() }")) {
            assertTrue(line, back.contains(line))
        }
        assertTrue("only an old song that still plays", back.contains("if (back.playbackState == Player.STATE_IDLE || back.playbackState == Player.STATE_ENDED) return false"))
    }

    @Test
    fun `row 1506 - the DJ transition overlaps two players with the crossfade switch off, at the slider's length`() {
        val xf = main("playback/ManualCrossfadeEngine.kt")
        assertFalse(xf.substringAfter("val overlap = ManualDjTransition.overlapsPlayers(").substringBefore("if (!overlap)").contains("crossfadeEnabled"))
        // The length is the slider's, kept with the switch off (and under «Ahorro de datos»).
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("crossfadeDuration = duration * 1000f"))
        assertTrue(service.contains("prefs[CrossfadeDurationKey] ?: iad1tya.echo.music.constants.CrossfadeDefaultSeconds,"))
        // Still refused where a second player or the blend is not this player's own (row 1307 gates).
        val gate = main("playback/ManualDjTransition.kt").substringAfter("fun shouldTransition(").substringBefore("fun fadesOut(")
        for (g in listOf("!fidelity", "!video", "!casting", "!listenTogether", "!remote", "!crossfading")) assertTrue(g, gate.contains(g))
    }

    @Test
    fun `row 1507 - an old song parked at its end counts as gone, so the new one finishes its fade-in alone`() {
        assertTrue(ManualDjTransition.outgoingParkedAtEnd(playWhenReady = false, positionMs = 179_800L, durationMs = 180_000L))
        assertFalse("a pause mid-song is not the end", ManualDjTransition.outgoingParkedAtEnd(false, 90_000L, 180_000L))
        assertFalse("still playing", ManualDjTransition.outgoingParkedAtEnd(true, 179_900L, 180_000L))
        assertFalse("unknown length", ManualDjTransition.outgoingParkedAtEnd(false, 179_900L, null))
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        val loop = swap.substringAfter("while (isActive) {")
        val done = loop.indexOf("ManualDjTransition.outgoingParkedAtEnd(fp.playWhenReady, fp.currentPosition, fp.duration.takeIf { it != C.TIME_UNSET })")
        assertTrue(done > 0)
        assertTrue("computed before the hold is judged", done < loop.indexOf("if (outHeld && (outDone ||"))
        assertTrue("and before the progress uses it", done < loop.indexOf("val outP = if (outDone) 1f"))
    }

    @Test
    fun `row 1508 - previous during the blend undoes the skip, and row 988 works while a new list is held or blending`() {
        assertTrue(ManualDjTransition.undoableOutgoing(parkedAtEnd = false))
        assertFalse(ManualDjTransition.undoableOutgoing(parkedAtEnd = true))
        val xf = main("playback/ManualCrossfadeEngine.kt")
        val prev = xf.substringAfter("internal fun MusicService.previousDuringManualHold(restartsPastThreshold: Boolean): Boolean {").substringBefore("\n}\n")
        assertTrue(prev.contains("if (restartsPastThreshold && djMixHeardMs(copy) > copy.maxSeekToPreviousPosition) return false"))
        assertTrue(prev.contains("return revertManualCrossfade(if (hold.blending) \"previous-blend\" else \"previous\")"))
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue("the hold stays known while it blends",
            swap.contains("manualHold?.takeIf { it.incoming === djInPlayer }?.blending = true"))
        val service = main("playback/MusicService.kt")
        val door = service.substringAfter("fun seekToSongBeforeQueue(restartsPastThreshold: Boolean): Boolean {").substringBefore("val candidates")
        assertTrue(door.indexOf("if (seekToSongBeforeHeldList(restartsPastThreshold)) return true") in
            door.indexOf("if (previousDuringManualHold(") until door.indexOf("RemotePlayback.active"))
        val held = service.substringAfter("private fun seekToSongBeforeHeldList(restartsPastThreshold: Boolean): Boolean {")
            .substringBefore("private fun putSongBeforeQueueFirst(")
        assertTrue(held.contains("if (!isCrossfading || player !== list || !hold.newQueue || !hold.copyReplaced) return false"))
        assertTrue(held.contains("PreviousSongRecall.pick("))
        assertTrue("the old song still sounding is kept, not played twice", held.contains("if (!revertManualCrossfade(\"song-before-queue\")) return false"))
        assertTrue(held.contains("kept.addMediaItems(1, after)"))
        assertTrue(held.contains("putSongBeforeQueueFirst(item)"))
        // The empty-list undo never runs once the two blend.
        assertTrue(xf.contains("if (!hold.newQueue || hold.copyReplaced || hold.blending || queueGeneration != generation) return"))
    }

    @Test
    fun `row 1509 - the held old song follows the user's volume and the focus duck`() {
        assertEquals(0.5f, ManualDjTransition.heldOutgoingVolume(userVolume = 0.5f, muted = false), 0.0001f)
        assertEquals(0f, ManualDjTransition.heldOutgoingVolume(0.5f, true), 0.0001f)
        assertEquals(AudioFocusPolicy.DUCK_VOLUME_FACTOR, AudioFocusPolicy.duckGain(AudioFocusPolicy.FOCUS_LOSS_TRANSIENT_CAN_DUCK, 1f), 0.0001f)
        assertEquals(1f, AudioFocusPolicy.duckGain(AudioFocusPolicy.FOCUS_GAIN, AudioFocusPolicy.DUCK_VOLUME_FACTOR), 0.0001f)
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("startVolume = ManualDjTransition.heldOutgoingVolume("))
        // Row 2240: the duck is in every player's sink, the held old song's included.
        assertTrue(main("playback/MusicService.kt").contains("setFocusDuck(AudioFocusPolicy.duckGain(focusChange, focusDuckGain)) // rows 1509, 1516"))
    }

    @Test
    fun `row 1513 - a late loudness read never writes over the song that plays now`() {
        val service = main("playback/MusicService.kt")
        val setup = service.substringAfter("internal fun setupLoudnessEnhancer() {").substringBefore("lastNormalizedId = currentMediaId")
        val guard = setup.indexOf("if (player.currentMediaItem?.mediaId != currentMediaId) return@withContext")
        assertTrue(guard > 0)
        assertTrue(guard < setup.indexOf("NormalizationGainAudioProcessor.gain = targetGain"))
    }

    @Test
    fun `row 1514 - undoing a skip keeps the queue edits made meanwhile`() {
        assertEquals(2, ManualDjTransition.carriedIndex(listOf("a", "b", "c"), "c", heldIndex = 2))
        assertEquals("moved: found again", 0, ManualDjTransition.carriedIndex(listOf("c", "a", "b"), "c", heldIndex = 2))
        assertEquals("removed: nothing carried", -1, ManualDjTransition.carriedIndex(listOf("a", "b"), "c", heldIndex = 2))
        val back = main("playback/ManualCrossfadeEngine.kt")
            .substringAfter("internal fun MusicService.revertManualCrossfade(why: String): Boolean {").substringBefore("\n}\n")
        assertTrue(back.contains("val carry = if (hold.newQueue) null else {"))
        assertTrue("read before the swap back", back.indexOf("val carry") < back.indexOf("player = back"))
        assertTrue("only around the song that plays", back.contains("if (cur + 1 < back.mediaItemCount) back.removeMediaItems(cur + 1, back.mediaItemCount)"))
    }

    @Test
    fun `row 1515 - a queue row falls back to its raw index only on the manual copy`() {
        val row = main("playback/ManualDjTransitionEngine.kt")
            .substringAfter("internal fun MusicService.seekToItemManually(index: Int) {").substringBefore("/**")
        assertTrue(row.contains("?: index.takeIf { player !== tappedOn && isCrossfading && player === manualHold?.incoming && it in 0 until timeline.windowCount }"))
    }

    @Test
    fun `row 1516 - the duck never outlives its focus, so a later song never stays low`() {
        val duck = AudioFocusPolicy.DUCK_VOLUME_FACTOR
        assertEquals("a permanent loss ends it", 1f, AudioFocusPolicy.duckGain(AudioFocusPolicy.FOCUS_LOSS, duck), 0.0001f)
        assertEquals("a pause-type loss ends it", 1f, AudioFocusPolicy.duckGain(AudioFocusPolicy.FOCUS_LOSS_TRANSIENT, duck), 0.0001f)
        assertEquals("our own granted request ends it", 1f, AudioFocusPolicy.duckGainAfterRequest(granted = true, current = duck), 0.0001f)
        assertEquals(duck, AudioFocusPolicy.duckGainAfterRequest(granted = false, current = duck), 0.0001f)
        val request = main("playback/MusicService.kt").substringAfter("private fun requestAudioFocus(): Boolean {").substringBefore("\n    }\n")
        val granted = request.indexOf("hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED")
        assertTrue(granted in 0 until request.indexOf("setFocusDuck(AudioFocusPolicy.duckGainAfterRequest(hasAudioFocus, focusDuckGain)) // rows 1516, 1714"))
    }

    @Test
    fun `row 1517 - the shuffle order carried by an undo is set with the guard, so it is not redrawn`() {
        val back = main("playback/ManualCrossfadeEngine.kt")
            .substringAfter("internal fun MusicService.revertManualCrossfade(why: String): Boolean {").substringBefore("\n}\n")
        assertTrue(back.contains("setCarriedShuffleOrder(order)"))
        assertFalse("never the unguarded call", back.contains("back.setShuffleOrder("))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("internal fun setCarriedShuffleOrder(order: IntArray) = setShuffleOrderAsItWas(order)"))
        val asItWas = service.substringAfter("private fun setShuffleOrderAsItWas(order: IntArray) {").substringBefore("\n    }\n")
        assertTrue(asItWas.contains("applyingShuffleOrder = true"))
        assertTrue(asItWas.contains("shuffleOrderStale = false"))
    }

    @Test
    fun `owner 2026-12-16 - a manual change never leaves silence while the new song loads or fails`() {
        // Row 1591: no time limit on the hold; row 1590: the old song fades while the new one sounds.
        assertFalse("held as long as it takes", ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = 0L))
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("if (manualSwap) fp?.playWhenReady == true && player.isPlaying"))
        // Row 1592: a new song that fails for good gives the old one back instead of pausing it.
        val service = main("playback/MusicService.kt")
        val stop = service.substringAfter("internal fun stopOnError() {").substringBefore("player.pause()")
        assertTrue(stop.contains("if (revertsHeldManualChangeOnFailure()) return"))
        assertTrue(service.contains("if (revertsHeldManualChangeOnFailure()) { consecutivePlaybackErr = 0; return } // row 1592\n        if (SongModePlanning.skipChainExhausted("))
        assertTrue(service.contains("if (revertsHeldManualChangeOnFailure()) { retryCount = 0; return }"))
        val revert = main("playback/ManualCrossfadeEngine.kt").substringAfter("internal fun MusicService.revertsHeldManualChangeOnFailure(): Boolean {").substringBefore("\n}\n")
        assertTrue(revert.contains("revertManualCrossfade(\"incoming-failed\")"))
        // Row 1593: a change during a running blend ends it, then gets its own mix (never a bare change at the ramp's level).
        val door = main("playback/ManualDjTransitionEngine.kt").substringAfter("internal fun MusicService.tryManualDjChange(").substringBefore("val filter = playerDjFilters[p]")
        assertTrue(door.contains("crossfadeHurry = true"))
        assertFalse("never a cut of the old song", door.contains("running.cancel()"))
        assertTrue("only a new song that already sounds", door.contains("(hold == null || hold.blending) && player.isPlaying &&"))
        val loop = main("playback/CrossfadeEngine.kt")
        assertTrue(loop.contains("if (crossfadeHurry && !outHeld) { outElapsed += durOut / 8; inElapsed += durIn / 8 }"))
        assertTrue(loop.contains("crossfadeHurry = false\n            djOut?.stop()"))
        assertTrue(door.contains("running.join()\n                manualSongChange(changesSong, newQueue, landed, action)"))
        assertTrue("a held load still loads on the new player", door.contains("(hold == null || hold.blending)"))
    }
}
