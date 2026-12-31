package iad1tya.echo.music.ui.screens.settings

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.backup.BackupChoice
import iad1tya.echo.music.backup.BackupPart
import iad1tya.echo.music.backup.PartialBackup
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.tv.TvMenuRowShape
import iad1tya.echo.music.ui.tv.rememberTvMenuRowFocus
import iad1tya.echo.music.ui.tv.tvMenuRowInk
import iad1tya.echo.music.ui.tv.tvMenuRowPlate
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import java.text.NumberFormat

/** Row 2373: the name and the hint of each part, the same as in Aura for PC. */
private val BackupPart.title: String
    get() = when (this) {
        BackupPart.PLAYLISTS -> "Playlists"
        BackupPart.LIKES -> "Me gusta"
        BackupPart.HISTORY -> "Historial de escucha"
        BackupPart.SHUFFLE -> "Historial del aleatorio"
        BackupPart.FOLLOWING -> "Artistas y álbumes que sigues"
        BackupPart.TASTE -> "Tus gustos"
        BackupPart.LYRICS -> "Letras que elegiste"
        BackupPart.SETTINGS -> "Ecualizador y apariencia"
    }

private val BackupPart.hint: String?
    get() = when (this) {
        BackupPart.SHUFFLE -> "Las canciones que ya sonaron, para no repetirlas en el otro equipo"
        BackupPart.TASTE -> "Lo que Aura aprendió de ti y lo que pediste no ver más"
        BackupPart.SETTINGS -> "Con el tamaño de la pantalla y tus fijados. Solo vuelve en Aura de Android y de TV"
        else -> null
    }

/**
 * Row 2373: what goes in a local copy, all of it to begin with, so the whole copy is one press away. [onSave] gets null for it.
 * [amounts] is how much there is of each part, for the ones that count something.
 */
@Composable
internal fun BackupChoiceDialog(
    playlists: List<Playlist>,
    amounts: Map<BackupPart, Int>,
    onDismiss: () -> Unit,
    onSave: (BackupChoice?) -> Unit,
) {
    val lists = remember(playlists) { playlists.filter { it.playlist.id !in PartialBackup.AUTOMATIC } }
    var parts by remember { mutableStateOf(BackupPart.entries.toSet()) }
    var leftOut by remember { mutableStateOf(emptySet<String>()) }
    var expanded by remember { mutableStateOf(false) }
    val picked = lists.map { it.playlist.id }.filter { it !in leftOut }
    val some = BackupPart.PLAYLISTS in parts && picked.size < lists.size
    val whole = parts.size == BackupPart.entries.size && !some
    val number = remember { NumberFormat.getIntegerInstance() }

    AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Qué quieres guardar?") },
        text = {
            Column {
                Text(
                    "Tus inicios de sesión y la licencia nunca se guardan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    for (part in BackupPart.entries) {
                        item(key = part.id) {
                            val on = part in parts
                            val isLists = part == BackupPart.PLAYLISTS
                            PartRow(
                                state = when {
                                    isLists && some -> ToggleableState.Indeterminate
                                    on -> ToggleableState.On
                                    else -> ToggleableState.Off
                                },
                                title = part.title,
                                hint = part.hint,
                                amount = when {
                                    !isLists -> amounts[part]?.let(number::format)
                                    on && !some -> number.format(lists.size)
                                    else -> "${number.format(if (on) picked.size else 0)} de ${number.format(lists.size)}"
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.BACKUP_PART_ITEM)
                                    val turnOn = !on || (isLists && some)
                                    parts = if (turnOn) parts + part else parts - part
                                    if (isLists) leftOut = if (turnOn) emptySet() else lists.mapTo(HashSet()) { it.playlist.id }
                                },
                                onExpand = if (isLists && lists.isNotEmpty()) {
                                    { ActionLog.tap(ActionId.BACKUP_PART_SHOW_PLAYLISTS); expanded = !expanded }
                                } else {
                                    null
                                },
                                expanded = expanded,
                            )
                        }
                        if (part == BackupPart.PLAYLISTS && expanded) {
                            items(lists, key = { "list_" + it.playlist.id }) { list ->
                                val id = list.playlist.id
                                PartRow(
                                    state = ToggleableState(id !in leftOut),
                                    title = list.playlist.name,
                                    amount = number.format(list.songCount),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_PART_ITEM)
                                        leftOut = if (id in leftOut) leftOut - id else leftOut + id
                                        val any = lists.any { it.playlist.id !in leftOut }
                                        parts = if (any) parts + BackupPart.PLAYLISTS else parts - BackupPart.PLAYLISTS
                                    },
                                    modifier = Modifier.padding(start = 24.dp),
                                )
                            }
                        }
                    }
                }
                Text(
                    if (whole) "Copia completa: se puede restaurar en Aura de PC, de Android y de TV. Al restaurarla en Android o TV, reemplaza lo que haya."
                    else "Se puede restaurar en Aura de PC, de Android y de TV. Al restaurarla, se añade a lo que tengas sin borrar nada.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = parts.isNotEmpty(),
                onClick = {
                    ActionLog.tap(ActionId.BACKUP_PARTS_SAVE)
                    onSave(if (whole) null else BackupChoice(parts, picked.toSet()))
                },
            ) { Text("Guardar copia") }
        },
        dismissButton = {
            TextButton(onClick = { ActionLog.tap(ActionId.BACKUP_PARTS_CANCEL); onDismiss() }) { Text("Cancelar") }
        },
    )
}

