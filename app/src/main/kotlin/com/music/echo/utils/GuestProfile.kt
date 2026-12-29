package iad1tya.echo.music.utils

import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.db.InternalDatabase
import iad1tya.echo.music.playback.MusicService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import kotlin.system.exitProcess

/**
 * Guest mode (owner 2026-12-16: «que la aplicación me permita tener un modo invitado… como tener un perfil nuevo de Aura, para no
 * dañar mi algoritmo ni nada de mi cuenta, totalmente independiente y separado»).
 *
 * The profile is chosen once per process, before anything is opened ([init] runs in `App.attachBaseContext`), and switching
 * restarts the app ([switchTo]), so no store ever changes under a running screen. While the guest profile is active:
 *  - the library, history, likes, playlists and every other table live in their own database file ([dbName]);
 *  - the settings DataStore is its own file ([GUEST_SETTINGS], see `utils/DataStore.kt`), started as a copy of the owner's
 *    settings without [NOT_COPIED] (account, credentials, taste), and discarded on exit;
 *  - the learning stores that shape recommendations use their own SharedPreferences ([prefsName]) or folder ([dir]);
 *  - requests run signed out (`YouTube.signedOutOnly`), and scrobbling, device sync, automatic backup, restore and the release
 *    radar do nothing.
 *
 * There are two guests (owner 2026-12-29: «que el modo invitado pregunte si quiere acceder con memoria o sin memoria»), chosen on
 * the way in. Without memory it starts from zero and is deleted on exit. With memory ([remembers]) it has files of its own
 * ([MEMORY_DB_NAME], …) that stay, so the next time it goes on where it was. Neither sees the other's files or the owner's.
 *
 * The owner's files are never opened for writing by the guest and are all there again after [switchTo] back. The licence
 * (`license/`) has its own preferences and is not touched by any of this.
 */
object GuestProfile {
    const val PREFS = "aura_profile"
    private const val KEY_ACTIVE = "guest_active"
    const val GUEST_DB_NAME = "song_guest.db"
    const val GUEST_SETTINGS = "settings_guest"
    const val GUEST_PREFS_SUFFIX = "__guest"
    const val GUEST_DIR = "guest_profile"
    const val MEMORY_DB_NAME = "song_guest_memory.db"
    const val MEMORY_SETTINGS = "settings_guest_memory"
    const val MEMORY_PREFS_SUFFIX = "__guest_memory"
    const val MEMORY_DIR = "guest_memory"
    private const val KEY_REMEMBERS = "guest_remembers"
    private const val TAG = "GuestProfile"

    /** Fixed for the life of the process: [switchTo] restarts the app instead of flipping it. */
    @Volatile
    var active: Boolean = false
        private set

    /** The guest in is the one with memory. Fixed like [active]; only means something with it. */
    @Volatile
    var remembers: Boolean = false
        private set

