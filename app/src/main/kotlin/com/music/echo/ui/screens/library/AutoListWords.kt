package iad1tya.echo.music.ui.screens.library

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.localmedia.AutoDone
import iad1tya.echo.music.localmedia.AutoKind
import iad1tya.echo.music.localmedia.AutoRule
import iad1tya.echo.music.localmedia.foldName
import iad1tya.echo.music.localmedia.kind
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.auraFloatingTextFieldColors
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusableItem
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.OwnAutoListsViewModel

/** One word of the sentence to choose: [rule] is what was chosen, or nothing for «cualquiera». */
internal data class AutoSlot(val kind: AutoKind, val rule: AutoRule?)

/** The rules as words, with the ones every sentence starts with ([kinds]: a library without genres doesn't ask for one). */
internal fun autoSlotsOf(rules: List<AutoRule>, kinds: List<AutoKind> = AutoKind.entries): List<AutoSlot> =
    inOrder(
        rules.map { AutoSlot(it.kind, it) } +
            kinds.filter { kind -> kind.start && rules.none { it.kind == kind } }.map { AutoSlot(it, null) },
    )

/** Those of a kind together, however they were added. */
internal fun inOrder(slots: List<AutoSlot>): List<AutoSlot> = slots.sortedBy { it.kind }

internal fun autoRulesOf(slots: List<AutoSlot>): List<AutoRule> = slots.mapNotNull { it.rule }.distinct()

internal fun autoRuleName(rule: AutoRule, r: Resources): String = when (rule) {
    is AutoRule.Genre -> rule.name.ifEmpty { rule.id }
    is AutoRule.Artist -> rule.name.ifEmpty { rule.id }
    is AutoRule.Sound -> when (rule.sound) {
        "hires" -> "Hi-Res"
        "lossless" -> r.getString(R.string.own_auto_lossless)
        else -> rule.sound
    }
    is AutoRule.Years -> when {
        rule.from == rule.to -> rule.from.toString()
        rule.from % 10 != 0 || rule.to != rule.from + 9 -> "${rule.from} – ${rule.to}"
        else -> r.getString(R.string.own_auto_decade, if (rule.from < 2000) (rule.from % 100).toString() else rule.from.toString())
    }
    is AutoRule.Added -> when (rule.days) {
        7 -> r.getString(R.string.own_auto_days_7)
        30 -> r.getString(R.string.own_auto_days_30)
        90 -> r.getString(R.string.own_auto_days_90)
        365 -> r.getString(R.string.own_auto_days_365)
        else -> "${rule.days} d"
    }
    is AutoRule.Done -> r.getString(
        when (rule.what) {
            AutoDone.LIKED -> R.string.own_auto_liked
            AutoDone.OFTEN -> R.string.own_auto_often
            AutoDone.NEVER -> R.string.own_auto_never
            AutoDone.LATELY -> R.string.own_auto_lately
            AutoDone.FORGOTTEN -> R.string.own_auto_forgotten
        },
    )
}

@get:StringRes
internal val AutoKind.any: Int
    get() = when (this) {
        AutoKind.GENRE -> R.string.own_auto_any_genre
        AutoKind.ARTIST -> R.string.own_auto_any_artist
        AutoKind.SOUND -> R.string.own_auto_any_sound
        AutoKind.DONE -> R.string.own_auto_any_done
        AutoKind.YEARS -> R.string.own_auto_any_years
        AutoKind.ADDED -> R.string.own_auto_any_added
    }

@get:StringRes
internal val AutoKind.label: Int
    get() = when (this) {
        AutoKind.GENRE -> R.string.own_auto_genre
        AutoKind.ARTIST -> R.string.own_auto_artist
        AutoKind.SOUND -> R.string.own_auto_sound
        AutoKind.DONE -> R.string.own_auto_done
        AutoKind.YEARS -> R.string.own_auto_years
        AutoKind.ADDED -> R.string.own_auto_added
    }

/** What joins word [at] to the one before it. */
internal fun autoJoint(slots: List<AutoSlot>, at: Int, r: Resources): String {
    val kind = slots[at].kind
    val again = at > 0 && slots[at - 1].kind == kind
    return r.getString(
        when {
            again && kind == AutoKind.DONE -> R.string.own_auto_and
            again -> R.string.own_auto_or
            kind == AutoKind.GENRE -> R.string.own_auto_in_genre
            kind == AutoKind.ARTIST -> R.string.own_auto_in_artist
            kind == AutoKind.SOUND -> R.string.own_auto_in_sound
            kind == AutoKind.DONE -> R.string.own_auto_in_done
            kind == AutoKind.YEARS -> R.string.own_auto_in_years
            else -> R.string.own_auto_in_added
        },
    )
}

