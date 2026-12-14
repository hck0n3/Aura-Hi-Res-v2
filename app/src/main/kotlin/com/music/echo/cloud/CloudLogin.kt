package iad1tya.echo.music.cloud

import java.net.URI

/*
 * Registry row 890 — signing in to OneDrive / Dropbox, pure part (tested on the JVM).
 *
 * Owner decisions (plan, phase 5): only OneDrive and Dropbox; rclone's own shared app ids (no keys made by users, no app
 * verification); the provider's own button in a browser tab; read-only.
 *
 * The flow, as rclone v1.76.0 does it through rc (lib/oauthutil/oauthutil.go, fs/backend_config.go, fs/config/config.go):
 *  1. `config/create` with `_async` and `nonInteractive`. The answers in the parameters are rclone's "choices":
 *     `config_is_local=true` (use the local webserver), `config_auth_no_browser=true` (do not try to open a browser
 *     itself) and, for OneDrive, the account type and the drive confirmation. rclone starts its OAuth webserver on
 *     127.0.0.1:53682 and the job blocks there.
 *  2. `config/oauthstatus` then reports `running` and `authUrl` = `http://127.0.0.1:53682/auth?state=…`, which redirects
 *     to the provider's sign-in page. Aura opens THAT url in a browser tab and waits (bounded, cancellable).
 *  3. The provider redirects back to http://localhost:53682/, rclone exchanges the code, saves the token, and the job
 *     finishes. OneDrive may stop at one more question (which drive): answered with `config/update` + `continue`.
 *  4. `operations/list` on the root proves the account works. Any failure deletes the half-made remote.
 */

enum class CloudProvider(val remoteName: String, val type: String, val label: String) {
    ONEDRIVE("aura-onedrive", "onedrive", "OneDrive"),
    DROPBOX("aura-dropbox", "dropbox", "Dropbox");

    companion object {
        fun ofRemote(name: String): CloudProvider? = entries.firstOrNull { it.remoteName == name }
    }
}

/** Why a cloud action did not work, as the page words it. Never carries rclone's text. */
enum class CloudFailure { NO_BINARY, NO_NETWORK, CANCELLED, TIMEOUT, DENIED, RECONNECT, OTHER }

sealed interface CloudLoginState {
    data object Idle : CloudLoginState
    data class Starting(val provider: CloudProvider) : CloudLoginState
    /** [authUrl] is rclone's local loopback page; [toString] leaves it out so it can never reach a log. */
    data class WaitingForBrowser(val provider: CloudProvider, val authUrl: String) : CloudLoginState {
        override fun toString() = "WaitingForBrowser($provider)"
    }
    data class Finishing(val provider: CloudProvider) : CloudLoginState
    data class Connected(val provider: CloudProvider) : CloudLoginState
    data class Failed(val provider: CloudProvider, val reason: CloudFailure) : CloudLoginState

    val busy: Boolean get() = this is Starting || this is WaitingForBrowser || this is Finishing
}

sealed interface CloudLoginEvent {
    data class Start(val provider: CloudProvider) : CloudLoginEvent
    data class AuthUrl(val url: String) : CloudLoginEvent {
        override fun toString() = "AuthUrl"
    }
    /** rclone's job ended well: the token is saved (maybe with a question left to answer). */
    data object BrowserDone : CloudLoginEvent
    data object Verified : CloudLoginEvent
    data class Fail(val reason: CloudFailure) : CloudLoginEvent
    data object Cancel : CloudLoginEvent
    data object Timeout : CloudLoginEvent
}

