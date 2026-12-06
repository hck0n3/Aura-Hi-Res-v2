package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWNE6 (owner 2026-12-06): «Las canciones sugeridas: su resultado es según la lista, pero cuando entro hay canciones que nada
 * que ver; hasta que actualizo la lista salen las que sí deberían salir». The first open of an own playlist painted the cache-only
 * batch at once — padded with recently played and newest-library songs — and a pool of misfits (kept because nothing fit, row 586)
 * counted as «filled», so the online top-up that a refresh does was skipped. Now only fitting picks count, the first open keeps
 * its shimmer while the top-up runs (at most [FIRST_SUGGESTIONS_WAIT_MS]), and «Ahorro de datos» keeps the previous behaviour.
 */
class SuggestionsFirstLoadGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `misfits kept because nothing fits no longer skip the online top-up, except under data saver`() {
        // The reported case: 12 related picks, none fits the list.
        assertTrue(SuggestionsFirstLoad.needsTopUp(wasRefresh = true, dataSaver = false, freshHead = 5, related = 12, fitting = 0))
        assertFalse(SuggestionsFirstLoad.needsTopUp(wasRefresh = true, dataSaver = false, freshHead = 5, related = 12, fitting = 12))
        assertFalse("data saver: as before", SuggestionsFirstLoad.needsTopUp(true, dataSaver = true, freshHead = 5, related = 12, fitting = 0))
        assertTrue("data saver: a thin pool still tops up as before", SuggestionsFirstLoad.needsTopUp(true, true, 5, related = 9, fitting = 9))
        assertTrue("a head that is not 5 fresh picks", SuggestionsFirstLoad.needsTopUp(true, false, freshHead = 4, related = 20, fitting = 20))
        assertFalse("a '+' add recompute never tops up", SuggestionsFirstLoad.needsTopUp(false, false, 0, 0, 0))
    }

    @Test
    fun `only the first open waits for the top-up, a refresh still swaps at once, data saver paints at once`() {
        assertTrue(SuggestionsFirstLoad.holdFirstLoad(needsTopUp = true, nonce = 0, dataSaver = false))
        assertFalse("refresh tap", SuggestionsFirstLoad.holdFirstLoad(needsTopUp = true, nonce = 1, dataSaver = false))
        assertFalse("data saver", SuggestionsFirstLoad.holdFirstLoad(needsTopUp = true, nonce = 0, dataSaver = true))
        assertFalse("nothing to wait for", SuggestionsFirstLoad.holdFirstLoad(needsTopUp = false, nonce = 0, dataSaver = false))
    }

    @Test
    fun `the suggestions flow wires the decisions, bounds the wait and keeps the per-tap fetch budget`() {
        val vm = main("viewmodels/LocalPlaylistViewModel.kt")
        val flow = vm.substringAfter("val sheetSuggestedSongs: StateFlow<List<Song>> =").substringBefore("val featuredArtists:")
        assertTrue(flow.contains("context.dataStore.data.first()[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false"))
        assertTrue(flow.contains("fitting = lastComputeFittingCount,"))
        assertTrue(flow.contains("val holdForTopUp = SuggestionsFirstLoad.holdFirstLoad(needsTopUp, nonce, dataSaver)"))
        // The instant batch is painted only when not held, and before the top-up.
        val notHeld = flow.indexOf("if (!holdForTopUp) {")
        assertTrue(notHeld in 0 until flow.indexOf("emit(instant)"))
        assertTrue(notHeld < flow.indexOf("if (needsTopUp) {"))
        // A held first open falls back to the instant batch only when the top-up is slow, then always paints the top-up.
        assertTrue(flow.contains("if (holdForTopUp && withTimeoutOrNull(FIRST_SUGGESTIONS_WAIT_MS) { topped.await() } == null) {"))
        assertTrue(flow.contains("emit(topped.await())"))
        assertTrue(flow.contains("forceNetwork = true,"))
        assertTrue(vm.contains("private const val FIRST_SUGGESTIONS_WAIT_MS = SMART_MIX_ONLINE_TIMEOUT_MS"))
        // Only picks that fit count; the fit profile never reads a not-yet-loaded screen list.
        assertTrue(vm.contains("lastComputeFittingCount = if (profileActive && fittingOnly.isEmpty()) 0 else chosen.size"))
        assertTrue(vm.contains("playlistSongs.value.ifEmpty { database.playlistSongs(playlistId).first() }"))
        // Battery rule 7: still at most 3 related fetches per compute.
        assertTrue(vm.contains("var networkBudget = if (allowNetwork) 3 else 0"))
    }
}
