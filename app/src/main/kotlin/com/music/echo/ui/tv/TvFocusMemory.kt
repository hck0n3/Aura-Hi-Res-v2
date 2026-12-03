package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay

/**
 * Back returns to the card you left (the remote's place, not only the scroll): each TV screen remembers the key of its last
 * focused card across navigation ([rememberSaveable]) and, when it comes back, gives the focus to that card — or, the first
 * time, to the screen's [fallback]. Bounded retries, only at entry; nothing runs afterwards.
 */
@Stable
internal class TvFocusMemory(initialKey: String?) {
    /** Plain field, never snapshot state: a focus move must not recompose every card that compares its key. */
    var key: String? = initialKey
    val requester = FocusRequester()
    val fallback = FocusRequester()
}

/** What a card with [cardKey] carries: the requester only on the remembered card. */
internal fun Modifier.tvRemembered(memory: TvFocusMemory?, cardKey: String): Modifier =
    if (memory != null && cardKey == memory.key) this.focusRequester(memory.requester) else this

@Composable
internal fun rememberTvFocusMemory(): TvFocusMemory =
    rememberSaveable(
        saver = Saver<TvFocusMemory, String>(
            save = { it.key.orEmpty() },
            restore = { saved -> TvFocusMemory(saved.ifEmpty { null }) },
        ),
    ) { TvFocusMemory(null) }

/** Number of tries (50 ms apart) for each of the two targets: the content may land a moment after the screen. */
internal const val TV_FOCUS_RESTORE_ATTEMPTS = 20

/** Lands the remote on the remembered card, or on the fallback. Call once per screen; [ready] = the content is there. */
@Composable
internal fun TvFocusMemory.RestoreFocus(ready: Boolean) {
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        if (key != null) {
            repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
                if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(50)
            }
        }
        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
            if (runCatching { fallback.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(50)
        }
    }
}