object CloudLoginMachine {
    fun reduce(state: CloudLoginState, event: CloudLoginEvent): CloudLoginState = when (event) {
        // One sign-in at a time.
        is CloudLoginEvent.Start -> if (state.busy) state else CloudLoginState.Starting(event.provider)
        is CloudLoginEvent.AuthUrl -> when (state) {
            is CloudLoginState.Starting ->
                if (CloudLoginPolicy.isLoopbackAuthUrl(event.url)) CloudLoginState.WaitingForBrowser(state.provider, event.url)
                else CloudLoginState.Failed(state.provider, CloudFailure.OTHER)
            else -> state
        }
        CloudLoginEvent.BrowserDone -> when (state) {
            is CloudLoginState.Starting -> CloudLoginState.Finishing(state.provider)
            is CloudLoginState.WaitingForBrowser -> CloudLoginState.Finishing(state.provider)
            else -> state
        }
        CloudLoginEvent.Verified -> if (state is CloudLoginState.Finishing) CloudLoginState.Connected(state.provider) else state
        is CloudLoginEvent.Fail -> failed(state, event.reason)
        CloudLoginEvent.Cancel -> failed(state, CloudFailure.CANCELLED)
        CloudLoginEvent.Timeout -> when (state) {
            is CloudLoginState.Starting, is CloudLoginState.WaitingForBrowser -> failed(state, CloudFailure.TIMEOUT)
            else -> state
        }
    }

    private fun failed(state: CloudLoginState, reason: CloudFailure): CloudLoginState = when (state) {
        is CloudLoginState.Starting -> CloudLoginState.Failed(state.provider, reason)
        is CloudLoginState.WaitingForBrowser -> CloudLoginState.Failed(state.provider, reason)
        is CloudLoginState.Finishing -> CloudLoginState.Failed(state.provider, reason)
        else -> state
    }
}

/** What the page shows for an account rclone has: it works, it needs signing in again, or it could not be checked. */
enum class CloudAccountStatus { CONNECTED, RECONNECT, UNCHECKED }

object CloudLoginPolicy {
    /** How long a sign-in may wait for the browser before it is abandoned. */
    const val OAUTH_TIMEOUT_MS = 5 * 60_000L

    /** How long rclone may take to bring its OAuth webserver up. */
    const val AUTH_URL_WAIT_MS = 20_000L

    /** Step of the bounded wait (only while a sign-in runs on the cloud page). */
    const val POLL_MS = 1_500L

    /**
     * Row 1211 (review): once [OAUTH_TIMEOUT_MS] has run out, a few more looks, counted from the first one after it (Android
     * may have held Aura and rclone still far past the clock, and both wake together while the browser's answer arrives).
     */
    const val LATE_GRACE_MS = 6_000L

    /** Row 1211 (review): the same, while rclone already has the code and is trading it for the token (bounded too). */
    const val EXCHANGE_GRACE_MS = 30_000L

    /**
     * Row 1211 (review): whether the sign-in may still be waited for, [sinceFirstLateLook] ms after the first look past
     * [OAUTH_TIMEOUT_MS]. [codeReceived]: the page was handed out and rclone's sign-in webserver has stopped while its job
     * still runs, which is rclone exchanging the code (lib/oauthutil: the server stops as soon as the code comes in).
     */
    fun keepWaitingAfterDeadline(sinceFirstLateLook: Long, codeReceived: Boolean): Boolean =
        sinceFirstLateLook < if (codeReceived) EXCHANGE_GRACE_MS else LATE_GRACE_MS

    /** Row 1235: OneDrive drives Aura tries, one per refusal, at most. */
    const val MAX_DRIVE_CANDIDATES = 3

    /**
     * Questions rclone may still ask after the browser (OneDrive: which drive); more is a loop, and fails. Row 1235: the
     * most a sign-in needs is three drive candidates — question, refused step, question, refused step, question — that is
     * 2 × [MAX_DRIVE_CANDIDATES] − 1 = 5 (the third refusal ends the sign-in through [stepErrorLimit] first).
     */
    const val MAX_QUESTIONS = 2 * MAX_DRIVE_CANDIDATES - 1

    /**
     * OneDrive read-only scopes (rclone's `access_scopes`; v1.76.0 lists "Files.Read Files.Read.All Sites.Read.All
     * offline_access" as its read-only example, minus SharePoint sites, which Aura never browses). Dropbox: rclone's shared
     * Dropbox app has no read-only scope option, so the read-only promise there is Aura's own [RcAllowList].
     */
    const val ONEDRIVE_READ_ONLY_SCOPES = "Files.Read Files.Read.All offline_access"

