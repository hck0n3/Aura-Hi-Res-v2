

package iad1tya.echo.music.ui.screens

import android.content.Context
import android.net.Uri
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import com.music.innertube.YouTube
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.AccountChannelHandleKey
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.AccountNameKey
import iad1tya.echo.music.constants.DataSyncIdKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.VisitorDataKey
import iad1tya.echo.music.db.MusicDatabaseEntryPoint
import iad1tya.echo.music.utils.AccountProfiles
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.utils.shouldRescueHandshake
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * HALLAZGO-061: process-level latch. The completion below runs on the application scope so it
 * SURVIVES the LoginScreen going away — but two recovery paths (the in-page detection and the
 * disposal safety net) can fire close together, so only the first CAS winner actually runs.
 * Reset in `finally` so a later logout -> login cycle in the same process can complete again.
 */
private val loginCompletionRunning = AtomicBoolean(false)

/**
 * Registry #190: how often the jar watcher polls the WebView cookie jar while the post-password
 * chain is wedged. Polling the jar (not URL callbacks) is what makes the completion immune to
 * every variant of the white screen: the jar is the truth, the URL is just where the WebView
 * happens to be stuck.
 */
internal const val JAR_WATCH_INTERVAL_MS = 500L

/**
 * Registry #190: how long a minted Google account session (password accepted) is given to
 * finish minting the YouTube session before the app re-loads the handshake itself — the same
 * passive fast-forward the account picker triggers manually, which the owner confirmed works
 * on the S26 Ultra.
 * OWNER REPORT (2026-09-05: "parpadea como loco, desaparece la página y aparece sucesivamente"):
 * 4s was too eager — on a slow S26 chain the rescue fired WHILE the page was still settling
 * (visually: load → vanish → load → vanish). 8s gives the full chain (post-password redirects
 * can legitimately take 5-6s on mobile) time to finish on its own; only a genuinely stuck
 * chain gets rescued, and the user is far less likely to be mid-typing when it fires.
 */
internal const val HANDSHAKE_RESCUE_GRACE_MS = 8000L

/**
 * Registry #190: total rescue attempts per screen visit. Each rescue re-loads the handshake
 * URL; if Google keeps failing to carry the session over to YouTube the loop stops instead
 * of reloading forever (the owner can still use the account picker, which forces the same
 * passive flow from a trusted chooser).
 * 2026-09-05: 3 → 2 — the third reload never cured anything the second didn't, and each
 * extra reload multiplies the flicker the owner reported.
 */
internal const val MAX_HANDSHAKE_RESCUES = 2

/**
 * Registry #182: the sign-in entry point. InnerTune — the reference implementation this flow
 * descends from — enters Google sign-in through the FULL YouTube handshake (ltmpl=music,
 * service=youtube, passive=true, continue → youtube.com/signin?action_handle_signin=true →
 * music.youtube.com), not a bare `continue=music.youtube.com`. That extra handshake leg is what
 * makes Google mint the .youtube.com session cookie (SAPISID) the whole login detection keys on;
 * with the bare continue the WebView can land on music.youtube.com without it, detection never
 * fires, and the app "se queda allí donde inicio sesión y no hace nada" (the owner's report).
 */
internal fun youTubeServiceLoginUrl(emailHint: String? = null): String {
    val base = "https://accounts.google.com/ServiceLogin" +
        "?ltmpl=music&service=youtube&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F"
    return if (emailHint.isNullOrBlank()) {
        base
    } else {
        base + "&Email=${Uri.encode(emailHint)}&login_hint=${Uri.encode(emailHint)}"
    }
}

/**
 * HALLAZGO-061: validates the fresh YouTube session and persists the account. Runs on the
 * APPLICATION scope, not the composition scope: the owner's v2.0.11 log proved the old
 * composition-scoped launch got cancelled when the user left the screen during the silent
 * ~1.5-5 s validation window, so the cookie persisted but the library syncs never ran.
 *
 * [onFinished] is invoked on the main thread with the validation result; pass null when the
 * caller (the disposal safety net) has no UI left to update. The visitor/dataSync states are
 * read AFTER the propagation delay because the JavascriptInterface callbacks deliver those
 * values asynchronously during the wait.
 *
 * [pairing] is what else must be stored with the account, in the settings of its own library (the phone's sync room, tvlink).
 * An account that is not the library's opens in its own ([AccountProfiles]): the app restarts and [onFinished] is not called.
 *
 * Returns false (and never calls [onFinished]) when another completion is already running.
 */
