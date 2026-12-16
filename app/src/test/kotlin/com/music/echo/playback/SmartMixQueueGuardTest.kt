package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * «Mezcla inteligente» plays its own order with shuffle OFF (the deliberate exception to row 92's lesson, see [SmartMix.queue])
 * and stays in the list's `PL:` memory. Source-text guard (no Android SDK here): if either changes, the player respreads the
 * suggestions and counts them as the list's own, or the lap's memory stops recording what the mix plays.
 */
class SmartMixQueueGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    /** The text of the first `(...)` call that starts at [marker], balanced. */
    private fun callAt(src: String, marker: String): String {
        val start = src.indexOf(marker)
        assertTrue("missing: $marker", start >= 0)
        var depth = 0
        var i = src.indexOf('(', start)
        val open = i
        while (i < src.length) {
            when (src[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return src.substring(open, i + 1)
            }
            i++
        }
        error("unbalanced call at $marker")
    }

    @Test
    fun `the smart mix queue starts with shuffle off, in the list's PL context`() {
        val queue = callAt(main("playback/SmartMix.kt"), "ListQueue(")
        assertTrue(queue, Regex("""startShuffled\s*=\s*false""").containsMatchIn(queue))
        assertTrue(queue, Regex("""contextId\s*=\s*ShuffleContexts\.playlist\(playlistId\)""").containsMatchIn(queue))
        assertEquals("PL:p1", ShuffleContexts.playlist("p1"))
        // Shuffle goes off INSIDE playQueue (row 66's suppression, only when it plays here), not from the screen.
        assertTrue(queue, Regex("""playsInOwnOrder\s*=\s*true""").containsMatchIn(queue))
        assertTrue(
            main("playback/MusicService.kt")
                .contains("if ((!persistShuffleAcrossQueues || queue.playsInOwnOrder) && !isRestore && player.shuffleModeEnabled) {"),
        )
        assertFalse(main("ui/newui/AuraLocalPlaylistScreen.kt").contains("player.shuffleModeEnabled = false"))
    }

    @Test
    fun `the own list's smart mix plays that queue, for that list`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        val call = callAt(screen, "SmartMix.queue(")
        assertTrue(call, call.contains("current.id"))
        val onSmartMix = screen.substring(screen.indexOf("onSmartMix = smartMix@{"), screen.indexOf("onMenu = {", screen.indexOf("onSmartMix = smartMix@{")))
        assertFalse("the mix must not turn shuffle on: $onSmartMix", onSmartMix.contains("startShuffled = true"))
        assertTrue(onSmartMix.contains("playerConnection.playQueue("))
    }

    /**
     * Row 87 / 94(e): the list's COVERAGE is its own songs. Counting the suggestions too left it at n + K, so once they were
     * removed (shuffle on, «Quitar todas») the timeline never covered the context again, the lap could never finish and
     * the heard tail replayed.
     */
    @Test
    fun `a smart mix's suggestions do not count in the list's coverage`() {
        val service = main("playback/MusicService.kt")
        assertTrue(
            service.contains(
                "contextCoverageSize = if (queue.contextId != null) initialStatus.items.count { it.metadata?.smartMixSuggestion != true } else 0",
            ),
        )
    }

    /**
     * Row 94(e): a suggestion that is in the list now (by «+», «Añadir a lista» or before a restore) stays on the timeline and is
     * the list's own, so the coverage counts it — from the list's ids, not from one button: taken out of the list again it
     * stops counting, and twice in the list is still once. Every other coverage writer stops the watch, so its base is never
     * stale.
     */
    @Test
    fun `suggestions in the list count in its coverage, whichever way they got there`() {
        val service = main("playback/MusicService.kt")
        assertFalse(service.contains("countSmartMixAddInCoverage"))
        assertTrue(
            service.contains(
                "initialStatus.items.count { it.metadata?.smartMixSuggestion != true } else 0\n" +
                    "                watchSmartMixCoverage(queue, initialStatus.items)\n",
            ),
        )
        val watch = service.substringAfter("private fun watchSmartMixCoverage(queue: Queue, items: List<MediaItem>) {")
            .substringBefore("\n    }\n")
        assertTrue(watch, watch.contains("val base = contextCoverageSize"))
        assertTrue(watch, watch.contains("database.playlistSongIdsFlow(playlistId)"))
        assertTrue(watch, watch.contains(".takeWhile { currentQueue === queue && contextCoverageId == contextId }"))
        assertTrue(watch, watch.contains("contextCoverageSize = SmartMixWeave.coverageWithAdded(base, suggestionIds, listIds)"))
        assertTrue(watch, watch.contains("items.mapNotNullTo(HashSet())"))
        assertFalse(watch, watch.contains("player.getMediaItemAt"))
        val direct = service.substringAfter("fun adoptDirectQueue(").substringBefore("currentQueue = ListQueue(")
        assertTrue(direct, direct.contains("smartMixCoverageJob?.cancel()"))
        assertTrue(service.contains("smartMixCoverageJob?.cancel()\n        contextCoverageSize += items.size"))
        assertTrue(service.contains("smartMixCoverageJob?.cancel()\n        contextCoverageSize = 0"))
        assertFalse(main("ui/newui/AuraSmartMix.kt").contains("Coverage"))
    }

    /**
     * While this device controls another one, playQueue forwards the queue without playsInOwnOrder or the suggestion marks and
     * before queueGeneration moves: no mix is built (ordinary shuffle), and one already building is dropped.
     */
    @Test
    fun `no smart mix while controlling another device`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        val onSmartMix = screen.substring(screen.indexOf("onSmartMix = smartMix@{"), screen.indexOf("val generationAtTap"))
        assertTrue(onSmartMix, onSmartMix.contains("if (iad1tya.echo.music.devicesync.RemotePlayback.active) {\n"))
        assertTrue(onSmartMix, onSmartMix.contains("fallback()\n"))
        assertTrue(onSmartMix, onSmartMix.contains("return@smartMix"))
        val onReady = screen.substringAfter("return@buildSmartMix\n").substringBefore("\n")
        assertTrue(onReady, onReady.trim() == "if (iad1tya.echo.music.devicesync.RemotePlayback.active) return@buildSmartMix")
    }

    /** With «Continuar» and 1-2 unheard songs K is 0: the toast must not say that no suggestion was found. */
    @Test
    fun `no slot for a suggestion is told apart from no suggestion found`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        val noSuggestion = screen.substringAfter("} else if (suggestions == 0) {").substringBefore("fallback()")
        assertTrue(noSuggestion, noSuggestion.contains("if (SmartMixWeave.suggestionCount(items.size) == 0) {"))
        assertTrue(noSuggestion, noSuggestion.contains("R.string.smart_mix_too_few"))
        assertTrue(noSuggestion, noSuggestion.contains("R.string.smart_mix_none"))
        // Then items are only the unheard own songs (weave adds nothing when K = 0), so K is read back from them.
        assertEquals(listOf("a", "b"), SmartMixWeave.weave(listOf("a", "b"), listOf("s")))
        assertEquals(0, SmartMixWeave.suggestionCount(2))
        listOf("values", "values-es", "values-es-rUS").forEach {
            val strings = File(root, "app/src/main/res/$it/strings.xml").readText()
            assertTrue("$it lacks smart_mix_too_few", strings.contains("<string name=\"smart_mix_too_few\">"))
        }
    }

    /** Owner 2026-12-06 (986): «a la hora de activarse que avise de qué hace, para que el usuario sepa que no es lo mismo». */
    @Test
    fun `a smart mix that starts says what it does, once, and the fallbacks keep their own message`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        val started = screen.substringAfter("SmartMix.queue(current.playlist.name, items, current.id),")
            .substringBefore("\n                                            }\n")
        assertTrue(started, started.contains("snackbarHostState.showSnackbar(notice, duration = SnackbarDuration.Long)"))
        assertEquals(1, Regex("""R\.string\.smart_mix_started""").findAll(screen).count())
        val noSuggestion = screen.substringAfter("} else if (suggestions == 0) {").substringBefore("} else {")
        assertFalse(noSuggestion, noSuggestion.contains("smart_mix_started"))
        listOf("values", "values-es", "values-es-rUS").forEach {
            val strings = File(root, "app/src/main/res/$it/strings.xml").readText()
            assertTrue("$it lacks smart_mix_started", strings.contains("<string name=\"smart_mix_started\">"))
        }
    }

    @Test
    fun `a slow build is bounded, shown, and never replaces a queue started meanwhile`() {
        val vm = main("viewmodels/LocalPlaylistViewModel.kt")
        assertTrue(vm.contains("withTimeoutOrNull(SMART_MIX_ONLINE_TIMEOUT_MS) {"))
        assertTrue(vm.contains("if (_smartMixBuilding.value) return"))
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(screen.contains("val generationAtTap = playerConnection.service.queueGeneration"))
        assertTrue(screen.contains("if (playerConnection.service.queueGeneration != generationAtTap) return@buildSmartMix"))
        assertTrue(screen.contains("busy = smartMixBuilding,"))
        // Row 897: a disabled «Aleatorio» drops the TV remote's focus when it comes back from the menu; it ignores taps instead.
        assertFalse(screen.contains("enabled = !smartMixBuilding"))
        assertEquals(1, Regex("""if \(!smartMixBuilding\)""").findAll(screen).count())
    }

    /**
     * Owner 2026-12-16 (replaces the separate circle of 2026-12-06): one «Aleatorio» button. On an own list a tap opens the
     * choice, «Aleatorio» or «Mezcla inteligente», each with a line saying what it does; the one chosen then asks its lap
     * question (continue or start from zero). Lists without the mix shuffle straight away.
     */
    @Test
    fun `one shuffle button opens the choice of both modes, each with its own lap question`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertFalse("the separate smart-mix circle is gone", screen.contains("icon = AuraIcons.SmartMix,"))
        assertFalse(screen.contains("label = stringResource(R.string.smart_mix),"))
        val button = screen.substringAfter("icon = AuraIcons.Shuffle,").substringBefore("busy = smartMixBuilding,")
        assertTrue(button, button.contains("if (onSmartMix != null) {\n                                ActionLog.tap(ActionId.LPL_SMART_MIX_MENU); smartMixMenu = true"))
        assertTrue(button, button.contains("ActionLog.tap(ActionId.LPL_SHUFFLE)\n                                onShuffleClick()"))
        val menu = screen.substringAfter("} else AuraGlassMenu(expanded = smartMixMenu, onDismissRequest = { smartMixMenu = false }) {")
            .substringBefore("AuraHeaderButton(\n                icon = AuraIcons.Play,")
        assertTrue(menu, menu.contains("Triple(R.string.shuffle, R.string.shuffle_plain_desc, pickShuffle),"))
        assertTrue(menu, menu.contains("Triple(R.string.smart_mix, R.string.smart_mix_desc, pickSmartMix),"))
        // Both choices go through their own lap prompt.
        assertTrue(screen.contains("val onShuffleClick = rememberShuffleMemoryPrompt("))
        assertTrue(screen.contains("val onSmartMixClick = rememberShuffleMemoryPrompt("))
        assertTrue(screen.contains("smartMixMenu = false\n                    onShuffleClick()"))
        assertTrue(screen.contains("smartMixMenu = false\n                    onSmartMixClick()"))
        assertTrue(main("ui/newui/AuraIcons.kt").contains("val SmartMix: ImageVector by lazy {"))
        // The BitChord layout of the same list follows the same rule.
        val release = main("ui/newui/AuraBitChordReleaseLocalList.kt")
        assertFalse(release.contains("icon = AuraIcons.SmartMix,"))
        assertTrue(release.contains("Triple(R.string.shuffle, R.string.shuffle_plain_desc) {"))
        assertTrue(release.contains("Triple(R.string.smart_mix, R.string.smart_mix_desc) {"))
    }

    @Test
    fun `every in-app shuffle switch takes the suggestions out first`() {
        listOf("ui/newui/AuraPlayer.kt", "ui/newui/AuraQueue.kt", "ui/newui/AuraPlayerMenu.kt", "ui/tv/TvNowPlaying.kt").forEach {
            assertTrue(
                "$it no longer removes the pending suggestions before shuffling",
                main(it).contains("SmartMix.removeSuggestions(playerConnection.player, smartMixSource?.songIds)"),
            )
        }
    }

    /** On TV the remote leaves the suggestion row before it goes away (row 897). */
    @Test
    fun `the TV keeps its focus`() {
        assertTrue(main("ui/tv/TvNowPlaying.kt").contains("onBeforeLeave = { tvRequestFocus(playerFocus) },"))
        val row = main("ui/newui/AuraSmartMix.kt")
        assertEquals(2, Regex("""onBeforeLeave\(\)""").findAll(row).count())
    }

    /**
     * Registry 1390 (owner 2026-12-16, «cuando toco el aleatorio no me salen esas dos opciones»): every list of the list page
     * offers the mix — a saved YouTube list or an Aura list too, not only the editable ones. Such a list takes no «+»: the
     * suggestion row, the queue's «+» and the player menu hide it, and the add itself refuses a list the user cannot edit.
     */
    @Test
    fun `every list of the page offers the smart mix, and only an editable one takes the suggestion's plus`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertFalse(screen.contains("onSmartMix = if (editable)"))
        assertTrue(screen.contains("onSmartMix = smartMix@{ heardIds, fallback ->"))
        // A followed YouTube list shuffles in `OL:`, but the mix plays in `PL:` (all the player knows): its lap is read there.
        for (file in listOf("ui/newui/AuraLocalPlaylistScreen.kt", "ui/newui/AuraBitChordReleaseLocalList.kt")) {
            val src = main(file)
            assertTrue(file, src.contains("val mixContextId = ShuffleContexts.playlist(playlist.id)"))
            assertTrue(file, src.contains("contextId = mixContextId,"))
            assertTrue(file, src.contains("shufflePlayed = playedForMix,"))
        }
        val source = main("ui/newui/AuraSmartMix.kt")
        assertTrue(source.contains("val canAdd = entity.isEditable || entity.id == iad1tya.echo.music.releaseradar.RadarPlaylist.PLAYLIST_ID"))
        assertTrue(source.contains("if (source.canAdd) TvPillButton(text = addLabel"))
        assertTrue(source.contains("if (source.canAdd) AuraChip(text = addLabel"))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("smartMixPending && source != null && source.canAdd && suggestion != null"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("if (mixSource.canAdd) {\n                    song += AuraPlayerMenuRow(AuraIcons.Plus, stringResource(R.string.smart_mix_add"))
        val add = main("playback/SmartMix.kt").substringAfter("private suspend fun addToSourcePlaylistLocked(")
        assertTrue(add.contains("if (!playlist.playlist.isEditable && playlist.id != iad1tya.echo.music.releaseradar.RadarPlaylist.PLAYLIST_ID) return@withContext false"))
    }

    /** A double tap on «+» must not add the song twice (to the list and to its YouTube copy). */
    @Test
    fun `adds to the source list run one at a time`() {
        val add = main("playback/SmartMix.kt").substringAfter("suspend fun addToSourcePlaylist(").substringBefore("private val addLock")
        assertTrue(add.contains("addLock.withLock {"))
    }

    /** A suggestion the user added with «+» is the list's own: «Quitar todas» and shuffle-on leave it, and the chip goes. */
    @Test
    fun `only pending suggestions are removed, and the chip counts only those`() {
        val mix = main("playback/SmartMix.kt").substringAfter("fun removeSuggestions(").substringBefore("\n    }\n")
        assertTrue(mix.contains("if (listSongIds == null) return 0"))
        assertTrue(mix.contains("isSuggestion(item) && item.mediaId !in listSongIds"))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("smartMixSource.isPending(queueWindows[it].mediaItem.metadata)"))
    }
}
