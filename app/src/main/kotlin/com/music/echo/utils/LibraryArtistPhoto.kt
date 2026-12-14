package iad1tya.echo.music.utils

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.music.innertube.YouTube
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.ui.utils.resize
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Registry row 1241 — owner (beta 19): «Cuando le di a buscar algo en el apartado de búsqueda, casi a todo le puso portada menos
 * algunos artistas.» YouTube Music's artist results carry their photo; the artists without one are LIBRARY artists: a song credit
 * is stored with no photo (`DatabaseDao.insert`) and only the Library's Artists tab asked for it. Search asks for the photo of a
 * library artist it SHOWS, once: a real channel by its artist page (the Library's way), anything else by name
 * ([ArtistPhotoByName.fill], row 1003). At most [CONCURRENT] at a time, each one finished even if its row scrolls away (a cancelled
 * request would count as a failure), none before its turn once the row is gone, nothing offline nor on mobile data with «Ahorro de
 * datos» (row 992), a failure waits for [PhotoRetryGate]. A photo found is written on the row only while it still has none; an
 * artist with no photo keeps the placeholder (row 61). Nothing is logged.
 */
object LibraryArtistPhoto {
    private const val CONCURRENT = 2

    private val asks = Semaphore(CONCURRENT)
    private val found = ConcurrentHashMap<String, String>()
    private val settled = ConcurrentHashMap.newKeySet<String>()
    private val gate = PhotoRetryGate()

    /** The photo found for [id] in this run, if any. */
    fun foundFor(id: String): String? = found[id]

    /** The photo of [artist], asked for if it has none and may be asked now (see the class comment); null = none yet. */
    suspend fun ask(context: Context, database: MusicDatabase, artist: ArtistEntity): String? = withContext(Dispatchers.IO) {
        val route = LibraryArtistPhotoRules.route(artist.id, artist.thumbnailUrl) ?: return@withContext null
        found[artist.id]?.let { return@withContext it }
        if (artist.id in settled || !NetworkState.online.value) return@withContext null
        if (route == LibraryArtistPhotoRules.Route.Name) {
            val answer = asks.withPermit { withContext(NonCancellable) { ArtistPhotoByName.fill(context, database, artist) } }
            if (answer is ArtistPhotoByName.Answer.Photo) found[artist.id] = answer.url
            if (answer.settles) settled += artist.id
            return@withContext found[artist.id]
        }
        val dataSaver = PrefsBridge.peek(DataSaverEnabledKey) ?: context.dataStore.data.first()[DataSaverEnabledKey] ?: false
        if (!ArtistPhotoByName.searchAllowed(dataSaver, dataSaver && ArtistPhotoByName.onMobileData(context))) return@withContext null
        asks.withPermit {
            withContext(NonCancellable) {
                // Checked holding the permit: a second row of the same artist waits for the first one's answer.
                if (artist.id in settled) return@withContext found[artist.id]
                val epoch = NetworkState.epoch.value
                if (!gate.mayTry(artist.id, epoch, SystemClock.elapsedRealtime())) return@withContext null
                val page = YouTube.artist(artist.id).getOrElse {
                    gate.failed(artist.id, epoch, SystemClock.elapsedRealtime())
                    return@withContext null
                }
                gate.settled(artist.id)
                val photo = LibraryArtistPhotoRules.photo(page.artist.thumbnail) { it.resize(544, 544) }
                if (photo != null) {
                    found[artist.id] = photo
                    database.query {
                        getArtistById(artist.id)
                            ?.takeIf { it.thumbnailUrl.isNullOrBlank() }
                            ?.let { update(it.copy(thumbnailUrl = photo, lastUpdateTime = LocalDateTime.now())) }
                    }
                }
                settled += artist.id
                photo
            }
        }
    }
}

/** The photo a Search row draws for library [artist]: its own, else one [LibraryArtistPhoto] finds while the row is shown. */
@Composable
fun rememberLibraryArtistPhoto(artist: ArtistEntity): String? {
    val own = artist.thumbnailUrl?.takeIf { it.isNotBlank() }
    val context = LocalContext.current
    val database = LocalDatabase.current
    var photo by remember(artist.id) { mutableStateOf(LibraryArtistPhoto.foundFor(artist.id)) }
    if (own == null && photo == null) {
        LaunchedEffect(artist.id) {
            // Asked when shown, and again on each network change while it stays shown: no timer, no loop.
            NetworkState.epoch.collect { LibraryArtistPhoto.ask(context, database, artist)?.let { photo = it } }
        }
    }
    return own ?: photo
}
