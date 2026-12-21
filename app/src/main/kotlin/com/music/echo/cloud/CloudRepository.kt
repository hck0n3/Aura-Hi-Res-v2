package iad1tya.echo.music.cloud

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.isInternetConnected
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * The private cloud, as the rest of Aura sees it (registry row 890). Wave 1: accounts and listing. Wave 2 (rows 891-894):
 * the chosen music folders here, the library in [CloudLibraryIndexer], streaming in [CloudStreams].
 *
 * Every call starts the daemon on demand and lets it stop by itself when idle (row 888). Logs carry the provider and an
 * outcome only: never a path, a file name, a token, the sign-in URL or an account name (rule 4).
 */
@Singleton
class CloudRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** False on an ABI the packaging has no rclone for: the page says «no disponible en este aparato». */
    fun isAvailable(): Boolean = RcloneBinary.path(context) != null

    /** Remote names rclone has in the encrypted config. */
    suspend fun listRemotes(): List<String> = rc { RcResponses.remotes(it.call(RcRequests.listRemotes())) }

    /** One folder of [remote] (a remote name, e.g. [CloudProvider.remoteName]); [path] "" is the root. */
    suspend fun list(remote: String, path: String): List<CloudEntry> =
        rc { RcResponses.entries(it.call(RcRequests.list(remote, path))) }

    /** Row 891: remote name -> the music folders the user chose there. */
    suspend fun chosenFolders(): Map<String, List<String>> = CloudLibraryStore.read(context).folders

    /** Owner 2026-12-21: the cloud library's numbers for the cloud pages, from the index on disk (no network). */
    suspend fun libraryStats(): CloudLibraryStats = CloudLibraryStats.of(CloudLibraryStore.read(context))

    /** Row 891: replaces the music folders of [provider]; nothing is indexed here ([CloudLibraryIndexer] does). */
    suspend fun saveFolders(provider: CloudProvider, folders: List<String>) {
        CloudLibraryStore.update(context) { it.copy(folders = it.folders + (provider.remoteName to folders)) }
    }

    /** The account behind [provider] answers a listing of its root; null when it works. */
    suspend fun check(provider: CloudProvider): CloudFailure? = try {
        list(provider.remoteName, "")
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        failureOf(e).also { Timber.tag(TAG).w("cloud: %s check failed (%s)", provider.label, it) }
    }

    /** Forgets the account: its section of rclone.conf is deleted. Nothing in the cloud is touched. */
    suspend fun disconnect(provider: CloudProvider) {
        try {
            rc { it.call(RcRequests.deleteRemote(provider.remoteName)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("cloud: %s disconnect failed (%s)", provider.label, CloudLogLabel.of(e))
            throw e
        }
        Timber.tag(TAG).i("cloud: %s disconnected", provider.label)
    }

    /**
     * Signs in to [provider] in a browser tab. [onState] receives every state (WaitingForBrowser carries the local page
     * the screen opens). Bounded by [CloudLoginPolicy.OAUTH_TIMEOUT_MS] and cancellable: cancelling the calling
     * coroutine (the screen left, «Cancelar») stops rclone's OAuth webserver and the job and removes the half-made remote.
     */
    suspend fun connect(provider: CloudProvider, onState: (CloudLoginState) -> Unit): CloudLoginState {
        var state: CloudLoginState = CloudLoginState.Idle
        fun on(event: CloudLoginEvent) {
            state = CloudLoginMachine.reduce(state, event)
            onState(state)
        }
        on(CloudLoginEvent.Start(provider))
        if (!isAvailable()) {
            on(CloudLoginEvent.Fail(CloudFailure.NO_BINARY))
            return state
        }
        if (!context.isInternetConnected()) {
            on(CloudLoginEvent.Fail(CloudFailure.NO_NETWORK))
            return state
        }
        Timber.tag(TAG).i("cloud: %s sign-in started", provider.label)
        var daemonReached = false
        try {
            RcloneDaemon.use(context) { client ->
                daemonReached = true
                withContext(Dispatchers.IO) { signIn(client, provider, ::on) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Timber.tag(TAG).w("cloud: %s sign-in stopped by %s", provider.label, CloudLogLabel.of(e))
            on(CloudLoginEvent.Fail(failureOf(e)))
        } finally {
            val outcome = state
            if (daemonReached && outcome !is CloudLoginState.Connected) {
                withContext(NonCancellable) { cleanUp(provider) }
            }
            Timber.tag(TAG).i(
                "cloud: %s sign-in %s",
                provider.label,
                when (outcome) {
                    is CloudLoginState.Connected -> "connected"
                    is CloudLoginState.Failed -> "failed (${outcome.reason})"
                    else -> "cancelled"
                },
            )
        }
        return state
    }

    private suspend fun signIn(client: RcClient, provider: CloudProvider, on: (CloudLoginEvent) -> Unit) {
        // A sign-in left half-way by an earlier attempt still holds port 53682: free it first.
        runCatching { client.call(RcRequests.oauthStop()) }
        // Row 1211: rclone's own «go back to rclone» page is replaced by Aura's, whose button brings the app back.
        val parameters = CloudLoginPolicy.createParameters(provider) + (CloudLoginReturnPage.PARAMETER to returnPage())
        val jobId = RcResponses.jobId(client.call(RcRequests.createRemoteAsync(provider.remoteName, provider.type, parameters)))
        if (jobId < 0) {
            Timber.tag(TAG).w("cloud: %s sign-in got no job", provider.label)
            return on(CloudLoginEvent.Fail(CloudFailure.OTHER))
        }

        val job = awaitJob(client, jobId, on) ?: return
        if (!job.success) {
            Timber.tag(TAG).w("cloud: %s sign-in job ended unsuccessfully", provider.label)
            return on(CloudLoginEvent.Fail(CloudLoginPolicy.classify(job.error)))
        }
        Timber.tag(TAG).i("cloud: %s browser step done", provider.label)
        on(CloudLoginEvent.BrowserDone)

        var out = RcResponses.configOut(job.output)
        var asked = 0
        var failure = CloudFailure.OTHER
        var stepFailures = 0
        var otherFailures = 0
        // Row 1235: drives the provider refused (ids stay in memory, never in the log), the one just offered, and how many
        // candidates there are.
        val refusedDrives = mutableSetOf<String>()
        var offeredDrive: String? = null
        var driveCount = 0
        while (out.state.isNotEmpty()) {
            // Row 1235: a step with no question carries rclone's Error; only its HTTP status and the reason are logged.
            if (out.error.isNotEmpty()) {
                // Once a step said «sign in again» (401), that stays the reason.
                if (failure != CloudFailure.RECONNECT) failure = CloudLoginPolicy.classifyStep(out.error)
                val status = CloudLoginPolicy.httpStatusOf(out.error)
                val drive = offeredDrive
                var refusal = false
                if (drive != null && CloudLoginPolicy.isDriveRefusal(status)) {
                    refusedDrives += drive
                    refusal = true
                }
                offeredDrive = null
                // Refusals get one try per candidate; any other step error (403, 401, 5xx, network) at most MAX_STEP_ERRORS.
                if (++stepFailures >= CloudLoginPolicy.stepErrorLimit(driveCount) ||
                    (!refusal && ++otherFailures >= CloudLoginPolicy.MAX_STEP_ERRORS)
                ) {
                    Timber.tag(TAG).w("cloud: %s sign-in step failed %d times (%s, http=%d)", provider.label, stepFailures, failure, status)
                    return on(CloudLoginEvent.Fail(failure))
                }
                Timber.tag(TAG).w("cloud: %s sign-in step reported a problem (%s, http=%d)", provider.label, failure, status)
            }
            val question = out.question
            val answer = CloudLoginPolicy.reply(provider, out, refusedDrives)
            if (answer == null || ++asked > CloudLoginPolicy.MAX_QUESTIONS) {
                // The option name is rclone's own constant (e.g. config_driveid), never the user's data.
                Timber.tag(TAG).w("cloud: %s sign-in question not answered (%s, asked=%d)", provider.label, question?.name, asked)
                return on(CloudLoginEvent.Fail(failure))
            }
            if (question?.name == "config_driveid") {
                val candidates = CloudLoginPolicy.driveCandidates(question.examples)
                driveCount = candidates.size
                offeredDrive = answer
                Timber.tag(TAG).i("cloud: %s drive candidate %d/%d", provider.label, candidates.indexOf(answer) + 1, question.examples.size)
            }
            out = RcResponses.configOut(client.call(RcRequests.continueConfig(provider.remoteName, out.state, answer, parameters)))
        }
        // The token works: the root of the account lists.
        try {
            client.call(RcRequests.list(provider.remoteName, ""))
        } catch (e: RcException) {
            val reason = CloudLoginPolicy.classify(e.rcError)
            Timber.tag(TAG).w("cloud: %s first listing failed (%s, http=%d)", provider.label, reason, e.status)
            return on(CloudLoginEvent.Fail(reason))
        }
        on(CloudLoginEvent.Verified)
    }

    /** Waits for rclone's sign-in page, hands it to the screen, then waits for the job. null = timed out / failed. */
    private suspend fun awaitJob(client: RcClient, jobId: Long, on: (CloudLoginEvent) -> Unit): RcResponses.JobStatus? {
        val started = System.currentTimeMillis()
        var pageShown = false
        while (System.currentTimeMillis() - started < CloudLoginPolicy.OAUTH_TIMEOUT_MS) {
            currentCoroutineContext().ensureActive()
            val job = RcResponses.jobStatus(client.call(RcRequests.jobStatus(jobId)))
            if (job.finished) return job
            if (!pageShown) {
                val status = RcResponses.oauthStatus(client.call(RcRequests.oauthStatus()))
                val url = status.authUrl
                if (status.running && url != null) {
                    on(CloudLoginEvent.AuthUrl(url))
                    if (!CloudLoginPolicy.isLoopbackAuthUrl(url)) return null
                    Timber.tag(TAG).i("cloud: sign-in page handed to the browser")
                    pageShown = true
                } else if (System.currentTimeMillis() - started > CloudLoginPolicy.AUTH_URL_WAIT_MS) {
                    Timber.tag(TAG).w("cloud: sign-in page never came up")
                    on(CloudLoginEvent.Fail(CloudFailure.OTHER))
                    return null
                }
            }
            delay(CloudLoginPolicy.POLL_MS)
        }
        // Row 1211: Android may hold Aura (and rclone with it) still while the browser is in front, so the clock can run out
        // before the first look after coming back; a sign-in that finished meanwhile (token saved) is finished, not thrown
        // away as too slow. One look is not enough when the code came in just now: a short bounded grace, counted from this
        // look, and longer only while rclone is trading the code for the token (review of row 1211).
        val lateStart = System.currentTimeMillis()
        var last = RcResponses.jobStatus(client.call(RcRequests.jobStatus(jobId)))
        while (!last.finished && CloudLoginPolicy.keepWaitingAfterDeadline(
                System.currentTimeMillis() - lateStart,
                codeReceived = pageShown && !RcResponses.oauthStatus(client.call(RcRequests.oauthStatus())).running,
            )
        ) {
            delay(CloudLoginPolicy.POLL_MS)
            currentCoroutineContext().ensureActive()
            last = RcResponses.jobStatus(client.call(RcRequests.jobStatus(jobId)))
        }
        if (last.finished) return last
        on(CloudLoginEvent.Timeout)
        return null
    }

    /** Row 1211: the page the browser shows after the provider's consent, in the user's language. */
    private fun returnPage(): String = CloudLoginReturnPage.template(
        CloudLoginReturnPage.Texts(
            doneTitle = context.getString(R.string.cloud_return_done_title),
            doneBody = context.getString(R.string.cloud_return_done_body),
            failedTitle = context.getString(R.string.cloud_return_failed_title),
            failedBody = context.getString(R.string.cloud_return_failed_body),
            back = context.getString(R.string.cloud_return_back),
        ),
        context.resources.configuration.locales[0].toLanguageTag(),
    )

    /** After anything but success: rclone's webserver and job stopped, the half-made remote removed. */
    private suspend fun cleanUp(provider: CloudProvider) {
        runCatching {
            rc { client ->
                runCatching { client.call(RcRequests.oauthStop()) }
                runCatching { client.call(RcRequests.deleteRemote(provider.remoteName)) }
            }
        }
    }

    private suspend fun <T> rc(block: (RcClient) -> T): T =
        RcloneDaemon.use(context) { client -> withContext(Dispatchers.IO) { block(client) } }

    private fun failureOf(e: Throwable): CloudFailure = when (e) {
        is RcloneDaemon.NoBinaryException -> CloudFailure.NO_BINARY
        is RcException -> CloudLoginPolicy.classify(e.rcError)
        is IOException -> if (context.isInternetConnected()) CloudFailure.OTHER else CloudFailure.NO_NETWORK
        else -> CloudFailure.OTHER
    }

    private companion object {
        const val TAG = "Cloud"
    }
}
