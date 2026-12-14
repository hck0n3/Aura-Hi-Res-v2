package iad1tya.echo.music.echomusic.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.R
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/**
 * Installs a verified update APK through a PackageInstaller session (owner 2026-12-14: «desde allí mismo se instala», without
 * the system confirmation when Android allows it). On Android 12+ the session asks for USER_ACTION_NOT_REQUIRED: Aura is
 * updating itself and declares UPDATE_PACKAGES_WITHOUT_USER_ACTION, so the system may skip its dialog; when it still wants
 * one it answers STATUS_PENDING_USER_ACTION and [UpdateInstallReceiver] opens it. The caller runs
 * [ApkVersionInspector.installGate] BEFORE [install] (rows 121/217): this class never decides what is installable.
 */
object UpdateSessionInstaller {

    /**
     * What a session answered; the card reads it and calls [consume]. Every answer names its session (row 1244, third review):
     * the card only acts on the session it is waiting for, never on the ABORTED of one it abandoned itself.
     */
    sealed interface Result {
        val sessionId: Int
        data class Success(override val sessionId: Int) : Result
        /** Android asked the user to confirm (its screen was opened, or could not be from the background). */
        data class PendingUser(override val sessionId: Int) : Result
        /** The user closed the system's confirmation: back to «Instalar». */
        data class Aborted(override val sessionId: Int) : Result
        /** A policy refused it (device admin, Samsung «Bloqueador automático» and the like). */
        data class Blocked(override val sessionId: Int) : Result
        /** Any other failure: the card falls back to the system installer screen (ACTION_VIEW). */
        data class Failed(override val sessionId: Int, val status: Int) : Result
    }

    /**
     * [install]'s answer when one of Aura's sessions may still be installing: no second session is opened, the card goes
     * back to «Instalar» with a short notice (never «Instalando…» with no way out) and that session's answer still counts.
     */
    const val ALREADY_INSTALLING = -2

    /** The session the card is waiting for; -1 when none. */
    @Volatile
    var currentSessionId: Int = -1
        private set

