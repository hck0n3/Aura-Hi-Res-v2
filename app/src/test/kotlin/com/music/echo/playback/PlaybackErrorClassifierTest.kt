package iad1tya.echo.music.playback

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import iad1tya.echo.music.utils.YTPlayerUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Characterization of the error predicates that route onPlayerError into its recovery handlers,
 * extracted verbatim from MusicService into PlaybackErrorClassifier (HALLAZGO-021 split, phase A).
 *
 * What gets pinned here is not "reasonable behaviour" but the EXACT routing facts the registry depends
 * on: the 403/416/page-reload precedence over the network classification, the whole-chain walk that
 * finds a NO_STREAM dead-end 2+ levels deep, the top-level-only judgement of cache corruption (chain
 * walking there was tried and reverted, registry #74), and the innermost-reason recovery for the toast.
 */
class PlaybackErrorClassifierTest {

    // PlaybackException's public constructors stamp the current SystemClock.elapsedRealtime(), an
    // android.os method that throws on the plain JVM unit-test source set. The protected 5-arg
    // constructor takes the timestamp explicitly (it is the one fromBundle uses to restore), so it
    // builds cleanly here with a fixed 0L timestamp — the classifier never reads timestampMs.
    private fun playbackError(
        errorCode: Int,
        message: String? = null,
        cause: Throwable? = null,
    ): PlaybackException {
        val ctor = PlaybackException::class.java.getDeclaredConstructor(
            String::class.java,
            Throwable::class.java,
            Int::class.javaPrimitiveType,
            android.os.Bundle::class.java,
            Long::class.javaPrimitiveType,
        )
        ctor.isAccessible = true
        return ctor.newInstance(message, cause, errorCode, null, 0L)
    }

    // media3 1.10.1 signature: (int responseCode, String responseMessage, IOException cause,
    // Map headerFields, DataSpec dataSpec, byte[] responseBody). Built reflectively with a null
    // DataSpec: every public DataSpec constructor needs an android.net.Uri (a stub on the plain JVM
    // unit-test source set), and the classifier only ever reads responseCode — the constructor chain
    // just stores the fields, so a null DataSpec is safe here.
    private fun invalidResponseCode(code: Int, cause: java.io.IOException? = null): HttpDataSource.InvalidResponseCodeException {
        val ctor = HttpDataSource.InvalidResponseCodeException::class.java.getDeclaredConstructor(
            Int::class.javaPrimitiveType,
            String::class.java,
            java.io.IOException::class.java,
            Map::class.java,
            androidx.media3.datasource.DataSpec::class.java,
            ByteArray::class.java,
        )
        return ctor.newInstance(code, "http $code", cause, emptyMap<String, List<String>>(), null, ByteArray(0))
    }

    // ------------------------------------------------------- httpResponseCode

    @Test
    fun httpResponseCodeFoundOnDirectCause() {
        val error = playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, cause = invalidResponseCode(403))
        assertEquals(403, PlaybackErrorClassifier.httpResponseCode(error))
    }

    /** media3's Loader and ExoPlayer wrap the data-source exception, so it routinely sits 2 levels deep. */
    @Test
    fun httpResponseCodeFoundTwoLevelsDeep() {
        val wrapped = Exception("loader wrapper", invalidResponseCode(416))
        val error = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = wrapped)
        assertEquals(416, PlaybackErrorClassifier.httpResponseCode(error))
    }

    @Test
    fun httpResponseCodeNullWithoutResponseCodeException() {
        val error = playbackError(PlaybackException.ERROR_CODE_TIMEOUT, cause = java.net.ConnectException("refused"))
        assertNull(PlaybackErrorClassifier.httpResponseCode(error))
        assertNull(PlaybackErrorClassifier.httpResponseCode(playbackError(PlaybackException.ERROR_CODE_TIMEOUT)))
    }

    // -------------------------------------------------------- expired / range

    @Test
    fun expiredUrlIs403AnywhereInTheChain() {
        assertTrue(PlaybackErrorClassifier.isExpiredUrlError(playbackError(0, cause = invalidResponseCode(403))))
        assertFalse(PlaybackErrorClassifier.isExpiredUrlError(playbackError(0, cause = invalidResponseCode(416))))
        assertFalse(PlaybackErrorClassifier.isExpiredUrlError(playbackError(PlaybackException.ERROR_CODE_TIMEOUT)))
    }

    @Test
    fun rangeNotSatisfiableIs416AnywhereInTheChain() {
        assertTrue(
            PlaybackErrorClassifier.isRangeNotSatisfiableError(playbackError(0, cause = invalidResponseCode(416))),
        )
        assertFalse(
            PlaybackErrorClassifier.isRangeNotSatisfiableError(playbackError(0, cause = invalidResponseCode(403))),
        )
    }

    // ------------------------------------------------------------ page reload

    @Test
    fun pageReloadMatchesTopLevelMessage() {
        val error = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, message = "Page needs to be reloaded")
        assertTrue(PlaybackErrorClassifier.isPageReloadError(error))
    }

    /** The owner's logs show the server localising the message (Italian, Spanish), so all three levels match. */
    @Test
    fun pageReloadMatchesLocalizedCauseMessages() {
        val italian = playbackError(0, cause = Exception("La pagina deve essere ricaricata"))
        assertTrue(PlaybackErrorClassifier.isPageReloadError(italian))

        val innerLevel = playbackError(0, cause = Exception("wrapper", Exception("please reload")))
        assertTrue(PlaybackErrorClassifier.isPageReloadError(innerLevel))
    }

    @Test
    fun pageReloadDoesNotMatchUnrelatedMessages() {
        assertFalse(
            PlaybackErrorClassifier.isPageReloadError(
                playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, message = "Source error", cause = Exception("3003")),
            ),
        )
        assertFalse(PlaybackErrorClassifier.isPageReloadError(playbackError(0)))
    }

    // --------------------------------------------------------- network-related

    @Test
    fun networkRelatedByTopLevelErrorCode() {
        assertTrue(
            PlaybackErrorClassifier.isNetworkRelatedError(
                playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED),
            ),
        )
        assertTrue(
            PlaybackErrorClassifier.isNetworkRelatedError(
                playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT),
            ),
        )
        assertTrue(PlaybackErrorClassifier.isNetworkRelatedError(playbackError(PlaybackException.ERROR_CODE_TIMEOUT)))
        assertTrue(
            PlaybackErrorClassifier.isNetworkRelatedError(
                playbackError(PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE),
            ),
        )
    }

    @Test
    fun networkRelatedByCauseType() {
        assertTrue(
            PlaybackErrorClassifier.isNetworkRelatedError(playbackError(0, cause = java.net.ConnectException())),
        )
        assertTrue(
            PlaybackErrorClassifier.isNetworkRelatedError(playbackError(0, cause = java.net.UnknownHostException("x"))),
        )
        assertTrue(
            PlaybackErrorClassifier.isNetworkRelatedError(
                playbackError(0, cause = playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)),
            ),
        )
    }

    /**
     * The precedence the bounded-retry fix depends on: a URL-shaped error (403 / 416 / page-reload)
     * is NEVER network-related, even when a network code is also present — otherwise the dead URL
     * gets retried three times instead of re-resolved.
     */
    @Test
    fun urlShapedErrorsWinOverNetworkCodes() {
        val forbidden = playbackError(PlaybackException.ERROR_CODE_TIMEOUT, cause = invalidResponseCode(403))
        assertFalse(PlaybackErrorClassifier.isNetworkRelatedError(forbidden))

        val range = playbackError(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            cause = invalidResponseCode(416),
        )
        assertFalse(PlaybackErrorClassifier.isNetworkRelatedError(range))

        val reload = playbackError(
            PlaybackException.ERROR_CODE_TIMEOUT,
            message = "page needs to be reloaded",
        )
        assertFalse(PlaybackErrorClassifier.isNetworkRelatedError(reload))
    }

    @Test
    fun unrelatedErrorsAreNotNetworkRelated() {
        assertFalse(
            PlaybackErrorClassifier.isNetworkRelatedError(
                playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = Exception("other")),
            ),
        )
        // Deep, but still nothing network-shaped anywhere in the chain.
        assertFalse(
            PlaybackErrorClassifier.isNetworkRelatedError(
                playbackError(
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    cause = java.io.IOException("loader", Exception("decoder", Exception("other"))),
                ),
            ),
        )
    }

    /**
     * The real shape of a resolver-side network failure (media3 1.11.1 bytecode: a non-IOException thrown in the
     * loader becomes Loader.UnexpectedLoaderException, surfaced as ExoPlaybackException IO_UNSPECIFIED = 2000).
     * The one-level check missed it and routed it to handleGenericIOError, which purged the song's bytes.
     */
    @Test
    fun networkRelatedFoundDeepInTheLoaderWrapping() {
        val resolver = playbackError(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            cause = java.net.UnknownHostException("host"),
        )
        val top = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = java.io.IOException("Unexpected", resolver))
        assertTrue(PlaybackErrorClassifier.isNetworkRelatedError(top))

        val timeout = playbackError(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            cause = java.io.IOException("Unexpected", playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)),
        )
        assertTrue(PlaybackErrorClassifier.isNetworkRelatedError(timeout))

        val socket = playbackError(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            cause = java.io.IOException("Unexpected", Exception("wrap", java.net.SocketTimeoutException())),
        )
        assertTrue(PlaybackErrorClassifier.isNetworkRelatedError(socket))
    }

    @Test
    fun deepNetworkCausesStillLoseToUrlShapedErrors() {
        val top = playbackError(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            cause = java.io.IOException("Unexpected", invalidResponseCode(403, cause = java.net.SocketTimeoutException())),
        )
        assertFalse(PlaybackErrorClassifier.isNetworkRelatedError(top))
    }

    /**
     * The offline session's evidence is the CONNECTION failing, not "anything network-ish": a dead URL answering HTML
     * (bad content type) or a generic player timeout twice must never switch the whole player to offline.
     */
    @Test
    fun connectivityFailureIsOnlyTheConnectionItself() {
        val deep = playbackError(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            cause = java.io.IOException(
                "Unexpected",
                playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, cause = java.net.UnknownHostException("h")),
            ),
        )
        assertTrue(PlaybackErrorClassifier.isConnectivityFailure(deep))
        assertTrue(PlaybackErrorClassifier.isConnectivityFailure(playbackError(0, cause = java.net.NoRouteToHostException())))
        assertTrue(PlaybackErrorClassifier.isConnectivityFailure(playbackError(0, cause = java.net.ConnectException("refused"))))
        assertTrue(
            "ENETUNREACH",
            PlaybackErrorClassifier.isConnectivityFailure(
                playbackError(0, cause = java.io.IOException("wrap", java.net.SocketException("connect failed: ENETUNREACH (Network is unreachable)"))),
            ),
        )

        // Review 2026-11-23 (C3): the top-level codes go on almost any HTTP IOException, and one server's timeout happens
        // with working internet — neither is proof the DEVICE is offline (they still take the bounded retry).
        val bareCode = playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, cause = java.io.IOException("unexpected end of stream"))
        assertTrue(PlaybackErrorClassifier.isNetworkRelatedError(bareCode))
        assertFalse(PlaybackErrorClassifier.isConnectivityFailure(bareCode))
        assertFalse(PlaybackErrorClassifier.isConnectivityFailure(playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)))
        val socketTimeout = playbackError(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            cause = java.io.IOException("wrap", java.net.SocketTimeoutException("timeout")),
        )
        assertTrue(PlaybackErrorClassifier.isNetworkRelatedError(socketTimeout))
        assertFalse(PlaybackErrorClassifier.isConnectivityFailure(socketTimeout))
        assertFalse("SSL", PlaybackErrorClassifier.isConnectivityFailure(playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, cause = javax.net.ssl.SSLHandshakeException("x"))))

        val contentType = playbackError(PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE)
        assertTrue("still the bounded retry", PlaybackErrorClassifier.isNetworkRelatedError(contentType))
        assertFalse(PlaybackErrorClassifier.isConnectivityFailure(contentType))
        assertFalse(PlaybackErrorClassifier.isConnectivityFailure(playbackError(PlaybackException.ERROR_CODE_TIMEOUT)))
        assertFalse(
            PlaybackErrorClassifier.isConnectivityFailure(
                playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, cause = invalidResponseCode(403)),
            ),
        )
        assertFalse(PlaybackErrorClassifier.isConnectivityFailure(offlineRejection(OfflineRejectionException.Kind.NO_NETWORK)))
    }

    /**
     * Review 2026-11-23 (3): with the network connected but no internet, every client fails and the resolver ends in its
     * "all clients failed" dead end. When every failure was a connectivity cause it rides along as the cause, so the player
     * sees a CONNECTIVITY failure (two-failure rule, then the offline queue) and not an unavailable song.
     */
    @Test
    fun aNoStreamWhoseClientsAllLackedInternetIsAConnectivityFailure() {
        val noInternet = YTPlayerUtils.StreamResolutionException("No hay ninguna fuente", cause = java.net.UnknownHostException("youtubei.googleapis.com"))
        val mapped = playbackError(PlaybackErrorClassifier.ERROR_CODE_NO_STREAM, message = "No hay ninguna fuente", cause = noInternet)
        val top = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = java.io.IOException("Unexpected", mapped))
        assertTrue(PlaybackErrorClassifier.isNoStreamError(top))
        assertTrue(PlaybackErrorClassifier.isConnectivityFailure(top))
        assertFalse("never marks the song unavailable", PlaybackErrorClassifier.isContentLevelNoStream(top))

        val refused = YTPlayerUtils.StreamResolutionException("La canción tardó demasiado en resolverse")
        val plain = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = java.io.IOException("Unexpected", playbackError(PlaybackErrorClassifier.ERROR_CODE_NO_STREAM, cause = refused)))
        assertTrue(PlaybackErrorClassifier.isNoStreamError(plain))
        assertFalse("a YouTube-side dead end stays an unavailable song", PlaybackErrorClassifier.isConnectivityFailure(plain))
    }

    @Test
    fun connectivityCauseWalksAnyThrowable() {
        assertTrue(PlaybackErrorClassifier.isConnectivityCause(java.io.IOException("wrap", java.net.ConnectException())))
        assertTrue(PlaybackErrorClassifier.isConnectivityCause(java.net.UnknownHostException("h")))
        assertFalse(PlaybackErrorClassifier.isConnectivityCause(java.net.SocketTimeoutException()))
        assertFalse(PlaybackErrorClassifier.isConnectivityCause(java.io.IOException("HTTP 403")))
    }

    // ------------------------------------------------------- offline rejection

    private fun offlineRejection(kind: OfflineRejectionException.Kind): PlaybackException {
        val resolver = playbackError(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            message = "Offline mode: this track is not fully downloaded.",
            cause = OfflineRejectionException(kind),
        )
        return playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = java.io.IOException("Unexpected", resolver))
    }

    @Test
    fun offlineRejectionIsItsOwnClassWithItsKind() {
        for (kind in OfflineRejectionException.Kind.entries) {
            val error = offlineRejection(kind)
            assertTrue(PlaybackErrorClassifier.isOfflineRejection(error))
            assertEquals(kind, PlaybackErrorClassifier.offlineRejectionKind(error))
            assertFalse("never the bounded network retry", PlaybackErrorClassifier.isNetworkRelatedError(error))
            assertFalse("never a dead song", PlaybackErrorClassifier.isNoStreamError(error))
            assertFalse("never corruption", PlaybackErrorClassifier.isCacheOrStreamCorruptionError(error))
            assertFalse(PlaybackErrorClassifier.isPageReloadError(error))
        }
    }

    @Test
    fun ordinaryNetworkErrorsAreNotOfflineRejections() {
        assertFalse(
            PlaybackErrorClassifier.isOfflineRejection(
                playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, cause = java.net.ConnectException()),
            ),
        )
        assertNull(PlaybackErrorClassifier.offlineRejectionKind(playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)))
    }

    // --------------------------------------------------------------- no stream

    @Test
    fun noStreamDetectedAtTopLevel() {
        val error = playbackError(PlaybackErrorClassifier.ERROR_CODE_NO_STREAM, message = "no format")
        assertTrue(PlaybackErrorClassifier.isNoStreamError(error))
    }

    /**
     * The real-world shape: thrown inside the ResolvingDataSource, wrapped by media3's Loader
     * (UnexpectedLoaderException, an IOException) and again by ExoPlayer — 2+ levels deep. A one-level
     * check misses this and falls through to handleGenericIOError (the "stuck / never loads" bug).
     */
    @Test
    fun noStreamDetectedDeepInTheCauseChain() {
        val resolution = playbackError(
            PlaybackErrorClassifier.ERROR_CODE_NO_STREAM,
            message = "resolve failed",
            cause = YTPlayerUtils.StreamResolutionException("region locked"),
        )
        val loaderWrap = java.io.IOException("Unexpected loader exception", resolution)
        val top = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = loaderWrap)
        assertTrue(PlaybackErrorClassifier.isNoStreamError(top))
    }

    @Test
    fun noStreamDetectedByExceptionTypeAlone() {
        // A StreamResolutionException that never got mapped to the NO_STREAM code still anchors the check.
        val top = playbackError(0, cause = Exception("wrap", YTPlayerUtils.StreamResolutionException("premium only")))
        assertTrue(PlaybackErrorClassifier.isNoStreamError(top))
    }

    /**
     * Owner 2026-10-06 (unavailable songs): only YouTube's verdict on the SONG may mark it — through the
     * same deep loader wrapping as above. A timeout or a missing URL (session/cipher) never does.
     */
    @Test
    fun onlyAContentVerdictIsContentLevel() {
        val content = playbackError(
            PlaybackErrorClassifier.ERROR_CODE_NO_STREAM,
            cause = YTPlayerUtils.StreamResolutionException("solo para Premium", contentLevel = true),
        )
        val wrapped = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = java.io.IOException("loader", content))
        assertTrue(PlaybackErrorClassifier.isContentLevelNoStream(wrapped))

        val timeout = playbackError(
            PlaybackErrorClassifier.ERROR_CODE_NO_STREAM,
            cause = YTPlayerUtils.StreamResolutionException("timed out"),
        )
        assertFalse(PlaybackErrorClassifier.isContentLevelNoStream(timeout))
        assertFalse(
            PlaybackErrorClassifier.isContentLevelNoStream(
                playbackError(PlaybackException.ERROR_CODE_TIMEOUT, cause = java.net.ConnectException()),
            ),
        )
    }

    @Test
    fun ordinaryErrorsAreNotNoStream() {
        assertFalse(
            PlaybackErrorClassifier.isNoStreamError(
                playbackError(PlaybackException.ERROR_CODE_TIMEOUT, cause = java.net.ConnectException()),
            ),
        )
    }

    @Test
    fun noStreamReasonComesFromTheMappedNoStreamException() {
        // The loader's exact shape: message IS the reason, cause is the StreamResolutionException.
        // The walk stops at the first PlaybackException(NO_STREAM) it meets and returns its message —
        // it never needs to reach the inner StreamResolutionException on this shape.
        val reason = "members only"
        val mapped = playbackError(
            PlaybackErrorClassifier.ERROR_CODE_NO_STREAM,
            message = reason,
            cause = YTPlayerUtils.StreamResolutionException(reason),
        )
        val top = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause = mapped)
        assertEquals(reason, PlaybackErrorClassifier.noStreamReason(top))
    }

    @Test
    fun noStreamReasonPrefersABareResolutionExceptionMetFirstInTheChain() {
        // At every level the StreamResolutionException check runs BEFORE the NO_STREAM-code check, so a
        // bare SRE met on the way down wins with its reason.
        val top = playbackError(0, cause = YTPlayerUtils.StreamResolutionException("region locked"))
        assertEquals("region locked", PlaybackErrorClassifier.noStreamReason(top))
    }

    @Test
    fun noStreamReasonFallsBackToMappedCodeMessageThenTopMessage() {
        val mapped = playbackError(PlaybackErrorClassifier.ERROR_CODE_NO_STREAM, message = "timed out resolving")
        val top = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, message = "top", cause = mapped)
        assertEquals("timed out resolving", PlaybackErrorClassifier.noStreamReason(top))

        val plain = playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, message = "top message")
        assertEquals("top message", PlaybackErrorClassifier.noStreamReason(plain))
    }

    // --------------------------------------------------------- audio renderer

    @Test
    fun audioRendererErrorsByTopLevelCode() {
        assertTrue(
            PlaybackErrorClassifier.isAudioRendererError(
                playbackError(PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED),
            ),
        )
        assertTrue(
            PlaybackErrorClassifier.isAudioRendererError(
                playbackError(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED),
            ),
        )
        assertTrue(
            PlaybackErrorClassifier.isAudioRendererError(playbackError(PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK)),
        )
    }

    @Test
    fun audioRendererErrorsByCauseCode() {
        assertTrue(
            PlaybackErrorClassifier.isAudioRendererError(
                playbackError(0, cause = playbackError(PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)),
            ),
        )
        assertTrue(
            PlaybackErrorClassifier.isAudioRendererError(
                playbackError(0, cause = playbackError(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)),
            ),
        )
    }

    // Row 1456: media3 1.11's stall detector throws StuckPlayerException (an IllegalStateException), which reaches the
    // listener as FAILED_RUNTIME_CHECK — it is a stall, not a sink failure.
    @Test
    fun stuckBufferingIsAStallNotASinkError() {
        val stuck = playbackError(
            PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK,
            cause = androidx.media3.common.util.StuckPlayerException(
                androidx.media3.common.util.StuckPlayerException.STUCK_BUFFERING_NOT_LOADING,
                4_000,
            ),
        )
        assertTrue(PlaybackErrorClassifier.isStuckBuffering(stuck))
        assertFalse(PlaybackErrorClassifier.isAudioRendererError(stuck))
        // Any other runtime check stays a sink error, as before.
        val other = playbackError(PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK, cause = IllegalStateException("x"))
        assertFalse(PlaybackErrorClassifier.isStuckBuffering(other))
        assertTrue(PlaybackErrorClassifier.isAudioRendererError(other))
        assertFalse(PlaybackErrorClassifier.isStuckBuffering(playbackError(PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK)))
    }

    @Test
    fun sourceErrorsAreNotAudioRendererErrors() {
        assertFalse(
            PlaybackErrorClassifier.isAudioRendererError(playbackError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED)),
        )
    }

    // ------------------------------------------------------- cache corruption

    @Test
    fun cacheCorruptionByTopLevelCode() {
        assertTrue(
            PlaybackErrorClassifier.isCacheOrStreamCorruptionError(
                playbackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED),
            ),
        )
        assertTrue(
            PlaybackErrorClassifier.isCacheOrStreamCorruptionError(
                playbackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED),
            ),
        )
        assertTrue(
            PlaybackErrorClassifier.isCacheOrStreamCorruptionError(
                playbackError(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE),
            ),
        )
    }

    /**
     * Top-level ONLY, on purpose. Walking the chain here was tried and reverted (registry #74): the
     * format-guard's own CONTAINER_MALFORMED surfaces at top level as IO_UNSPECIFIED and would be
     * misrouted, moving a SimpleCache unlink onto the main looper for zero behaviour gained.
     */
    @Test
    fun cacheCorruptionDoesNotWalkTheCauseChain() {
        val nested = playbackError(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            cause = playbackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED),
        )
        assertFalse(PlaybackErrorClassifier.isCacheOrStreamCorruptionError(nested))
    }

    // ---------------------------------------------------------- NoDeclaredBrand

    @Test
    fun noDeclaredBrandFoundOnAnyLevelCaseInsensitive() {
        assertTrue(
            PlaybackErrorClassifier.hasNoDeclaredBrand(
                playbackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, message = "NoDeclaredBrand"),
            ),
        )
        assertTrue(
            PlaybackErrorClassifier.hasNoDeclaredBrand(
                playbackError(0, cause = Exception("extractor", Exception("nodeclaredbrand in container"))),
            ),
        )
        assertFalse(
            PlaybackErrorClassifier.hasNoDeclaredBrand(playbackError(0, message = "Source error", cause = Exception("3003"))),
        )
    }
}
