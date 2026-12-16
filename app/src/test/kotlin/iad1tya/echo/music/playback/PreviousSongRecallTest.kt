package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 988 (owner 2026-12-06: «en cualquier lado de donde yo esté reproduciendo me permita volver a la canción
 * anterior», «Las dos cosas»): on the first song of a new queue «Anterior» goes back to the song that was playing before it;
 * past 3 s the first tap still restarts the song. The rule, and every «Anterior» going through the one door.
 */
class PreviousSongRecallTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun pick(
        restarts: Boolean = true,
        positionMs: Long = 1_000L,
        hasPrevious: Boolean = false,
        current: String? = "B",
        candidates: List<String> = listOf("A"),
    ) = PreviousSongRecall.pick(restarts, positionMs, 3_000L, hasPrevious, current, candidates)

    @Test
    fun `the song from before the queue only when the queue has nothing before`() {
        assertEquals(0, pick())
        assertNull("the queue's own previous song wins", pick(hasPrevious = true))
        assertNull("nothing remembered: as before", pick(candidates = emptyList()))
    }

    @Test
    fun `the 3 s rule stays for the player's previous, not for the previous-song gestures`() {
        assertNull("past 3 s the first tap restarts", pick(positionMs = 3_001L))
        assertEquals("the second tap, now under 3 s", 0, pick(positionMs = 3_000L))
        assertEquals("mini player, swipes, ambient: always the previous song", 0, pick(restarts = false, positionMs = 120_000L))
    }

    @Test
    fun `never the song that is already playing`() {
        assertNull(pick(current = "A"))
        assertEquals("history after a restart: the current song is skipped", 1, pick(current = "A", candidates = listOf("A", "C")))
        assertNull(pick(candidates = listOf("")))
    }

    @Test
    fun `every previous path goes through the one door`() {
        val connection = main("playback/PlayerConnection.kt")
        val previous = connection.substringAfter("fun seekToPrevious() {").substringBefore("override fun onPlaybackStateChanged")
        assertTrue(previous.contains("val songBeforeQueue = service.seekToSongBeforeQueue(restartsPastThreshold = true)"))
        assertTrue(previous.contains("if (!songBeforeQueue && (player.currentPosition > 3000 || !player.hasPreviousMediaItem())) {"))
        assertTrue(previous.contains("if (!songBeforeQueue) service.seekToPreviousSongManually() // row 1306"))
        assertTrue("remote and cast first, untouched", previous.indexOf("RemotePlayback.previous()) return") < previous.indexOf("seekToSongBeforeQueue"))
        assertTrue(previous.indexOf("castHandler.skipToPrevious()") < previous.indexOf("seekToSongBeforeQueue"))
        assertTrue(previous.contains("if (!service.seekToSongBeforeQueue(restartsPastThreshold = false)) service.seekToPreviousItemManually() // row 1306"))

        for (path in listOf("ui/newui/AuraShell.kt", "ui/player/Thumbnail.kt", "ui/screens/ambient/AmbientModeScreen.kt")) {
            val ui = main(path)
            assertFalse("$path moves the player directly", ui.contains("player.seekToPreviousMediaItem()"))
            assertTrue(path, ui.contains("RemotePlayback.previousOrLocal { playerConnection.seekToPreviousMediaItem() }"))
        }

        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (!seekToSongBeforeQueue(restartsPastThreshold = true))\n                    if (!routeWidgetTransport(ExternalTransportPolicy.Kind.PREVIOUS)) seekToPreviousSongManually() // row 1306"))
        val cb = main("playback/MediaLibrarySessionCallback.kt").substringAfter("override fun onPlayerCommandRequest(")
        val door = cb.indexOf("service.seekToSongBeforeQueue(restartsPastThreshold = playerCommand == androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS)")
        assertTrue("after the remote / guest routing", door > cb.indexOf("val route = ExternalTransportPolicy.route("))
        assertTrue(door < cb.indexOf("if (PHANTOM_PLAY_VETO_ENABLED &&"))
        assertTrue(main("MainActivity.kt").contains("\"prev\" -> if (!pc.service.seekToSongBeforeQueue(restartsPastThreshold = true)) pc.player.seekToPrevious()"))
        assertTrue(main("devicesync/DeviceSyncEngine.kt").contains("\"prev\" -> onMain { if (!service.seekToSongBeforeQueue(restartsPastThreshold = true)) service.seekToPreviousSongManually() } // Rows 988, 1306"))
    }

    @Test
    fun `the door stands down where it must and remembers at the new queue`() {
        val service = main("playback/MusicService.kt")
        val door = service.substringAfter("fun seekToSongBeforeQueue(restartsPastThreshold: Boolean): Boolean {").substringBefore("val currentMediaMetadata")
        // Remote mode covers the mirror too: onlyShowingMirror requires RemotePlayback.active.
        assertTrue(door.contains("if (iad1tya.echo.music.devicesync.RemotePlayback.active || inListenRoom ||"))
        assertTrue(door.contains("castConnectionHandler?.isCasting?.value == true || isCrossfading ||"))
        assertTrue(door.contains("initialLoadPendingGeneration == queueGeneration ||"))
        assertTrue("only while the queue's first song is current", door.contains("songBeforeQueueAnchorId == null || player.currentMediaItem?.mediaId != songBeforeQueueAnchorId"))
        assertTrue(door.contains("PreviousSongRecall.pick("))
        assertTrue("the inserted song is what plays, shuffle or not", door.contains("player.seekToDefaultPosition(0)"))
        val play = service.substringAfter("fun playQueue(").substringBefore("currentQueue = queue")
        assertTrue(play.contains("captureQueueForResumeOffer(queue, isRestore)\n        // Row 988"))
        assertTrue("not on a restore or another device's mirror", play.contains("if (!isRestore) rememberSongBeforeQueue() else songBeforeQueueAnchorId = null"))
        val history = service.substringAfter("private fun loadSongsBeforeFromHistory() {").substringBefore("fun seekToSongBeforeQueue(")
        assertTrue("off the Main thread", history.contains("withContext(Dispatchers.IO)"))
        assertTrue(history.contains("if (!songBeforeQueueSettled) songsBeforeFromHistory = items"))
    }

    @Test
    fun `the song from before is only offered while the new queue is still on its first song`() {
        val service = main("playback/MusicService.kt")
        // Review 1: a shuffle re-apply puts the current song first, so mid-queue there is nothing «before»; without the anchor an
        // hour-old song came back. The anchor is the song the queue landed on, and the first song change drops everything.
        val landing = service.substringAfter("fun playQueue(").substringBefore("// NO-REPEAT: seed the session-wide dedupe")
        assertTrue(landing.contains("if (isRestore && !prepareRestore) dropSongBeforeQueue() else songBeforeQueueAnchorId = player.currentMediaItem?.mediaId"))
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("if (onlyShowingMirror) {")
        assertTrue(transition.contains("if (songBeforeQueueAnchorId != null && mediaItem?.mediaId != songBeforeQueueAnchorId) dropSongBeforeQueue()"))
        val remember = service.substringAfter("private fun rememberSongBeforeQueue() {").substringBefore("private fun dropSongBeforeQueue()")
        assertTrue("a new queue is not anchored until it lands", remember.contains("songBeforeQueueAnchorId = null"))
        val drop = service.substringAfter("private fun dropSongBeforeQueue() {").substringBefore("/** Row 988: once per process")
        assertTrue("the history fallback goes too, and never comes back", drop.contains("songsBeforeFromHistory = emptyList()") && drop.contains("songBeforeQueueSettled = true"))
        // Review 3: the list/radio boundary follows the duplicate removals and the insert at 0.
        val door = service.substringAfter("fun seekToSongBeforeQueue(restartsPastThreshold: Boolean): Boolean {").substringBefore("val currentMediaMetadata")
        assertTrue(door.contains("if (it < originalQueueSize) originalQueueSize--"))
        assertTrue(door.contains("player.addMediaItem(0, item)\n        if (originalQueueSize > 0) originalQueueSize++"))
    }

    @Test
    fun `queues that skip playQueue also replace the song from before`() {
        // Review 2: Android Auto (adoptExternalQueue), «Escuchar juntos» and playNext on an empty player all go through adoptDirectQueue.
        val service = main("playback/MusicService.kt")
        val adopt = service.substringAfter("fun adoptDirectQueue(").substringBefore("currentQueue = ListQueue(")
        assertTrue(adopt.contains("rememberSongBeforeQueue()\n        songBeforeQueueAnchorId = items.getOrNull(startIndex)?.mediaId"))
        assertTrue(service.substringAfter("fun adoptExternalQueue(").contains("adoptDirectQueue(items = items, title = null, contextId = contextId, startIndex = startIndex)"))
        assertTrue(service.substringAfter("fun playNext(items: List<MediaItem>) {").contains("adoptDirectQueue(items = items, title = null)"))
        assertTrue(main("listentogether/ListenTogetherPlaybackBridge.kt").contains("service.adoptDirectQueue(items = items, title = \"Listen Together\", startIndex = startIndex)"))
    }
}