    /** Reads the chosen profile. Called first thing in `App.attachBaseContext`, before any store is opened. */
    fun init(context: Context) {
        active = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ACTIVE, false)
        }.getOrDefault(false)
        remembers = active && runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_REMEMBERS, false)
        }.getOrDefault(false)
    }

    /** The Room database file of the profile in use (`di/AppModule.kt`). */
    fun dbName(): String = dbNameFor(active, remembers)

    internal fun dbNameFor(guest: Boolean, remembers: Boolean = false): String = when {
        !guest -> InternalDatabase.DB_NAME
        remembers -> MEMORY_DB_NAME
        else -> GUEST_DB_NAME
    }

    /** The SharedPreferences file of a learning store for the profile in use. */
    fun prefsName(name: String): String = prefsNameFor(name, active, remembers)

    internal fun prefsNameFor(name: String, guest: Boolean, remembers: Boolean = false): String = when {
        !guest -> name
        remembers -> name + MEMORY_PREFS_SUFFIX
        else -> name + GUEST_PREFS_SUFFIX
    }

    /** The folder a per-profile file lives in: [base] itself for the owner, its own sub-folder for each guest. */
    fun dir(base: File): File = if (active) File(base, if (remembers) MEMORY_DIR else GUEST_DIR).also { it.mkdirs() } else base

    /**
     * Settings keys the guest copy starts WITHOUT (by name): the YouTube account and every other credential, so the guest is
     * signed out everywhere, and what the owner taught Aura (dislikes, onboarding taste, pins, saved lists, discovery history),
     * so the guest starts from zero. Everything else (sound, EQ switches, theme, language) starts as the owner has it; what the
     * guest changes stays in the guest copy and is thrown away on exit.
     */
    internal val NOT_COPIED: Set<String> = setOf(
        // YouTube account and its sync state
        "innerTubeCookie", "visitorData", "dataSyncId", "accountName", "accountEmail", "accountChannelHandle", "useLoginForBrowse",
        "ytmLastSyncEpochMs", "ytmUploadLastCompletedEpochMs", "ytmUploadProgress", "ytm_account_reads_incomplete", "last_full_sync",
        "last_liked_sync_time", "open_ytm_sync_after_login", "song_url_cache_blob",
        "import_follows_account", "import_follows_awaiting_confirm", "import_follows_local_only", "import_follows_pending_held_v1",
        "import_follows_written_by_import", "imported_playlist_ids",
        // Other accounts and keys
        "spotify_sp_dc", "spotify_sp_key", "spotify_account_name", "spotify_account_avatar_url", "spotify_access_token",
        "spotify_access_token_expires_at", "spotifyAutoSyncSourceIds", "spotifyLinkedPlaylistIds",
        "discordToken", "lastfmSession", "lastfmUsername", "lastfmTasteCache", "lastfmTasteFetchedAt",
        "listenBrainzToken", "listenBrainzTasteCache", "listenBrainzTasteFetchedAt",
        "listenTogetherUsername", "listenTogetherSessionToken", "listenTogetherRoomCode", "listenTogetherBlockedUsers",
        "deviceSyncCode", "deviceSyncDeviceId", "deviceSyncDeviceName",
        "openRouterApiKey", "deeplApiKey",
        // Automatic backup (the guest never backs up over the owner's copies)
        "auto_backup_enabled", "auto_backup_folder", "auto_backup_anchor", "auto_backup_anchor_at", "auto_backup_last_ok_folder",
        "auto_backup_last_ok", "auto_backup_last_failed", "auto_backup_last_db_failed", "auto_backup_last_empty",
        "auto_backup_last_full_size", "auto_backup_shrunk", "auto_backup_elsewhere", "auto_backup_own_copies",
        "update_backup_last_size", "update_backup_anchor", "update_backup_largest_size", "update_backup_largest_name",
        // Taste and personal lists
        "taste_ai_consent_version", "dislikedItems", "artistDropRecords", "onboardingGenres", "onboardingArtistsDone", "weeklyDiscoveryHistory", "weeklyDiscoveryAttemptMs",
        "aiRecommendedPlaylist", "aura_home_hero_day", "own_auto_lists", "pinnedPodcasts", "podcastProgress", "podcastSpeeds", "wrapped_home_dismissed_year", "saveFollowedReleasesSince",
        "libraryPinsV1", "homeAutoPinnedV1", "savedExternalListsV1", "suppressedPlaylistIds",
        "exportingSongIds", "exportedSongIds", "exportedVideoIds", "exportedFileUris",
    )

    /** [NOT_COPIED] for the keys that end in the account they belong to (`…@<tag>`). */
    private val NOT_COPIED_PER_ACCOUNT = listOf(
        "spotify_liked_imported_ids@", "spotify_imported_artist_ids@", "import_follows_awaiting_confirm@", "import_follows_local_only@",
    )

    /**
     * The download index and its files are shared by both profiles. The ids the guest ADDED to it (absent from it before) are
     * recorded in [PREFS] (not a guest file, so [discardGuestData] keeps it) and removed from the index at the owner's next start
     * (`DownloadUtil`); the guest may remove only those (`ExoDownloadService`).
     */
    private const val KEY_GUEST_DOWNLOADS = "guest_download_ids"

    fun guestDownloadIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_GUEST_DOWNLOADS, null).orEmpty().toSet()

    @Synchronized
    fun recordGuestDownload(context: Context, id: String) {
        val ids = guestDownloadIds(context)
        if (id in ids) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY_GUEST_DOWNLOADS, ids + id).commit()
    }

    /** Owner profile only: the downloads the last guest added, handed over once and forgotten. */
    @Synchronized
    fun takeGuestDownloads(context: Context): Set<String> {
        if (active) return emptySet()
        val ids = guestDownloadIds(context)
        if (ids.isNotEmpty()) context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_GUEST_DOWNLOADS).commit()
        return ids
    }

    /** Pure: [owner] without [NOT_COPIED]: this phone's settings with nothing of the person who used it. */
    internal fun withoutPersonal(owner: Preferences): MutablePreferences {
        val copy = owner.toMutablePreferences()
        owner.asMap().keys.filter { key -> key.name in NOT_COPIED || NOT_COPIED_PER_ACCOUNT.any(key.name::startsWith) }.forEach {
            @Suppress("UNCHECKED_CAST")
            copy.remove(it as Preferences.Key<Any>)
        }
        return copy
    }

    /** Pure: the guest's first settings, [withoutPersonal] and with auto-download on like off. */
    internal fun guestCopyOf(owner: Preferences): Preferences {
        val copy = withoutPersonal(owner)
        // Its default is on: the guest starts with it off, so a like does not fill the shared download cache.
        copy[iad1tya.echo.music.constants.AutoDownloadOnLikeKey] = false
        return copy.toPreferences()
    }

    /**
     * Deletes every file of the guest without memory (database, settings copy, learning preferences, folders). Owner profile
     * only: in the guest profile these files are open. Run at every owner start (leftovers of the last guest) and before a new guest starts.
     */
    fun discardGuestData(context: Context) {
        if (active) return
        val app = context.applicationContext
        runCatching { app.deleteDatabase(GUEST_DB_NAME) }
        runCatching { app.preferencesDataStoreFile(GUEST_SETTINGS).delete() }
        runCatching {
            File(app.dataDir, "shared_prefs").listFiles()
                ?.filter { it.name.endsWith("$GUEST_PREFS_SUFFIX.xml") }
                ?.forEach { app.deleteSharedPreferences(it.name.removeSuffix(".xml")) }
        }
        runCatching {
            app.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit().remove(prefsNameFor("app_language", guest = true)).commit()
        }
        listOf(app.filesDir, app.noBackupFilesDir, File(app.noBackupFilesDir, iad1tya.echo.music.cloud.RcloneConfigFiles.DIR))
            .forEach { base -> runCatching { File(base, GUEST_DIR).takeIf { it.exists() }?.deleteRecursively() } }
    }

    /**
     * Enters ([guest] true) or leaves the guest profile: stops playback, starts a fresh guest (its old files deleted, its settings
     * copied from the owner's) or, with [remember], the one with memory as it was left, saves the choice and restarts the app, so
     * every store is opened again for the new profile.
     */
    fun switchTo(context: Context, guest: Boolean, remember: Boolean = false) {
        if (guest == active) return
        val app = context.applicationContext
        app.applicationScope.launch(Dispatchers.IO) {
            Timber.tag(TAG).i("GUEST_MODE switching to %s", if (guest) "guest" else "owner")
            runCatching { app.stopService(Intent(app, MusicService::class.java)) }
            if (guest) {
                discardGuestData(app)
                // The guest with memory gets the owner's settings only the first time.
                if (!remember || !app.preferencesDataStoreFile(MEMORY_SETTINGS).exists()) {
                    runCatching { app.seedGuestSettings(remember) }
                        .onFailure { Timber.tag(TAG).w("GUEST_MODE settings copy failed: %s", it.javaClass.simpleName) }
                }
            }
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_REMEMBERS, guest && remember).putBoolean(KEY_ACTIVE, guest).commit()
            val restart = Intent(app, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            app.startActivity(restart)
            AppLogger.flushBlocking()
            exitProcess(0)
        }
    }
}
