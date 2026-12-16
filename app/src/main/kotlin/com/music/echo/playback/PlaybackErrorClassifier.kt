package iad1tya.echo.music.playback

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import iad1tya.echo.music.utils.YTPlayerUtils

/**
 * Pure classification of player errors: "what KIND of failure is this?" with no service state, no side
 * effects and no recovery policy. Extracted verbatim from MusicService.onPlayerError's helpers so the
 * routing decisions that used to be reachable only through a live service can be pinned by tests
 * (HALLAZGO-021 split, phase A). MusicService keeps the ROUTING (which handler runs, retry counts,
 * cache purges); this object only answers the yes/no questions the `when` branches ask.
 *
 * Invariants these predicates protect (docs/REGRESSION_REGISTRY.md):
 *  - 403 / 416 / page-reload are three DIFFERENT recoveries and must never be classified as "network"
 *    (isNetworkRelatedError rejects them first) — a bounded network retry on a dead deciphered URL is
 *    not the same thing as waiting for the link to come back.
 *  - NO_STREAM is a dead-end, not a network error: it must fail fast with a reason + skip, and the
 *    real reason lives on the INNERMOST StreamResolutionException, 2+ cause levels deep.
 *  - Cache/stream corruption is judged on the TOP-LEVEL code only; walking the cause chain there was
 *    tried and reverted (registry #74: it moved a SimpleCache unlink onto the main looper for zero
 *    behaviour gained).
 */
object PlaybackErrorClassifier {

    /**
     * Unresolvable-song dead-end code (see YTPlayerUtils.StreamResolutionException, mapped to this code
     * in the loader). Deliberately NOT a media3 network code so classification can never confuse a
     * genuinely unplayable song with a transient link failure.
     */
    const val ERROR_CODE_NO_STREAM = 1000001

