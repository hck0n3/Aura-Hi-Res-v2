package iad1tya.echo.music.viewmodels

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.localmedia.LocalLibraryAutoScan
import iad1tya.echo.music.localmedia.LocalTagWriter
import iad1tya.echo.music.localmedia.TagCover
import iad1tya.echo.music.localmedia.TagField
import iad1tya.echo.music.localmedia.TagWriteException
import iad1tya.echo.music.localmedia.TagWriteProblem
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Row 2321: what the window «Corregir datos» shows and saves for one of the phone's files. */
@HiltViewModel
class LocalTagEditViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val writer: LocalTagWriter,
    private val library: LocalLibraryAutoScan,
) : ViewModel() {
    enum class Step { READING, READY, SAVING, DONE }

    var step by mutableStateOf(Step.READING)
        private set

    @get:StringRes
    var problem by mutableStateOf<Int?>(null)
        private set
    val fields = mutableStateMapOf<TagField, String>()
    var picture by mutableStateOf<Uri?>(null)
        private set

    /** The songs of the album, which a new cover goes on. */
    var album by mutableStateOf<List<String>>(emptyList())
        private set

    /** What the system has to ask first; the window shows it and calls [save] again. */
    var consent by mutableStateOf<IntentSender?>(null)
        private set

    private var id: String? = null
    private var read = emptyMap<TagField, String>()
    private var cover: TagCover? = null

    fun open(song: Song) {
        // The page was made again under the open window (a turned phone, the photo picker): what was typed stays.
        if (id == song.id) return
        id = song.id
        step = Step.READING
        problem = null
        picture = null
        cover = null
        consent = null
        fields.clear()
        album = listOf(song.id)
        viewModelScope.launch {
            try {
                read = writer.read(song.id)
                // A file that says nothing of itself starts from what Aura shows, which came from its name.
                fields[TagField.TITLE] = song.song.title
                fields.putAll(read)
                step = Step.READY
            } catch (e: TagWriteException) {
                problem = e.problem.text()
            }
            // Without an album in the file, Android gives it the folder's name: those are not songs of one album.
            val name = read[TagField.ALBUM]?.trim().orEmpty()
            val albumId = song.song.albumId?.takeIf { name.isNotEmpty() } ?: return@launch
            album = withContext(Dispatchers.IO) {
                database.localSongs().first().filter { it.song.albumId == albumId && !it.id.isCloudSongId() && it.song.albumName.equals(name, ignoreCase = true) }.map { it.id }
            }.ifEmpty { listOf(song.id) }
        }
    }

    /** The window was closed: the next one starts from the file. */
    fun close() {
        id = null
        step = Step.READING
    }

    fun pick(uri: Uri) {
        viewModelScope.launch {
            val picked = withContext(Dispatchers.IO) { LocalTagWriter.coverFrom(context, uri) }
            if (picked == null) {
                problem = R.string.own_edit_bad_picture
            } else {
                cover = picked
                picture = uri
                problem = null
            }
        }
    }

    /** [inUse]: the songs the player has open; a file is not changed under it. [asked]: the system's question was answered yes. */
    fun save(inUse: Set<String>, asked: Boolean = false) {
        val song = id ?: return
        if (step != Step.READY) return
        consent = null
        val changes = fields.filter { (field, value) -> value.trim() != read[field].orEmpty().trim() }.toMap()
        val newCover = cover
        if (changes.isEmpty() && newCover == null) {
            step = Step.DONE
            return
        }
        val targets = if (newCover == null) listOf(song) else (listOf(song) + album).distinct()
        if (targets.any(inUse::contains)) {
            problem = R.string.own_edit_playing
            return
        }
        step = Step.SAVING
        problem = null
        viewModelScope.launch {
            val question = writer.consentFor(targets)
            if (question != null) {
                step = Step.READY
                if (asked && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    problem = R.string.own_edit_not_allowed
                } else {
                    consent = question
                }
                return@launch
            }
            var failed: TagWriteProblem? = null
            for (target in targets) {
                try {
                    writer.write(target, if (target == song) changes else emptyMap(), newCover)
                    if (target == song) read = fields.toMap()
                } catch (e: TagWriteException) {
                    failed = e.problem
                    if (target == song) break
                }
            }
            library.scanNow()
            problem = failed?.text()
            step = if (failed == null) Step.DONE else Step.READY
        }
    }

    fun refused() {
        consent = null
        problem = R.string.own_edit_not_allowed
    }

    /** The system's window is up: it is not opened twice. */
    fun asking() {
        consent = null
    }

    private fun TagWriteProblem.text(): Int = when (this) {
        TagWriteProblem.MISSING -> R.string.own_edit_missing
        TagWriteProblem.FORMAT -> R.string.own_edit_format
        TagWriteProblem.NOT_ALLOWED -> R.string.own_edit_not_allowed
        TagWriteProblem.DISK -> R.string.own_edit_disk
    }
}