    /**
     * Whether [old] may be abandoned ([UpdateBannerRules.mayAbandon]). [waitingForUser]: the session the card knows is
     * waiting for the user's confirmation (-1: none). Its age comes from the marker [install] writes before committing
     * (sixth review); the bound is the system's own longest verifier wait, PackageManager.MAXIMUM_VERIFICATION_TIMEOUT.
     */
    private fun mayAbandon(ctx: Context, old: PackageInstaller.SessionInfo, waitingForUser: Int, now: Long): Boolean {
        val marker = ctx.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE)
        val committedAt = if (marker.getInt(MARKER_SESSION, -1) == old.sessionId) marker.getLong(MARKER_AT, 0L) else 0L
        return UpdateBannerRules.mayAbandon(
            active = old.isActive,
            progress = old.progress,
            waitingForUser = waitingForUser != -1 && old.sessionId == waitingForUser,
            committedAgoMs = if (committedAt > 0L) now - committedAt else null,
            staleAfterMs = PackageManager.MAXIMUM_VERIFICATION_TIMEOUT,
        )
    }

    private fun ownSessions(ctx: Context): List<PackageInstaller.SessionInfo> = runCatching {
        ctx.packageManager.packageInstaller.mySessions.filter { it.appPackageName == ctx.packageName }
    }.getOrDefault(emptyList())

    /**
     * Sixth review of row 1244: the same check as [abandonOwnSessions], abandoning nothing — the card asks it BEFORE the
     * library copy, so an impatient «Instalar» never writes a whole ZIP only to find an install already going on. A session
     * found becomes [currentSessionId] (its answer counts). Returns its id, or -1.
     */
    fun runningSession(context: Context, waitingForUser: Int = -1): Int {
        val ctx = context.applicationContext
        val now = System.currentTimeMillis()
        val running = ownSessions(ctx).firstOrNull { !mayAbandon(ctx, it, waitingForUser, now) }?.sessionId ?: -1
        if (running != -1) currentSessionId = running
        return running
    }

    /**
     * Abandons this app's own sessions that may be abandoned («Posponer», a new «Instalar»): never one the system may be
     * installing (fourth to sixth reviews of row 1244). Returns false when such a session was left alone; it becomes
     * [currentSessionId], so its answer is the one the card listens to.
     */
    fun abandonOwnSessions(context: Context, waitingForUser: Int = -1): Boolean {
        val ctx = context.applicationContext
        val installer = ctx.packageManager.packageInstaller
        val now = System.currentTimeMillis()
        var installing = -1
        ownSessions(ctx).forEach { old ->
            if (mayAbandon(ctx, old, waitingForUser, now)) {
                runCatching { installer.abandonSession(old.sessionId) }
            } else {
                installing = old.sessionId
            }
        }
        // Fifth review: the session the system is installing becomes the one whose answer the card listens to.
        currentSessionId = installing
        return installing == -1
    }

    /** The session's progress as Android reports it, or null when the session no longer exists (installed or finished). */
    fun sessionProgress(context: Context, sessionId: Int): Float? =
        runCatching { context.packageManager.packageInstaller.getSessionInfo(sessionId)?.progress }.getOrNull()

    private val _result = MutableStateFlow<Result?>(null)
    val result: StateFlow<Result?> = _result.asStateFlow()

    fun consume() {
        _result.value = null
    }

    internal fun report(result: Result) {
        _result.value = result
    }

    internal const val ACTION_STATUS = "iad1tya.echo.music.UPDATE_INSTALL_STATUS"
    internal const val EXTRA_VERSION = "update_version"
    internal const val EXTRA_SESSION = "update_session"

    /**
     * Whether «…y te avisará al terminar» is true: notifications allowed for Aura (POST_NOTIFICATIONS on 13+, or not blocked in
     * the system settings) and the «app_updates» channel not switched off (row 1244, third review).
     */
    fun canNotifyWhenDone(context: Context): Boolean = runCatching {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return@runCatching false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(UPDATES_CHANNEL)
            channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        } else {
            true
        }
    }.getOrDefault(false)

    internal const val UPDATES_CHANNEL = "app_updates"

    /**
     * Row 1244 (review): the card installs in place only where the build may ask to install packages at all. The FOSS manifest
     * removes REQUEST_INSTALL_PACKAGES, so there the card would end in «Permitir» with no way out: the startup keeps the
     * update screen instead.
     */
    fun canInstallInPlace(context: Context): Boolean = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        info.requestedPermissions?.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES) == true
    }.getOrDefault(false)

    internal const val MARKER_PREFS = "update_install_marker"
    internal const val MARKER_TARGET = "target"
    internal const val MARKER_AT = "at"
    /** Sixth review: which session [MARKER_AT] belongs to, so a session's age since its commit is known after a restart. */
    internal const val MARKER_SESSION = "session"

    /** How long after committing a session a «package replaced» still counts as this card's install. */
    internal const val MARKER_WINDOW_MS = 60L * 60L * 1000L

    /**
     * Writes [apk] into a new session and commits it; returns its id, -1 when the session could not even be created or
     * written, or [ALREADY_INSTALLING]. The new session becomes [currentSessionId] before the commit, so its answers are never
     * mistaken for stale ones.
     */
    fun install(context: Context, apk: File, version: String, waitingForUser: Int = -1): Int {
        val ctx = context.applicationContext
        val installer = ctx.packageManager.packageInstaller
        // Row 1244 (review): a session left waiting for a confirmation the user never answered is abandoned first, so a new
        // «Instalar» never stacks a second pending install of the same APK. Their ABORTED answers name the old ids: ignored.
        // One the system may be installing is left alone, and no second session is opened next to it.
        if (!abandonOwnSessions(ctx, waitingForUser)) {
            Timber.tag(TAG).i("an install is already running (session %d); no new session", currentSessionId)
            return ALREADY_INSTALLING
        }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        var sessionId = -1
        return try {
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(ctx, UpdateInstallReceiver::class.java)
                    .setAction(ACTION_STATUS)
                    .putExtra(EXTRA_VERSION, version)
                    .putExtra(EXTRA_SESSION, sessionId)
                // Mutable: the system adds the status extras to this explicit intent.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(ctx, sessionId, intent, flags)
                // Read by UpdateReplacedReceiver in the new build: Android closes Aura to apply the update, so the user is
                // told. Written synchronously and BEFORE the commit: the process may be gone right after it.
                ctx.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(MARKER_TARGET, version).putLong(MARKER_AT, System.currentTimeMillis())
                    .putInt(MARKER_SESSION, sessionId).commit()
                currentSessionId = sessionId
                session.commit(pending.intentSender)
            }
            Timber.tag(TAG).i("install session committed: target=%s", version)
            sessionId
        } catch (e: Exception) {
            Timber.tag(TAG).w("install session failed: %s", e.javaClass.simpleName)
            if (sessionId != -1) runCatching { installer.abandonSession(sessionId) }
            if (currentSessionId == sessionId) currentSessionId = -1
            -1
        }
    }

    internal const val TAG = "UpdateInstall"
}