internal fun completeLogin(
    context: Context,
    syncUtils: SyncUtils,
    cookie: String,
    visitorDataOf: () -> String,
    dataSyncIdOf: () -> String,
    pairing: (MutablePreferences) -> Unit = {},
    onFinished: ((Boolean) -> Unit)?,
): Boolean {
    if (!loginCompletionRunning.compareAndSet(false, true)) return false
    context.applicationScope.launch {
        try {
            // Guest mode: no account is ever stored in the guest profile (also the TV link, which lands here).
            if (iad1tya.echo.music.utils.GuestProfile.active) {
                withContext(Dispatchers.Main) { onFinished?.invoke(false) }
                return@launch
            }
            // HALLAZGO-028: right after Google sign-in the session is still propagating on
            // YouTube's side — account_menu answered 500 backendError at 500 ms (owner then had
            // to press "Accede" again and go back). 1500 ms matches SimpMusic's proven delay,
            // and InnerTube.accountMenu now retries 5xx on a 1 s/2 s clock too.
            delay(1500)

            val visitorData = visitorDataOf()
            val dataSyncId = dataSyncIdOf()

            val (oldCookie, oldDataSyncId, oldVisitorData) = Triple(YouTube.cookie, YouTube.dataSyncId, YouTube.visitorData)
            // The library in use may be another account's: its requests go back to its own session.
            fun restoreSession() {
                YouTube.cookie = oldCookie
                YouTube.dataSyncId = oldDataSyncId
                YouTube.visitorData = oldVisitorData
            }

            YouTube.cookie = cookie
            YouTube.dataSyncId = dataSyncId
            YouTube.visitorData = visitorData

            Timber.d("Login: YouTube object initialized, validating...")

            YouTube.accountInfo().onSuccess { info ->
                val storeSession: (MutablePreferences) -> Unit = { prefs ->
                    prefs[InnerTubeCookieKey] = cookie
                    if (visitorData.isNotEmpty()) prefs[VisitorDataKey] = visitorData
                    if (dataSyncId.isNotEmpty()) prefs[DataSyncIdKey] = dataSyncId
                    prefs[AccountNameKey] = info.name
                    prefs[AccountEmailKey] = info.email.orEmpty()
                    prefs[AccountChannelHandleKey] = info.channelHandle.orEmpty()
                    pairing(prefs)
                }
                // Another account than the library's: it opens in its own, and the app restarts there. While the person is asked
                // whose a library is, the one in use goes on with its own session.
                val arriving = AccountProfiles.namesOf(cookie, info.channelHandle, info.email, info.name, dataSyncId)
                if (context.dataStore.data.first()[InnerTubeCookieKey] != cookie) restoreSession()
                val library = runCatching { AccountProfiles.libraryOf(context, arriving) }
                    .onFailure { Timber.w("Login: the account's library could not be told: %s", it.javaClass.simpleName) }.getOrNull()
                if (library?.inUse != true) {
                    if (library != null) {
                        runCatching { AccountProfiles.handOver(context, library.profile, arriving, storeSession) }
                            .onFailure { Timber.w("Login: the account's own library could not be prepared: %s", it.javaClass.simpleName) }
                    }
                    withContext(Dispatchers.Main) { onFinished?.invoke(false) }
                    return@launch
                }
                YouTube.cookie = cookie
                YouTube.dataSyncId = dataSyncId
                YouTube.visitorData = visitorData

                runCatching {
                    withContext(Dispatchers.IO) {
                        MusicDatabaseEntryPoint.get(context)
                            .clearArtistAccountSyncMarkers()
                    }
                }.onFailure { e ->
                    Timber.w(e, "Login: could not clear the artist account-sync markers")
                }

                context.dataStore.edit { storeSession(it) }
                if (dataSyncId.isEmpty()) YouTube.dataSyncId = oldDataSyncId
                AccountProfiles.remember(context)
                // Row 808 (H13): the import lists switch to this account now, before any writer (a Follow tap, the sync screen) edits
                // them as if they were still the previous account's.
                iad1tya.echo.music.utils.ImportFollowsAccounts.adopt(context)
                syncUtils.syncLibraryAfterLogin()

                Timber.d("Login: Successfully logged in as ${info.name}")
                withContext(Dispatchers.Main) { onFinished?.invoke(true) }
            }.onFailure {
                if (context.dataStore.data.first()[InnerTubeCookieKey] != cookie) restoreSession()
                Timber.e(it, "Login: Authentication validation failed")
                reportException(it)
                withContext(Dispatchers.Main) { onFinished?.invoke(false) }
            }
        } finally {
            loginCompletionRunning.set(false)
        }
    }
    return true
}
