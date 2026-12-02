package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.music.innertube.models.YTItem

/**
 * Owner 2026-12-02: «cuando yo exploré con ellos hacia adelante y hacia atrás, me devuelva donde estaba exactamente».
 *
 * A list that goes back to the top when its content changes (a new query, another filter, a new first result) does it from
 * an effect, and that effect runs again every time the screen is composed again — also when Atrás brings the user back to
 * the SAME content, right after the back-stack entry restored their position. The key the list was last reset for is kept in
 * the entry's saved state, so the first run after a return sees the same key and leaves the restored position alone; any
 * later change (and any key the list was not reset for yet) still goes to the top as before.
 */
@Composable
internal fun rememberAuraScrollResetGate(): AuraScrollResetGate {
    val handled = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(handled) { AuraScrollResetGate(handled) }
}

internal class AuraScrollResetGate(private val handled: MutableState<String?>) {
    private var firstRun = true

    /** Called by the effect that would reset the list for [key]: true when it should go to the top. */
    fun shouldReset(key: String): Boolean {
        val reset = auraScrollResetNeeded(firstRun, handled.value, key)
        firstRun = false
        handled.value = key
        return reset
    }
}

/** Pure rule of [AuraScrollResetGate]: only the first run after the screen came back, with the key it already showed, keeps the place. */
internal fun auraScrollResetNeeded(firstRunSinceComposed: Boolean, handledKey: String?, key: String): Boolean =
    !(firstRunSinceComposed && handledKey == key)

/** The result with [id] among the lists a search screen already holds (to bring back the one whose detail was open). */
internal fun auraYtResultById(id: String, lists: Sequence<List<YTItem>>): YTItem? =
    lists.firstNotNullOfOrNull { list -> list.firstOrNull { it.id == id } }