    const val OAUTH_HOST = "127.0.0.1"
    const val OAUTH_PORT = 53682

    fun createParameters(provider: CloudProvider): Map<String, String> {
        val common = mapOf("config_is_local" to "true", "config_auth_no_browser" to "true")
        return when (provider) {
            CloudProvider.ONEDRIVE -> common + mapOf(
                "access_scopes" to ONEDRIVE_READ_ONLY_SCOPES,
                "config_type" to "onedrive",
                "config_drive_ok" to "true",
            )
            CloudProvider.DROPBOX -> common
        }
    }

    /** Only rclone's own local page is ever opened: `http://127.0.0.1:53682/auth?state=…`. */
    fun isLoopbackAuthUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme == "http" && uri.host == OAUTH_HOST && uri.port == OAUTH_PORT && uri.path == "/auth" &&
            uri.rawQuery.orEmpty().startsWith("state=") && uri.rawUserInfo == null
    }

    /**
     * The answer to a question rclone stopped at, or null when Aura has none (the sign-in then fails, never loops).
     * [refused]: the drives the provider refused in this sign-in (row 1235).
     */
    fun answer(provider: CloudProvider, question: RcResponses.ConfigQuestion, refused: Set<String> = emptySet()): String? =
        when (question.name) {
            "config_is_local", "config_drive_ok" -> "true"
            "config_type" -> if (provider == CloudProvider.ONEDRIVE) "onedrive" else null
            "config_driveid" -> nextDrive(question.examples, refused)
            else -> null
        }

    /**
     * Row 1235: what Aura sends back for [out]. A question gets [answer]; a step with no question gets its own `Result`, as
     * rclone's own config loop does (fs/config/ui.go `backendConfig`, v1.76.0). rclone's `BackendConfig` only stops at
     * such a step when it carries an `Error` (fs/backend_config.go), e.g. OneDrive's `ConfigError("choose_type", …)` when
     * the chosen drive does not answer: going on starts the drive choice again. null = Aura has no answer.
     */
    fun reply(provider: CloudProvider, out: RcResponses.ConfigOut, refused: Set<String> = emptySet()): String? {
        val question = out.question ?: return out.result
        return answer(provider, question, refused)
    }

    /** Row 1235: the HTTP status in rclone's error text («HTTP error 403 (…)», lib/rest), or -1. Only this is ever logged. */
    fun httpStatusOf(rcError: String): Int =
        Regex("""HTTP error (\d{3})""").find(rcError)?.groupValues?.get(1)?.toInt() ?: -1

    /**
     * Row 1235 (review): an error rclone's config hands back at a step (after the browser) carries the provider's whole
     * answer — its body, request ids, the drive id — so [classify]'s markers could match by chance («401» in a GUID, a 403
     * «Access denied» on the drive although the user granted access). Only the HTTP status decides; with no status, the
     * network markers (rclone could not reach the provider).
     */
    fun classifyStep(rcError: String): CloudFailure {
        val status = httpStatusOf(rcError)
        return when {
            status == 401 -> CloudFailure.RECONNECT
            status == -1 && NETWORK_MARKERS.any { it in rcError.lowercase() } -> CloudFailure.NO_NETWORK
            else -> CloudFailure.OTHER
        }
    }

    /**
     * Row 1235 (review): a step error makes rclone start the drive choice again. With one drive to offer, a second error is
     * final (no more round trips to the provider for an answer that will not change); see [stepErrorLimit].
     */
    const val MAX_STEP_ERRORS = 2

    /**
     * Row 1235 (review): the drive itself refused (Microsoft's 400 «ObjectHandle is Invalid», 404): the next candidate is
     * offered. A 5xx, a 429 or no answer says nothing about the drive: the same one is offered again.
     */
    fun isDriveRefusal(httpStatus: Int): Boolean = httpStatus == 400 || httpStatus == 404

    /**
     * Row 1235: step errors allowed before the sign-in ends: one try per drive candidate ([driveCount], up to
     * [MAX_DRIVE_CANDIDATES]), and never less than [MAX_STEP_ERRORS]. This caps ALL step errors together, so an
     * error that is not a drive's refusal ([isDriveRefusal]) also uses up one candidate's try; on top of that, such
     * errors alone stop at [MAX_STEP_ERRORS] (review).
     */
    fun stepErrorLimit(driveCount: Int): Int = maxOf(MAX_STEP_ERRORS, driveCount.coerceAtMost(MAX_DRIVE_CANDIDATES))

    /**
     * Row 1235: OneDrive's drive choices, best first, without repeats, at most [MAX_DRIVE_CANDIDATES]. rclone v1.76.0
     * (backend/onedrive/onedrive.go `chooseDrive`) offers `/me/drives` in Graph's order, value = drive id, help =
     * "<name> (<driveType>)", and appends the default drive (`/me/drive`) only when its id is not listed: nothing marks the
     * default one. A personal account can list several «(personal)» drives of which only «OneDrive» opens its root (rclone
     * forum, «Help choosing config_driveid for Onedrive remote», 2025-12: Bundles_…, ODCMetadataArchive, OneDrive…), so
     * the drive named «OneDrive» (personal or business) goes first, then the user's other own drives. A SharePoint library is
     * never a retry: only when the account has no own drive at all is the first choice taken, as before (row 890).
     */
    fun driveCandidates(examples: List<Pair<String, String>>): List<String> {
        val own = examples.filter { (_, help) -> help.endsWith("(personal)") || help.endsWith("(business)") }
        val ranked = if (own.isEmpty()) {
            examples.take(1)
        } else {
            own.filter { (_, help) -> help == "OneDrive (personal)" || help == "OneDrive (business)" } + own
        }
        return ranked.map { it.first }.filter { it.isNotEmpty() }.distinct().take(MAX_DRIVE_CANDIDATES)
    }

    /** Row 1235: the best candidate the provider has not refused yet; the best one again when all were refused. */
    fun nextDrive(examples: List<Pair<String, String>>, refused: Set<String>): String? {
        val candidates = driveCandidates(examples)
        return candidates.firstOrNull { it !in refused } ?: candidates.firstOrNull()
    }

    /** The user's own OneDrive (personal or business) before any SharePoint library. */
    fun pickDrive(examples: List<Pair<String, String>>): String? = driveCandidates(examples).firstOrNull()

    /** rclone's error text → what the page says. The text itself is never shown or logged. */
    fun classify(rcError: String): CloudFailure {
        val e = rcError.lowercase()
        return when {
            "oauth authentication was cancelled" in e -> CloudFailure.CANCELLED
            "access_denied" in e || "access denied" in e || "user_cancelled" in e -> CloudFailure.DENIED
            RECONNECT_MARKERS.any { it in e } -> CloudFailure.RECONNECT
            NETWORK_MARKERS.any { it in e } -> CloudFailure.NO_NETWORK
            else -> CloudFailure.OTHER
        }
    }

    fun statusOf(failure: CloudFailure?): CloudAccountStatus = when (failure) {
        null -> CloudAccountStatus.CONNECTED
        CloudFailure.RECONNECT, CloudFailure.DENIED -> CloudAccountStatus.RECONNECT
        else -> CloudAccountStatus.UNCHECKED
    }

    private val RECONNECT_MARKERS = listOf(
        "invalid_grant", "token expired", "token has been expired", "revoked", "unauthorized", "401",
        "couldn't fetch token", "empty token", "expired_access_token", "invalid_access_token", "aadsts",
        "interaction_required", "reauth",
    )
    private val NETWORK_MARKERS = listOf(
        "no such host", "network is unreachable", "i/o timeout", "dial tcp", "connection reset",
        "tls handshake timeout", "context deadline exceeded", "temporary failure in name resolution",
    )
}

