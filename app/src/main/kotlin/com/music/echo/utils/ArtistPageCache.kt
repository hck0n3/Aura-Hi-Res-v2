package iad1tya.echo.music.utils

import android.content.Context
import com.music.innertube.pages.ArtistPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Small best-effort on-disk JSON cache of the last-known [ArtistPage] per artistId. It lets a COLD first
 * entry to an artist render its shelves (e.g. "Canciones más escuchadas") instantly from the previous
 * session while a fresh copy is fetched from YouTube in the background — instead of showing nothing until
 * the slow live fetch returns (which is why the top-songs shelf used to only appear on the 2nd entry).
 *
 * Every read/write/parse is wrapped so a corrupt or stale file can never crash or block the artist screen.
 */
object ArtistPageCache {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    // Show a persisted page as an instant placeholder for up to this long; older copies are ignored (and
    // pruned) so a very stale page is never shown. The live fetch refreshes it on an entry once it is older than a day ([keptIsEnough]).
    private const val TTL_MS = 30L * 24 * 60 * 60 * 1000 // 30 days

    // v2: "Aparece en" now merges iTunes songs + multi-storefront + YT feat. searches. Bumping the
    // folder invalidates pages that cached the older, thinner guest shelf for up to 30 days.
    // v3 (data saving, owner 2026-12-06): pages are kept as YouTube sent them (filtered on read), while v2 ones were kept already
    // filtered — the v2 folder is removed once per run (every caller is on the IO dispatcher).
    @Volatile private var oldDropped = false

    private fun dir(context: Context): File {
        if (!oldDropped) {
            oldDropped = true
            runCatching { File(context.cacheDir, "artist_pages_v2").deleteRecursively() }
        }
        return File(context.cacheDir, "artist_pages_v3").apply { mkdirs() }
    }

    private fun fileFor(context: Context, artistId: String): File =
        File(dir(context), artistId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    /** Last-known page for [artistId], or null if none is cached / it is too old / it fails to parse. */
    suspend fun load(context: Context, artistId: String): ArtistPage? = withContext(Dispatchers.IO) {
        runCatching {
            val f = fileFor(context, artistId)
            if (!f.exists()) return@runCatching null
            if (System.currentTimeMillis() - f.lastModified() > TTL_MS) {
                f.delete()
                return@runCatching null
            }
            json.decodeFromString(ArtistPage.serializer(), f.readText())
        }.getOrNull()
    }

    /** Persist [page] for [artistId] so a cold first entry next session can show it immediately. [savedAtMs]: keep that save time (a kept page completed). */
    suspend fun save(context: Context, artistId: String, page: ArtistPage, savedAtMs: Long? = null) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = fileFor(context, artistId)
                file.writeText(json.encodeToString(ArtistPage.serializer(), page))
                savedAtMs?.let { file.setLastModified(it) }
            }
        }
    }

    /** When [artistId]'s page was last saved from YouTube, or null if none is cached / it is too old. */
    suspend fun savedAt(context: Context, artistId: String): Long? = withContext(Dispatchers.IO) {
        runCatching {
            fileFor(context, artistId).takeIf { it.isFile }?.lastModified()
                ?.takeIf { it > 0L && System.currentTimeMillis() - it <= TTL_MS }
        }.getOrNull()
    }

    /**
     * Data saving (owner 2026-12-06): the page kept, saved at [savedAtMs], stands without asking YouTube again when it is younger than
     * [maxAgeMs], or always on mobile data with Data Saver on ([saverOnMobile]). Pure, for tests.
     */
    fun keptIsEnough(savedAtMs: Long, nowMs: Long, maxAgeMs: Long, saverOnMobile: Boolean): Boolean =
        saverOnMobile || nowMs - savedAtMs in 0 until maxAgeMs
}
