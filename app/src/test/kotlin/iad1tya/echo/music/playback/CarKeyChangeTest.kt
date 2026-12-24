package iad1tya.echo.music.playback

import android.view.KeyEvent
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1950 (owner 2026-12-21, registro32: «me las cambia automáticamente… las deja pocos segundos»). The songs that changed a
 * few seconds after a «Transición DJ» in the car were changed by Android Auto's NEXT key, and were learned as the owner's early skips.
 * A song change asked by that key is read as a change of list by every learner; a swipe on the cover now leaves its line in the log.
 */
class CarKeyChangeTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `only Android Auto's forward keys are the car's`() {
        assertTrue(CarKeyChange.isCarSkipKey("com.google.android.projection.gearhead", KeyEvent.KEYCODE_MEDIA_NEXT))
        assertTrue(CarKeyChange.isCarSkipKey("com.google.android.projection.gearhead", KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD))
        assertFalse(CarKeyChange.isCarSkipKey("com.google.android.projection.gearhead", KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertFalse(CarKeyChange.isCarSkipKey("com.google.android.projection.gearhead", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        // Earbuds and other Bluetooth controls: a press there is the user's.
        assertFalse(CarKeyChange.isCarSkipKey("com.android.bluetooth", KeyEvent.KEYCODE_MEDIA_NEXT))
        assertFalse(CarKeyChange.isCarSkipKey("iad1tya.aura.music", KeyEvent.KEYCODE_MEDIA_NEXT))
        assertFalse(CarKeyChange.isCarSkipKey(null, KeyEvent.KEYCODE_MEDIA_NEXT))
    }

    @Test
    fun `the key covers only the change it asked for`() {
        assertFalse("no key", CarKeyChange.changedByKey(0L, 10_000L))
        assertTrue("at once", CarKeyChange.changedByKey(10_000L, 10_010L))
        assertTrue("after the manual DJ fade-out", CarKeyChange.changedByKey(10_000L, 10_000L + ManualDjTransition.OUT_TOTAL_MS + 200L))
        assertTrue(CarKeyChange.WINDOW_MS > ManualDjTransition.OUT_TOTAL_MS)
        assertTrue(CarKeyChange.changedByKey(10_000L, 10_000L + CarKeyChange.WINDOW_MS))
        assertFalse("a later change", CarKeyChange.changedByKey(10_000L, 10_001L + CarKeyChange.WINDOW_MS))
        assertFalse("a clock from before the key", CarKeyChange.changedByKey(10_000L, 9_000L))
    }

    @Test
    fun `the key is marked, read once at the song change and teaches no skip`() {
        val callback = main("playback/MediaLibrarySessionCallback.kt")
            .substringAfter("override fun onMediaButtonEvent(").substringBefore("return false")
        assertTrue(callback.contains("CarKeyChange.isCarSkipKey(controllerInfo.packageName, key.keyCode)"))
        // Fresh review: two keys in a row are two song changes (the car's «skips twice»), each read once.
        assertTrue(callback.contains("service.carKeysPending = if (CarKeyChange.changedByKey(service.carKeyNextAtMs, now)) service.carKeysPending + 1 else 1"))
        assertTrue(callback.contains("service.carKeyNextAtMs = now"))
        val refused = main("playback/MediaLibrarySessionCallback.kt").substringAfter("if (sent) {").substringBefore("return SessionResult")
        assertTrue("a refused key changes nothing here", refused.contains("service.carKeysPending = 0"))

        val service = main("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("WaveSeekRuntime.onMediaItemTransition(")
        assertTrue(transition.contains("carKeysPending > 0 &&\n            CarKeyChange.changedByKey(carKeyNextAtMs, android.os.SystemClock.elapsedRealtime())"))
        assertTrue(transition.contains("if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && trackChanged) carKeysPending = (carKeysPending - 1).coerceAtLeast(0)"))
        assertTrue(transition.contains("} else if (carKeyChange) {\n            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED\n"))
        assertTrue(transition.indexOf("val carKeyChange") < transition.indexOf("val learnReason"))
        assertTrue(transition.indexOf("val learnReason") < transition.indexOf("exactStyleOnTransition("))

        // The long-term quick-skip log (row 720) reads the seek, which media3 reports before the song change consumes the mark.
        val quick = service.substringAfter("private fun recordQuickSkip(").substringBefore("historyPaused =")
        assertTrue(quick.contains("(carKeysPending > 0 && CarKeyChange.changedByKey(carKeyNextAtMs, android.os.SystemClock.elapsedRealtime()))"))
    }

    @Test
    fun `a swipe on the cover leaves its line in the log`() {
        val thumb = main("ui/player/Thumbnail.kt")
        assertTrue(Regex("""ActionId\.PLR_COVER_SWIPE_NEXT\) // row 1950\s+playerConnection\.seekToNextOrStartRadio\(\)""").findAll(thumb).count() == 2)
        assertTrue(Regex("""ActionId\.PLR_COVER_SWIPE_PREV\) // row 1950\s+iad1tya\.echo\.music\.devicesync\.RemotePlayback\.previousOrLocal""").findAll(thumb).count() == 2)
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("onSwipeLeft = { if (!isListenTogetherGuest) { ActionLog.tap(ActionId.PLR_SWIPE_NEXT); playerConnection.seekToNext() } },"))
        assertTrue(player.contains("onSwipeRight = { if (!isListenTogetherGuest) { ActionLog.tap(ActionId.PLR_SWIPE_PREV); playerConnection.seekToPrevious() } },"))
        val lyrics = main("ui/newui/AuraLyricsScreen.kt")
        assertTrue(lyrics.contains("onNext = { ActionLog.tap(ActionId.PLR_SWIPE_NEXT); if (canSkipNext) playerConnection.seekToNext() },"))
    }

    @Test
    fun `the car's NEXT key is ignored for 45 s after an automatic DJ transition`() {
        assertFalse("no transition yet", CarKeyChange.ignoredAfterDjMix(0L, 10_000L))
        assertTrue(CarKeyChange.ignoredAfterDjMix(10_000L, 10_000L + 36_000L)) // registro32: 36 s and 39 s after the mix
        assertTrue(CarKeyChange.ignoredAfterDjMix(10_000L, 10_000L + 39_000L))
        assertFalse(CarKeyChange.ignoredAfterDjMix(10_000L, 10_000L + CarKeyChange.IGNORE_AFTER_DJ_MS))
        assertFalse("a clock from before the mix", CarKeyChange.ignoredAfterDjMix(10_000L, 9_000L))

        val callback = main("playback/MediaLibrarySessionCallback.kt").substringAfter("override fun onMediaButtonEvent(")
        val ignore = callback.substringBefore("return true")
        assertTrue(ignore.contains("CarKeyChange.isCarSkipKey(controllerInfo.packageName, key.keyCode) &&"))
        assertTrue("only on the song the mix brought in", ignore.contains("service.player.currentMediaItem?.mediaId == service.lastAutoDjMixId"))
        assertTrue(ignore.contains("CarKeyChange.ignoredAfterDjMix(service.lastAutoDjMixAtMs, android.os.SystemClock.elapsedRealtime())"))
        assertTrue("before the key is marked", callback.indexOf("return true") < callback.indexOf("service.carKeysPending ="))
        val transition = main("playback/MusicService.kt").substringAfter("override fun onMediaItemTransition(")
            .substringBefore("WaveSeekRuntime.onMediaItemTransition(")
        assertTrue("leaving the mixed song ends its window", transition.contains("if (trackChanged && mediaItem?.mediaId != lastAutoDjMixId) lastAutoDjMixId = null"))
        val swap = main("playback/CrossfadeEngine.kt").substringAfter("internal fun MusicService.beginCrossfadeSwap(")
            .substringBefore("applyAutoAdvanceSideEffects()")
        assertTrue(swap.contains("if (crossfadeDjHint && !fidelityModeHint) {\n        lastAutoDjMixAtMs = android.os.SystemClock.elapsedRealtime()\n        lastAutoDjMixId = player.currentMediaItem?.mediaId"))
    }

    @Test
    fun `a second press in those 45 s changes the song (row 2254)`() {
        val mix = 100_000L
        assertFalse("none ignored yet", CarKeyChange.pressedAgain(0L, mix, mix + 19_000L))
        assertFalse("the car repeats the same key", CarKeyChange.pressedAgain(mix + 19_000L, mix, mix + 19_300L))
        assertTrue("registro 24: 19 s and 36 s after the mix", CarKeyChange.pressedAgain(mix + 19_000L, mix, mix + 36_000L))
        assertFalse("one ignored after an earlier mix", CarKeyChange.pressedAgain(mix - 60_000L, mix, mix + 19_000L))

        val ignore = main("playback/MediaLibrarySessionCallback.kt").substringAfter("override fun onMediaButtonEvent(").substringBefore("return true")
        assertTrue(
            "a key held down is one press",
            ignore.contains("!(key.repeatCount == 0 && CarKeyChange.pressedAgain(service.carKeyIgnoredAtMs, service.lastAutoDjMixAtMs, android.os.SystemClock.elapsedRealtime()))"),
        )
        assertTrue("only the first is kept", ignore.contains("if (service.carKeyIgnoredAtMs < service.lastAutoDjMixAtMs) service.carKeyIgnoredAtMs ="))
    }
}
