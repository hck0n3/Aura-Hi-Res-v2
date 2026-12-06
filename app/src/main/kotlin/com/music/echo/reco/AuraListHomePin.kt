package iad1tya.echo.music.reco

import android.content.Context
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.constants.HomeAutoPinnedKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.SpeedDialItem
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.reportException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Row ROWNE4 (owner 2026-12-06): «El Descubrimiento semanal y Recomendados por IA lo quiero pineado en el Inicio, solo allí; no
 * quiero que se repita en otro lado» — «Fijadas en Inicio, nada en Biblioteca». Each list is put ONCE among the Inicio pins
 * (`speed_dial_item`, the same row «Fijar al inicio» writes for a local list) once it exists; one the user unpins afterwards is
 * not pinned again while its switch stays on ([HomeAutoPinnedKey]); turning the switch back on ([forget]) pins it again. Inicio draws them first and only while their switch is on and they have songs
 * (`auraHomePins`). As `LOCAL_PLAYLIST` the device sync leaves the pin out (`LibraryPinsBackend.homeCode`): each device pins
 * the list it builds itself.
 */
object AuraListHomePin {
    val IDS = setOf(WeeklyDiscoveryWorker.PLAYLIST_ID, AutoRecoPlaylistWorker.PLAYLIST_ID)

    suspend fun pinOnce(context: Context, database: MusicDatabase, id: String, title: String) {
        if (id in context.dataStore.data.first()[HomeAutoPinnedKey].orEmpty()) return
        if (!database.speedDialDao.isPinned(id).first()) {
            val cover = database.getPlaylistById(id)?.thumbnails?.firstOrNull()
            database.speedDialDao.insert(SpeedDialItem(id = id, title = title, thumbnailUrl = cover, type = "LOCAL_PLAYLIST"))
        }
        context.dataStore.edit { it[HomeAutoPinnedKey] = it[HomeAutoPinnedKey].orEmpty() + id }
    }

    /** The list's switch went from off to on: its once-mark goes, so the next [pinOnce] pins it again. */
    suspend fun forget(context: Context, id: String) {
        context.dataStore.edit { it[HomeAutoPinnedKey] = it[HomeAutoPinnedKey].orEmpty() - id }
    }

    // App-lifetime scope: a settings switch is flipped from a screen that may close right after the tap.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** [forget], then [then] (the run that builds and pins the list), off the caller's composition. */
    fun switchedOn(context: Context, id: String, then: () -> Unit) {
        val app = context.applicationContext
        scope.launch {
            runCatching { forget(app, id) }.onFailure(::reportException)
            then()
        }
    }
}
