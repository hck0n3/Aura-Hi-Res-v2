package iad1tya.echo.music.playback

import android.view.KeyEvent

/**
 * Row 1950 (owner 2026-12-21, registro32: «me las cambia automáticamente… las deja pocos segundos»). In the car, the songs that
 * changed a few seconds after a «Transición DJ» were changed by a NEXT key the head unit sent through Android Auto
 * (`MEDIA_KEY KEYCODE_MEDIA_NEXT from=com.google.android.projection.gearhead`), not by the app's own timer, and the owner says he
 * did not press anything. Such a key cannot be told apart from a press, so it still changes the song, but it is no judgement on
 * the song it leaves: the learners read it like row 1902's «Anterior», as a change of list (no early skip; a song heard 30 s or
 * more still counts as heard, never as heard to its end). Android Auto's touch screen reaches the app as a session command,
 * not as a key, so a tap on its «Siguiente» still counts as a skip. Pure decisions; the runtime is in
 * [MediaLibrarySessionCallback.onMediaButtonEvent] and `MusicService.onMediaItemTransition`.
 */
internal object CarKeyChange {

    /** Android Auto's package: the keys its head unit sends arrive from it. */
    const val ANDROID_AUTO_PACKAGE = "com.google.android.projection.gearhead"

    /** From the key to the song change: the manual DJ change runs it after [ManualDjTransition.OUT_TOTAL_MS], with room to spare. */
    const val WINDOW_MS = 3_000L

    /** A key the head unit sent to change song forward. */
    fun isCarSkipKey(packageName: String?, keyCode: Int): Boolean =
        packageName == ANDROID_AUTO_PACKAGE &&
            (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || keyCode == KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD)

    /**
     * Owner's choice on row 1950: the car's NEXT key in the first [IGNORE_AFTER_DJ_MS] of a song an automatic «Transición DJ» brought
     * in is ignored (registro32: two of the unwanted changes came 36 s and 39 s after one; one at 70 s and one after a manual change stay outside). Android Auto's screen and the phone still skip.
     */
    const val IGNORE_AFTER_DJ_MS = 45_000L

    /** The automatic DJ transition at [djSwapAtMs] (0 = none yet) was less than [IGNORE_AFTER_DJ_MS] before [nowMs]. */
    fun ignoredAfterDjMix(djSwapAtMs: Long, nowMs: Long): Boolean =
        djSwapAtMs > 0L && nowMs >= djSwapAtMs && nowMs - djSwapAtMs < IGNORE_AFTER_DJ_MS

    /**
     * Row 2254 (registro of 2026-12-24: the key ignored 19 s and 36 s after one mix, then the owner skipped on the phone): a second key
     * in the window of the mix at [djSwapAtMs] is a press on purpose and changes the song. [ignoredAtMs]: the first one, ignored
     * (0 = none). Keys within [WINDOW_MS] of it are still the same one: some cars send it twice.
     */
    fun pressedAgain(ignoredAtMs: Long, djSwapAtMs: Long, nowMs: Long): Boolean =
        ignoredAtMs > 0L && ignoredAtMs >= djSwapAtMs && nowMs - ignoredAtMs > WINDOW_MS

    /** The song change at [nowMs] is the one the key marked at [markedAtMs] asked for (0 = no key). */
    fun changedByKey(markedAtMs: Long, nowMs: Long): Boolean =
        markedAtMs > 0L && nowMs >= markedAtMs && nowMs - markedAtMs <= WINDOW_MS
}
