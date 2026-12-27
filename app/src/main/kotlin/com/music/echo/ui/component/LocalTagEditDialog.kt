package iad1tya.echo.music.ui.component

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.localmedia.TagField
import iad1tya.echo.music.ui.newui.auraFloatingTextFieldColors
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.LocalTagEditViewModel
import iad1tya.echo.music.viewmodels.LocalTagEditViewModel.Step

/**
 * Row 2321, the design the owner picked («1. Ventana en el centro»): one of the phone's own files, its cover beside its
 * details (above them on a narrow screen), written into the file.
 */
@Composable
fun LocalTagEditDialog(
    song: Song,
    onDismiss: () -> Unit,
    edit: LocalTagEditViewModel = hiltViewModel(key = "tags:${song.id}"),
) {
    val context = LocalContext.current
    val connection = LocalPlayerConnection.current
    val close = { edit.close(); onDismiss() }
    // The one playing and the one after it, which the player may already have open for the crossfade.
    val inUse: () -> Set<String> = {
        connection?.player?.let { player ->
            setOf(player.currentMediaItemIndex, player.nextMediaItemIndex)
                .filter { it in 0 until player.mediaItemCount }
                .mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }
        }.orEmpty()
    }

    LaunchedEffect(song.id) { edit.open(song) }
    LaunchedEffect(edit.step) {
        if (edit.step == Step.DONE) {
            Toast.makeText(context, R.string.own_edit_done, Toast.LENGTH_SHORT).show()
            close()
        }
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { answer ->
        if (answer.resultCode == Activity.RESULT_OK) edit.save(inUse(), asked = true) else edit.refused()
    }
    LaunchedEffect(edit.consent) {
        edit.consent?.let { question ->
            edit.asking()
            ask.launch(IntentSenderRequest.Builder(question).build())
        }
    }
    // Android 9 and older: the old storage permission, once for every file.
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given ->
        if (given) edit.save(inUse()) else edit.refused()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(edit::pick) }

    val ready = edit.step == Step.READY
    DefaultDialog(
        onDismiss = { if (edit.step != Step.SAVING) close() },
        // A tap beside the window must not lose what was typed.
        dismissOnOutsideTap = false,
        title = { Text(stringResource(R.string.own_edit_title)) },
        buttons = {
            TextButton(
                enabled = edit.step != Step.SAVING,
                onClick = { ActionLog.tap(ActionId.OWN_EDIT_CANCEL); close() },
            ) { Text(stringResource(android.R.string.cancel)) }
            TextButton(
                enabled = ready,
                onClick = {
                    ActionLog.tap(ActionId.OWN_EDIT_SAVE)
                    val old = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                    if (old && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                        allow.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        edit.save(inUse())
                    }
                },
            ) { Text(stringResource(if (edit.step == Step.SAVING) R.string.own_edit_saving else R.string.save)) }
        },
    ) {
        BoxWithConstraints(Modifier.weight(1f, fill = false)) {
            val beside = maxWidth >= 440.dp
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (beside) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        CoverPart(edit, song, ready, Modifier.width(168.dp)) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        FieldsPart(edit, ready, Modifier.weight(1f))
                    }
                } else {
                    CoverPart(edit, song, ready, Modifier.fillMaxWidth()) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    Spacer(Modifier.height(12.dp))
                    FieldsPart(edit, ready, Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(12.dp))
                val problem = edit.problem
                Text(
                    text = when {
                        problem != null -> stringResource(problem)
                        edit.picture != null && edit.album.size > 1 -> pluralStringResource(R.plurals.own_edit_whole_album, edit.album.size, edit.album.size)
                        else -> stringResource(R.string.own_edit_hint)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (problem != null) MaterialTheme.colorScheme.error else androidx.compose.material3.LocalContentColor.current.copy(alpha = 0.7f),
                )
            }
        }
    }
}

@Composable
private fun CoverPart(edit: LocalTagEditViewModel, song: Song, ready: Boolean, modifier: Modifier, onPick: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(
            model = edit.picture ?: song.song.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            placeholder = painterResource(R.drawable.music_note),
            error = painterResource(R.drawable.music_note),
            modifier = Modifier.size(144.dp).aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
        )
        TextButton(enabled = ready, onClick = { ActionLog.tap(ActionId.OWN_EDIT_COVER); onPick() }) {
            Icon(painterResource(R.drawable.insert_photo), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.own_edit_change_cover), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun FieldsPart(edit: LocalTagEditViewModel, ready: Boolean, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(edit, TagField.TITLE, R.string.own_edit_song, ready, Modifier.fillMaxWidth())
        Field(edit, TagField.ARTIST, R.string.own_edit_artist, ready, Modifier.fillMaxWidth())
        Field(edit, TagField.ALBUM_ARTIST, R.string.own_edit_album_artist, ready, Modifier.fillMaxWidth())
        Field(edit, TagField.ALBUM, R.string.own_edit_album, ready, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(edit, TagField.YEAR, R.string.own_edit_year, ready, Modifier.weight(1f))
            Field(edit, TagField.GENRE, R.string.own_edit_genre, ready, Modifier.weight(1.4f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(edit, TagField.TRACK, R.string.own_edit_track, ready, Modifier.weight(1.4f))
            Field(edit, TagField.DISC, R.string.own_edit_disc, ready, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Field(edit: LocalTagEditViewModel, field: TagField, label: Int, ready: Boolean, modifier: Modifier) {
    val number = field == TagField.YEAR || field == TagField.TRACK || field == TagField.DISC
    OutlinedTextField(
        value = edit.fields[field].orEmpty(),
        onValueChange = { typed -> edit.fields[field] = if (number) typed.filter { it.isDigit() || it == '/' || it == '-' } else typed },
        label = { Text(stringResource(label)) },
        enabled = ready,
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors = if (rememberAuraPanelSkin().darkGround) auraFloatingTextFieldColors() else OutlinedTextFieldDefaults.colors(),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = modifier,
    )
}