    /**
     * The HTTP status behind the failure, if any. Walks the WHOLE cause chain: the
     * InvalidResponseCodeException is thrown inside data sources and gets wrapped by media3's Loader
     * and by ExoPlayer, so it routinely sits 1-2 levels below the top-level PlaybackException.
     */
    fun httpResponseCode(error: PlaybackException): Int? {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
        }
        return null
    }

    /**
     * The `mime` of the googlevideo link whose answer failed (`audio/webm`, `video/mp4`…), read from the failed request in
     * the cause chain; null when the failure carries no such link (e.g. the resolver's own refusal). Owner 2026-12-15: in
     * video mode it says which half of the merged source was refused.
     */
    fun failedStreamMime(error: PlaybackException): String? {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return runCatching { cause.dataSpec.uri.getQueryParameter("mime") }.getOrNull()
            }
            cause = cause.cause
        }
        return null
    }

    /** Expired / forbidden stream URL (403). Recovery: drop songUrlCache + decryption cache, KEEP the bytes. */
    fun isExpiredUrlError(error: PlaybackException): Boolean = httpResponseCode(error) == 403

    /** Range Not Satisfiable (416). Recovery: strict re-prepare with a purged cache. */
    fun isRangeNotSatisfiableError(error: PlaybackException): Boolean = httpResponseCode(error) == 416

    /**
     * YouTube's "page needs to be reloaded" family. Matched on localised keyword triples because the
     * message text is server-localised (owner's logs show Italian and Spanish variants), checked on the
     * top message plus two cause levels.
     */
    fun isPageReloadError(error: PlaybackException): Boolean {
        val errorMessage = error.message?.lowercase() ?: ""
        val causeMessage = error.cause?.message?.lowercase() ?: ""
        val innerCauseMessage = error.cause?.cause?.message?.lowercase() ?: ""

        val reloadKeywords = listOf(
            "page needs to be reloaded",
            "pagina deve essere ricaricata",
            "la pagina deve essere ricaricata",
            "page must be reloaded",
            "reload",
            "ricaricata",
        )

        return reloadKeywords.any { keyword ->
            errorMessage.contains(keyword) ||
                causeMessage.contains(keyword) ||
                innerCauseMessage.contains(keyword)
        }
    }

    /**
     * "Looks like the network is the problem" — but ONLY when it is not one of the three URL-shaped
     * errors above. Those have their own recoveries; routing them through the bounded network retry
     * would re-fetch the identical dead URL three times and then skip a song a fresh resolve would
     * have played.
     */
    fun isNetworkRelatedError(error: PlaybackException): Boolean {
        if (isExpiredUrlError(error) || isRangeNotSatisfiableError(error) || isPageReloadError(error)) {
            return false
        }
        if (isOfflineRejection(error)) return false
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE
        ) {
            return true
        }
        // Walk the WHOLE chain, like isNoStreamError: the resolver's own PlaybackException(CONNECTION_FAILED /
        // TIMEOUT) and the UnknownHost/Connect/SocketTimeout it wraps are thrown inside the ResolvingDataSource,
        // so media3 hands them over as ExoPlaybackException(IO_UNSPECIFIED) → UnexpectedLoaderException → ours.
        // A one-level check missed that shape and sent it to handleGenericIOError, which purges the song's bytes.
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is java.net.ConnectException ||
                cause is java.net.UnknownHostException ||
                cause is java.net.NoRouteToHostException ||
                cause is java.net.SocketTimeoutException
            ) {
                return true
            }
            if (cause is PlaybackException &&
                (cause.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    cause.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
            ) {
                return true
            }
            cause = cause.cause
        }
        return false
    }

    /**
     * The narrower question the playback offline session asks: is there proof that the DEVICE cannot reach the internet?
     * Only causes found in the chain count — no DNS ([java.net.UnknownHostException]), could not connect
     * ([java.net.ConnectException]), no route ([java.net.NoRouteToHostException]) or "network is unreachable"
     * (ENETUNREACH). NOT the top-level IO_NETWORK_CONNECTION_FAILED / TIMEOUT codes, which media3 puts on almost any HTTP
     * IOException (a server reset, an SSL error, an unexpected end of stream), and NOT a socket timeout of one server:
     * those happen with working internet, and blocking online music on them is worse than the stall they explain.
     */
    fun isConnectivityFailure(error: PlaybackException): Boolean {
        if (isExpiredUrlError(error) || isRangeNotSatisfiableError(error) || isPageReloadError(error)) {
            return false
        }
        if (isOfflineRejection(error)) return false
        return error.cause?.let { isConnectivityCause(it) } == true
    }

    /**
     * The cause test of [isConnectivityFailure], for any throwable and its chain: no DNS, could not connect, no route,
     * ENETUNREACH. Also used by the stream resolver to tell "every client failed because the device has no internet" from
     * "the clients answered and refused".
     */
    fun isConnectivityCause(error: Throwable): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is java.net.UnknownHostException ||
                cause is java.net.ConnectException ||
                cause is java.net.NoRouteToHostException
            ) {
                return true
            }
            val message = cause.message
            if (message != null &&
                (message.contains("ENETUNREACH") || message.contains("Network is unreachable", ignoreCase = true))
            ) {
                return true
            }
            cause = cause.cause
        }
        return false
    }

    /**
     * The resolver REFUSED the item because nothing reachable without network can serve it (manual offline mode, no
     * network at all, or the playback offline session). Not a failure of the song nor of its bytes: the only correct
     * recoveries are "next song that plays offline" or "wait for the network" — never a retry or a cache purge.
     */
    fun offlineRejectionKind(error: PlaybackException): OfflineRejectionException.Kind? {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is OfflineRejectionException) return cause.kind
            cause = cause.cause
        }
        return null
    }

    fun isOfflineRejection(error: PlaybackException): Boolean = offlineRejectionKind(error) != null

    /**
     * Unresolvable-song dead-end. Walk the WHOLE cause chain: our PlaybackException(NO_STREAM) is
     * thrown from inside the ResolvingDataSource, so media3's Loader wraps it in
     * UnexpectedLoaderException (an IOException) and ExoPlayer wraps THAT again — the NO_STREAM code /
     * StreamResolutionException ends up 2+ levels deep, so a one-level check would miss it and fall
     * through to handleGenericIOError (the exact "stuck / never loads" behavior this fix kills).
     * Anchoring on StreamResolutionException is most robust.
     */
    fun isNoStreamError(error: PlaybackException): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is YTPlayerUtils.StreamResolutionException) return true
            if (cause is PlaybackException && cause.errorCode == ERROR_CODE_NO_STREAM) return true
            cause = cause.cause
        }
        return false
    }

    /**
     * The real, user-facing reason for an unresolvable song lives on the innermost
     * StreamResolutionException (region-locked / premium / members-only / timed-out …), NOT on the
     * top-level ExoPlaybackException whose message is a generic loader string. Walk the chain to
     * recover it so the toast surfaces WHY.
     */
    fun noStreamReason(error: PlaybackException): String? {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is YTPlayerUtils.StreamResolutionException) return cause.reason
            if (cause is PlaybackException && cause.errorCode == ERROR_CODE_NO_STREAM) return cause.message
            cause = cause.cause
        }
        return error.message
    }

    /**
     * The dead end is a property of the SONG (YouTube's playability verdict: region, Premium/members-only,
     * removed…), not of a timeout, a missing format or URL — those can be the session or the cipher.
     * Only this kind may mark a song as unavailable (owner 2026-10-06, see UnavailableRegistry).
     */
    fun isContentLevelNoStream(error: PlaybackException): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is YTPlayerUtils.StreamResolutionException) return cause.contentLevel
            cause = cause.cause
        }
        return false
    }

    /**
     * Row 1456: media3 1.11's own stall detector (ExoPlayerImplInternal: BUFFERING for 4 s with nothing loading and too little
     * buffered) throws a [androidx.media3.common.util.StuckPlayerException], an IllegalStateException, so it arrives as
     * ERROR_CODE_FAILED_RUNTIME_CHECK — the code [isAudioRendererError] takes for a sink failure. It is a stalled load, not
     * the sink: it gets its own recovery (MusicService.handleStuckBuffering).
     */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun isStuckBuffering(error: PlaybackException): Boolean =
        error.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK &&
            error.cause is androidx.media3.common.util.StuckPlayerException

    /** The SINK failed (AudioTrack), not the source. Recovery is a safe player re-create, never a cache purge. */
    fun isAudioRendererError(error: PlaybackException): Boolean {
        if (isStuckBuffering(error)) return false // row 1456
        return error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            (error.cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
            (error.cause as? PlaybackException)?.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK
    }

    /**
     * The cached BYTES are bad. Top-level code only. Walking the cause chain here was tried and
     * reverted: the format-guard's own CONTAINER_MALFORMED surfaces at top level as IO_UNSPECIFIED and
     * would route to handleExpiredUrlError instead of handleGenericIOError — but both do the same
     * purge + re-prepare, so the only real effect was moving a SimpleCache file-unlink onto the main
     * looper inside onPlayerError (the exact cost registry #74 flagged). No behaviour gained, a
     * main-thread cost added.
     *
     * CONTAINER_UNSUPPORTED (3003) + NoDeclaredBrand: googlevideo often returns HTML/empty when the
     * URL is dead or n-transform failed — not a playable container. Treat like a bad stream so we
     * drop the cached URL and re-resolve (owner log 0.6.162: Source error / extractors could not read).
     */
    fun isCacheOrStreamCorruptionError(error: PlaybackException): Boolean {
        return error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
    }

    /**
     * googlevideo's "not a media container" marker (HTML/empty reply). Checked on the message of every
     * cause level because the extractor may attach it below the top-level PlaybackException.
     */
    fun hasNoDeclaredBrand(error: PlaybackException): Boolean =
        error.message?.contains("NoDeclaredBrand", ignoreCase = true) == true ||
            generateSequence(error as Throwable?) { it.cause }
                .any { it.message?.contains("NoDeclaredBrand", ignoreCase = true) == true }
}

/**
 * Cause attached by the stream resolver to the PlaybackException it throws when it refuses an item that does not
 * play without network. [kind] says WHO refused it, so onPlayerError can tell the manual switch (nothing to wait
 * for) from a real lack of network (wait or skip).
 */
class OfflineRejectionException(val kind: Kind) : java.io.IOException("offline rejection: ${kind.name}") {
    enum class Kind { MANUAL, NO_NETWORK, SESSION }
}
