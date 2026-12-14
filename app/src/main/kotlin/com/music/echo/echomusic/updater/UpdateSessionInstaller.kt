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

    /** What the last session answered; the card reads it and calls [consume]. */
    sealed interface Result {
        data object Success : Result
        /** The user closed the system's confirmation: back to «Instalar». */
        data object Aborted : Result
        /** A policy refused it (device admin, Samsung «Bloqueador automático» and the like). */
        data object Blocked : Result
        /** Any other failure: the card falls back to the system installer screen (ACTION_VIEW). */
        data class Failed(val status: Int) : Result
    }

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

    /** How long after committing a session a «package replaced» still counts as this card's install. */
    internal const val MARKER_WINDOW_MS = 60L * 60L * 1000L

    /** Writes [apk] into a new session and commits it. False when the session could not even be created or written. */
    fun install(context: Context, apk: File, version: String): Boolean {
        val ctx = context.applicationContext
        val installer = ctx.packageManager.packageInstaller
        // Row 1244 (review): a session left waiting for a confirmation the user never answered is abandoned first, so a new
        // «Instalar» never stacks a second pending install of the same APK.
        runCatching {
            installer.mySessions.filter { it.appPackageName == ctx.packageName }.forEach { old ->
                runCatching { installer.abandonSession(old.sessionId) }
            }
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
                // Mutable: the system adds the status extras to this explicit intent.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(ctx, sessionId, intent, flags)
                // Read by UpdateReplacedReceiver in the new build: Android closes Aura to apply the update, so the user is
                // told. Written synchronously and BEFORE the commit: the process may be gone right after it.
                ctx.getSharedPreferences(MARKER_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(MARKER_TARGET, version).putLong(MARKER_AT, System.currentTimeMillis()).commit()
                session.commit(pending.intentSender)
            }
            Timber.tag(TAG).i("install session committed: target=%s", version)
            true
        } catch (e: Exception) {
            Timber.tag(TAG).w("install session failed: %s", e.javaClass.simpleName)
            if (sessionId != -1) runCatching { installer.abandonSession(sessionId) }
            false
        }
    }

    internal const val TAG = "UpdateInstall"
}

/** Status of [UpdateSessionInstaller]'s session (not exported: only the system, through our own PendingIntent, sends it). */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateSessionInstaller.ACTION_STATUS) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        Timber.tag(UpdateSessionInstaller.TAG).i(
            "install status=%d target=%s",
            status,
            intent.getStringExtra(UpdateSessionInstaller.EXTRA_VERSION),
        )
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                val opened = confirm != null && runCatching {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
                if (!opened) UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Failed(status))
            }
            PackageInstaller.STATUS_SUCCESS -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Success)
            PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Aborted)
            PackageInstaller.STATUS_FAILURE_BLOCKED -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Blocked)
            else -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Failed(status))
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
                    NotificationChannel("app_updates", "Actualizaciones de la app", NotificationManager.IMPORTANCE_DEFAULT),
                )
            }
            val open = PendingIntent.getActivity(
                context,
                UPDATED_NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, "app_updates")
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
