package iad1tya.echo.music.ui.component

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope

/**
 * Row 1196 (review 2026-12-13): a lyrics view that only PEEKS IN — the lyrics card under the new design's phone player, which
 * comes and goes as the page scrolls — is not the deliberate lyrics view, so [Lyrics] treats it differently:
 *  · it never keeps the screen on (FLAG_KEEP_SCREEN_ON stays the deliberate lyrics view's), nor clears that flag when it leaves;
 *  · leaving does not cancel an automatic translation it started: the translation runs in [translationScope], which outlives
 *    the card, and lands in the database like any other, so the card shows it the next time it comes in;
 *  · coming back while that translation is still running does not start it again
 *    (`LyricsTranslationHelper.isTranslating`, for every view);
 *  · a translation it leaves running stops when the song changes (`LyricsTranslationHelper.cancelForOtherSong`, AuraPlayer.kt).
 */
@Stable
class LyricsPeek(val translationScope: CoroutineScope)

/** null everywhere but in a peeking lyrics view. */
val LocalLyricsPeek = staticCompositionLocalOf<LyricsPeek?> { null }
