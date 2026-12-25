package iad1tya.echo.music.cloud

import androidx.media3.datasource.HttpDataSource
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import timber.log.Timber

/**
 * Owner 2026-12-22 («las canciones de la nube nunca empiezan a reproducir»): why a cloud song's stream did not open, in the
 * shared log. Kept out of [CloudPlayback] (row 892: the files that hold serve URLs log nothing): only the error's label, the
 * HTTP code the serve answered and how long the open waited — never a path, URL, title or credential (rule 4).
 */
internal object CloudPlayLog {
    fun openFailed(e: Throwable, waitedMs: Long) {
        // Media3 wraps the network's error (HttpDataSourceException): the label is the one underneath.
        val chain = generateSequence(e) { it.cause?.takeIf { cause -> cause !== it } }.take(MAX_CAUSES).toList()
        // The player cancelling a load (a skip, a seek) is not a failure; a timeout is.
        if (chain.any { it is InterruptedIOException && it !is SocketTimeoutException }) return
        val root = chain.last()
        val http = chain.firstNotNullOfOrNull { (it as? HttpDataSource.InvalidResponseCodeException)?.responseCode } ?: -1
        Timber.tag("Cloud").w("CLOUD_OPEN_FAIL %s http=%d ms=%d", CloudLogLabel.of(root), http, waitedMs)
    }

    /**
     * Owner 2026-12-24 («le cuesta bastante en empezar a reproducir»): how long a cloud song took to reach its serve ([resolveMs]:
     * the daemon and serve, 0 when ready) and its first answer ([openMs]). Times only.
     */
    fun resolved(resolveMs: Long) {
        Timber.tag("Cloud").i("CLOUD_RESOLVE ms=%d", resolveMs)
    }

    fun opened(openMs: Long) {
        Timber.tag("Cloud").i("CLOUD_OPEN_OK ms=%d", openMs)
    }

    /** A cloud song's open refused before the network: [label] is one of a fixed few (no path, no URL). */
    fun notOpened(label: String) {
        Timber.tag("Cloud").w("CLOUD_OPEN_FAIL %s", label)
    }

    private const val MAX_CAUSES = 8
}
