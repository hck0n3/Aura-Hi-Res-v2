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
        /** Android asked the user to confirm (its screen was opened, or not: from the background, or the card not in front). */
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

    /**
     * Eleventh review of row 1244: [install]'s answer when the card left the front while the APK was written into the
     * session — it is abandoned before the commit, so nothing installs (Android 12+ would close Aura) or asks behind it.
     */
    const val NOT_IN_FRONT = -3

    /** The session the card is waiting for; -1 when none. */
    @Volatile
    var currentSessionId: Int = -1
        private set

    /**
     * Tenth/eleventh reviews of row 1244: the card is on screen and Aura is in front ([UpdateBannerRules.cardInFront]), set
     * by the card (at once on pause and resume). [install] commits and [UpdateInstallReceiver] opens Android's confirmation
     * only then. Otherwise the confirmation is NOT opened: the session stays waiting with no window, it is marked
     * ([MARKER_HELD]) as waiting for the user, and the next «Instalar» (offered through «La instalación no terminó») abandons
     * it and opens a new one.
     */
    @Volatile
    var cardInFront: Boolean = false

    /**
     * Whether [old] may be abandoned ([UpdateBannerRules.mayAbandon]). [waitingForUser]: the session the card knows is
     * waiting for the user's confirmation (-1: none). Whether it is stale comes from the mark [install] writes before
     * committing (seventh review: build, boot count and monotonic clock, never the wall clock); the bound is the system's
     * own longest verifier wait, PackageManager.MAXIMUM_VERIFICATION_TIMEOUT. Only Android 12/12L waits for the user AFTER
     * parsing ([UpdateBannerRules.mayAbandon]'s waitsParsed; AOSP android-12.0.0_r34 and 12.1.0_r1).
     */
    private fun mayAbandon(ctx: Context, old: PackageInstaller.SessionInfo, waitingForUser: Int, now: UpdateBannerRules.SessionMark): Boolean {
        val marker = ctx.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE)
        val mark = if (marker.getInt(MARKER_SESSION, -1) == old.sessionId) {
            UpdateBannerRules.SessionMark(marker.getInt(MARKER_VERSION_CODE, 0), marker.getInt(MARKER_BOOT, -1), marker.getLong(MARKER_ELAPSED, 0L))
        } else {
            null
        }
        // Only for a session Aura has no mark for: Android's own creation time (wall clock, API 30+).
        val createdAgo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) System.currentTimeMillis() - old.createdMillis else null
        return UpdateBannerRules.mayAbandon(
            active = old.isActive,
            progress = old.progress,
            // Eleventh review: or one whose confirmation the receiver did not open (that window does not exist; Android 12
            // would otherwise keep it at 0.9 for an hour, «pending» with nothing to confirm).
            waitingForUser = (waitingForUser != -1 && old.sessionId == waitingForUser) || marker.getInt(MARKER_HELD, -1) == old.sessionId,
            stale = UpdateBannerRules.sessionStale(mark, now, createdAgo, PackageManager.MAXIMUM_VERIFICATION_TIMEOUT),
            waitsParsed = Build.VERSION.SDK_INT == Build.VERSION_CODES.S || Build.VERSION.SDK_INT == Build.VERSION_CODES.S_V2,
        )
    }

    /** This build, this boot and the time since it — what [install] marks a session with and what it is compared to. */
    private fun markNow(ctx: Context): UpdateBannerRules.SessionMark = UpdateBannerRules.SessionMark(
        versionCode = BuildConfig.VERSION_CODE,
        boot = runCatching { android.provider.Settings.Global.getInt(ctx.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1) }
            .getOrDefault(-1),
        elapsedMs = android.os.SystemClock.elapsedRealtime(),
    )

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
        val now = markNow(ctx)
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
        val now = markNow(ctx)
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
    /**
     * Sixth/seventh reviews: which session the mark belongs to, and where and when it was committed (build, boot count,
     * elapsedRealtime), so its age is known after a restart. [UpdateReplacedReceiver] clears only its own keys
     * ([MARKER_TARGET], [MARKER_AT]): these outlive an update, so a session from an older build is known as such.
     */
    internal const val MARKER_SESSION = "session"
    internal const val MARKER_VERSION_CODE = "version_code"
    internal const val MARKER_BOOT = "boot"
    internal const val MARKER_ELAPSED = "elapsed"
    /** Eleventh review: the session whose confirmation [UpdateInstallReceiver] did not open (the card was not in front). */
    internal const val MARKER_HELD = "held"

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
                // Eleventh review: writing the APK took a moment; the user may have left. Read again right before committing.
                if (!cardInFront) {
                    Timber.tag(TAG).i("install not committed: the card is not in front (session %d)", sessionId)
                    runCatching { session.abandon() }
                    if (currentSessionId == sessionId) currentSessionId = -1
                    return NOT_IN_FRONT
                }
                // Read by UpdateReplacedReceiver in the new build: Android closes Aura to apply the update, so the user is
                // told. Written synchronously and BEFORE the commit: the process may be gone right after it.
                val mark = markNow(ctx)
                ctx.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(MARKER_TARGET, version).putLong(MARKER_AT, System.currentTimeMillis())
                    .putInt(MARKER_VERSION_CODE, mark.versionCode).putInt(MARKER_BOOT, mark.boot).putLong(MARKER_ELAPSED, mark.elapsedMs)
                    .putInt(MARKER_SESSION, sessionId).remove(MARKER_HELD).commit()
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
                // Tenth/eleventh reviews of row 1244: never over another screen or app. With the card not in front the
                // confirmation is NOT opened (its intent is dropped): the session is marked as waiting for the user, the card
                // sees «Android asked» and, back in front, says «La instalación no terminó»; its «Instalar» abandons this
                // session and opens a new one (after a restart too, through the mark).
                if (!UpdateSessionInstaller.cardInFront) {
                    Timber.tag(UpdateSessionInstaller.TAG).i("confirmation not opened: the card is not in front (session %d)", session)
                    context.getSharedPreferences(UpdateSessionInstaller.MARKER_PREFS, Context.MODE_PRIVATE).edit()
                        .putInt(UpdateSessionInstaller.MARKER_HELD, session).commit()
                    UpdateSessionInstaller.report(UpdateSessionInstaller.Result.PendingUser(session))
                    return
                }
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
        // Seventh review of row 1244: only this receiver's own keys. The session's mark stays, so a session of Aura's that
        // survived an update done another way is known to predate this build and can be abandoned.
        prefs.edit().remove(UpdateSessionInstaller.MARKER_TARGET).remove(UpdateSessionInstaller.MARKER_AT).apply()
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
                .setSmallIcon(R.drawable.ic_stat_aura)
                .setContentTitle(context.getString(R.string.update_done_title))
                .setContentText(context.getString(R.string.update_done_body, BuildConfig.VERSION_NAME))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(iad1tya.echo.music.utils.TemporaryNotices.LIFETIME_MS)
                .build()
            NotificationManagerCompat.from(context).notify(UPDATED_NOTIFICATION_ID, notification)
            // The «Novedades de la versión» sheet tells it when Aura opens: no capsule on top of it.
            iad1tya.echo.music.utils.AuraNotices.post(
                context,
                iad1tya.echo.music.utils.AuraNotice(
                    id = iad1tya.echo.music.utils.AuraNotices.ID_UPDATED,
                    kind = iad1tya.echo.music.utils.AuraNotice.Kind.UPDATE,
                    title = context.getString(R.string.update_done_title),
                    body = BuildConfig.VERSION_NAME,
                    route = iad1tya.echo.music.utils.NotificationTapIntents.ROUTE_UPDATE,
                    announced = true,
                ),
            )
        }
    }

    private companion object {
        const val UPDATED_NOTIFICATION_ID = iad1tya.echo.music.utils.TemporaryNotices.UPDATED_ID
    }
}
