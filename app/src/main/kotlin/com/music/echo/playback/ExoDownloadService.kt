

package iad1tya.echo.music.playback

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.widget.Toast
import androidx.media3.common.util.NotificationUtil
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.PlatformScheduler
import androidx.media3.exoplayer.scheduler.Scheduler
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.GuestProfile
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject


@AndroidEntryPoint
class ExoDownloadService : DownloadService(
    NOTIFICATION_ID,
    1000L,
    CHANNEL_ID,
    R.string.downloading,
    0
) {
    @Inject
    lateinit var downloadUtil: DownloadUtil

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == REMOVE_ALL_PENDING_DOWNLOADS) {
            downloadManager.currentDownloads.forEach { download ->
                // "Cancel" is for what is still downloading. A song that was ALREADY complete and is only passing through
                // the queue again (a "download all" over a list that includes it) is not an unfinished download:
                // removing it deletes bytes the user already has and was relying on offline.
                if (!OfflineIntegrity.isFullyOnDisk(downloadUtil.downloadCache, download.request.id) &&
                    guestMayRemove(download.request.id)
                ) {
                    downloadManager.removeDownload(download.request.id)
                }
            }
        }
        return super.onStartCommand(guestFiltered(intent), flags, startId)
    }

    /** Guest mode: only the downloads the guest added (`GuestProfile.recordGuestDownload`); the owner's are shared files. */
    private fun guestMayRemove(id: String): Boolean = !GuestProfile.active || id in GuestProfile.guestDownloadIds(this)

    /**
     * Guest mode: a download the guest adds is recorded (and removed again at the owner's next start, `DownloadUtil`); removing
     * the owner's downloads, one or all, is refused with a toast (the guest's own are removed).
     */
    private fun guestFiltered(intent: Intent?): Intent? {
        if (!GuestProfile.active || intent == null) return intent
        when (intent.action) {
            DownloadService.ACTION_ADD_DOWNLOAD -> {
                @Suppress("DEPRECATION")
                val id = intent.getParcelableExtra<DownloadRequest>(DownloadService.KEY_DOWNLOAD_REQUEST)?.id
                if (id != null) downloadUtil.noteGuestDownload(id)
                return intent
            }
            DownloadService.ACTION_REMOVE_DOWNLOAD -> {
                val id = intent.getStringExtra(DownloadService.KEY_CONTENT_ID)
                if (id == null || guestMayRemove(id)) return intent
            }
            DownloadService.ACTION_REMOVE_ALL_DOWNLOADS -> GuestProfile.guestDownloadIds(this).forEach { downloadManager.removeDownload(it) }
            else -> return intent
        }
        Toast.makeText(this, getString(R.string.guest_not_available), Toast.LENGTH_SHORT).show()
        return Intent(intent).setAction(DownloadService.ACTION_INIT)
    }

    override fun getDownloadManager() = downloadUtil.downloadManager

    override fun getScheduler(): Scheduler = PlatformScheduler(this, JOB_ID)

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        val anyVideo = downloads.any { isVideoDownloadId(it.request.id) }
        val contentText = when {
            downloads.size == 1 -> Util.fromUtf8Bytes(downloads[0].request.data)
            anyVideo -> resources.getQuantityString(R.plurals.n_video, downloads.size, downloads.size)
            else -> resources.getQuantityString(R.plurals.n_song, downloads.size, downloads.size)
        }
        return Notification.Builder.recoverBuilder(
            this, downloadUtil.downloadNotificationHelper.buildProgressNotification(
                this,
                R.drawable.download,
                null,
                contentText,
                downloads,
                notMetRequirements
            )
        ).addAction(
            Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.close),
                getString(android.R.string.cancel),
                PendingIntent.getService(
                    this,
                    0,
                    Intent(this, ExoDownloadService::class.java).setAction(
                        REMOVE_ALL_PENDING_DOWNLOADS
                    ),
                    PendingIntent.FLAG_IMMUTABLE
                )
            ).build()
        ).build()
    }

    class TerminalStateNotificationHelper(
        private val context: Context,
        private val notificationHelper: DownloadNotificationHelper,
        private var nextNotificationId: Int,
    ) : DownloadManager.Listener {
        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?,
        ) {
            if (download.state == Download.STATE_FAILED) {
                // The user gets a "download failed" notification; without this line the owner got no
                // cause at all for it. Same reason as DownloadUtil's listener — media3 supplies the
                // exception and it was being discarded.
                timber.log.Timber.tag("DOWNLOAD").e(
                    "failed (notified) id=${download.request.id} reason=${download.failureReason} " +
                        "${finalException?.javaClass?.simpleName}: ${finalException?.message?.take(180)}"
                )
                val notification = notificationHelper.buildDownloadFailedNotification(
                    context,
                    R.drawable.error,
                    null,
                    Util.fromUtf8Bytes(download.request.data)
                )
                NotificationUtil.setNotification(context, nextNotificationId++, notification)
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "download"
        const val NOTIFICATION_ID = 1
        const val JOB_ID = 1
        const val REMOVE_ALL_PENDING_DOWNLOADS = "REMOVE_ALL_PENDING_DOWNLOADS"
    }
}