/** Status of [UpdateSessionInstaller]'s session (not exported: only the system, through our own PendingIntent, sends it). */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateSessionInstaller.ACTION_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val session = intent.getIntExtra(
            UpdateSessionInstaller.EXTRA_SESSION,
            intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1),
        )
        Timber.tag(UpdateSessionInstaller.TAG).i(
            "install status=%d session=%d target=%s",
            status,
            session,
            intent.getStringExtra(UpdateSessionInstaller.EXTRA_VERSION),
        )
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                val opened = confirm != null && runCatching {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
                UpdateSessionInstaller.report(
                    if (opened) UpdateSessionInstaller.Result.PendingUser(session) else UpdateSessionInstaller.Result.Failed(session, status),
                )
            }
            PackageInstaller.STATUS_SUCCESS -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Success(session))
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Aborted(session))
            PackageInstaller.STATUS_FAILURE_BLOCKED -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Blocked(session))
            else -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Failed(session, status))
        }
    }
}

/**
 * Row 1244 (review): with no confirmation screen Android closes Aura to apply the update and nothing reopens it, which looks
 * like a crash. The new build receives MY_PACKAGE_REPLACED and, only when the card started that install (its marker, at most
 * an hour old), posts «Aura se actualizó — toca para abrir». No activity is started from the background.
 */
class UpdateReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = context.getSharedPreferences(UpdateSessionInstaller.MARKER_PREFS, Context.MODE_PRIVATE)
        val at = prefs.getLong(UpdateSessionInstaller.MARKER_AT, 0L)
        prefs.edit().clear().apply()
        val age = System.currentTimeMillis() - at
        if (at <= 0L || age !in 0L until UpdateSessionInstaller.MARKER_WINDOW_MS) return
        Timber.tag(UpdateSessionInstaller.TAG).i("update applied: now=%s", BuildConfig.VERSION_NAME)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // The same channel as the «Actualización disponible» notice (MainActivity, UpdateCheckWorker).
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(UpdateSessionInstaller.UPDATES_CHANNEL, "Actualizaciones de la app", NotificationManager.IMPORTANCE_DEFAULT),
                )
            }
            val open = PendingIntent.getActivity(
                context,
                UPDATED_NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, UpdateSessionInstaller.UPDATES_CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_nobg)
                .setContentTitle(context.getString(R.string.update_done_title))
                .setContentText(context.getString(R.string.update_done_body, BuildConfig.VERSION_NAME))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(UPDATED_NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val UPDATED_NOTIFICATION_ID = 2004
    }
}
