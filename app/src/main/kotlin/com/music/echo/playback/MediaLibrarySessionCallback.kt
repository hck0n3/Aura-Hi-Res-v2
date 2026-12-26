

package iad1tya.echo.music.playback

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.MediaSessionConstants
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.extensions.toggleRepeatMode
import iad1tya.echo.music.localmedia.SupportedLocalAudio
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.utils.PlaybackLogLevel
import iad1tya.echo.music.utils.PlaybackLogManager
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import javax.inject.Inject

@androidx.annotation.OptIn(UnstableApi::class)
class MediaLibrarySessionCallback
@Inject
constructor(
    @ApplicationContext val context: Context,
    val database: MusicDatabase,
    val downloadUtil: DownloadUtil,
) : MediaLibrarySession.Callback {
    // SupervisorJob (not Job): a single browse request that throws (e.g. a DB read during a restore, or a
    // network hiccup in onGetChildren) must NOT cancel the whole callback scope — that permanently kills
    // every future browse → Android Auto gets empty/error and the app flickers in and out. With a
    // supervisor, one failed request is isolated and the rest keep working.
    private val scope = CoroutineScope(Dispatchers.Main) + SupervisorJob()
    lateinit var service: MusicService
    var toggleLike: () -> Unit = {}
    var toggleStartRadio: () -> Unit = {}
    var toggleLibrary: () -> Unit = {}

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        // Explicit accept-all (rows 12/26, row 335). NOT built on super.onConnect: from media3 1.11 the
        // default is a PLACEHOLDER with EMPTY session and player commands that media3 only fills in when
        // it gets it back unchanged — copying its empty sets here would give the notification, Android
        // Auto, Bluetooth, the lock screen and watches zero buttons, silently. These constants are what
        // the 1.10.1 default returned for a MediaLibrarySession, so this is identical on 1.10.1.
        return MediaSession.ConnectionResult.accept(
            MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(MediaSessionConstants.CommandToggleLike)
                .add(MediaSessionConstants.CommandToggleStartRadio)
                .add(MediaSessionConstants.CommandToggleLibrary)
                .add(MediaSessionConstants.CommandToggleShuffle)
                .add(MediaSessionConstants.CommandToggleRepeatMode)
                .build(),
            MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
        )
    }

    /**
     * #27 PHANTOM PLAYBACK veto. media3 routes EVERY controller-issued player command (Bluetooth/AVRCP/watch/
     * Android Auto/notification/headset button) through here BEFORE it reaches the player (MediaSessionStub →
     * MediaSessionImpl.onPlayerCommandRequestOnHandler): a non-RESULT_SUCCESS return makes media3 skip the
     * player task entirely — it never runs Util.handlePlayButtonAction → prepare()+play(). While a cold-restored
     * queue hasn't been genuinely engaged this process (service.awaitingFirstUserPlay), we REJECT external PLAY
     * (COMMAND_PLAY_PAUSE) so the restored-but-paused queue can't be cold-started by a stray/auto PLAY. The
     * app's OWN in-app play calls the ExoPlayer directly (PlayerConnection → service.player) and NEVER passes
     * through this callback, so normal playback is unaffected. The flag is cleared the instant the user engages.
     */
    override fun onPlayerCommandRequest(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        playerCommand: Int,
    ): Int {
        // Registry 848: a Listen Together guest cannot shuffle from outside the app either (a watch, the car, another controller).
        if (playerCommand == androidx.media3.common.Player.COMMAND_SET_SHUFFLE_MODE && refusesGuestShuffle()) {
            return SessionResult.RESULT_ERROR_PERMISSION_DENIED
        }
        // Registry 786: external next / previous / seek obey remote mode and the Listen Together guest lock, like the in-app buttons.
        val transport = ExternalTransportPolicy.kindOf(playerCommand)
        if (transport != null && this::service.isInitialized) {
            val guest = runCatching { service.listenTogetherManager.shouldBlockPlaybackChanges() }.getOrDefault(false)
            val route = ExternalTransportPolicy.route(transport, guest, iad1tya.echo.music.devicesync.RemotePlayback.active)
            val sent = when (route) {
                ExternalTransportPolicy.Route.LOCAL -> false
                ExternalTransportPolicy.Route.REFUSE_GUEST, ExternalTransportPolicy.Route.REFUSE_REMOTE -> true
                ExternalTransportPolicy.Route.REMOTE ->
                    if (transport == ExternalTransportPolicy.Kind.NEXT) iad1tya.echo.music.devicesync.RemotePlayback.next()
                    else iad1tya.echo.music.devicesync.RemotePlayback.previous()
            }
            if (sent) {
                if (controller.packageName == service.packageName) service.carKeysPending = 0 // row 1950: no song change here
                timber.log.Timber.tag("PLAYBACK").i(
                    "START_CAUSE=external_%s_%s from=%s", transport.name.lowercase(), route.name.lowercase(), controller.packageName,
                )
                return SessionResult.RESULT_ERROR_PERMISSION_DENIED
            }
        }
        // Row 1451: a next / previous from outside (notification, headset, watch, cover screen, car) that this phone plays itself
        // left no line in the shared log, so a song change with no ACT line before it could not be told from one the app made.
        if (transport != null && transport != ExternalTransportPolicy.Kind.SEEK && this::service.isInitialized) {
            timber.log.Timber.tag("PLAYBACK").i(
                "START_CAUSE=external_%s_local from=%s", transport.name.lowercase(), controller.packageName,
            )
        }
        // Row 988: on the first song of a new queue, «Anterior» from outside goes back to the song from before it, like the app's
        // own buttons. Done here, so media3 must not also run its own seek (same refusal as the remote branch above).
        if (transport == ExternalTransportPolicy.Kind.PREVIOUS && this::service.isInitialized &&
            service.seekToSongBeforeQueue(restartsPastThreshold = playerCommand == androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS)
        ) {
            return SessionResult.RESULT_ERROR_PERMISSION_DENIED
        }
        // Row 1307: next / previous to another song gets the «Transición DJ»; the service runs the skip after the fade-out.
        if (transport != null && this::service.isInitialized && service.tryExternalManualDjChange(playerCommand)) {
            return SessionResult.RESULT_ERROR_PERMISSION_DENIED
        }
        if (PHANTOM_PLAY_VETO_ENABLED &&
            playerCommand == androidx.media3.common.Player.COMMAND_PLAY_PAUSE &&
            this::service.isInitialized &&
            service.awaitingFirstUserPlay
        ) {
            recordExternalPlayAttempt(controller, vetoed = true)
            return SessionResult.RESULT_ERROR_PERMISSION_DENIED
        }
        // Registry 422: the Bluetooth stack replays PLAY when a headset reconnects. After a pause the USER chose, a PLAY
        // from another app arriving within seconds of a route connecting is that echo, not a person. Our own
        // notification and in-app buttons are never affected; a headset press 10 s later still works.
        if (playerCommand == androidx.media3.common.Player.COMMAND_PLAY_PAUSE &&
            this::service.isInitialized &&
            DeliberatePausePolicy.shouldRejectExternalPlay(
                deliberatePause = service.deliberatePause,
                playerIsPlaying = service.player.isPlaying,
                fromOwnPackage = controller.packageName == service.packageName,
                sinceRouteConnectedMs = System.currentTimeMillis() - service.lastRouteConnectedAtMs,
            )
        ) {
            PlaybackLogManager.log(
                PlaybackLogLevel.INFO,
                "External PLAY rejected (deliberate pause, route just connected)",
                "from=${controller.packageName}",
            )
            timber.log.Timber.tag("PLAYBACK").i("START_CAUSE=external_play_rejected_echo from=%s", controller.packageName)
            return SessionResult.RESULT_ERROR_PERMISSION_DENIED
        }
        // Audit phase 1 (2026-12-17): while casting, an external Play/Pause goes to the TV, not to the local mirror. After the
        // #27 and 422 vetoes; and COMMAND_PLAY_PAUSE does not say play or pause (it toggles), so a press from another app
        // within the reconnect shield (a headset or car replaying PLAY/PAUSE as it connects) is dropped, never toggled.
        if (playerCommand == androidx.media3.common.Player.COMMAND_PLAY_PAUSE && this::service.isInitialized &&
            service.castConnectionHandler?.isCasting?.value == true
        ) {
            val echo = controller.packageName != service.packageName &&
                System.currentTimeMillis() - service.lastRouteConnectedAtMs < DeliberatePausePolicy.EXTERNAL_PLAY_SHIELD_MS
            if (!echo) service.toggleCastPlaybackIfCasting()
            return SessionResult.RESULT_ERROR_PERMISSION_DENIED
        }
        // Owner 2026-11-22 (registry 556: «two local External PLAY with remote control on»): while another device is controlled from
        // here, this player only holds its mirror. An external PLAY goes to the device that plays; the reconnect echo goes nowhere.
        // Review C1: «not sounding», not «play-when-ready off» — an ENDED queue keeps play-when-ready and media3 would rewind and play it.
        if (playerCommand == androidx.media3.common.Player.COMMAND_PLAY_PAUSE && this::service.isInitialized &&
            !iad1tya.echo.music.devicesync.RemotePlayback.sounding(service.player.playWhenReady, service.player.playbackState)
        ) {
            val action = iad1tya.echo.music.devicesync.RemotePlayback.externalPlay(
                remoteActive = iad1tya.echo.music.devicesync.RemotePlayback.active,
                fromOwnPackage = controller.packageName == service.packageName,
                sinceRouteConnectedMs = System.currentTimeMillis() - service.lastRouteConnectedAtMs,
                shieldMs = DeliberatePausePolicy.EXTERNAL_PLAY_SHIELD_MS,
            )
            if (action != iad1tya.echo.music.devicesync.RemotePlayback.ExternalPlay.LOCAL) {
                timber.log.Timber.tag("PLAYBACK").i("START_CAUSE=external_play_%s from=%s", action.name.lowercase(), controller.packageName)
                if (action == iad1tya.echo.music.devicesync.RemotePlayback.ExternalPlay.REMOTE) iad1tya.echo.music.devicesync.RemotePlayback.play()
                return SessionResult.RESULT_ERROR_PERMISSION_DENIED
            }
        }
        recordExternalPlayAttempt(controller, vetoed = false)
        if (playerCommand == androidx.media3.common.Player.COMMAND_PLAY_PAUSE && this::service.isInitialized) {
            timber.log.Timber.tag("PLAYBACK").i(
                "START_CAUSE=external_%s from=%s",
                if (iad1tya.echo.music.devicesync.RemotePlayback.sounding(service.player.playWhenReady, service.player.playbackState)) "pause" else "play",
                controller.packageName,
            )
        }
        return super.onPlayerCommandRequest(session, controller, playerCommand)
    }

    /**
     * Owner 2026-12-17 (car, «me salta las canciones»): media3 runs a media key (steering wheel, headset, car head unit) as its
     * own notification controller, so the START_CAUSE line above says this app's package for it. This line keeps who really
     * sent the key (package and key name only). Handling is unchanged: false = media3's default.
     */
    override fun onMediaButtonEvent(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        intent: android.content.Intent,
    ): Boolean {
        val key = androidx.core.content.IntentCompat.getParcelableExtra(
            intent, android.content.Intent.EXTRA_KEY_EVENT, android.view.KeyEvent::class.java,
        )
        // Row 1951 (owner's choice): the car's NEXT key early in the song an automatic DJ transition brought in changes nothing.
        if (key != null && this::service.isInitialized && CarKeyChange.isCarSkipKey(controllerInfo.packageName, key.keyCode) &&
            service.lastAutoDjMixId != null && service.player.currentMediaItem?.mediaId == service.lastAutoDjMixId &&
            CarKeyChange.ignoredAfterDjMix(service.lastAutoDjMixAtMs, android.os.SystemClock.elapsedRealtime()) &&
            !(key.repeatCount == 0 && CarKeyChange.pressedAgain(service.carKeyIgnoredAtMs, service.lastAutoDjMixAtMs, android.os.SystemClock.elapsedRealtime()))
        ) {
            if (key.action == android.view.KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
                // Row 2254: the first one of this window; a second press later changes the song.
                if (service.carKeyIgnoredAtMs < service.lastAutoDjMixAtMs) service.carKeyIgnoredAtMs = android.os.SystemClock.elapsedRealtime()
                timber.log.Timber.tag("PLAYBACK").i("CAR_KEY_IGNORED %s after DJ transition", android.view.KeyEvent.keyCodeToString(key.keyCode))
            }
            return true
        }
        if (key != null && key.action == android.view.KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
            timber.log.Timber.tag("PLAYBACK").i(
                "MEDIA_KEY %s from=%s", android.view.KeyEvent.keyCodeToString(key.keyCode), controllerInfo.packageName,
            )
            // Row 1950: the song change this key asks for is not learned as the user's skip.
            if (this::service.isInitialized && CarKeyChange.isCarSkipKey(controllerInfo.packageName, key.keyCode)) {
                val now = android.os.SystemClock.elapsedRealtime()
                service.carKeysPending = if (CarKeyChange.changedByKey(service.carKeyNextAtMs, now)) service.carKeysPending + 1 else 1
                service.carKeyNextAtMs = now
            }
        }
        return false
    }

    /**
     * 🔴 OWNER REPORT (2026-09-16): *"de la nada Aura se dispara reproduciendo a veces, eso pasa de manera
     * aleatoria"*. He has not spotted a pattern, and the code offers more than one door: an external PLAY
     * accepted after the veto above was dropped (it is dropped permanently the first time the app is
     * foregrounded, and nothing ever re-arms it), or the "Reanudar al conectar Bluetooth" branch in
     * `MusicService.onAudioDevicesAdded`, which has no time limit at all.
     *
     * Rather than guess between them and change behaviour on a hunch, this records WHO asked. Every
     * controller PLAY is routed through this callback — Bluetooth/AVRCP, a watch, Android Auto, the
     * notification, a headset button — and [MediaSession.ControllerInfo.packageName] says which. A stray
     * reconnect from the Bluetooth stack and a deliberate press on the notification look identical in the
     * player; they do not look identical here.
     *
     * Only logged when the command would START playback: while something is already playing, a PLAY_PAUSE
     * is a pause, which is never the reported problem and would just fill the log.
     *
     * PRIVACY (AGENTS.md rule 4): a controller's package name is an app identity on the device, not user
     * data — no title, artist, id, response body or cookie goes near this line. The owner shares this log.
     */
    private fun recordExternalPlayAttempt(
        controller: MediaSession.ControllerInfo,
        vetoed: Boolean,
    ) {
        if (!this::service.isInitialized) return
        runCatching {
            val player = service.player
            if (player.isPlaying) return
            PlaybackLogManager.log(
                if (vetoed) PlaybackLogLevel.INFO else PlaybackLogLevel.WARNING,
                if (vetoed) "External PLAY rejected (phantom veto armed)" else "External PLAY accepted",
                "from=${controller.packageName} state=${player.playbackState} " +
                    "items=${player.mediaItemCount} vetoArmed=${service.awaitingFirstUserPlay}",
            )
        }
    }

    /** Registry 848: true (and the reason shown) when this device is a Listen Together guest, who may not shuffle. */
    private fun refusesGuestShuffle(): Boolean {
        if (!this::service.isInitialized) return false
        val manager = runCatching { service.listenTogetherManager }.getOrNull() ?: return false
        if (iad1tya.echo.music.listentogether.GuestShuffle.mayShuffle(manager.isInRoom, manager.isHost)) return false
        iad1tya.echo.music.listentogether.explainGuestShuffleLocked(context)
        return true
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            MediaSessionConstants.ACTION_TOGGLE_LIKE -> toggleLike()
            MediaSessionConstants.ACTION_TOGGLE_START_RADIO -> toggleStartRadio()
            MediaSessionConstants.ACTION_TOGGLE_LIBRARY -> toggleLibrary()
            // Registry 848: the notification's and the car's shuffle button, refused with the reason for a Listen Together guest.
            MediaSessionConstants.ACTION_TOGGLE_SHUFFLE -> if (!refusesGuestShuffle()) {
                session.player.shuffleModeEnabled = !session.player.shuffleModeEnabled
            }

            MediaSessionConstants.ACTION_TOGGLE_REPEAT_MODE -> session.player.toggleRepeatMode()
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo
    ): ListenableFuture<MediaItemsWithStartPosition> {
        // Must complete promptly: returning an unset SettableFuture made Android Auto hang waiting for
        // the "resume playback" item, which left the app looking stuck / intermittently unavailable in
        // the car. We have no persisted resumable queue to hand back here, so fail fast (the documented
        // "nothing to resume" contract) instead of never completing.
        return Futures.immediateFailedFuture(UnsupportedOperationException())
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(
            // The root gate is the ONE browse entry not run on the SupervisorJob scope; if it ever throws
            // (a resource/Bundle failure) the whole tree fails and the app disappears from Android Auto. Never
            // let it throw — always hand back a valid root, degrading to a bare one as the last resort.
            try {
                LibraryResult.ofItem(rootMediaItem(), params.withContentStyleHints())
            } catch (e: Exception) {
                reportException(e)
                runCatching { LibraryResult.ofItem(rootMediaItem(), null) }
                    .getOrElse {
                        // A media-id-only item has null isBrowsable/isPlayable, which LibraryResult.ofItem
                        // rejects — the fallback must carry real browsable-folder metadata so it can't throw.
                        LibraryResult.ofItem(
                            MediaItem.Builder()
                                .setMediaId(MusicService.ROOT)
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setIsBrowsable(true)
                                        .setIsPlayable(false)
                                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                                        .build(),
                                )
                                .build(),
                            null,
                        )
                    }
            },
        )

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        scope.future(Dispatchers.IO) {
            val children = try {
                when (parentId) {
                    MusicService.ROOT -> rootChildren()

                    MusicService.SONG -> database.songsByCreateDateAsc().first()
                        .withoutNotRecommended { hides(it) }
                        .map { it.toMediaItem(parentId) }

                    MusicService.ARTIST ->
                        database.artistsBookmarkedByCreateDateAsc().first().withoutNotRecommended { hides(it) }.map { artist ->
                            browsableMediaItem(
                                "${MusicService.ARTIST}/${artist.id}",
                                artist.artist.name,
                                context.resources.getQuantityString(
                                    R.plurals.n_song,
                                    artist.songCount,
                                    artist.songCount
                                ),
                                artist.artist.thumbnailUrl?.toUri(),
                                MediaMetadata.MEDIA_TYPE_ARTIST,
                                singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
                            )
                        }

                    MusicService.ALBUM ->
                        database.albumsByCreateDateAsc().first().withoutNotRecommended { hides(it) }.map { album ->
                            browsableMediaItem(
                                "${MusicService.ALBUM}/${album.id}",
                                album.album.title,
                                album.artists.joinToString {
                                    it.name
                                },
                                album.album.thumbnailUrl?.toUri(),
                                MediaMetadata.MEDIA_TYPE_ALBUM,
                                singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                                browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                                playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                            )
                        }

                    MusicService.PLAYLIST -> {
                        val likedSongCount = database.likedSongsCount().first()
                        // Registry 786: the count matches the list it opens (only finished downloads), and offline (manual switch or
                        // the playback offline session) browsing the root makes no network call.
                        val downloadedSongCount = downloadUtil.downloads.value.values.count { it.state == Download.STATE_COMPLETED }
                        val offline = PlaybackOfflineSession.isActive ||
                            (context.dataStore.data.first()[iad1tya.echo.music.constants.OfflineModeKey] ?: false)
                        val youtubePlaylists = if (offline) emptyList<PlaylistItem>() else try {
                            YouTube.home().getOrNull()?.sections
                                ?.flatMap { it.items }
                                ?.filterIsInstance<PlaylistItem>()
                                ?.take(10)
                                ?: emptyList()
                        } catch (e: Exception) {
                            reportException(e)
                            emptyList()
                        }

                        listOf(
                            likedSongsMediaItem(likedSongCount),
                            downloadedSongsMediaItem(downloadedSongCount),
                            localSongsMediaItem(localAudioSongs().size),
                        ) +
                            // Row 1001 (owner 2026-12-06): the two lists Aura builds live in Inicio only.
                            database.playlistsByCreateDateAsc().first()
                                .filterNot { it.id in iad1tya.echo.music.reco.AuraListHomePin.IDS }
                                .withoutNotRecommended { hides(it) }
                                .map { playlist -> playlist.toBrowsableMediaItem() } +
                            youtubePlaylists.withoutNotRecommended { hides(it) }.map { ytPlaylist ->
                                ytPlaylist.toBrowsableMediaItem()
                            }
                    }

                    else ->
                        when {
                            parentId.startsWith("${MusicService.ARTIST}/") ->
                                database.artistSongsByCreateDateAsc(parentId.removePrefix("${MusicService.ARTIST}/"))
                                    .first().map {
                                        it.toMediaItem(parentId)
                                    }

                            parentId.startsWith("${MusicService.ALBUM}/") ->
                                database.albumSongs(parentId.removePrefix("${MusicService.ALBUM}/"))
                                    .first().map {
                                        it.toMediaItem(parentId)
                                    }

                            parentId.startsWith("${MusicService.PLAYLIST}/") -> {
                                val playlistId = parentId.removePrefix("${MusicService.PLAYLIST}/")
                                val songs = when (playlistId) {
                                    PlaylistEntity.LIKED_PLAYLIST_ID -> database.likedSongs(
                                        SongSortType.CREATE_DATE,
                                        true
                                    )

                                    PlaylistEntity.DOWNLOADED_PLAYLIST_ID -> {
                                        val downloads = downloadUtil.downloads.value
                                        database
                                            .allSongs()
                                            .flowOn(Dispatchers.IO)
                                            .map { songs ->
                                                songs.filter {
                                                    downloads[it.id]?.state == Download.STATE_COMPLETED
                                                }
                                            }.map { songs ->
                                                songs
                                                    .map { it to downloads[it.id] }
                                                    .sortedBy { it.second?.updateTimeMs ?: 0L }
                                                    .map { it.first }
                                            }
                                    }

                                    AutoBrowsePath.LOCAL_PLAYLIST_ID -> flowOf(localAudioSongs())

                                    else ->
                                        database.playlistSongs(playlistId).map { list ->
                                            list.map { it.song }
                                        }
                                }.first().withoutNotRecommended { hides(it) }

                                listOf(shuffleMediaItem(parentId)) + songs.map { it.toMediaItem(parentId) }
                            }

                            parentId.startsWith("${MusicService.YOUTUBE_PLAYLIST}/") -> {
                                val playlistId = parentId.removePrefix("${MusicService.YOUTUBE_PLAYLIST}/")
                                try {
                                    val songs = YouTube.playlist(playlistId).getOrNull()?.songs
                                        ?.take(100)
                                        ?.filterExplicit(context.dataStore.get(HideExplicitKey, false))
                                        ?.filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false))
                                        ?.withoutNotRecommended { hides(it) }
                                        ?: emptyList()

                                    listOf(shuffleMediaItem(parentId)) + songs.map { it.toMediaItem(parentId) }
                                } catch (e: Exception) {
                                    reportException(e)
                                    emptyList()
                                }
                            }

                            else -> emptyList()
                        }
                }
            } catch (e: Exception) {
                // A browse request throwing (transient DB state during a restore, a network hiccup) must
                // degrade to an EMPTY folder — never a failed/cancelled future — so Android Auto stays
                // connected and repopulates on the next query instead of dropping the app ("aparece y
                // desaparece"). The SupervisorJob scope already prevents one failure from killing the rest.
                reportException(e)
                emptyList()
            }

            LibraryResult.ofItemList(
                children.paginate(page, pageSize),
                params.withContentStyleHints(),
            )
        }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        scope.future(Dispatchers.IO) {
            try {
                getMediaItem(mediaId)?.let {
                    LibraryResult.ofItem(it, null)
                } ?: LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
            } catch (e: Exception) {
                // A single item lookup (locale-formatted strings, a null DB row) must never surface as a
                // failed future that AA reads as a broken tree — degrade to a plain item error.
                reportException(e)
                LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
            }
        }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<Void>> {
        session.notifySearchResultChanged(browser, query, 1, params)
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return scope.future(Dispatchers.IO) {
            if (query.isEmpty()) {
                return@future LibraryResult.ofItemList(emptyList(), params.withContentStyleHints())
            }

            try {
                val searchResults = mutableListOf<MediaItem>()

                val localSongs = database.allSongs().first().filter { song ->
                    song.song.title.contains(query, ignoreCase = true) ||
                    song.artists.any { it.name.contains(query, ignoreCase = true) } ||
                    song.album?.title?.contains(query, ignoreCase = true) == true
                }
                
                val artistSongs = database.searchArtists(query).first().flatMap { artist ->
                    database.artistSongsByCreateDateAsc(artist.id).first()
                }
                
                val albumSongs = database.searchAlbums(query).first().flatMap { album ->
                    database.albumSongs(album.id).first()
                }
                
                val playlistSongs = database.searchPlaylists(query).first().flatMap { playlist ->
                    database.playlistSongs(playlist.id).first().map { it.song }
                }

                val allLocalSongs = (localSongs + artistSongs + albumSongs + playlistSongs)
                    .distinctBy { it.id }
                
                allLocalSongs.forEach { song ->
                    searchResults.add(song.toMediaItem(
                        path = "${MusicService.SEARCH}/$query",
                        isPlayable = true,
                        isBrowsable = false
                    ))
                }

                try {
                    val onlineResults = YouTube.search(query, YouTube.SearchFilter.FILTER_SONG)
                        .getOrNull()
                        ?.items
                        ?.filterIsInstance<SongItem>()
                        ?.filterExplicit(context.dataStore.get(HideExplicitKey, false))
                        ?.filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false))
                        ?.filter { onlineSong ->
                            !allLocalSongs.any { localSong ->
                                localSong.id == onlineSong.id ||
                                (localSong.song.title.equals(onlineSong.title, ignoreCase = true) &&
                                 localSong.artists.any { artist ->
                                     onlineSong.artists.any {
                                         it.name.equals(artist.name, ignoreCase = true)
                                     }
                                 })
                            }
                        } ?: emptyList()

                    onlineResults.forEach { songItem ->
                        try {
                            database.query { insert(songItem.toMediaMetadata()) }
                        } catch (e: Exception) {
                            timber.log.Timber.e(e, "Failed to cache search result song")
                        }
                        
                        searchResults.add(songItem.toMediaItem("${MusicService.SEARCH}/$query"))
                    }
                } catch (e: Exception) {
                    reportException(e)
                }
                
                LibraryResult.ofItemList(searchResults.paginate(page, pageSize), params.withContentStyleHints())
                
            } catch (e: Exception) {
                reportException(e)
                LibraryResult.ofItemList(emptyList(), params.withContentStyleHints())
            }
        }
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> =
        scope.future {
            val selectedAtMs = android.os.SystemClock.elapsedRealtime() // owner 2026-12-17: tap-to-sound in the car, see below
            // #27: an explicit controller song selection (e.g. Android Auto browse → tap) is genuine
            // engagement → drop the phantom-play veto so it actually plays (a stray reconnect PLAY never
            // reaches onSetMediaItems).
            if (this@MediaLibrarySessionCallback::service.isInitialized) service.onControllerSelectedItem()
            val defaultResult = MediaItemsWithStartPosition(emptyList(), startIndex, startPositionMs)
            // Audit phase 1 (2026-12-17): a voice «play X on Aura» (Assistant / Android Auto) arrives as ONE item with an empty
            // mediaId and the words in requestMetadata.searchQuery. It fell to `else -> defaultResult` (nothing played, and the
            // empty list replaced the queue). It now runs the same search as a tapped search result, starting at result #0.
            val voiceQuery = mediaItems.firstOrNull()?.takeIf { it.mediaId.isBlank() }
                ?.requestMetadata?.searchQuery?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() }
            val firstMediaId = voiceQuery?.let { "${MusicService.SEARCH}/$it/" } ?: mediaItems.firstOrNull()?.mediaId
            val path = firstMediaId?.let(AutoBrowsePath::segments)
                ?: return@future defaultResult

            // Tell the service which persistent-shuffle bucket this EXTERNAL queue belongs to, before the
            // items reach media3. Without it the service kept the last IN-APP context, so everything played
            // from the car was filed under a playlist that was not even playing — and, being a queue that
            // never went through playQueue, shuffle mode was never enabled either, so Auto's "Aleatorio"
            // was a one-off scramble with no anti-repeat at all. Roots with no stable bucket adopt null:
            // no memory is the honest answer, wrong memory is not.
            val isShuffleAction = path.lastOrNull() == MusicService.SHUFFLE_ACTION
            val externalContextId = when (path.firstOrNull()) {
                MusicService.PLAYLIST -> path.getOrNull(1)?.let { id ->
                    // Auto-playlists live in the AP: namespace, real playlists in PL: — matching what the
                    // in-app screens write, so the car and the phone share ONE memory per collection.
                    // The AP: suffix is the NAVIGATION id the in-app screens use ("liked"/"downloaded"),
                    // not the entity constant ("LP_LIKED") — a mismatch here would silently create a
                    // third, car-only bucket, which is the very bug being fixed.
                    when (id) {
                        PlaylistEntity.LIKED_PLAYLIST_ID -> "AP:liked"
                        PlaylistEntity.DOWNLOADED_PLAYLIST_ID -> "AP:downloaded"
                        AutoBrowsePath.LOCAL_PLAYLIST_ID -> AutoBrowsePath.LOCAL_CONTEXT_ID
                        else -> "PL:$id"
                    }
                }
                MusicService.ALBUM -> path.getOrNull(1)?.let { "AL:$it" }
                MusicService.ARTIST -> path.getOrNull(1)?.let { "AR:$it" }
                else -> null
            }
            // The adopt call moved BELOW the resolution on purpose: adopting up front re-pointed
            // shuffleContextId (and cleared the radio seeds) even when the branch then failed or resolved
            // EMPTY — a list that never played would own the live context. Now only a successful, non-empty
            // resolution adopts, and it carries a LANDING SIGNATURE (count + first id) so onTimelineChanged
            // can tell THIS queue's arrival apart from any other timeline change in the arm window.
            var followsSinger: String? = null
            val resolved = when (path.firstOrNull()) {
                MusicService.SONG -> {
                    val songId = path.getOrNull(1) ?: return@future defaultResult
                    val allSongs = database.songsByCreateDateAsc().first().withoutNotRecommended { hides(it) }
                    MediaItemsWithStartPosition(
                        withContext(Dispatchers.Default) { allSongs.map { it.toMediaItem() } }, // owner 2026-12-17: 18k songs off Main
                        allSongs.indexOfFirst { it.id == songId }.takeIf { it != -1 } ?: 0,
                        startPositionMs
                    )
                }

                MusicService.ARTIST -> {
                    val songId = path.getOrNull(2) ?: return@future defaultResult
                    val artistId = path.getOrNull(1) ?: return@future defaultResult
                    val songs = database.artistSongsByCreateDateAsc(artistId).first()
                    MediaItemsWithStartPosition(
                        withContext(Dispatchers.Default) { songs.map { it.toMediaItem() } },
                        songs.indexOfFirst { it.id == songId }.takeIf { it != -1 } ?: 0,
                        startPositionMs
                    )
                }

                MusicService.ALBUM -> {
                    val songId = path.getOrNull(2) ?: return@future defaultResult
                    val albumId = path.getOrNull(1) ?: return@future defaultResult
                    val albumWithSongs = database.albumWithSongs(albumId).first() ?: return@future defaultResult
                    MediaItemsWithStartPosition(
                        albumWithSongs.songs.map { it.toMediaItem() },
                        albumWithSongs.songs.indexOfFirst { it.id == songId }.takeIf { it != -1 } ?: 0,
                        startPositionMs
                    )
                }

                MusicService.PLAYLIST -> {
                    val songId = path.getOrNull(2) ?: return@future defaultResult
                    val playlistId = path.getOrNull(1) ?: return@future defaultResult
                    val songs = when (playlistId) {
                        PlaylistEntity.LIKED_PLAYLIST_ID -> database.likedSongs(SongSortType.CREATE_DATE, descending = true)
                        PlaylistEntity.DOWNLOADED_PLAYLIST_ID -> {
                            val downloads = downloadUtil.downloads.value
                            database
                                .allSongs()
                                .flowOn(Dispatchers.IO)
                                .map { songs ->
                                    songs.filter {
                                        downloads[it.id]?.state == Download.STATE_COMPLETED
                                    }
                                }.map { songs ->
                                    songs
                                        .map { it to downloads[it.id] }
                                        .sortedBy { it.second?.updateTimeMs ?: 0L }
                                        .map { it.first }
                                }
                        }
                        AutoBrowsePath.LOCAL_PLAYLIST_ID -> flowOf(localAudioSongs())
                        else -> database.playlistSongs(playlistId).map { list ->
                            list.map { it.song }
                        }
                    }.first().withoutNotRecommended { hides(it) }

                    
                    if (songId == MusicService.SHUFFLE_ACTION) {
                        MediaItemsWithStartPosition(
                            withContext(Dispatchers.Default) { songs.shuffled().map { it.toMediaItem() } },
                            0,
                            C.TIME_UNSET
                        )
                    } else {
                        MediaItemsWithStartPosition(
                            withContext(Dispatchers.Default) { songs.map { it.toMediaItem() } },
                            songs.indexOfFirst { it.id == songId }.takeIf { it != -1 } ?: 0,
                            startPositionMs
                        )
                    }
                }

                MusicService.YOUTUBE_PLAYLIST -> {
                    val songId = path.getOrNull(2) ?: return@future defaultResult
                    val playlistId = path.getOrNull(1) ?: return@future defaultResult

                    val songs = try {
                        YouTube.playlist(playlistId).getOrNull()?.songs?.withoutNotRecommended { hides(it) }?.map {
                            it.toMediaItem()
                        } ?: emptyList()
                    } catch (e: Exception) {
                        reportException(e)
                        return@future defaultResult
                    }

                    
                    if (songId == MusicService.SHUFFLE_ACTION) {
                        MediaItemsWithStartPosition(
                            songs.shuffled(),
                            0,
                            C.TIME_UNSET
                        )
                    } else {
                        MediaItemsWithStartPosition(
                            songs,
                            songs.indexOfFirst { it.mediaId.endsWith(songId) }.takeIf { it != -1 } ?: 0,
                            C.TIME_UNSET
                        )
                    }
                }

                MusicService.SEARCH -> run {
                    val songId = path.lastOrNull() ?: return@future defaultResult
                    val searchQuery = firstMediaId.orEmpty()
                        .removePrefix("${MusicService.SEARCH}/")
                        .removeSuffix("/$songId")
                        .takeIf { it.isNotBlank() }
                        ?: return@future defaultResult
                    
                    val searchResults = mutableListOf<Song>()

                    val localSongs = database.allSongs().first().filter { song ->
                        song.song.title.contains(searchQuery, ignoreCase = true) ||
                        song.artists.any { it.name.contains(searchQuery, ignoreCase = true) } ||
                        song.album?.title?.contains(searchQuery, ignoreCase = true) == true
                    }
                    
                    val artistSongs = database.searchArtists(searchQuery).first().flatMap { artist ->
                        database.artistSongsByCreateDateAsc(artist.id).first()
                    }
                    
                    val albumSongs = database.searchAlbums(searchQuery).first().flatMap { album ->
                        database.albumSongs(album.id).first()
                    }
                    
                    val playlistSongs = database.searchPlaylists(searchQuery).first().flatMap { playlist ->
                        database.playlistSongs(playlist.id).first().map { it.song }
                    }

                    val allLocalSongs = (localSongs + artistSongs + albumSongs + playlistSongs)
                        .distinctBy { it.id }
                    
                    searchResults.addAll(allLocalSongs)
                    
                    try {
                        val onlineResults = YouTube.search(searchQuery, YouTube.SearchFilter.FILTER_SONG)
                            .getOrNull()
                            ?.items
                            ?.filterIsInstance<SongItem>()
                            ?.filterExplicit(context.dataStore.get(HideExplicitKey, false))
                            ?.filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false))
                            ?.filter { onlineSong ->
                                !allLocalSongs.any { localSong ->
                                    localSong.id == onlineSong.id ||
                                    (localSong.song.title.equals(onlineSong.title, ignoreCase = true) &&
                                     localSong.artists.any { artist ->
                                         onlineSong.artists.any {
                                             it.name.equals(artist.name, ignoreCase = true)
                                         }
                                     })
                                }
                            } ?: emptyList()

                        onlineResults.forEach { songItem ->
                            try {
                                // Awaited insert (C3): database.query{} runs on a different executor, so the
                                // read below could win the race and drop the result silently.
                                withContext(Dispatchers.IO) { database.insert(songItem.toMediaMetadata()) }
                                database.song(songItem.id).first()?.let { newSong ->
                                    searchResults.add(newSong)
                                }
                            } catch (e: Exception) {
                                timber.log.Timber.e(e, "Failed to cache voice-search result")
                            }
                        }
                    } catch (e: Exception) {
                        reportException(e)
                    }
                    
                    // OWNER REPORT (2026-09-13, Android Auto): "cuando selecciono uno de los resultados
                    // reproduce lo que él quiere y no lo que toco". The tap RE-RUNS the search above, and
                    // YouTube does not return the same list twice — when the tapped song was missing from
                    // the second run, indexOfFirst gave -1 and the queue started at result #0, a song the
                    // user never picked. The tapped id is the one fact the car sent us: look it up (it was
                    // written to Room when the results were served; YouTube.queue as a last resort) and
                    // make it the start of the queue, keeping the other results after it.
                    if (songId.isNotEmpty() && searchResults.none { it.id == songId }) {
                        val tapped = database.song(songId).first() ?: runCatching {
                            YouTube.queue(listOf(songId)).getOrNull()?.firstOrNull()?.let { item ->
                                withContext(Dispatchers.IO) { database.insert(item.toMediaMetadata()) }
                                database.song(songId).first()
                            }
                        }.getOrNull()
                        if (tapped != null) searchResults.add(0, tapped)
                    }

                    if (searchResults.isEmpty()) {
                        return@future defaultResult
                    }

                    val targetIndex = searchResults.indexOfFirst { it.id == songId }

                    // Row 2192: a song tapped, or one (or a singer) named by voice, starts the queue of that singer, as on the phone.
                    val singersOf = { song: Song -> song.artists.map { it.name } }
                    val named = if (targetIndex >= 0) {
                        iad1tya.echo.music.reco.SpokenSong.Named(targetIndex, singersOf(searchResults[targetIndex]).firstOrNull())
                    } else {
                        iad1tya.echo.music.reco.SpokenSong.find(searchQuery, searchResults, { it.song.title }, singersOf)
                    }
                    if (named != null) {
                        val song = searchResults[named.index]
                        // The singer's songs of this list follow it; where more can be asked for, those not heard lately land before
                        // them, and any that does not keep the queue's faith leaves.
                        val more = named.singer != null && !song.song.isLocal && ::service.isInitialized && service.canLandSeedArtistSongs()
                        if (more) followsSinger = named.singer
                        val queue = iad1tya.echo.music.reco.SpokenSong.queueFrom(named.index, named.singer, searchResults, singersOf)
                        if (more || queue.size > 1) return@run MediaItemsWithStartPosition(queue.map { it.toMediaItem() }, 0, C.TIME_UNSET)
                    }

                    MediaItemsWithStartPosition(
                        searchResults.map { it.toMediaItem() },
                        named?.index ?: 0,
                        C.TIME_UNSET
                    )
                }

                else -> defaultResult
            }

            // Guarded on purpose: every other use of `service` in this file tests isInitialized, because
            // the field went years unassigned. It IS assigned now (MusicService wires it before building
            // the session), so this is defence in depth — but an unguarded read here would make every
            // external play request throw, and media3's failure callback for onSetMediaItems has an EMPTY
            // body: no items, no play, no log. A silent dead tap in the car, repeatable forever.
            // Owner 2026-12-17 (car: about 13 s from a tap on a song to its sound, with 18,716 songs): how much of it is
            // building the list here, before media3 gets it (counts and time only).
            timber.log.Timber.tag("PLAYBACK").i(
                "CONTROLLER_SELECT_RESOLVED n=%d start=%d ms=%d",
                resolved.mediaItems.size, resolved.startIndex, android.os.SystemClock.elapsedRealtime() - selectedAtMs,
            )
            var mixedIn = false
            if (this@MediaLibrarySessionCallback::service.isInitialized && resolved.mediaItems.isNotEmpty()) {
                // Owner 2026-12-17: the no-repeat keys of the list (two normalized keys per song) are built off the Main thread.
                val queuedKeys = withContext(Dispatchers.Default) { service.queuedItemKeys(resolved.mediaItems) }
                val adopt = { service.adoptExternalQueue(
                    externalContextId,
                    shuffle = isShuffleAction,
                    expectedCount = resolved.mediaItems.size,
                    expectedFirstId = resolved.mediaItems.firstOrNull()?.mediaId,
                    // Los items van AQUÍ porque son la mitad del arreglo del coche: sin ellos el servicio
                    // se quedaba con la cola que la app dejó puesta y le paginaba OTRA colección encima
                    // a la que el dueño acababa de elegir. Ver el porqué completo en adoptExternalQueue.
                    items = resolved.mediaItems,
                    startIndex = resolved.startIndex,
                    queuedKeys = queuedKeys,
                    followsSinger = followsSinger,
                ) }
                // Row 2201 (owner 2026-12-23, «cuando esté la transición DJ nada la tiene que pausar»): over a song that sounds, with
                // «Transición DJ» on, the service mixes this list in itself (adopted and set on the player inside the DJ change), and
                // media3 is told to skip its own set below; otherwise it is adopted here and media3 sets it, as before.
                mixedIn = service.mixExternalQueueIn(resolved.mediaItems, resolved.startIndex, resolved.startPositionMs, adopt)
                if (!mixedIn) adopt()
            }
            // A cancelled request is one media3 leaves alone (legacy controllers: nothing; media3 ones: «skipped»).
            if (mixedIn) throw java.util.concurrent.CancellationException("mixed in by the DJ transition")
            // Review P2: the grant given when the selection arrived (onControllerSelectedItem) can expire while a slow branch
            // (a YouTube playlist, a search) resolves; renewed now, as media3 is about to set these items and play them here.
            if (resolved.mediaItems.isNotEmpty()) iad1tya.echo.music.devicesync.RemotePlayback.grantLocalStart()
            resolved
        }

    private fun drawableUri(
        @DrawableRes id: Int,
    ) = Uri
        .Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.resources.getResourcePackageName(id))
        .appendPath(context.resources.getResourceTypeName(id))
        .appendPath(context.resources.getResourceEntryName(id))
        .build()

    private fun rootMediaItem() = MediaItem
        .Builder()
        .setMediaId(MusicService.ROOT)
        .setMediaMetadata(
            MediaMetadata
                .Builder()
                .setTitle(context.getString(R.string.app_name))
                .setIsPlayable(false)
                .setIsBrowsable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build(),
        ).build()

    private fun rootChildren() = listOf(
        browsableMediaItem(
            MusicService.SONG,
            context.getString(R.string.songs),
            null,
            drawableUri(R.drawable.music_note),
            MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
            singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM,
        ),
        browsableMediaItem(
            MusicService.ARTIST,
            context.getString(R.string.artists),
            null,
            drawableUri(R.drawable.artist),
            MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
            singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM,
        ),
        browsableMediaItem(
            MusicService.ALBUM,
            context.getString(R.string.albums),
            null,
            drawableUri(R.drawable.album),
            MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
            singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM,
        ),
        browsableMediaItem(
            MusicService.PLAYLIST,
            context.getString(R.string.playlists),
            null,
            drawableUri(R.drawable.queue_music),
            MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
            singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM,
        ),
    )

    private suspend fun getMediaItem(mediaId: String): MediaItem? {
        val path = AutoBrowsePath.segments(mediaId)
        val type = path.firstOrNull() ?: return null

        return when (type) {
            MusicService.ROOT -> rootMediaItem()

            MusicService.SONG -> {
                if (path.size == 1) {
                    rootChildren().first { it.mediaId == MusicService.SONG }
                } else {
                    database.song(path[1]).first()?.toMediaItem(MusicService.SONG)
                }
            }

            MusicService.ARTIST -> {
                val artistId = path.getOrNull(1) ?: return null
                if (path.size == 2) {
                    database.artist(artistId).first()?.let { artist ->
                        browsableMediaItem(
                            "${MusicService.ARTIST}/${artist.id}",
                            artist.artist.name,
                            context.resources.getQuantityString(
                                R.plurals.n_song,
                                artist.songCount,
                                artist.songCount
                            ),
                            artist.artist.thumbnailUrl?.toUri(),
                            MediaMetadata.MEDIA_TYPE_ARTIST,
                            singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
                        )
                    }
                } else {
                    val songId = path.lastOrNull() ?: return null
                    database.song(songId).first()?.toMediaItem("${MusicService.ARTIST}/$artistId")
                }
            }

            MusicService.ALBUM -> {
                val albumId = path.getOrNull(1) ?: return null
                if (path.size == 2) {
                    database.album(albumId).first()?.let { album ->
                        browsableMediaItem(
                            "${MusicService.ALBUM}/${album.id}",
                            album.album.title,
                            album.artists.joinToString { it.name },
                            album.album.thumbnailUrl?.toUri(),
                            MediaMetadata.MEDIA_TYPE_ALBUM,
                            singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                            browsableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                            playableStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                        )
                    }
                } else {
                    val songId = path.lastOrNull() ?: return null
                    database.song(songId).first()?.toMediaItem("${MusicService.ALBUM}/$albumId")
                }
            }

            MusicService.PLAYLIST -> {
                val playlistId = path.getOrNull(1) ?: return null
                if (path.size == 2) {
                    playlistMediaItem(playlistId)
                } else {
                    val songId = path.lastOrNull() ?: return null
                    if (songId == MusicService.SHUFFLE_ACTION) {
                        shuffleMediaItem("${MusicService.PLAYLIST}/$playlistId")
                    } else {
                        database.song(songId).first()?.toMediaItem("${MusicService.PLAYLIST}/$playlistId")
                    }
                }
            }

            MusicService.YOUTUBE_PLAYLIST -> {
                val playlistId = path.getOrNull(1) ?: return null
                if (path.size == 2) {
                    youtubePlaylistMediaItem(playlistId)
                } else {
                    val songId = path.lastOrNull() ?: return null
                    if (songId == MusicService.SHUFFLE_ACTION) {
                        shuffleMediaItem("${MusicService.YOUTUBE_PLAYLIST}/$playlistId")
                    } else {
                        database.song(songId).first()?.toMediaItem("${MusicService.YOUTUBE_PLAYLIST}/$playlistId")
                            ?: youtubePlaylistSongMediaItem(playlistId, songId)
                    }
                }
            }

            MusicService.SEARCH -> {
                val songId = path.lastOrNull() ?: return null
                database.song(songId).first()?.toMediaItem(
                    mediaId.removeSuffix("/$songId")
                )
            }

            else -> database.song(mediaId).first()?.toMediaItem()
        }
    }

    private suspend fun playlistMediaItem(playlistId: String): MediaItem? =
        when (playlistId) {
            PlaylistEntity.LIKED_PLAYLIST_ID -> likedSongsMediaItem(database.likedSongsCount().first())
            PlaylistEntity.DOWNLOADED_PLAYLIST_ID -> downloadedSongsMediaItem(downloadUtil.downloads.value.size)
            AutoBrowsePath.LOCAL_PLAYLIST_ID -> localSongsMediaItem(localAudioSongs().size)
            else -> database.playlist(playlistId).first()?.toBrowsableMediaItem()
        }

    private suspend fun youtubePlaylistMediaItem(playlistId: String): MediaItem =
        try {
            YouTube.playlist(playlistId).getOrNull()?.playlist?.toBrowsableMediaItem()
        } catch (e: Exception) {
            reportException(e)
            null
        } ?: browsableMediaItem(
            "${MusicService.YOUTUBE_PLAYLIST}/$playlistId",
            playlistId,
            "Aura Hi-Res",
            null,
            MediaMetadata.MEDIA_TYPE_PLAYLIST,
            singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
        )

    private suspend fun youtubePlaylistSongMediaItem(
        playlistId: String,
        songId: String,
    ): MediaItem? =
        try {
            YouTube.playlist(playlistId).getOrNull()?.songs
                ?.firstOrNull { it.id == songId }
                ?.toMediaItem("${MusicService.YOUTUBE_PLAYLIST}/$playlistId")
        } catch (e: Exception) {
            reportException(e)
            null
        }

    private fun likedSongsMediaItem(songCount: Int) = browsableMediaItem(
        "${MusicService.PLAYLIST}/${PlaylistEntity.LIKED_PLAYLIST_ID}",
        context.getString(R.string.liked_songs),
        context.resources.getQuantityString(
            R.plurals.n_song,
            songCount,
            songCount
        ),
        drawableUri(R.drawable.favorite),
        MediaMetadata.MEDIA_TYPE_PLAYLIST,
        singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
    )

    private fun downloadedSongsMediaItem(songCount: Int) = browsableMediaItem(
        "${MusicService.PLAYLIST}/${PlaylistEntity.DOWNLOADED_PLAYLIST_ID}",
        context.getString(R.string.downloaded_songs),
        context.resources.getQuantityString(
            R.plurals.n_song,
            songCount,
            songCount
        ),
        drawableUri(R.drawable.download),
        MediaMetadata.MEDIA_TYPE_PLAYLIST,
        singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
    )

    /** Row 883: the phone's audio files, under the same «Local» name as the Biblioteca tab. */
    private fun localSongsMediaItem(songCount: Int) = browsableMediaItem(
        "${MusicService.PLAYLIST}/${AutoBrowsePath.LOCAL_PLAYLIST_ID}",
        context.getString(R.string.filter_local),
        context.resources.getQuantityString(
            R.plurals.n_song,
            songCount,
            songCount
        ),
        drawableUri(R.drawable.music_note),
        MediaMetadata.MEDIA_TYPE_PLAYLIST,
        singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
    )

    /** Exactly what Biblioteca ▸ Local lists: audio only (row 583) in a format it plays (`LocalSongScreen`). */
    private suspend fun localAudioSongs(): List<Song> =
        database.localSongs().first().filter { song ->
            !song.song.isVideo && SupportedLocalAudio.isSupportedMimeType(song.format?.mimeType) &&
                !iad1tya.echo.music.cloud.CloudSongIds.isCloud(song.id) // row 891: Local is the phone's files
        }

    private fun iad1tya.echo.music.db.entities.Playlist.toBrowsableMediaItem() = browsableMediaItem(
        "${MusicService.PLAYLIST}/$id",
        playlist.name,
        context.resources.getQuantityString(
            R.plurals.n_song,
            songCount,
            songCount
        ),
        thumbnails.firstOrNull()?.toUri(),
        MediaMetadata.MEDIA_TYPE_PLAYLIST,
        singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
    )

    private fun PlaylistItem.toBrowsableMediaItem() = browsableMediaItem(
        "${MusicService.YOUTUBE_PLAYLIST}/$id",
        title,
        author?.name ?: "Aura Hi-Res",
        thumbnail?.toUri(),
        MediaMetadata.MEDIA_TYPE_PLAYLIST,
        singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
    )

    private fun shuffleMediaItem(parentId: String) = MediaItem.Builder()
        .setMediaId("$parentId/${MusicService.SHUFFLE_ACTION}")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(context.getString(R.string.shuffle))
                .setArtworkUri(drawableUri(R.drawable.shuffle))
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(playableMediaItemExtras())
                .build()
        ).build()

    private fun browsableMediaItem(
        id: String,
        title: String,
        subtitle: String?,
        iconUri: Uri?,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_MUSIC,
        singleItemStyle: Int = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
        browsableStyle: Int = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        playableStyle: Int = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
    ) = MediaItem
        .Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata
                .Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtist(subtitle)
                .setArtworkUri(iconUri)
                .setIsPlayable(false)
                .setIsBrowsable(true)
                .setMediaType(mediaType)
                .setExtras(
                    contentStyleExtras(
                        browsableStyle = browsableStyle,
                        playableStyle = playableStyle,
                        singleItemStyle = singleItemStyle,
                    )
                )
                .build(),
        ).build()

    private fun Song.toMediaItem(path: String, isPlayable: Boolean = true, isBrowsable: Boolean = false): MediaItem {
        return MediaItem
            .Builder()
            .setMediaId("$path/$id")
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle(song.title)
                    .setSubtitle(artists.joinToString { it.name })
                    .setArtist(artists.joinToString { it.name })
                    .setArtworkUri(song.thumbnailUrl?.toUri())
                    .setIsPlayable(isPlayable)
                    .setIsBrowsable(isBrowsable)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setExtras(playableMediaItemExtras())
                    .build(),
            ).build()
    }

    private fun SongItem.toMediaItem(path: String) = MediaItem.Builder()
        .setMediaId("$path/$id")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(artists.joinToString(", ") { it.name })
                .setArtist(artists.joinToString(", ") { it.name })
                .setArtworkUri(thumbnail.toUri())
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(playableMediaItemExtras())
                .build()
        )
        .build()

    private fun MediaLibraryService.LibraryParams?.withContentStyleHints(): MediaLibraryService.LibraryParams {
        // Modern AA / YouTube Music-like: grid for browsable shelves, list for tracks.
        val extras = Bundle(this?.extras ?: Bundle()).apply {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
        }

        return MediaLibraryService.LibraryParams.Builder()
            .setOffline(this?.isOffline ?: false)
            .setRecent(this?.isRecent ?: false)
            .setSuggested(this?.isSuggested ?: false)
            .setExtras(extras)
            .build()
    }

    private fun playableMediaItemExtras() = contentStyleExtras(
        singleItemStyle = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
    )

    private fun contentStyleExtras(
        browsableStyle: Int? = null,
        playableStyle: Int? = null,
        singleItemStyle: Int? = null,
    ) = Bundle().apply {
        browsableStyle?.let {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, it)
        }
        playableStyle?.let {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, it)
        }
        singleItemStyle?.let {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM, it)
        }
    }

    /** Hard ceiling on how many items any single browse/search response may carry. Android Auto's legacy
     *  MediaBrowser bridge subscribes with pageSize == Int.MAX_VALUE, which would return the ENTIRE library;
     *  media3 then parcels every MediaItem across the ~1 MB Binder limit → TransactionTooLargeException on the
     *  binder thread → the service process dies and the app VANISHES from the Android Auto screen ("aparece y
     *  desaparece", worst on large libraries). A car browse list of a few hundred is the practical max anyway,
     *  so cap the payload well under the Binder limit (300 × ~1–2 KB/item keeps real headroom; playback still
     *  reaches every track — onSetMediaItems/shuffle enqueue the full underlying list, uncapped). */
    private val maxBrowseItems = 300

    private fun <T> List<T>.paginate(page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize < 1 || isEmpty()) return emptyList()
        // No-paging subscription (Android Auto passes Int.MAX_VALUE): return a capped prefix, NEVER the whole
        // library — otherwise the parceled payload can exceed the Binder limit and kill the service process.
        if (pageSize == Int.MAX_VALUE) return take(maxBrowseItems)

        val fromIndex = page.toLong() * pageSize
        if (fromIndex >= size) return emptyList()

        // Finite pageSize = a real paginating client that owns its page window; slice exactly what it asked for
        // (clamping here would skip items, since fromIndex advances by the client's pageSize, not ours).
        return subList(fromIndex.toInt(), minOf(fromIndex.toInt() + pageSize, size))
    }

    private companion object {
        /**
         * #27 anti-phantom-playback veto (BT / car / watch / notification sending PLAY over a queue that
         * was just restored). DELIBERATELY OFF.
         *
         * The veto was written against `service.awaitingFirstUserPlay`, but `service` was a lateinit that
         * this repo NEVER assigned, so `::service.isInitialized` was permanently false and the veto has
         * never executed a single time — registry row 27 records it as shipped, and it was dead code.
         * Wiring `service` (needed so external controllers can reach the service at all) would switch it
         * on for the first time as a SIDE EFFECT of an unrelated fix, and its failure mode is the mirror
         * image of the bug it prevents: a PLAY from the steering wheel after a restore would be DENIED
         * until the user taps play in the app. That trade belongs to a change of its own, tested in the
         * car — not smuggled in here. Flip to true only together with that on-device test.
         */
        const val PHANTOM_PLAY_VETO_ENABLED = false
    }
}