/**
 * Row 1211 (owner 2026-12-14: «me salió "SUCCESS ALL DONE PLEASE GO BACK TO RCLONE" … en una pantalla llana y no pasó de
 * allí»). Once the provider sends the browser back, rclone's local webserver answers with its own page
 * (`DefaultAuthResponseTemplate`, lib/oauthutil/oauthutil.go v1.76.0): «All done. Please go back to rclone.», a program the
 * user never saw, with nothing that leads back to Aura, so the browser tab stayed in front of the app. rclone takes that
 * page from the `config_template` parameter instead (read at `*oauth-do`; a `config_` key is ephemeral, never written to
 * rclone.conf; a value with a line break is refused by updateRemote): a Go html/template run with `.OK`. This one says, in
 * the user's language, whether the sign-in went through, and its button opens [RETURN_URL], which MainActivity
 * (singleTask, so the browser tab opened above it closes) answers by showing Ajustes ▸ Nube, where the sign-in finishes.
 * Pure: the texts come from the caller.
 */
object CloudLoginReturnPage {
    const val PARAMETER = "config_template"
    /** The manifest's filter on MainActivity, spelled the same in its deep-link handler. */
    const val RETURN_URL = "echomusic://cloud-signin"

    data class Texts(val doneTitle: String, val doneBody: String, val failedTitle: String, val failedBody: String, val back: String)