/** The name a list has until it is given one: "Salsa en FLAC". */
internal fun autoListName(slots: List<AutoSlot>, r: Resources): String {
    val chosen = slots.filter { it.rule != null }
    return chosen.mapIndexed { i, slot ->
        val word = autoRuleName(slot.rule!!, r)
        when {
            i > 0 -> "${autoJoint(chosen, i, r)} $word"
            // "Salsa…", but "Canciones que me gustan".
            slot.kind == AutoKind.DONE || slot.kind == AutoKind.ADDED -> "${r.getString(R.string.own_auto_songs)} ${autoJoint(chosen, i, r)} $word"
            else -> word
        }
    }.joinToString(" ").replaceFirstChar { it.titlecase() }
}

/** What there is to choose for a word of [kind] in this library. */
private fun choicesOf(kind: AutoKind, music: OwnAutoListsViewModel.Music): List<AutoRule> = when (kind) {
    AutoKind.GENRE -> music.genres.map { AutoRule.Genre(it.id, it.name) }
    AutoKind.ARTIST -> music.artists.map { AutoRule.Artist(it.id, it.name) }
    AutoKind.SOUND -> listOf("hires", "lossless").map(AutoRule::Sound) + music.formats.map(AutoRule::Sound)
    AutoKind.DONE -> AutoDone.entries.map(AutoRule::Done)
    AutoKind.YEARS -> music.decades.map { AutoRule.Years(it, it + 9) }
    AutoKind.ADDED -> listOf(7, 30, 90, 365).map(AutoRule::Added)
}

/** The words a kind can take here; one with none is not offered. */
internal fun autoKindsOf(music: OwnAutoListsViewModel.Music): List<AutoKind> = AutoKind.entries.filter { choicesOf(it, music).isNotEmpty() }

/** The window a word opens. [onPick] null = «cualquiera»; [onRemove] when the word was added by hand. */
@Composable
internal fun AutoWordDialog(
    slot: AutoSlot,
    music: OwnAutoListsViewModel.Music,
    onPick: (AutoRule?) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val r = LocalResources.current
    val all = remember(slot.kind, music) { choicesOf(slot.kind, music).map { it to autoRuleName(it, r) } }
    var find by remember { mutableStateOf("") }
    val shown = remember(all, find) { foldName(find).let { f -> if (f.isEmpty()) all else all.filter { foldName(it.second).contains(f) } } }
    ListDialog(onDismiss = onDismiss) {
        // On the TV the list is walked with the remote; typing there takes longer than walking.
        if (all.size > SearchFrom) {
            item(key = "find") {
                if (!rememberIsTvOrCar()) {
                    OutlinedTextField(
                        value = find,
                        onValueChange = { find = it },
                        placeholder = { Text(stringResource(R.string.own_auto_find)) },
                        singleLine = true,
                        colors = if (rememberAuraPanelSkin().darkGround) auraFloatingTextFieldColors() else OutlinedTextFieldDefaults.colors(),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (find.isBlank()) {
            item(key = "any") {
                Choice(stringResource(slot.kind.any), slot.rule == null) { onPick(null) }
            }
        }
        items(shown) { (rule, name) ->
            // A name can have changed since it was picked.
            val picked = rule == slot.rule || (rule is AutoRule.Genre && rule.id == (slot.rule as? AutoRule.Genre)?.id) ||
                (rule is AutoRule.Artist && rule.id == (slot.rule as? AutoRule.Artist)?.id)
            Choice(name, picked) { onPick(rule) }
        }
        if (onRemove != null) {
            item(key = "remove") {
                Choice(stringResource(R.string.own_auto_remove), false, R.drawable.delete) { onRemove() }
            }
        }
    }
}

/** Which kind of rule to add. */
@Composable
internal fun AutoKindDialog(kinds: List<AutoKind>, onPick: (AutoKind) -> Unit, onDismiss: () -> Unit) {
    ListDialog(onDismiss = onDismiss) {
        items(kinds) { kind -> Choice(stringResource(kind.label), false) { onPick(kind) } }
    }
}

private const val SearchFrom = 12

@Composable
private fun Choice(name: String, picked: Boolean, icon: Int = R.drawable.done, onClick: () -> Unit) {
    val action = icon != R.drawable.done
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusableItem(rememberIsTvOrCar())
            .clickable { ActionLog.tap(ActionId.OWN_AUTO_PICK); onClick() }
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Text(
            text = name,
            style = AuraType.MenuLabel,
            color = if (picked) AuraPalette.Teal else androidx.compose.material3.LocalContentColor.current,
            modifier = Modifier.weight(1f),
        )
        if (picked || action) {
            Icon(painterResource(icon), contentDescription = null, tint = if (picked) AuraPalette.Teal else androidx.compose.material3.LocalContentColor.current, modifier = Modifier.size(20.dp))
        }
    }
}
