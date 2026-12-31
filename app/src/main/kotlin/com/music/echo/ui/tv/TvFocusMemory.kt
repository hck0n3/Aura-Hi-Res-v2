package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.navigation.NavController
import iad1tya.echo.music.ui.newui.AuraScrollToTopOnReselect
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

    /** The page's songs, videos or cards ([tvDownTo]). */
    val music = TvMusicTarget()

    /** The page's big play ([tvBesideMusic]). */
    val play = TvMusicTarget()

    /** The screen's first row ([tvTop]): where pressing the screen's tab again lands the remote ([ScrollToTopOnReselect]). */
    val top = FocusRequester()

    /** Whether the remote is inside [top]. Plain field, like [key]. */
    var topHasFocus: Boolean = false
}

/** What a card with [cardKey] carries: the requester only on the remembered card. */
internal fun Modifier.tvRemembered(memory: TvFocusMemory?, cardKey: String): Modifier =
    if (memory != null && cardKey == memory.key) this.focusRequester(memory.requester) else this

/** A control that is not a [TvCard] and Back must return to: remembered as [cardKey] while the remote is on it. */
internal fun Modifier.tvRemembers(memory: TvFocusMemory, cardKey: String): Modifier =
    this.tvRemembered(memory, cardKey).onFocusChanged { if (it.hasFocus) memory.key = cardKey }

/** Marks the screen's first row as [TvFocusMemory.top] (only when [isTop]: one row per screen). */
internal fun Modifier.tvTop(memory: TvFocusMemory, isTop: Boolean = true): Modifier =
    if (isTop) this.focusRequester(memory.top).onFocusChanged { memory.topHasFocus = it.hasFocus } else this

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

/**
 * One focus request that says whether it worked. `requestFocus` answers false (or, with no node attached, throws on some
 * versions) when the target is not there yet — the repo helper's pattern (`ui/utils/TvFocusExtras.kt`).
 */
internal fun tvRequestFocus(requester: FocusRequester): Boolean =
    runCatching { requester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)

/** The remote on [requester] as soon as it is laid out. Bounded tries. */
internal suspend fun tvLandOn(requester: FocusRequester) {
    repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
        if (tvRequestFocus(requester)) return
        delay(50)
    }
}

/**
 * Lands the remote on the remembered card, or on the fallback when that card is gone (or never was). Call once per screen;
 * [ready] = the content is there.
 */
@Composable
internal fun TvFocusMemory.RestoreFocus(ready: Boolean) {
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        if (key != null) {
            repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
                if (tvRequestFocus(requester)) return@LaunchedEffect
                delay(50)
            }
        }
        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
            if (tvRequestFocus(fallback)) return@LaunchedEffect
            delay(50)
        }
    }
}

/**
 * The tab of this screen pressed again (`MainActivity` sets `scrollToTop`, as for the phone screens — read here through the
 * phone's own [AuraScrollToTopOnReselect]): [scrollToTop], then the remote goes to the screen's first row ([tvTop]). The first
 * request can be turned by the list's own `focusRestorer` to the card it remembers; the next ones move inside the list, so
 * the loop stops once the first row holds the focus. Bounded, only on that press.
 */
@Composable
internal fun TvFocusMemory.ScrollToTopOnReselect(navController: NavController, scrollToTop: suspend () -> Unit) {
    AuraScrollToTopOnReselect(navController) {
        scrollToTop()
        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
            if (topHasFocus) return@AuraScrollToTopOnReselect
            tvRequestFocus(top)
            delay(50)
        }
    }
}
