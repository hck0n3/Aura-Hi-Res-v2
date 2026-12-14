package iad1tya.echo.music.echomusic.updater

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.IntentCompat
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

    /** Writes [apk] into a new session and commits it. False when the session could not even be created or written. */
    fun install(context: Context, apk: File, version: String): Boolean {
        val ctx = context.applicationContext
        val installer = ctx.packageManager.packageInstaller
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
