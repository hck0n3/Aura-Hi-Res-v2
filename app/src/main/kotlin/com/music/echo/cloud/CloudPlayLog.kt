package iad1tya.echo.music.cloud

import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import timber.log.Timber

/**
 * Owner 2026-12-22 («las canciones de la nube nunca empiezan a reproducir»): why a cloud song's stream did not open, in the
 * shared log. Kept out of [CloudPlayback] (row 892: the files that hold serve URLs log nothing): only the error's label and
 * how long the open waited — never a path, URL, title or credential (rule 4).
 */
internal object CloudPlayLog {
    fun openFailed(e: Throwable, waitedMs: Long) {
        // The player cancelling a load (a skip, a seek) is not a failure; a timeout is.
        if (e is InterruptedIOException && e !is SocketTimeoutException) return
        Timber.tag("Cloud").w("CLOUD_OPEN_FAIL %s ms=%d", CloudLogLabel.of(e), waitedMs)
    }
}
