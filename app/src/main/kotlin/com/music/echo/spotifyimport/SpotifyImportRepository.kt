/*
 * EchoMusic (2026)
 * © Chartreux Westia — github.com/koiverse
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package iad1tya.echo.music.spotifyimport

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.ImportFailureRow
import iad1tya.echo.music.utils.ImportFollowsAccounts
import iad1tya.echo.music.utils.ImportFailuresCsv
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.ImportFollowsAwaitingConfirmKey
import iad1tya.echo.music.constants.ImportFollowsWrittenByImportKey
import iad1tya.echo.music.constants.SpotifyAccessTokenExpiresAtKey
import iad1tya.echo.music.constants.SpotifyAccessTokenKey
import iad1tya.echo.music.constants.SpotifyAccountAvatarUrlKey
import iad1tya.echo.music.constants.SpotifyAccountNameKey
import iad1tya.echo.music.constants.SpotifyLinkedPlaylistIdsKey
import iad1tya.echo.music.constants.SpotifySpDcKey
import iad1tya.echo.music.constants.SpotifySpKeyKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.AlbumEntity
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifyAlbum
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.spotify.SpotifyAuth
import iad1tya.echo.music.spotify.SpotifyMapper
import iad1tya.echo.music.spotify.models.SpotifyArtist
import iad1tya.echo.music.spotify.models.SpotifyPlaylist
import iad1tya.echo.music.spotify.models.SpotifyPlaylistTracksRef
import iad1tya.echo.music.spotify.models.SpotifySimpleAlbum
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.utils.clearWebAuthSession
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.reportException
import io.ktor.client.plugins.ResponseException
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class SpotifyImportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val syncUtils: iad1tya.echo.music.utils.SyncUtils,
) {
    suspend fun restoreSession(): SpotifyImportSession =
        withContext(Dispatchers.IO) {
            val prefs = context.dataStore.data.first()
            val token = prefs[SpotifyAccessTokenKey].orEmpty()
            val expiresAt = prefs[SpotifyAccessTokenExpiresAtKey] ?: 0L
            val accountName = prefs[SpotifyAccountNameKey].orEmpty()
            val avatarUrl = prefs[SpotifyAccountAvatarUrlKey]

            if (token.isNotBlank() && expiresAt > System.currentTimeMillis() + TOKEN_EXPIRY_GRACE_MS) {
                Spotify.accessToken = token
                return@withContext SpotifyImportSession(
                    isAuthenticated = true,
                    accountName = accountName,
                    accountAvatarUrl = avatarUrl,
                )
            }

            val spDc = prefs[SpotifySpDcKey].orEmpty()
            if (spDc.isBlank()) {
                return@withContext SpotifyImportSession()
            }

            refreshAccessToken(spDc = spDc, spKey = prefs[SpotifySpKeyKey].orEmpty())
                .fold(
                    onSuccess = {
                        val refreshed = context.dataStore.data.first()
                        SpotifyImportSession(
                            isAuthenticated = true,
                            accountName = refreshed[SpotifyAccountNameKey].orEmpty(),
                            accountAvatarUrl = refreshed[SpotifyAccountAvatarUrlKey],
                        )
                    },
                    onFailure = {
                        if (it is CancellationException) throw it
                        reportException(it)
                        SpotifyImportSession()
                    },
                )
        }

    /**
     * The stored `sp_dc` session cookie, emitting only when it changes. The login now runs in its own
     * window (SpotifyLoginActivity), so screens that restored the session once at start-up must react
     * to a login or logout that happened elsewhere.
     */
    val sessionCookieChanges: kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.flow {
        var last: String? = null
        context.dataStore.data.collect { prefs ->
            val spDc = prefs[SpotifySpDcKey].orEmpty()
            if (spDc != last) {
                last = spDc
                emit(spDc)
            }
        }
    }

    suspend fun connectWithCookies(
        spDc: String,
        spKey: String,
    ): SpotifyImportSession =
        withContext(Dispatchers.IO) {
            context.dataStore.edit { prefs ->
                prefs[SpotifySpDcKey] = spDc
                if (spKey.isNotBlank()) {
                    prefs[SpotifySpKeyKey] = spKey
                } else {
                    prefs.remove(SpotifySpKeyKey)
                }
            }
            refreshAccessToken(spDc = spDc, spKey = spKey).getOrThrow()
            val prefs = context.dataStore.data.first()
            SpotifyImportSession(
                isAuthenticated = true,
                accountName = prefs[SpotifyAccountNameKey].orEmpty(),
                accountAvatarUrl = prefs[SpotifyAccountAvatarUrlKey],
            )
        }

    suspend fun logout() {
        withContext(Dispatchers.IO) {
            context.dataStore.edit { prefs ->
                prefs.remove(SpotifySpDcKey)
                prefs.remove(SpotifySpKeyKey)
                prefs.remove(SpotifyAccessTokenKey)
                prefs.remove(SpotifyAccessTokenExpiresAtKey)
                prefs.remove(SpotifyAccountNameKey)
                prefs.remove(SpotifyAccountAvatarUrlKey)
            }
            Spotify.accessToken = null
            runCatching { clearWebAuthSession(context) }
                .onFailure(::reportException)
        }
    }

    suspend fun loadSources(): List<SpotifyImportSource> =
        withContext(Dispatchers.IO) {
            ensureAuthenticated()
            refreshProfile()

            val likedSongs = spotifyCallWithTokenRetry {
                Spotify.likedSongs(limit = 1, offset = 0).getOrThrow()
            }
            val followedArtistCount = spotifyCallWithTokenRetry {
                Spotify.myArtists(limit = 1, offset = 0).getOrThrow()
            }.total
            val savedAlbumCount = runCatching {
                spotifyCallWithTokenRetry { Spotify.mySavedAlbums(limit = 1, offset = 0).getOrThrow() }.total
            }.getOrDefault(0)
            val playlists = fetchAllPlaylists()
            // Ronda 7 (dueño): una playlist agregada por "Agregar por enlace" (p. ej. su Radar de
            // Novedades, que Spotify solo ofrece a través de un link, no en `myPlaylists()`) solo vivía
            // en memoria del ViewModel — nunca volvía a aparecer acá, así que ni el sync manual ni el
            // automático (que solo conoce lo que loadSources() devuelve) la volvían a traer. Se re-
            // resuelven las persistidas en [SpotifyLinkedPlaylistIdsKey], igual que las de la biblioteca
            // propia — así "sincronizar" sí vuelve a leer su contenido actual de Spotify.
            val ownPlaylistIds = playlists.mapTo(HashSet()) { it.id }
            val linkedPlaylists = fetchLinkedPlaylists(excludingIds = ownPlaylistIds)

            buildList {
                add(
                    SpotifyImportSource.LikedSongs(
                        title = context.getString(R.string.spotify_liked_songs),
                        trackCount = likedSongs.total,
                    ),
                )
                if (followedArtistCount > 0) {
                    add(
                        SpotifyImportSource.FollowedArtists(
                            title = context.getString(R.string.spotify_followed_artists),
                            artistCount = followedArtistCount,
                        ),
                    )
                }
                if (savedAlbumCount > 0) {
                    add(
                        SpotifyImportSource.SavedAlbums(
                            title = context.getString(R.string.spotify_saved_albums),
                            albumCount = savedAlbumCount,
                        ),
                    )
                }
                playlists.forEach { playlist ->
                    if (playlist.id.isNotBlank()) {
                        add(SpotifyImportSource.Playlist(playlist))
                    }
                }
                linkedPlaylists.forEach { add(it) }
            }
        }

    /**
     * Re-resolves the playlists previously added via [fetchPlaylistByLink] (persisted by spotify id in
     * [SpotifyLinkedPlaylistIdsKey]) so [loadSources] always reflects their CURRENT Spotify content, not
     * a snapshot from whenever the link was first pasted. A ref that fails to resolve (deleted, made
     * private) is dropped silently — the same as it just not being offered any more.
     */
    private suspend fun fetchLinkedPlaylists(excludingIds: Set<String>): List<SpotifyImportSource.Playlist> {
        val linkedIds = context.dataStore.data.first()[SpotifyLinkedPlaylistIdsKey]
            ?.split(',')
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (linkedIds.isEmpty()) return emptyList()
        return linkedIds.filter { it !in excludingIds }.mapNotNull { id ->
            runCatching {
                ensurePublicReadToken()
                val playlist = spotifyCallWithTokenRetry { Spotify.playlist(id).getOrThrow() }
                if (playlist.id.isBlank()) null else SpotifyImportSource.Playlist(playlist)
            }.getOrNull()
        }
    }

    /** Remembers a playlist added via "Agregar por enlace" so [loadSources] keeps re-resolving it. */
    suspend fun rememberLinkedPlaylist(spotifyId: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[SpotifyLinkedPlaylistIdsKey]?.split(',')?.filter { it.isNotBlank() }.orEmpty()
            if (spotifyId !in current) {
                prefs[SpotifyLinkedPlaylistIdsKey] = (current + spotifyId).joinToString(",")
            }
        }
    }

    /**
     * Resolve a pasted Spotify playlist link / URI / raw id into an importable source — including PUBLIC
     * playlists the user does NOT own (loadSources only returns the user's own library). Returns null if the
     * input isn't a recognizable Spotify playlist reference; throws on auth / network failure.
     */
    suspend fun fetchPlaylistByLink(link: String): SpotifyImportSource.Playlist? =
        withContext(Dispatchers.IO) {
            val playlistId = parseSpotifyPlaylistId(link) ?: return@withContext null
            // Public playlists must be readable WITHOUT a Spotify login (this is the whole point of
            // "import by link"), so use the public-read token path rather than requiring a session.
            ensurePublicReadToken()
            val playlist = spotifyCallWithTokenRetry { Spotify.playlist(playlistId).getOrThrow() }
            if (playlist.id.isBlank()) null else SpotifyImportSource.Playlist(playlist)
        }

    suspend fun importSources(
        sources: List<SpotifyImportSource>,
        onProgress: (SpotifyImportProgressUi) -> Unit,
    ): SpotifyImportSummaryUi =
        withContext(Dispatchers.IO) {
            // Prefers a real logged-in token (OAuth path unchanged); falls back to an anonymous
            // web-player token when logged out, so a pasted PUBLIC playlist can still be imported.
            // Owned-library sources (liked songs / followed artists / saved albums) are never present
            // in the logged-out link flow, so an anonymous token is sufficient there.
            ensurePublicReadToken()
            val summaries = ArrayList<SpotifyImportSourceSummaryUi>(sources.size)

            sources.forEachIndexed { sourceIndex, source ->
              try {
                onProgress(
                    SpotifyImportProgressUi(
                        sourceTitle = source.title,
                        completedSources = sourceIndex,
                        totalSources = sources.size,
                        matchedTracks = 0,
                        totalTracks = source.trackCount ?: 0,
                        percent = progressPercent(sourceIndex, sources.size, 0, source.trackCount ?: 0),
                    ),
                )

                if (source is SpotifyImportSource.FollowedArtists) {
                    summaries += importFollowedArtists(
                        sourceIndex = sourceIndex,
                        sourceCount = sources.size,
                        source = source,
                        onProgress = onProgress,
                    )
                    return@forEachIndexed
                }

                if (source is SpotifyImportSource.SavedAlbums) {
                    summaries += importSavedAlbums(
                        sourceIndex = sourceIndex,
                        sourceCount = sources.size,
                        source = source,
                        onProgress = onProgress,
                    )
                    return@forEachIndexed
                }

                val tracks = fetchAllTracks(source)
                if (tracks.isEmpty()) {
                    mirrorPlaylist(source, emptyList())
                    summaries += SpotifyImportSourceSummaryUi(
                        title = source.title,
                        totalTracks = 0,
                        importedTracks = 0,
                        failedTracks = 0,
                        accountTotalTracks = source.trackCount,
                    )
                    onProgress(
                        SpotifyImportProgressUi(
                            sourceTitle = source.title,
                            completedSources = sourceIndex + 1,
                            totalSources = sources.size,
                            matchedTracks = 0,
                            totalTracks = 0,
                            percent = progressPercent(sourceIndex + 1, sources.size, 0, 0),
                        ),
                    )
                    return@forEachIndexed
                }

                val batch = matchTracks(
                    sourceIndex = sourceIndex,
                    sourceCount = sources.size,
                    sourceTitle = source.title,
                    tracks = tracks,
                    onProgress = onProgress,
                )

                if (source is SpotifyImportSource.LikedSongs) {
                    // Row 832: only songs NEW in Spotify since the last pass are marked as liked.
                    val matched = batch.matched.map {
                        SpotifyLikedImportLedger.trackKey(tracks[it.index].id, it.metadata.id) to it.metadata.id
                    }
                    val tag = SpotifyLikedImportLedger.tagOf(Spotify.me().getOrNull()?.id)
                    val previous = tag?.let { context.dataStore.data.first()[SpotifyLikedImportLedger.keyOf(it)] }
                    val mirrorSongIds = database.playlistSongIdsInOrder(source.localPlaylistId).toHashSet()
                    mirrorPlaylist(
                        source,
                        batch.matched.map { it.metadata },
                        likedIds = SpotifyLikedImportLedger.toMark(matched, previous, mirrorSongIds),
                    )
                    if (tag != null) {
                        context.dataStore.edit { it[SpotifyLikedImportLedger.keyOf(tag)] = SpotifyLikedImportLedger.next(previous, matched) }
                    }
                } else {
                    mirrorPlaylist(source, batch.matched.map { it.metadata })
                }
                summaries += SpotifyImportSourceSummaryUi(
                    title = source.title,
                    // Fetched (post null/blank filter) count we actually tried to match.
                    totalTracks = tracks.size,
                    importedTracks = batch.matched.size,
                    failedTracks = batch.failures.size,
                    // Real Spotify total, so a fetched-vs-account shortfall is visible.
                    accountTotalTracks = source.trackCount,
                    failures = batch.failures,
                )
                onProgress(
                    SpotifyImportProgressUi(
                        sourceTitle = source.title,
                        completedSources = sourceIndex + 1,
                        totalSources = sources.size,
                        matchedTracks = batch.matched.size,
                        totalTracks = tracks.size,
                        percent = progressPercent(sourceIndex + 1, sources.size, 0, 0),
                    ),
                )
              } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
              } catch (e: Exception) {
                // Per-source isolation (user: "que nada falle"): a failed source (429 after retries, a
                // deleted/private playlist, a rotated GQL hash) must NOT abort the whole import and silently
                // drop every source AFTER it. Report, mark this source failed, and continue to the next.
                reportException(e)
                summaries += SpotifyImportSourceSummaryUi(
                    title = source.title,
                    totalTracks = 0,
                    importedTracks = 0,
                    failedTracks = source.trackCount ?: 0,
                    accountTotalTracks = source.trackCount,
                    failures = listOf(
                        SpotifyImportFailureUi(
                            title = source.title,
                            artists = "",
                            album = "",
                            spotifyId = "",
                            reason = SpotifyImportFailureReason.SOURCE_ERROR,
                        ),
                    ),
                )
                onProgress(
                    SpotifyImportProgressUi(
                        sourceTitle = source.title,
                        completedSources = sourceIndex + 1,
                        totalSources = sources.size,
                        matchedTracks = 0,
                        totalTracks = 0,
                        percent = progressPercent(sourceIndex + 1, sources.size, 0, 0),
                    ),
                )
              }
            }

            // NOTE: the removed bulk follow (`followArtistsWithContent`) used to run here and also
            // subscribe every SONG artist from imported playlists/albums — not user intent (registry #154).
            // The real Spotify "followed artists" list is followed in Aura only, in
            // matchAndFollowArtistDetailed: the import never subscribes the account, and each newly
            // followed artist waits in ImportFollowsAwaitingConfirmKey until the user picks «Suscribir»
            // or «Solo en Aura» on the sync screen (registry #646).

            // Mirror the freshly-imported library to YouTube Music (when signed in), so the Spotify import
            // also lands in the user's YT Music library. Fire-and-forget (sync queue). Row 832: no
            // syncLikedSongs() here — it likeVideo()d every local like without reading YtmUploadSyncKey;
            // the upload pass enqueued below pushes likes and respects that switch.
            if (com.music.innertube.YouTube.cookie != null) {
                runCatching {
                    syncUtils.syncLibrarySongs()
                }
                // "Todas las playlists que importe de otra cuenta ya me queden en mi cuenta de YouTube
                // Music": the Spotify importer only mirrors playlists locally (browseId = null), so
                // hand them to the library uploader, which creates or links each one on the account.
                // Bounded + batched + resumable, and a no-op if the user turned the upload off.
                runCatching {
                    iad1tya.echo.music.utils.YtmSyncWorker.enqueue(
                        context,
                        iad1tya.echo.music.utils.YtmSyncWorker.TYPE_UPLOAD_LIBRARY,
                    )
                }
            }

            SpotifyImportSummaryUi(summaries)
        }

    private suspend fun ensureAuthenticated() {
        val prefs = context.dataStore.data.first()
        val token = prefs[SpotifyAccessTokenKey].orEmpty()
        val expiresAt = prefs[SpotifyAccessTokenExpiresAtKey] ?: 0L
        if (token.isNotBlank() && expiresAt > System.currentTimeMillis() + TOKEN_EXPIRY_GRACE_MS) {
            Spotify.accessToken = token
            return
        }

        val spDc = prefs[SpotifySpDcKey].orEmpty()
        if (spDc.isBlank()) {
            throw IllegalStateException(context.getString(R.string.spotify_not_connected))
        }
        refreshAccessToken(spDc = spDc, spKey = prefs[SpotifySpKeyKey].orEmpty()).getOrThrow()
    }

    /**
     * Ensure a bearer token capable of reading PUBLIC playlists. Prefers a real logged-in token
     * (cached, or refreshed from sp_dc) so the OAuth import path is byte-for-byte unchanged. When the
     * user is NOT logged in (sp_dc blank) it falls back to an ANONYMOUS web-player token, which can
     * read public playlists — this is what makes "import by link" work without a Spotify login.
     */
    private suspend fun ensurePublicReadToken() {
        val prefs = context.dataStore.data.first()
        val token = prefs[SpotifyAccessTokenKey].orEmpty()
        val expiresAt = prefs[SpotifyAccessTokenExpiresAtKey] ?: 0L
        if (token.isNotBlank() && expiresAt > System.currentTimeMillis() + TOKEN_EXPIRY_GRACE_MS) {
            Spotify.accessToken = token
            return
        }
        val spDc = prefs[SpotifySpDcKey].orEmpty()
        if (spDc.isNotBlank()) {
            refreshAccessToken(spDc = spDc, spKey = prefs[SpotifySpKeyKey].orEmpty()).getOrThrow()
            return
        }
        refreshAnonymousToken().getOrThrow()
    }

    /**
     * Fetch a short-lived anonymous web-player token and keep it IN-MEMORY only (do NOT persist it to
     * the session keys, or restoreSession() would mistake it for a logged-in Spotify session).
     */
    private suspend fun refreshAnonymousToken(): Result<Unit> =
        SpotifyAuth.fetchAnonymousAccessToken().mapCatching { token ->
            Spotify.accessToken = token.accessToken
        }

    private suspend fun refreshAccessToken(
        spDc: String,
        spKey: String,
    ): Result<Unit> =
        SpotifyAuth.fetchAccessToken(spDc = spDc, spKey = spKey)
            .mapCatching { token ->
                Spotify.accessToken = token.accessToken
                context.dataStore.edit { prefs ->
                    prefs[SpotifyAccessTokenKey] = token.accessToken
                    prefs[SpotifyAccessTokenExpiresAtKey] = token.accessTokenExpirationTimestampMs
                }
                refreshProfile()
            }

    private suspend fun refreshProfile() {
        Spotify.me()
            .onSuccess { user ->
                context.dataStore.edit { prefs ->
                    prefs[SpotifyAccountNameKey] = user.displayName.orEmpty()
                    user.images.firstOrNull()?.url?.let { prefs[SpotifyAccountAvatarUrlKey] = it }
                        ?: prefs.remove(SpotifyAccountAvatarUrlKey)
                }
            }
            .onFailure { error ->
                if (error is CancellationException) {
                    throw error
                }
            }
    }

    private suspend fun fetchAllPlaylists(): List<SpotifyPlaylist> {
        val playlists = ArrayList<SpotifyPlaylist>()
        var offset = 0
        val limit = 50

        while (true) {
            val page = spotifyCallWithTokenRetry {
                Spotify.myPlaylists(limit = limit, offset = offset).getOrThrow()
            }
            // Terminate/advance on the RAW page size, never the post-filter items list:
            // Spotify pins non-playlist pseudo-items (Liked-Songs / episodes / prereleases
            // / events) into the items array, so a raw 50-item page can parse to <50
            // playlists and would otherwise look "short", cutting pagination off early and
            // dropping every later playlist (users with >~49 playlists). Keep the
            // __typename filtering only for what we accumulate. Same fix as fetchAllTracks.
            if (page.rawCount == 0) break
            playlists += enrichPlaylistTrackCounts(page.items)
            offset += page.rawCount
            if (offset >= page.total || page.rawCount < limit) break
        }

        return playlists
    }

    private suspend fun enrichPlaylistTrackCounts(playlists: List<SpotifyPlaylist>): List<SpotifyPlaylist> =
        coroutineScope {
            val semaphore = Semaphore(MAX_CONCURRENT_SPOTIFY_COUNT_REQUESTS)
            playlists.map { playlist ->
                async {
                    if (playlist.tracks?.total != null) {
                        playlist
                    } else {
                        semaphore.withPermit {
                            playlistTrackCount(playlist.id)
                                ?.let { count -> playlist.copy(tracks = SpotifyPlaylistTracksRef(total = count)) }
                                ?: playlist
                        }
                    }
                }
            }.awaitAll()
        }

    private suspend fun playlistTrackCount(playlistId: String): Int? =
        try {
            spotifyCallWithTokenRetry {
                Spotify.playlistTracks(
                    playlistId = playlistId,
                    limit = 1,
                    offset = 0,
                ).getOrThrow()
            }.total
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            reportException(error)
            null
        }

    private suspend fun fetchAllTracks(source: SpotifyImportSource): List<SpotifyTrack> {
        val tracks = ArrayList<SpotifyTrack>()
        var offset = 0
        val limit = 100

        while (true) {
            val page =
                when (source) {
                    is SpotifyImportSource.LikedSongs -> {
                        val paging = spotifyCallWithTokenRetry {
                            Spotify.likedSongs(limit = limit, offset = offset).getOrThrow()
                        }
                        SpotifyTrackPage(
                            items = paging.items.map { it.track },
                            rawCount = paging.items.size,
                            total = paging.total,
                        )
                    }
                    is SpotifyImportSource.Playlist -> {
                        val paging = spotifyCallWithTokenRetry {
                            Spotify.playlistTracks(
                                playlistId = source.spotifyId,
                                limit = limit,
                                offset = offset,
                            ).getOrThrow()
                        }
                        SpotifyTrackPage(
                            // A playlist entry's track is null for local files / podcasts /
                            // unavailable items; drop those from matching but NOT from pagination.
                            items = paging.items.mapNotNull { it.track },
                            rawCount = paging.items.size,
                            total = paging.total,
                        )
                    }
                    // Followed artists are imported via importFollowedArtists() in the
                    // importSources() loop and never reach this track-based path.
                    is SpotifyImportSource.FollowedArtists -> return emptyList()
                    // Saved albums are imported via importSavedAlbums() likewise.
                    is SpotifyImportSource.SavedAlbums -> return emptyList()
                }

            // Terminate/advance on the RAW page size, never the post-mapNotNull list: a page of
            // 100 that contains any null track would otherwise look "short" and cut pagination off
            // early, dropping every later track. Keep null/blank filtering only when accumulating.
            if (page.rawCount == 0) break
            tracks += page.items.filter { it.name.isNotBlank() }
            offset += page.rawCount
            if (offset >= page.total || page.rawCount < limit) break
        }

        return tracks
    }

    private suspend fun <T> spotifyCallWithTokenRetry(block: suspend () -> T): T =
        runCatching { block() }
            .getOrElse { error ->
                if ((error as? Spotify.SpotifyException)?.statusCode != 401) {
                    throw error
                }
                val prefs = context.dataStore.data.first()
                val spDc = prefs[SpotifySpDcKey].orEmpty()
                if (spDc.isBlank()) {
                    // No login: the public-read path uses a short-lived anonymous token — refresh it
                    // and retry once so an expired anonymous token mid-import self-heals.
                    refreshAnonymousToken().getOrThrow()
                } else {
                    refreshAccessToken(spDc = spDc, spKey = prefs[SpotifySpKeyKey].orEmpty()).getOrThrow()
                }
                block()
            }

    /**
     * Runs a YouTube API call, retrying with exponential backoff when the shared IP rate-limiter
     * returns HTTP 429. This lets us raise match concurrency (see MAX_CONCURRENT_MATCHES) without a
     * burst of 429s permanently failing tracks — or bleeding into live-playback stream resolution.
     * Non-429 failures return immediately; cancellation always propagates.
     */
    private suspend fun <T> searchWithRateLimitBackoff(block: suspend () -> Result<T>): Result<T> {
        var backoffMs = INITIAL_BACKOFF_MS
        repeat(MAX_RATE_LIMIT_RETRIES) {
            val result = block()
            val error = result.exceptionOrNull() ?: return result
            if (error is CancellationException) throw error
            if (!error.isRateLimited()) return result
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
        }
        return block()
    }

    private fun Throwable.isRateLimited(): Boolean =
        (this as? ResponseException)?.response?.status?.value == 429 ||
            message?.contains("429") == true

    private suspend fun matchTracks(
        sourceIndex: Int,
        sourceCount: Int,
        sourceTitle: String,
        tracks: List<SpotifyTrack>,
        onProgress: (SpotifyImportProgressUi) -> Unit,
    ): MatchBatch =
        coroutineScope {
            val semaphore = Semaphore(MAX_CONCURRENT_MATCHES)
            val completed = AtomicInteger(0)

            val results = tracks.mapIndexed { index, track ->
                async {
                    semaphore.withPermit {
                        val result =
                            try {
                                matchTrack(track, index, strict = true)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Throwable) {
                                reportException(error)
                                MatchResult.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
                            }
                        val completedCount = completed.incrementAndGet()
                        onProgress(
                            SpotifyImportProgressUi(
                                sourceTitle = sourceTitle,
                                completedSources = sourceIndex,
                                totalSources = sourceCount,
                                matchedTracks = completedCount,
                                totalTracks = tracks.size,
                                percent = progressPercent(sourceIndex, sourceCount, completedCount, tracks.size),
                            ),
                        )
                        track to result
                    }
                }
            }.awaitAll()

            val matched = ArrayList<MatchedTrack>()
            val failures = ArrayList<SpotifyImportFailureUi>()
            results.forEach { (track, result) ->
                when (result) {
                    is MatchResult.Success -> matched += result.matched
                    is MatchResult.Failure -> failures += track.toFailureUi(result.reason)
                }
            }
            MatchBatch(
                matched = matched.sortedBy { it.index },
                failures = failures,
            )
        }

    /**
     * Re-search YouTube for previously failed Spotify *tracks* and insert any new matches into the
     * local library. Returns the failures that still did not match (including artist/album/source
     * rows that are not song-retryable — those stay for CSV → Migrar).
     */
    suspend fun retryFailures(
        failures: List<SpotifyImportFailureUi>,
        onProgress: (SpotifyImportProgressUi) -> Unit = {},
    ): List<SpotifyImportFailureUi> =
        withContext(Dispatchers.IO) {
            if (failures.isEmpty()) return@withContext emptyList()
            val skipped = failures.filterNot { it.isSongRetryable() }
            val retryable = failures.filter { it.isSongRetryable() }
            if (retryable.isEmpty()) return@withContext failures
            ensurePublicReadToken()
            val tracks = retryable.map { it.toSpotifyTrack() }
            val batch = matchTracks(
                sourceIndex = 0,
                sourceCount = 1,
                sourceTitle = context.getString(R.string.spotify_import_retry_progress),
                tracks = tracks,
                onProgress = onProgress,
            )
            if (batch.matched.isNotEmpty()) {
                insertMatchedIntoLibrary(batch.matched.map { it.metadata })
            }
            skipped + batch.failures
        }

    /** Track-shaped failures only — not followed artists, source-level errors, etc. */
    private fun SpotifyImportFailureUi.isSongRetryable(): Boolean {
        if (reason == SpotifyImportFailureReason.SOURCE_ERROR) return false
        // Followed-artist rows are written as title == artists and blank album.
        if (album.isBlank() && artists.equals(title, ignoreCase = true)) return false
        return true
    }

    /**
     * Writes a CSV of failed matches to cache. Header is FileSource-compatible
     * (`Title`,`Artists`) plus Album/SpotifyId/Reason for debugging.
     */
    fun writeFailuresCsv(failures: List<SpotifyImportFailureUi>): File {
        val rows = failures.map { f ->
            ImportFailureRow(
                title = f.title,
                artists = f.artists,
                album = f.album,
                source = "Spotify",
                reason = f.reason.name,
            )
        }
        return ImportFailuresCsv.write(context.cacheDir, rows, "spotify_import_failures")
    }

    private suspend fun insertMatchedIntoLibrary(tracks: List<MediaMetadata>) {
        database.withTransaction {
            val libraryNow = LocalDateTime.now()
            tracks.forEach { metadata ->
                val existing = getSongByIdBlocking(metadata.id)?.song
                if (existing == null) {
                    insert(metadata) { song -> song.copy(inLibrary = libraryNow) }
                } else if (existing.inLibrary == null) {
                    update(existing.copy(inLibrary = libraryNow))
                }
            }
        }
    }

    private suspend fun matchTrack(
        track: SpotifyTrack,
        index: Int,
        strict: Boolean = false,
        thorough: Boolean = false,
        otherLengthsMs: List<Long?>? = null,
    ): MatchResult {
        // Local Spotify files have no YouTube counterpart; skip without searching.
        if (track.isLocal) {
            return MatchResult.Failure(SpotifyImportFailureReason.UNAVAILABLE)
        }

        val primaryQuery = SpotifyMapper.buildSearchQuery(track)
        val primary = searchAndScore(track, index, primaryQuery, strict = strict)
        if (primary is MatchResult.Success) return primary
        if (primary is MatchResult.Failure &&
            primary.reason != SpotifyImportFailureReason.LOW_SCORE &&
            primary.reason != SpotifyImportFailureReason.NO_CANDIDATES
        ) {
            return primary
        }

        val alternateQuery = SpotifyMapper.buildAlternateSearchQuery(track)
        val alternate = if (alternateQuery != primaryQuery) {
            searchAndScore(track, index, alternateQuery, strict = strict)
        } else {
            primary
        }
        if (alternate is MatchResult.Success) return alternate
        // [thorough] (an artist-page list, owner 2026-12-03 «a toda costa»): a search that went unanswered is not «not on YouTube Music»;
        // the list asks again later. Then the cleaned title ([ListTrackQueries]) as a song, and the videos for both texts.
        if (thorough && alternate.isTransient()) return alternate
        val cleanedQuery = if (thorough) {
            ListTrackQueries.cleanedQuery(track.name, track.artists.firstOrNull()?.name)?.takeIf { it != primaryQuery && it != alternateQuery }
        } else {
            null
        }
        if (cleanedQuery != null) {
            val cleaned = searchAndScore(track, index, cleanedQuery, strict = strict)
            if (cleaned is MatchResult.Success || cleaned.isTransient()) return cleaned
        }

        // Both song-filtered passes came up empty/low-score. YouTube Music sometimes classifies the
        // real match as a Video (lyric videos, unusual distribution) — FILTER_SONG never surfaces it
        // as a candidate, but a manual search (no type filter) does find it. Only tried once both
        // song attempts already failed, so this never widens what a confident song match accepts.
        // [thorough] also takes an uploaded video of that very track when nothing official is there ([UploadedVideoMatch]) — unless the
        // caller asks for official songs only ([UploadedVideoMatch.Allowed]).
        val uploads = thorough && kotlin.coroutines.coroutineContext[UploadedVideoMatch.Allowed]?.allowed != false
        return videoPasses(track, index, primaryQuery, cleanedQuery, strict, thorough, uploads, otherLengthsMs) ?: alternate
    }

    /**
     * The video searches for [track] ([primaryQuery], then [cleanedQuery]): an official video in either first; only then, when
     * [uploads], an upload of that very track among every video they brought ([UploadedVideoMatch]; review fix: a user's upload in the
     * first search no longer comes before the official video the cleaned title finds). Null when none is it.
     */
    private suspend fun videoPasses(
        track: SpotifyTrack,
        index: Int,
        primaryQuery: String,
        cleanedQuery: String?,
        strict: Boolean,
        thorough: Boolean,
        uploads: Boolean,
        otherLengthsMs: List<Long?>?,
    ): MatchResult? {
        val seen = ArrayList<SongItem>()
        val video = searchAndScore(track, index, primaryQuery, filter = YouTube.SearchFilter.FILTER_VIDEO, strict = strict, collect = seen)
        if (video is MatchResult.Success) return video
        if (thorough && video.isTransient()) return video
        if (cleanedQuery != null) {
            val cleanedVideo = searchAndScore(track, index, cleanedQuery, filter = YouTube.SearchFilter.FILTER_VIDEO, strict = strict, collect = seen)
            if (cleanedVideo is MatchResult.Success || cleanedVideo.isTransient()) return cleanedVideo
        }
        if (!uploads) return null
        val upload = UploadedVideoMatch.pick(
            title = track.name,
            artists = track.artists.map { it.name },
            // Review fix: only a release list (its other lengths given) has an album uploads may be titled as; a playlist track's album
            // is no such guard.
            album = track.album?.name?.takeIf { otherLengthsMs != null },
            durationMs = track.durationMs.takeIf { it > 0 }?.toLong(),
            candidates = seen.distinctBy { it.id },
            otherLengthsMs = otherLengthsMs.orEmpty(),
        ) ?: return null
        return MatchResult.Success(MatchedTrack(index = index, metadata = upload.toMediaMetadata()))
    }

    private fun MatchResult.isTransient(): Boolean =
        this is MatchResult.Failure &&
            (reason == SpotifyImportFailureReason.SEARCH_ERROR || reason == SpotifyImportFailureReason.RATE_LIMIT)

    /** What [matchListTrack] found for one song of an artist-page list. */
    sealed interface ListMatch {
        data class Found(val metadata: MediaMetadata) : ListMatch

        /** Looked for with every search and not on YouTube Music (as far as the strict matching can tell). */
        data object Missing : ListMatch

        /** A search went unanswered (network, rate limit): not a verdict, ask again later. */
        data object Retry : ListMatch
    }

    /**
     * Owner 2026-12-03: one song of an artist-page list ([iad1tya.echo.music.viewmodels.ArtistListResolver]) on YouTube Music, «a toda
     * costa»: first the user's own library (no request; same strict matching), then the searches of [matchTrack] with [thorough] on.
     * The caller holds the search permit. Cancellation is passed on; nothing is logged (titles are user data). [videosOnly] (review
     * fix, rule 7): a release's last resort — the song searches already answered «not there» in its official-only pass, so only the
     * video searches run, users' uploads allowed ([videoPasses]).
     */
    suspend fun matchListTrack(track: SpotifyTrack, otherLengthsMs: List<Long?>? = null, videosOnly: Boolean = false): ListMatch {
        if (track.isLocal || track.name.isBlank()) return ListMatch.Missing
        if (!videosOnly) libraryMatch(track)?.let { return ListMatch.Found(it) }
        val result = try {
            if (videosOnly) {
                val primaryQuery = SpotifyMapper.buildSearchQuery(track)
                val cleanedQuery = ListTrackQueries.cleanedQuery(track.name, track.artists.firstOrNull()?.name)?.takeIf { it != primaryQuery }
                videoPasses(track, 0, primaryQuery, cleanedQuery, strict = true, thorough = true, uploads = true, otherLengthsMs = otherLengthsMs)
                    ?: MatchResult.Failure(SpotifyImportFailureReason.LOW_SCORE)
            } else {
                matchTrack(track, 0, strict = true, thorough = true, otherLengthsMs = otherLengthsMs)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            reportException(error)
            MatchResult.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
        }
        return when {
            result is MatchResult.Success -> ListMatch.Found(result.matched.metadata)
            result.isTransient() -> ListMatch.Retry
            else -> ListMatch.Missing
        }
    }

    /**
     * Owner 2026-12-05 («busques todas las maneras posibles de completarlas»): two more searches for a track of a list the user opened
     * that [matchListTrack] did not find — the second page of its song search, then the song search «title album»
     * ([ListTrackQueries.albumQuery]). The same strict matching decides ([searchAndScore]); the caller holds the search permit.
     */
    suspend fun matchListTrackMore(track: SpotifyTrack): ListMatch {
        if (track.isLocal || track.name.isBlank()) return ListMatch.Missing
        val result = try {
            val paged = searchAndScore(track, 0, SpotifyMapper.buildSearchQuery(track), strict = true, secondPage = true)
            val albumQuery = ListTrackQueries.albumQuery(track.name, track.album?.name)
            if (paged is MatchResult.Success || paged.isTransient() || albumQuery == null) paged else searchAndScore(track, 0, albumQuery, strict = true)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            reportException(error)
            MatchResult.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
        }
        return when {
            result is MatchResult.Success -> ListMatch.Found(result.matched.metadata)
            result.isTransient() -> ListMatch.Retry
            else -> ListMatch.Missing
        }
    }

    /** The song of the user's library (not a local file nor an upload) the strict matching takes for [track]; null when none is. */
    private suspend fun libraryMatch(track: SpotifyTrack): MediaMetadata? {
        val title = ListTrackQueries.cleanTitle(track.name).take(MAX_LIBRARY_QUERY_CHARS)
        if (title.isBlank()) return null
        val local = runCatching { database.searchSongs(title, MAX_LIBRARY_CANDIDATES).first() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
            ?.filter { !it.song.isLocal && !it.song.isUploaded }
            .orEmpty()
        if (local.isEmpty()) return null
        return SpotifyTrackMatcher.pick(
            com.aura.migration.model.SourceTrack(
                title = track.name,
                artists = track.artists.map { it.name },
                album = track.album?.name?.takeIf { it.isNotBlank() },
                durationMs = track.durationMs.takeIf { it > 0 }?.toLong(),
            ),
            local.map { song ->
                song to com.aura.migration.model.YtmCandidate(
                    videoId = song.id,
                    title = song.song.title,
                    artists = song.artists.map { it.name },
                    album = song.song.albumName ?: song.album?.title,
                    durationMs = song.song.duration.takeIf { it > 0 }?.let { it * 1_000L },
                    isSong = !song.song.isVideo,
                )
            },
        )?.toMediaMetadata()
    }

    private suspend fun searchAndScore(
        track: SpotifyTrack,
        index: Int,
        query: String,
        filter: YouTube.SearchFilter = YouTube.SearchFilter.FILTER_SONG,
        strict: Boolean = false,
        /** Gets every candidate the search brought (the uploads' last pass picks among them: [videoPasses]). */
        collect: MutableList<SongItem>? = null,
        /** The results past the first screenful are candidates too ([matchListTrackMore]). */
        secondPage: Boolean = false,
    ): MatchResult {
        val searchResult = searchWithRateLimitBackoff {
            YouTube.search(
                query = query,
                filter = filter,
            )
        }.getOrElse { error ->
            if (error is CancellationException) {
                throw error
            }
            return if (error.isRateLimited()) {
                MatchResult.Failure(SpotifyImportFailureReason.RATE_LIMIT)
            } else {
                MatchResult.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
            }
        }
        val more = searchResult.continuation?.takeIf { secondPage }?.let { continuation ->
            searchWithRateLimitBackoff { YouTube.searchContinuation(continuation) }.getOrElse { error ->
                if (error is CancellationException) {
                    throw error
                }
                return MatchResult.Failure(if (error.isRateLimited()) SpotifyImportFailureReason.RATE_LIMIT else SpotifyImportFailureReason.SEARCH_ERROR)
            }
        }
        val candidates = (searchResult.items + more?.items.orEmpty())
            .filterIsInstance<SongItem>()
            .distinctBy { it.id }
        collect?.addAll(candidates)

        // Row 832: the import (library sync) only takes the song the track really is — strict migration Scorer, see
        // SpotifyTrackMatcher. Row 846: external links too; the lenient score below is only reached with strict = false.
        if (strict && candidates.isNotEmpty()) {
            val picked = SpotifyTrackMatcher.pick(
                com.aura.migration.model.SourceTrack(
                    title = track.name,
                    artists = track.artists.map { it.name },
                    album = track.album?.name?.takeIf { it.isNotBlank() },
                    durationMs = track.durationMs.takeIf { it > 0 }?.toLong(),
                ),
                candidates.map { candidate ->
                    candidate to com.aura.migration.model.YtmCandidate(
                        videoId = candidate.id,
                        title = candidate.title,
                        artists = candidate.artists.map { it.name },
                        album = candidate.album?.name,
                        durationMs = candidate.duration?.let { it * 1_000L },
                        isSong = filter == YouTube.SearchFilter.FILTER_SONG,
                    )
                },
            ) ?: return MatchResult.Failure(SpotifyImportFailureReason.LOW_SCORE)
            return MatchResult.Success(MatchedTrack(index = index, metadata = picked.toMediaMetadata()))
        }

        // Pure-CPU scoring — safe to run in parallel across tracks, so no mutex. maxByOrNull
        // returns the best (highest-scoring) candidate; the MIN_MATCH_SCORE floor below rejects
        // the "least-bad wrong song".
        val best = candidates
            .map { candidate ->
                candidate to SpotifyMapper.matchScore(
                    spotifyTitle = track.name,
                    spotifyArtists = track.artists.map { it.name },
                    spotifyDurationMs = track.durationMs,
                    candidateTitle = candidate.title,
                    candidateArtists = candidate.artists.map { it.name },
                    candidateDurationSec = candidate.duration,
                )
            }
            .maxByOrNull { it.second }
            ?: return MatchResult.Failure(SpotifyImportFailureReason.NO_CANDIDATES)

        // Quality gate: maxByOrNull always returns the "least-bad" candidate, so without a floor
        // a completely wrong song was still counted as imported. Below the floor we treat the
        // track as unmatched rather than import a wrong song.
        val (bestCandidate, bestScore) = best
        if (bestScore < MIN_MATCH_SCORE) {
            return MatchResult.Failure(SpotifyImportFailureReason.LOW_SCORE)
        }

        return MatchResult.Success(
            MatchedTrack(index = index, metadata = bestCandidate.toMediaMetadata()),
        )
    }

    /**
     * Finds the YouTube Music song for each track described by an external link (Spotify, Deezer, Apple
     * Music, Tidal…), with the same strict matching the Spotify import uses (registry row 846: SpotifyTrackMatcher, so
     * RecordingMatcher's same-recording rules). Order is kept; a track with no trustworthy match is null. At most [limit]
     * tracks are matched. [backgroundLimit]: the artist page's background matching
     * ([iad1tya.echo.music.viewmodels.ArtistListResolver.backgroundSearches]) — its tracks share that limit instead of
     * [MAX_CONCURRENT_MATCHES], and its tally of misses stays out of app.log (it runs unasked on every artist opened).
     */
    suspend fun matchExternalTracks(tracks: List<SpotifyTrack>, limit: Int = 100, backgroundLimit: Semaphore? = null): List<MediaMetadata?> =
        coroutineScope {
            val semaphore = backgroundLimit ?: Semaphore(MAX_CONCURRENT_MATCHES)
            val results = tracks.take(limit).mapIndexed { index, track ->
                async {
                    semaphore.withPermit {
                        try {
                            matchTrack(track, index, strict = true)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Throwable) {
                            reportException(error)
                            MatchResult.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
                        }
                    }
                }
            }.awaitAll()
            // A silent null miss (no exception, just "nothing good enough") used to leave the exact
            // same "no encontrado" with zero trace of WHY — no titles/artists here (regla 4 de
            // AGENTS.md), just a tally by reason, so a real network/rate-limit run of misses reads
            // differently in app.log from a run of genuine no-candidates/low-score misses.
            val misses = results.filterIsInstance<MatchResult.Failure>()
            if (misses.isNotEmpty() && backgroundLimit == null) {
                timber.log.Timber.i(
                    "EXTERNAL_LINK_MATCH misses=%d/%d reasons=%s",
                    misses.size,
                    results.size,
                    misses.groupingBy { it.reason }.eachCount(),
                )
            } else if (misses.isNotEmpty()) {
                timber.log.Timber.d(
                    "EXTERNAL_LINK_MATCH background misses=%d/%d reasons=%s",
                    misses.size,
                    results.size,
                    misses.groupingBy { it.reason }.eachCount(),
                )
            }
            results.map { (it as? MatchResult.Success)?.matched?.metadata }
        }

    /** Makes sure a Spotify token exists for reading public albums/playlists: the session one, else anonymous. */
    suspend fun ensureSpotifyReadToken(): Boolean {
        if (restoreSession().isAuthenticated) return true
        return refreshAnonymousToken().isSuccess
    }

    private fun SpotifyTrack.toFailureUi(reason: SpotifyImportFailureReason): SpotifyImportFailureUi =
        SpotifyImportFailureUi(
            title = name,
            artists = artists.joinToString("; ") { it.name },
            album = album?.name.orEmpty(),
            spotifyId = id,
            reason = reason,
        )

    private fun SpotifyImportFailureUi.toSpotifyTrack(): SpotifyTrack =
        SpotifyTrack(
            id = spotifyId.ifBlank { "retry_${title.hashCode()}" },
            name = title,
            artists = artists.split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { SpotifySimpleArtist(name = it) }
                .ifEmpty { listOf(SpotifySimpleArtist(name = artists)) },
            album = album.takeIf { it.isNotBlank() }?.let { SpotifySimpleAlbum(name = it) },
        )

    // ── Followed artists ────────────────────────────────────────────────

    /**
     * Imports the user's followed Spotify artists: for each one, finds the
     * matching YouTube Music artist and follows it in Aura only (the account is
     * subscribed later, and only once the user confirms it — registry #646).
     * Reports progress per artist and returns a summary where
     * "imported" = successfully matched + bookmarked artists.
     */
    private suspend fun importFollowedArtists(
        sourceIndex: Int,
        sourceCount: Int,
        source: SpotifyImportSource.FollowedArtists,
        onProgress: (SpotifyImportProgressUi) -> Unit,
    ): SpotifyImportSourceSummaryUi {
        val artists = fetchAllFollowedArtists()
        if (artists.isEmpty()) {
            onProgress(
                SpotifyImportProgressUi(
                    sourceTitle = source.title,
                    completedSources = sourceIndex + 1,
                    totalSources = sourceCount,
                    matchedTracks = 0,
                    totalTracks = 0,
                    percent = progressPercent(sourceIndex + 1, sourceCount, 0, 0),
                ),
            )
            return SpotifyImportSourceSummaryUi(
                title = source.title,
                totalTracks = 0,
                importedTracks = 0,
                failedTracks = 0,
                accountTotalTracks = source.trackCount,
            )
        }

        val completed = AtomicInteger(0)
        val imported = AtomicInteger(0)
        val failures = java.util.Collections.synchronizedList(ArrayList<SpotifyImportFailureUi>())
        // Row 830: an artist the user removed on YouTube comes back unfollowed in Aura (ArtistSyncPolicy.followsGoneFromAccount clears
        // the follow without an unfollow marker), and every pass used to follow it again. Each Google account keeps the Spotify ids a
        // pass already handled; one of those is followed again only when no row for it is stored (matchAndFollowArtistDetailed).
        val prefs = context.dataStore.data.first()
        val importedKey = spotifyImportedArtistIdsKey(SpotifyExactImportPolicy.accountTag(ImportFollowsAccounts.tagOf(prefs[AccountEmailKey])))
        val alreadyImported = prefs[importedKey].orEmpty()
        val handled = java.util.Collections.synchronizedList(ArrayList<String>())
        timber.log.Timber.i(
            "ARTIST_IMPORT_PASS listed=%d new=%d",
            artists.size,
            artists.count { SpotifyExactImportPolicy.isNewSinceLastPass(it.id, alreadyImported) },
        )
        try {
            coroutineScope {
                val semaphore = Semaphore(MAX_CONCURRENT_MATCHES)
                artists.map { artist ->
                    async {
                        semaphore.withPermit {
                            val followResult =
                                try {
                                    matchAndFollowArtistDetailed(
                                        artist,
                                        handledEarlier = !SpotifyExactImportPolicy.isNewSinceLastPass(artist.id, alreadyImported),
                                    )
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Throwable) {
                                    reportException(error)
                                    ItemMatchOutcome.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
                                }
                            when (followResult) {
                                is ItemMatchOutcome.Success -> {
                                    imported.incrementAndGet()
                                    handled += artist.id
                                }
                                is ItemMatchOutcome.Failure -> failures += SpotifyImportFailureUi(
                                    title = artist.name,
                                    artists = artist.name,
                                    album = "",
                                    spotifyId = artist.id,
                                    reason = followResult.reason,
                                )
                            }
                            val completedCount = completed.incrementAndGet()
                            onProgress(
                                SpotifyImportProgressUi(
                                    sourceTitle = source.title,
                                    completedSources = sourceIndex,
                                    totalSources = sourceCount,
                                    matchedTracks = completedCount,
                                    totalTracks = artists.size,
                                    percent = progressPercent(sourceIndex, sourceCount, completedCount, artists.size),
                                ),
                            )
                        }
                    }
                }.awaitAll()
            }
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    context.dataStore.edit {
                        it[importedKey] = SpotifyExactImportPolicy.importedAfterPass(
                            previous = it[importedKey].orEmpty(),
                            listedNow = artists.map { artist -> artist.id },
                            handledNow = handled.toList(),
                        )
                    }
                }.onFailure(::reportException)
            }
        }

        onProgress(
            SpotifyImportProgressUi(
                sourceTitle = source.title,
                completedSources = sourceIndex + 1,
                totalSources = sourceCount,
                matchedTracks = imported.get(),
                totalTracks = artists.size,
                percent = progressPercent(sourceIndex + 1, sourceCount, 0, 0),
            ),
        )

        return SpotifyImportSourceSummaryUi(
            title = source.title,
            totalTracks = artists.size,
            importedTracks = imported.get(),
            failedTracks = failures.size,
            accountTotalTracks = source.trackCount,
            failures = failures.toList(),
        )
    }

    private suspend fun fetchAllFollowedArtists(): List<SpotifyArtist> {
        val artists = ArrayList<SpotifyArtist>()
        var offset = 0
        val limit = 50

        while (true) {
            val page = spotifyCallWithTokenRetry {
                Spotify.myArtists(limit = limit, offset = offset).getOrThrow()
            }
            // Terminate/advance on the RAW page size, never the post-filter list:
            // myArtists drops foreign-typed / unparseable rows, so a full 50-row page
            // can parse to <50 artists and would otherwise look "short", cutting
            // pagination off early and dropping every later artist. Same fix as
            // fetchAllPlaylists / fetchAllTracks.
            if (page.rawCount == 0) break
            artists += page.items.filter { it.name.isNotBlank() }
            offset += page.rawCount
            if (offset >= page.total || page.rawCount < limit) break
        }

        return artists
    }

    /**
     * Searches YouTube Music for [spotifyArtist], takes the ONE channel whose
     * normalized name is identical (none if two channels share it), then upserts it as a followed [ArtistEntity].
     * The YouTube subscribe is left to the library upload pass. Success when the
     * artist was matched and followed locally, or the user had unfollowed it, or [handledEarlier] and a row for it is still stored.
     */
    private suspend fun matchAndFollowArtistDetailed(spotifyArtist: SpotifyArtist, handledEarlier: Boolean): ItemMatchOutcome {
        val searchResult = searchWithRateLimitBackoff {
            YouTube.search(
                query = spotifyArtist.name,
                filter = YouTube.SearchFilter.FILTER_ARTIST,
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            return if (error.isRateLimited()) {
                ItemMatchOutcome.Failure(SpotifyImportFailureReason.RATE_LIMIT)
            } else {
                ItemMatchOutcome.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
            }
        }

        val name = ArtistNameMatching.normalize(spotifyArtist.name)
        val exactMatches = searchResult.items
            .filterIsInstance<ArtistItem>()
            .filter { name.isNotEmpty() && name == ArtistNameMatching.normalize(it.title) }
        // Row 830: two different channels with exactly this name are namesakes — following the first one followed a stranger.
        // Not followed; it goes to the failures list like an artist that was not found.
        if (SpotifyExactImportPolicy.isAmbiguousArtist(exactMatches.map { it.id })) {
            return ItemMatchOutcome.Failure(SpotifyImportFailureReason.LOW_SCORE)
        }
        val match = exactMatches.firstOrNull()
            ?: return ItemMatchOutcome.Failure(SpotifyImportFailureReason.NO_CANDIDATES)

        // Resolve the real channel id the same way SyncUtils does: search-result
        // ArtistItems carry channelId == null and a browse id that is often not a
        // channel id, so subscribeChannel() would silently no-op on it. Prefer the
        // explicit channelId, then a browse id that already looks like a channel id
        // ("UC..."), otherwise resolve it via YouTube.getChannelId (returns "" on
        // failure). Stay tolerant: on any failure we still bookmark locally below.
        val channelId = match.channelId
            ?: if (match.id.startsWith("UC")) {
                match.id
            } else {
                runCatching { YouTube.getChannelId(match.id) }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: ""
            }
        val thumbnail = match.thumbnail
        val existing = database.artist(match.id).first()?.artist
        if (existing?.unfollowedByUserAt != null) return ItemMatchOutcome.Success
        // Row 830: the user's unfollow can sit on another spelling of this channel (UC… / MPLAUC…, row 716); any of them keeps it.
        val spellings = SpotifyExactImportPolicy.storedSpellings(match.id, channelId)
        if (database.getArtistEntitiesByIds(spellings).any { it.unfollowedByUserAt != null }) return ItemMatchOutcome.Success
        // Row 830: an artist an earlier pass handled is followed again only when no row for any spelling survives (a backup from
        // before the import was restored); a stored row that is not followed is the user's removal, and it stays removed.
        if (handledEarlier && (existing != null || database.getArtistEntitiesByIds(spellings).isNotEmpty())) return ItemMatchOutcome.Success
        // Recorded before the follow is written, so the upload pass never sees the follow without it.
        if (existing?.followedByUserAt == null) {
            context.dataStore.edit {
                it[ImportFollowsAwaitingConfirmKey] = it[ImportFollowsAwaitingConfirmKey].orEmpty() + match.id
                it[ImportFollowsWrittenByImportKey] = it[ImportFollowsWrittenByImportKey].orEmpty() + match.id
            }
        }

        database.withTransaction {
            val now = LocalDateTime.now()
            if (existing == null) {
                insert(
                    ArtistEntity(
                        id = match.id,
                        name = match.title,
                        thumbnailUrl = thumbnail,
                        channelId = channelId,
                        bookmarkedAt = now,
                        // DELIBERATE follow: this artist came from Spotify's "followed artists" list,
                        // which the user explicitly selected as an import source. This writes the follow
                        // in Aura only; the import never subscribes the account. The upload pass skips it
                        // while it sits in ImportFollowsAwaitingConfirmKey (above) and subscribes it only
                        // if the user picks «Suscribir» on the sync screen (registry #646).
                        followedByUserAt = now,
                    ),
                )
            } else {
                update(
                    existing.copy(
                        name = match.title,
                        thumbnailUrl = thumbnail ?: existing.thumbnailUrl,
                        channelId = channelId,
                        bookmarkedAt = existing.bookmarkedAt ?: now,
                        followedByUserAt = existing.followedByUserAt ?: now,
                        lastUpdateTime = now,
                    ),
                )
            }
        }

        // A follow written in Aura only by the Spotify import — never an account subscribe (registry
        // #646). heldForConfirm=true when this import followed the artist for the first time, so it
        // waits for the user's choice on the sync screen. No name or id (AGENTS rule 4): the timestamp
        // is what correlates it with an «I was subscribed to an artist I never followed» report.
        timber.log.Timber.i("ARTIST_IMPORT_LOCAL_FOLLOW heldForConfirm=${existing?.followedByUserAt == null}")

        return ItemMatchOutcome.Success
    }

    private suspend fun importSavedAlbums(
        sourceIndex: Int,
        sourceCount: Int,
        source: SpotifyImportSource.SavedAlbums,
        onProgress: (SpotifyImportProgressUi) -> Unit,
    ): SpotifyImportSourceSummaryUi {
        val albums = fetchAllSavedAlbums()
        if (albums.isEmpty()) {
            onProgress(
                SpotifyImportProgressUi(
                    sourceTitle = source.title,
                    completedSources = sourceIndex + 1,
                    totalSources = sourceCount,
                    matchedTracks = 0,
                    totalTracks = 0,
                    percent = progressPercent(sourceIndex + 1, sourceCount, 0, 0),
                ),
            )
            return SpotifyImportSourceSummaryUi(source.title, 0, 0, 0, source.trackCount)
        }

        val completed = AtomicInteger(0)
        val imported = AtomicInteger(0)
        val failures = java.util.Collections.synchronizedList(ArrayList<SpotifyImportFailureUi>())
        coroutineScope {
            val semaphore = Semaphore(MAX_CONCURRENT_MATCHES)
            albums.map { album ->
                async {
                    semaphore.withPermit {
                        val outcome =
                            try {
                                matchAndBookmarkAlbumDetailed(album)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Throwable) {
                                reportException(error)
                                ItemMatchOutcome.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
                            }
                        when (outcome) {
                            is ItemMatchOutcome.Success -> imported.incrementAndGet()
                            is ItemMatchOutcome.Failure -> failures += SpotifyImportFailureUi(
                                title = album.name,
                                artists = album.artists.joinToString("; ") { it.name },
                                album = album.name,
                                spotifyId = album.id,
                                reason = outcome.reason,
                            )
                        }
                        val completedCount = completed.incrementAndGet()
                        onProgress(
                            SpotifyImportProgressUi(
                                sourceTitle = source.title,
                                completedSources = sourceIndex,
                                totalSources = sourceCount,
                                matchedTracks = completedCount,
                                totalTracks = albums.size,
                                percent = progressPercent(sourceIndex, sourceCount, completedCount, albums.size),
                            ),
                        )
                    }
                }
            }.awaitAll()
        }

        onProgress(
            SpotifyImportProgressUi(
                sourceTitle = source.title,
                completedSources = sourceIndex + 1,
                totalSources = sourceCount,
                matchedTracks = imported.get(),
                totalTracks = albums.size,
                percent = progressPercent(sourceIndex + 1, sourceCount, 0, 0),
            ),
        )

        return SpotifyImportSourceSummaryUi(
            title = source.title,
            totalTracks = albums.size,
            importedTracks = imported.get(),
            failedTracks = failures.size,
            accountTotalTracks = source.trackCount,
            failures = failures.toList(),
        )
    }

    private suspend fun fetchAllSavedAlbums(): List<SpotifyAlbum> {
        val albums = ArrayList<SpotifyAlbum>()
        var offset = 0
        val limit = 50
        while (true) {
            val page = spotifyCallWithTokenRetry {
                Spotify.mySavedAlbums(limit = limit, offset = offset).getOrThrow()
            }
            // Terminate/advance on the RAW page size, never the post-filter list:
            // mySavedAlbums drops foreign-typed / unparseable rows, so a full 50-row
            // page can parse to <50 albums and would otherwise look "short", cutting
            // pagination off early and dropping every later album. Same fix as
            // fetchAllPlaylists / fetchAllTracks.
            if (page.rawCount == 0) break
            albums += page.items.filter { it.name.isNotBlank() }
            offset += page.rawCount
            if (offset >= page.total || page.rawCount < limit) break
        }
        return albums
    }

    /**
     * Searches YouTube Music for [spotifyAlbum] (album + artist), picks the first result with the same title and artist,
     * and upserts it as a bookmarked [AlbumEntity] so it appears under Favorite Albums.
     */
    private suspend fun matchAndBookmarkAlbumDetailed(spotifyAlbum: SpotifyAlbum): ItemMatchOutcome {
        val artistName = spotifyAlbum.artists.firstOrNull()?.name.orEmpty()
        val query = listOf(spotifyAlbum.name, artistName).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return ItemMatchOutcome.Failure(SpotifyImportFailureReason.UNAVAILABLE)

        val searchResult = searchWithRateLimitBackoff {
            YouTube.search(
                query = query,
                filter = YouTube.SearchFilter.FILTER_ALBUM,
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            return if (error.isRateLimited()) {
                ItemMatchOutcome.Failure(SpotifyImportFailureReason.RATE_LIMIT)
            } else {
                ItemMatchOutcome.Failure(SpotifyImportFailureReason.SEARCH_ERROR)
            }
        }

        val match = searchResult.items
            .filterIsInstance<AlbumItem>()
            .firstOrNull { item ->
                // Row 830: equal normalized title AND one of the same artists; a «contains» title alone saved other artists' albums.
                SpotifyExactImportPolicy.isSameAlbum(
                    spotifyTitle = spotifyAlbum.name,
                    spotifyArtists = spotifyAlbum.artists.map { it.name },
                    youTubeTitle = item.title,
                    youTubeArtists = item.artists.orEmpty().map { it.name },
                )
            } ?: return ItemMatchOutcome.Failure(SpotifyImportFailureReason.NO_CANDIDATES)

        val existing = database.album(match.id).first()?.album

        database.withTransaction {
            val now = LocalDateTime.now()
            if (existing == null) {
                insert(
                    AlbumEntity(
                        id = match.id,
                        playlistId = match.playlistId,
                        title = match.title,
                        thumbnailUrl = match.thumbnail,
                        songCount = 0,
                        duration = 0,
                        explicit = match.explicit,
                        lastUpdateTime = now,
                        bookmarkedAt = now,
                    ),
                )
            } else {
                update(
                    existing.copy(
                        bookmarkedAt = existing.bookmarkedAt ?: now,
                        lastUpdateTime = now,
                    ),
                )
            }
        }

        return ItemMatchOutcome.Success
    }

    private suspend fun mirrorPlaylist(
        source: SpotifyImportSource,
        tracks: List<MediaMetadata>,
        likedIds: Set<String> = emptySet(),
    ) {
        database.withTransaction {
            val existing = getPlaylistById(source.localPlaylistId)
            // Row 833: an empty source (or one where nothing matched) never creates a new, empty playlist.
            if (existing == null && tracks.isEmpty()) return@withTransaction
            val now = LocalDateTime.now()
            val entity =
                existing?.playlist?.copy(
                    name = source.title,
                    bookmarkedAt = existing.playlist.bookmarkedAt ?: now,
                    lastUpdateTime = now,
                    thumbnailUrl = source.thumbnailUrl,
                    isEditable = true,
                ) ?: PlaylistEntity(
                    id = source.localPlaylistId,
                    name = source.title,
                    bookmarkedAt = now,
                    lastUpdateTime = now,
                    thumbnailUrl = source.thumbnailUrl,
                    isEditable = true,
                )

            if (existing == null) {
                insert(entity)
            } else {
                update(entity)
            }

            val libraryNow = LocalDateTime.now()
            // Spotify "Liked Songs" → mark each NEW matched track ([likedIds], row 832) as liked so it lands
            // in the app's Liked Songs (not only in a mirror playlist).
            tracks.forEach { metadata ->
                val markLiked = metadata.id in likedIds
                // Read once: branch on existence to avoid a redundant SELECT per song.
                val existing = getSongByIdBlocking(metadata.id)?.song
                if (existing == null) {
                    // New song: insert (also links artists) with inLibrary already set.
                    insert(metadata) { song ->
                        song.copy(
                            inLibrary = libraryNow,
                            liked = song.liked || markLiked,
                            likedDate = if (markLiked && !song.liked) libraryNow else song.likedDate,
                        )
                    }
                } else if (existing.inLibrary == null || (markLiked && !existing.liked)) {
                    // Stamp inLibrary and/or mark liked.
                    update(
                        existing.copy(
                            inLibrary = existing.inLibrary ?: libraryNow,
                            liked = existing.liked || markLiked,
                            likedDate = if (markLiked && !existing.liked) libraryNow else existing.likedDate,
                        )
                    )
                }
            }

            // NON-DESTRUCTIVE: wipe and rebuild ONLY this source's mirror playlist (SPOTIFY_* id).
            // Auto-sync never calls a global Spotify wipe — other imported playlists stay intact.
            check(source.localPlaylistId.startsWith("SPOTIFY_")) {
                "Spotify import must only clear its own mirror playlist, never unrelated rows"
            }
            clearPlaylist(source.localPlaylistId)
            tracks.forEachIndexed { index, metadata ->
                insert(
                    PlaylistSongMap(
                        playlistId = source.localPlaylistId,
                        songId = metadata.id,
                        position = index,
                        setVideoId = metadata.setVideoId,
                    ),
                )
            }
            update(entity.copy(lastUpdateTime = now))
        }
    }

    private fun progressPercent(
        completedSources: Int,
        totalSources: Int,
        completedTracks: Int,
        totalTracks: Int,
    ): Int {
        if (totalSources <= 0) return 0
        val sourceProgress =
            if (totalTracks <= 0) {
                0f
            } else {
                completedTracks.toFloat() / totalTracks.toFloat()
            }
        return (((completedSources + sourceProgress) / totalSources.toFloat()) * 100f)
            .roundToInt()
            .coerceIn(0, 100)
    }

    private data class SpotifyTrackPage(
        // Non-null tracks kept for matching (nulls = local files / podcasts / unavailable).
        val items: List<SpotifyTrack>,
        // RAW number of items Spotify returned for this page, BEFORE null-filtering. Drives
        // pagination (offset advance + loop termination) so a null-heavy page can't truncate.
        val rawCount: Int,
        val total: Int,
    )

    private data class MatchedTrack(
        val index: Int,
        val metadata: MediaMetadata,
    )

    private data class MatchBatch(
        val matched: List<MatchedTrack>,
        val failures: List<SpotifyImportFailureUi>,
    )

    private sealed class MatchResult {
        data class Success(val matched: MatchedTrack) : MatchResult()
        data class Failure(val reason: SpotifyImportFailureReason) : MatchResult()
    }

    private sealed class ItemMatchOutcome {
        data object Success : ItemMatchOutcome()
        data class Failure(val reason: SpotifyImportFailureReason) : ItemMatchOutcome()
    }

    /**
     * Screen-side entry point for the full-screen Spotify login (2026-09-04): the login is now a
     * NavHost screen with no ViewModel of its own, so it reaches this @Singleton repository the
     * same way LoginScreen reaches MusicDatabase (EntryPoint.get(context) + applicationScope).
     */
    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface SpotifyImportRepositoryEntryPoint {
        fun spotifyImportRepository(): SpotifyImportRepository
    }

    companion object {
        fun get(context: android.content.Context): SpotifyImportRepository =
            dagger.hilt.android.EntryPointAccessors
                .fromApplication(context.applicationContext, SpotifyImportRepositoryEntryPoint::class.java)
                .spotifyImportRepository()

        // YouTube matching runs one search per track. A big library (4000+ liked songs) at high
        // concurrency trips YouTube's IP rate-limiter, which also throttles live-playback stream
        // resolution (the song-change "hangs for minutes" bug). We keep a moderate ceiling AND back
        // off exponentially on HTTP 429 (searchWithRateLimitBackoff), so bursts self-throttle instead
        // of hard-failing tracks — 5 balances speed vs. politeness (was a hard cap of 2).
        private const val MAX_CONCURRENT_MATCHES = 5

        // matchListTrack's library lookup: the LIKE text and how many of the user's songs it compares.
        private const val MAX_LIBRARY_QUERY_CHARS = 60
        private const val MAX_LIBRARY_CANDIDATES = 20
        private const val MAX_CONCURRENT_SPOTIFY_COUNT_REQUESTS = 4
        private const val TOKEN_EXPIRY_GRACE_MS = 60_000L

        // Exponential backoff for HTTP 429 (rate-limit) on YouTube searches: 1s → 2s → 4s → 8s,
        // capped at MAX_BACKOFF_MS, up to MAX_RATE_LIMIT_RETRIES retries before a final attempt.
        private const val INITIAL_BACKOFF_MS = 1_000L
        private const val MAX_BACKOFF_MS = 16_000L
        private const val MAX_RATE_LIMIT_RETRIES = 4

        // Minimum SpotifyMapper.matchScore for a YouTube candidate to count as a real match.
        // matchScore is in [0.0, 1.0] = title*0.45 + artist*0.35 + duration*0.20 (each sub-score
        // in [0,1]; unknown duration contributes a neutral 0.5 → 0.10 baseline). A genuine hit
        // clears this easily (e.g. title 0.6 + artist 0.5 + unknown-duration ≈ 0.55); noise where
        // title/artist barely overlap stays under it. Conservative on purpose: low enough not to
        // drop legitimate matches (differing feat./artist spellings, missing duration), high enough
        // to reject the "least-bad wrong song" that maxByOrNull would otherwise return.
        private const val MIN_MATCH_SCORE = 0.5
    }
}

data class SpotifyImportSession(
    val isAuthenticated: Boolean = false,
    val accountName: String = "",
    val accountAvatarUrl: String? = null,
)

/**
 * Extract a Spotify playlist id (22 base62 chars) from a share link, URI, or bare id. Handles:
 *   spotify:playlist:ID · https://open.spotify.com/playlist/ID?si=… · .../intl-es/playlist/ID · bare ID
 * Returns null when the input isn't a recognizable playlist reference.
 */
private val SPOTIFY_BARE_ID = Regex("[A-Za-z0-9]{22}")
private val SPOTIFY_PLAYLIST_REF = Regex("playlist[:/]([A-Za-z0-9]{22})")
private fun parseSpotifyPlaylistId(input: String): String? {
    val s = input.trim()
    if (s.isEmpty()) return null
    SPOTIFY_PLAYLIST_REF.find(s)?.let { return it.groupValues[1] }
    if (s.matches(SPOTIFY_BARE_ID)) return s
    return null
}

/** Row 830: the Spotify artist ids the «Artistas que sigues» import already handled, per Google account. */
internal fun spotifyImportedArtistIdsKey(accountTag: String) = stringSetPreferencesKey("spotify_imported_artist_ids@$accountTag")

sealed interface SpotifyImportSource {
    val id: String
    val title: String
    val subtitle: String
    val thumbnailUrl: String?
    val trackCount: Int?
    val localPlaylistId: String
    val type: SpotifyImportSourceType

    data class Playlist(
        val playlist: SpotifyPlaylist,
    ) : SpotifyImportSource {
        val spotifyId: String = playlist.id
        override val id: String = "playlist:${playlist.id}"
        override val title: String = playlist.name
        override val subtitle: String = playlist.owner?.displayName.orEmpty()
        override val thumbnailUrl: String? = SpotifyMapper.getPlaylistThumbnail(playlist)
        override val trackCount: Int? = playlist.tracks?.total
        override val localPlaylistId: String = "SPOTIFY_PLAYLIST_${playlist.id}"
        override val type: SpotifyImportSourceType = SpotifyImportSourceType.PLAYLIST
    }

    data class LikedSongs(
        override val title: String,
        override val trackCount: Int,
    ) : SpotifyImportSource {
        override val id: String = "liked_songs"
        override val subtitle: String = ""
        override val thumbnailUrl: String? = null
        override val localPlaylistId: String = "SPOTIFY_LIKED_SONGS"
        override val type: SpotifyImportSourceType = SpotifyImportSourceType.LIKED_SONGS
    }

    /**
     * The artists the user follows on Spotify. Imported by matching each one to a
     * YouTube Music artist channel and following it in Aura only (the account is
     * subscribed only once the user confirms it). [trackCount] carries the number of followed artists (reused by the
     * generic progress/summary UI as the item total). [localPlaylistId] is unused
     * for this source — followed artists are not mirrored into a playlist.
     */
    data class FollowedArtists(
        override val title: String,
        val artistCount: Int,
    ) : SpotifyImportSource {
        override val id: String = "followed_artists"
        override val subtitle: String = ""
        override val thumbnailUrl: String? = null
        override val trackCount: Int = artistCount
        override val localPlaylistId: String = "SPOTIFY_FOLLOWED_ARTISTS"
        override val type: SpotifyImportSourceType = SpotifyImportSourceType.ARTISTS
    }

    /**
     * The albums the user saved on Spotify. Imported by matching each one to a YouTube Music album
     * and bookmarking it locally, so they show up under Favorite Albums. [trackCount] carries the
     * album count (reused by the generic progress/summary UI). Not mirrored into a playlist.
     */
    data class SavedAlbums(
        override val title: String,
        val albumCount: Int,
    ) : SpotifyImportSource {
        override val id: String = "saved_albums"
        override val subtitle: String = ""
        override val thumbnailUrl: String? = null
        override val trackCount: Int = albumCount
        override val localPlaylistId: String = "SPOTIFY_SAVED_ALBUMS"
        override val type: SpotifyImportSourceType = SpotifyImportSourceType.SAVED_ALBUMS
    }
}