    /** One line (rclone refuses a value with a line break); only the `{{ if .OK }}` actions are Go template code. */
    fun template(texts: Texts, languageTag: String): String {
        val lang = languageTag.filter { it.isLetterOrDigit() || it == '-' }.ifEmpty { "en" }
        return "<!DOCTYPE html><html lang=\"$lang\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>Aura</title>" +
            "<style>body{margin:0;padding:48px 24px;background:#000;color:#fff;font-family:sans-serif;text-align:center}" +
            "h1{font-size:24px}p{font-size:16px;line-height:1.5;color:#ccc}" +
            "a{display:inline-block;margin-top:24px;padding:14px 32px;border-radius:28px;background:#3FE7CE;color:#000;" +
            "font-size:17px;font-weight:bold;text-decoration:none}</style></head><body>" +
            "{{ if .OK }}<h1>${escape(texts.doneTitle)}</h1><p>${escape(texts.doneBody)}</p>" +
            "{{ else }}<h1>${escape(texts.failedTitle)}</h1><p>${escape(texts.failedBody)}</p>{{ end }}" +
            "<a href=\"$RETURN_URL\">${escape(texts.back)}</a>" +
            "{{ if .OK }}<script>location.href=\"$RETURN_URL\"</script>{{ end }}</body></html>"
    }

    /** HTML text, with the template's own braces neutralised and no line breaks. */
    private fun escape(text: String): String = buildString {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                '{' -> append("&#123;")
                '}' -> append("&#125;")
                '\n', '\r' -> append(' ')
                else -> append(c)
            }
        }
    }
}

/**
 * Row 1166 (review): what the shared log says about an exception. The release build is shrunk by R8, which renames the
 * app's own classes and the libraries it bundles (a `javaClass.simpleName` of them reads «b»), so those get a fixed label;
 * the platform's classes (java., javax., android., org.json.) keep their name: R8 never renames them. Never the message: it can carry a path, an account or rclone's text (rule 4).
 */
object CloudLogLabel {
    private val KEPT_PREFIXES = listOf("java.", "javax.", "android.", "org.json.")

    fun of(e: Throwable): String = when (e) {
        is RcException -> "rc http=${e.status}"
        is RcloneDaemon.NoBinaryException -> "no-binary"
        is RcForbiddenMethodException -> "forbidden-method"
        else -> if (KEPT_PREFIXES.any { e.javaClass.name.startsWith(it) }) e.javaClass.simpleName else "other"
    }
}