@Composable
private fun PartRow(
    state: ToggleableState,
    title: String,
    amount: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    onExpand: (() -> Unit)? = null,
    expanded: Boolean = false,
) {
    val skin = rememberAuraPanelSkin()
    val focus = rememberTvMenuRowFocus()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .then(if (focus != null) Modifier.tvMenuRowPlate(focus).clip(TvMenuRowShape) else Modifier)
                .triStateToggleable(state, role = Role.Checkbox, onClick = onClick)
                .padding(horizontal = if (focus != null) 10.dp else 0.dp, vertical = 6.dp),
        ) {
            TriStateCheckbox(state = state, onClick = null, modifier = Modifier.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = tvMenuRowInk(focus, skin.ink))
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = tvMenuRowInk(focus, skin.inkMuted))
                }
            }
            if (amount != null) {
                Text(
                    amount,
                    style = MaterialTheme.typography.bodySmall,
                    color = tvMenuRowInk(focus, skin.inkMuted),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (onExpand != null) {
            IconButton(onClick = onExpand) {
                Icon(
                    painterResource(R.drawable.expand_more),
                    contentDescription = "Elegir playlists",
                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                )
            }
        }
    }
}

/** Row 2373: the copies in Downloads/Aura, for a device with no file picker (many TVs). */
@Composable
internal fun BackupCopiesDialog(copies: List<Pair<String, Uri>>, onDismiss: () -> Unit, onPick: (Uri) -> Unit) {
    AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restaurar una copia") },
        text = {
            Column {
                Text(
                    if (copies.isEmpty()) "Este equipo no tiene selector de archivos, y aquí solo se ven las copias que hizo esta Aura: todavía no hay ninguna. Una de otro equipo llega con «Restaurar la última copia de la nube»."
                    else "Copias en Descargas/Aura. Una copia completa reemplaza tu biblioteca; una con partes se añade. Aura se reinicia.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(copies) { (name, uri) ->
                        val focus = rememberTvMenuRowFocus()
                        Text(
                            name,
                            color = tvMenuRowInk(focus, rememberAuraPanelSkin().ink),
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (focus != null) Modifier.tvMenuRowPlate(focus).clip(TvMenuRowShape) else Modifier)
                                .clickable { ActionLog.tap(ActionId.BACKUP_COPY_PICK); onPick(uri) }
                                .padding(horizontal = if (focus != null) 10.dp else 0.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { ActionLog.tap(ActionId.BACKUP_PARTS_CANCEL); onDismiss() }) { Text("Cancelar") }
        },
    )
}
