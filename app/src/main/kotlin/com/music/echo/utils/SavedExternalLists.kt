package iad1tya.echo.music.utils

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owner 2026-12-07 (row 1006): «Que todas las playlist se puedan guardar en la biblioteca sin importar si son de usuarios o de
 * Spotify o de Apple»; asked how, «Acceso que se actualiza». A Spotify or Apple Music playlist saved from its page is kept here as
 * a shortcut (its [ArtistLists.Key], name and cover): Biblioteca ▸ Listas shows it and opening it reads the list again from its
 * platform, so it is always up to date. No songs are copied.
 *
 * One JSON array in the DataStore `settings` ([SavedExternalListsKey]) like the library pins (`LibraryPins.kt`): no Room table, no
 * migration (registry row 89). Newest first. Pure parse/encode for test.
 */
data class SavedExternalList(
    /** [ArtistLists.Key.value]: `sp~-~<id>` or `ap~<store>~<id>`. */
    val key: String,
    val title: String,
    val coverUrl: String? = null,
    val savedAt: Long = 0L,
)

val SavedExternalListsKey = stringPreferencesKey("savedExternalListsV1")

object SavedExternalLists {
    /** A bound on the size of the preference. */
    const val MAX_LISTS = 200

    /** Only playlists are saved this way (an album of another platform is not a list). */
    fun canSave(key: ArtistLists.Key?): Boolean =
        key != null && (key.kind == ArtistLists.Kind.SPOTIFY_PLAYLIST || key.kind == ArtistLists.Kind.APPLE_PLAYLIST)

    /** The Spotify or Apple Music playlist a tile stands for ([ArtistLists.keyOf]), as Inicio's pins are; null for any other item. */
    fun keyOf(item: YTItem): ArtistLists.Key? = ArtistLists.keyOf(item)?.takeIf { canSave(it) }

    fun parse(json: String?): List<SavedExternalList> {
        if (json.isNullOrBlank()) return emptyList()
        val array = try {
            JSONArray(json)
        } catch (_: Exception) {
            return emptyList()
        }
        val out = ArrayList<SavedExternalList>(array.length())
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val key = o.optString("k").takeIf { it.isNotBlank() } ?: continue
            if (!canSave(ArtistLists.parseKey(key)) || !seen.add(key)) continue
            out += SavedExternalList(
                key = key,
                title = o.optString("t"),
                coverUrl = o.optString("u").takeIf { it.isNotBlank() },
                savedAt = o.optLong("at", 0L),
            )
        }
        return out
    }

    fun encode(lists: List<SavedExternalList>): String {
        val array = JSONArray()
        for (list in lists) {
            array.put(
                JSONObject().apply {
                    put("k", list.key)
                    put("t", list.title)
                    list.coverUrl?.let { put("u", it) }
                    put("at", list.savedAt)
                },
            )
        }
        return array.toString()
    }

    /** [list] saved (first) when it was not, taken out when it was. */
    fun toggled(current: List<SavedExternalList>, list: SavedExternalList): List<SavedExternalList> =
        if (current.any { it.key == list.key }) {
            current.filterNot { it.key == list.key }
        } else {
            (listOf(list) + current).take(MAX_LISTS)
        }
}

object SavedExternalListsStore {
    // App-lifetime scope: the write must land even if the page that asked for it closes right away.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun flow(context: Context): Flow<List<SavedExternalList>> =
        context.dataStore.data.map { it[SavedExternalListsKey] }.distinctUntilChanged().map { SavedExternalLists.parse(it) }

    fun snapshot(context: Context): List<SavedExternalList> =
        SavedExternalLists.parse(context.dataStore.getNonBlocking(SavedExternalListsKey, ""))

    fun toggle(context: Context, list: SavedExternalList) {
        val app = context.applicationContext
        scope.launch {
            try {
                app.dataStore.edit { prefs ->
                    val next = SavedExternalLists.toggled(SavedExternalLists.parse(prefs[SavedExternalListsKey]), list)
                    if (next.isEmpty()) prefs.remove(SavedExternalListsKey) else prefs[SavedExternalListsKey] = SavedExternalLists.encode(next)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
            }
        }
    }
}

/** The saved lists as state, seeded synchronously (no empty flash on the first frame), then following the DataStore. */
@Composable
fun rememberSavedExternalLists(): State<List<SavedExternalList>> {
    val context = LocalContext.current
    val initial = remember { SavedExternalListsStore.snapshot(context) }
    return remember { SavedExternalListsStore.flow(context) }.collectAsState(initial)
}
