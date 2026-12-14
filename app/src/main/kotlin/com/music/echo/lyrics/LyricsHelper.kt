

package iad1tya.echo.music.lyrics

import android.content.Context
import android.util.LruCache
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.LyricsProviderOrderKey
import iad1tya.echo.music.constants.PreferredLyricsProvider
import iad1tya.echo.music.constants.PreferredLyricsProviderKey
import iad1tya.echo.music.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.utils.NetworkConnectivityObserver
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.isLocalMediaId
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException
import javax.inject.Inject

class LyricsHelper
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val networkConnectivity: NetworkConnectivityObserver,
) {
    
    private suspend fun resolveLyricsProviders(): List<LyricsProvider> {
        val preferences = context.dataStore.data.first()
        val orderString = preferences[LyricsProviderOrderKey].orEmpty()

        if (orderString.isNotBlank()) {
            return LyricsProviderRegistry.getOrderedProviders(orderString) { name ->
                LyricsProviderRegistry.getProviderByName(name)?.isEnabled(context) == true
            }
        }

        
        val preferredEnum = preferences[PreferredLyricsProviderKey]
            .toEnum(PreferredLyricsProvider.YOULYPLUS)
        val preferredName = LyricsProviderRegistry.getProviderNameForEnum(preferredEnum)
        val defaultOrder = LyricsProviderRegistry.getDefaultProviderOrder()
        // Row 1210: the owner's priority (lrc.red, then the word-synced providers) also with no saved order.
        val migratedOrder = LyricsProviderRegistry.applyWordFirstPriority(listOf(preferredName) + defaultOrder.filter { it != preferredName })
        return migratedOrder.mapNotNull { LyricsProviderRegistry.getProviderByName(it) }
    }



    private val cache = LruCache<String, List<LyricsResult>>(MAX_CACHE_SIZE)
    private var currentLyricsJob: Job? = null
    private val localLrcReader = LocalLrcReader(context)

    /**
     * Row 884: the `.lrc` next to a song on this phone, or null (not a phone song, no sidecar, unreadable). Read
     * from disk, no network, so it also works offline.
     */
    suspend fun localSidecarLyrics(mediaId: String): LyricsWithProvider? {
        if (!mediaId.isLocalMediaId()) return null
        return localLrcReader.read(mediaId)?.let { LyricsWithProvider(it, LocalLrcSidecar.PROVIDER) }
    }

    suspend fun getLyrics(mediaMetadata: MediaMetadata): LyricsWithProvider {
        // Re-opening the same song within a session is instant, and the 2–3 fetchers that can
        // fire for a single song (service collector + inline view fallback + preload) dedupe
        // onto one cached result instead of each hitting the network. Keyed by song id so it
        // is coherent with how the result is read back below.
        cache.get(mediaMetadata.id)?.firstOrNull()?.let { cached ->
            return LyricsWithProvider(cached.lyrics, cached.providerName)
        }

        // Row 884: a song on this phone uses its own .lrc first, before any online provider and without network.
        localSidecarLyrics(mediaMetadata.id)?.let { sidecar ->
            cache.put(mediaMetadata.id, listOf(LyricsResult(sidecar.provider, sidecar.lyrics)))
            return sidecar
        }

        val isNetworkAvailable = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            true
        }
        if (!isNetworkAvailable) {
            return LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")
        }

        // Providers muted by a recent 4xx (Cloudflare block / rate limit) are dropped before any
        // coroutine is created — a blocked provider costs exactly one map lookup per song instead
        // of a request, a timeout and a stack trace.
        val ordered = resolveLyricsProviders()
        val providers = ordered
            .filter { it.isEnabled(context) && !LyricsProviderCircuitBreaker.isBlocked(it.name) }
        if (providers.isEmpty()) {
            return LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")
        }
        // Review of row 1233: a muted provider was not asked, so «none of them has it» cannot be said.
        val tally = SearchTally(someMuted = ordered.any { LyricsProviderCircuitBreaker.isBlocked(it.name) && it.isEnabled(context) })
        LyricsSongMatch.unknownArtistName = context.getString(R.string.unknown_artist)

        // Structured concurrency (coroutineScope, NOT a detached SupervisorJob scope): every
        // provider is queried CONCURRENTLY so a slow/failing high-priority provider no longer
        // serially delays the rest (the old sequential loop paid each provider's timeout back
        // to back). Which answer wins is LyricsProviderRace's rule (row 1210): lrc.red at the head
        // of the order is awaited and wins with timed lyrics; otherwise word-timed beats line-timed
        // beats plain, the order breaks ties, and the lazy tail stays the last resort. Because the
        // race is structured (its own coroutineScope), a caller cancellation
        // (the user skipping to another song) cancels every in-flight provider fetch: no
        // orphaned network work and no late result that could surface for the wrong song.
        // 🔴 OWNER REPORT (2026-09-16): "la mayoría de las veces dice que no hay letras, y con 10
        // proveedores… no lo veo correcto" + "que la canción busque su letra dentro de los 10".
        //
        // All ten ARE asked on a miss — the early exit below only fires once something was found. What
        // was wrong is WHAT they were asked: `mediaMetadata.title` is the raw YouTube title, so the
        // providers were sent "Song (Official Music Video) [4K]" and none of them indexes that string.
        // TWO PASSES, so this can only ever add matches: the cleaned query first, and the original
        // strings after, but only when cleaning actually changed them.
        val credited = mediaMetadata.artists.joinToString { it.name }
        val cleanedTitle = LyricsQuery.cleanTitle(mediaMetadata.title)
        val cleanedArtist = LyricsQuery.primaryArtist(credited)
        var result = searchProviders(providers, mediaMetadata, cleanedTitle, cleanedArtist, tally)
        // Review of row 1233 (rule 7): a provider that found only other songs for the cleaned title would be shown the same
        // hits again for the raw one (the same-song test cleans both alike), so that second round is not run.
        if (result.lyrics == LYRICS_NOT_FOUND && !tally.mismatched &&
            LyricsQuery.isWorthRetryingRaw(mediaMetadata.title, credited, cleanedTitle, cleanedArtist)
        ) {
            Timber.d("No lyrics for the cleaned query — retrying every provider with the raw title")
            result = searchProviders(providers, mediaMetadata, mediaMetadata.title, credited, tally)
        }

        if (result.lyrics != LYRICS_NOT_FOUND) {
            cache.put(mediaMetadata.id, listOf(LyricsResult(result.provider, result.lyrics)))
            return result
        }
        return result.copy(conclusive = tally.conclusive)
    }

    /**
     * Asks every provider for [title] / [artist]. Extracted from getLyrics so the caller can run it twice
     * (cleaned query, then the raw one) without duplicating the lazy tail or the choice of the winner.
     */
    private suspend fun searchProviders(
        providers: List<LyricsProvider>,
        mediaMetadata: MediaMetadata,
        title: String,
        artist: String,
        tally: SearchTally,
    ): LyricsWithProvider {
            // Lazy last-resort TAIL. The last two providers in the order (Paxsenix + Unison by
            // default) are both unreliable: Paxsenix's public endpoint 403s behind Cloudflare, and
            // Unison's crowd-sourced DB is near-empty (404s for most songs). Neither should be hit
            // for a song a reliable provider already covers. Eager `async` made the ordering
            // cosmetic — the request was on the wire before the loop could decide it wasn't needed,
            // so a blocked/empty provider was hit for every single song. Making only the SINGLE
            // last provider lazy would demote just Unison and flip Paxsenix back to eager (hammering
            // Cloudflare again), so the last TWO are lazy. They dispatch only when every provider
            // ahead of them returned empty, and are then started TOGETHER (below) so the tail still
            // runs concurrently — awaiting them one-by-one would otherwise serialize their timeouts.
            // Owner 2026-12-01 added Netease and QQ Music (2-3 requests each, and the song's title and artist go to music.163.com
            // and c.y.qq.com): when they sit right before the tail, as in the default order, they join it, so they are only asked
            // when everything ahead found nothing (battery and network, rule 7). A custom order keeps the last two rule.
            val trailingLastResort = providers.asReversed().takeWhile { it.name in LAST_RESORT_PROVIDERS }.size
            val lazyFromIndex = when {
                providers.size <= 1 -> Int.MAX_VALUE          // nothing to demote
                providers.size == 2 -> 1                       // only the last is a last resort
                else -> providers.size - maxOf(2, trailingLastResort).coerceAtMost(providers.size - 1)
            }
            // Row 1210 (review): which answer wins — lrc.red at the head of the order, awaited up to its own timeout and winning
            // at once with timed lyrics; then word-timed, line-timed and plain backups, read as they come and bounded among
            // themselves by one SYNCED_HUNT_MS deadline — lives in [LyricsProviderRace].
            val wordCapable = LyricsProviderRegistry.wordCapableProviders
            tally.thrownMiss = BooleanArray(providers.size)
            val entries = providers.mapIndexed { index, provider ->
                LyricsProviderRace.Entry(
                    priority = LyricsProviderRegistry.leadsWithPriority(providers, index),
                    wordCapable = provider in wordCapable,
                    lazy = index >= lazyFromIndex,
                ) {
                    try {
                        withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                            provider.getLyrics(
                                mediaMetadata.id,
                                title,
                                artist,
                                mediaMetadata.duration,
                                mediaMetadata.album?.title,
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LyricsProviderCircuitBreaker.recordFailure(provider.name, e)
                        Timber.w(e, "Lyrics provider %s threw", provider.name)
                        tally.thrownMiss[index] = SearchTally.isPlainMiss(e)
                        null
                    }
                }
            }
            val picked = LyricsProviderRace.pick(entries, SYNCED_HUNT_MS) { index, providerResult ->
                val provider = providers[index]
                tally.record(index, providerResult)
                providerResult?.onFailure { error ->
                    // A third-party provider refusing us is an expected, unfixable-by-us condition,
                    // not a crash: log it, trip the breaker on 4xx, and do NOT file a non-fatal.
                    LyricsProviderCircuitBreaker.recordFailure(provider.name, error)
                    // "This provider has no lyrics for this song" is the NORMAL outcome for most of the
                    // chain (owner log 2026-10-05: 216 such lines, each with a full stack trace — most of
                    // the size-capped app.log, pushing out the lines that diagnose real problems). Providers
                    // signal it with error(…) = IllegalStateException: one line, class + message. Anything
                    // else is unexpected and keeps its stack trace.
                    // A 4xx from a lyrics endpoint is logged the same way, one line without the body (YouTube's
                    // get_transcript answered 400 FAILED_PRECONDITION for every video, captioned ones too — 40
                    // times in that log, each with the full JSON body; row 1062 turned that provider off by
                    // default); the breaker above already handles the 4xx that are about US (401/403/429).
                    val httpStatus = (error as? io.ktor.client.plugins.ResponseException)?.response?.status?.value
                    if (error is IllegalStateException || (httpStatus != null && httpStatus in 400..499)) {
                        Timber.w(
                            "Lyrics provider %s returned no lyrics (%s)",
                            provider.name,
                            httpStatus?.let { "HTTP $it" } ?: error.message,
                        )
                    } else {
                        Timber.w(error, "Lyrics provider %s returned no lyrics", provider.name)
                    }
                }
                // A non-blank return is a success for THIS provider regardless of sync state.
                if (!providerResult?.getOrNull().isNullOrBlank()) LyricsProviderCircuitBreaker.recordSuccess(provider.name)
            }
            return picked?.let { LyricsWithProvider(it.lyrics, providers[it.index].name) }
                ?: LyricsWithProvider(LYRICS_NOT_FOUND, "Unknown")
    }

    /**
     * Review of row 1233: asks ONE provider for this song, with the cleaned query getLyrics opens with (the repair's re-check
     * of a stored row against the provider it came from). Null when the provider could not really be asked: switched off,
     * muted by the circuit breaker, offline, timed out, threw, or failed with network trouble. A [LyricsSongMismatch] failure
     * means it found only other songs.
     */
    internal suspend fun askProvider(provider: LyricsProvider, mediaMetadata: MediaMetadata): Result<String>? {
        if (!provider.isEnabled(context) || LyricsProviderCircuitBreaker.isBlocked(provider.name)) return null
        val online = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            true
        }
        if (!online) return null
        LyricsSongMatch.unknownArtistName = context.getString(R.string.unknown_artist)
        val answer =
            try {
                withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                    provider.getLyrics(
                        mediaMetadata.id,
                        LyricsQuery.cleanTitle(mediaMetadata.title),
                        LyricsQuery.primaryArtist(mediaMetadata.artists.joinToString { it.name }),
                        mediaMetadata.duration,
                        mediaMetadata.album?.title,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LyricsProviderCircuitBreaker.recordFailure(provider.name, e)
                null
            } ?: return null
        val error = answer.exceptionOrNull() ?: return answer
        LyricsProviderCircuitBreaker.recordFailure(provider.name, error)
        return if (isNetworkTrouble(error)) null else answer
    }

    suspend fun getAllLyrics(
        mediaId: String,
        songTitle: String,
        songArtists: String,
        duration: Int,
        album: String? = null,
        callback: (LyricsResult) -> Unit,
    ) {
        currentLyricsJob?.cancel()

        // WRONG-SONG FIX: this used to be "$songArtists-$songTitle" — a key WEAKER than the videoId.
        // Two distinct tracks that share a title+artist (the album cut and the music-video upload, a
        // live/remaster re-upload, a re-issue under the same name) collapsed onto ONE entry, so the
        // provider sheet opened on the second song showed the FIRST song's results. Key on the
        // videoId, which is what actually identifies the track.
        // The "all:" prefix keeps this namespace disjoint from getLyrics(), which stores a
        // single-result list under the bare id in this SAME LruCache — without it, getLyrics would
        // read back getAllLyrics' first provider entry (a result the user never chose).
        val cacheKey = "all:$mediaId"
        cache.get(cacheKey)?.let { results ->
            results.forEach {
                callback(it)
            }
            return
        }

        // Row 884: the phone song's own .lrc heads the list of choices, offline too.
        val sidecar = localSidecarLyrics(mediaId)?.let { LyricsResult(it.provider, it.lyrics) }
        sidecar?.let(callback)

        
        
        val isNetworkAvailable = try {
            networkConnectivity.isCurrentlyConnected()
        } catch (e: Exception) {
            
            true
        }
        
        if (!isNetworkAvailable) {
            
            return
        }

        val allResult = listOfNotNull(sidecar).toMutableList()
        val providers = resolveLyricsProviders()
        currentLyricsJob = CoroutineScope(SupervisorJob()).launch {
            providers.forEach { provider ->
                // Same mute list as the single-lyrics path: a provider that just 403'd has nothing
                // to add to the "all providers" sheet either.
                if (provider.isEnabled(context) && !LyricsProviderCircuitBreaker.isBlocked(provider.name)) {
                    try {
                        provider.getAllLyrics(mediaId, songTitle, songArtists, duration, album) { lyrics ->
                            val result = LyricsResult(provider.name, lyrics)
                            allResult += result
                            callback(result)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LyricsProviderCircuitBreaker.recordFailure(provider.name, e)
                        Timber.w(e, "Lyrics provider %s failed while listing all lyrics", provider.name)
                    }
                }
            }
            cache.put(cacheKey, allResult)
        }

        currentLyricsJob?.join()
    }

    fun cancelCurrentLyricsJob() {
        currentLyricsJob?.cancel()
        currentLyricsJob = null
    }

    companion object {
        private const val MAX_CACHE_SIZE = 3
        // Per-provider cap. Providers run concurrently, so this bounds a single hung provider
        // without stacking (the old sequential loop could wait this long for EACH provider).
        private const val PROVIDER_TIMEOUT_MS = 8_000L

        /** Providers that, when they end the order, are only asked if everything ahead was empty (see the lazy tail). */
        internal val LAST_RESORT_PROVIDERS = setOf("Netease", "QQMusic", "Paxsenix", "Unison")
        // Among the backups, after the first non-blank result, the longest we keep hunting for a better one (word-timed, then
        // line-timed: LyricsProviderRace) before showing the best already in; lrc.red at the head of the order is awaited up
        // to PROVIDER_TIMEOUT_MS regardless. Short so a song still appears fast; long enough that a concurrent provider's
        // better result usually lands first.
        private const val SYNCED_HUNT_MS = 4_500L
        // A result is SYNCED only if its first line is a real LRC timestamp ([m:ss] / [mm:ss...]),
        // NOT a bare "[" — otherwise "[Verse 1]" plaintext headers would be mistaken for synced.
        internal val SYNCED_LINE = Regex("""^\[\d{1,2}:\d{2}""")

        /** Row 1210: the lyrics carry word timings the player's karaoke can use (the same parser the player reads them with). */
        internal fun isWordSynced(lyrics: String): Boolean =
            runCatching { LyricsUtils.parseLyrics(lyrics).any { !it.words.isNullOrEmpty() } }.getOrDefault(false)
    }
}

data class LyricsResult(
    val providerName: String,
    val lyrics: String,
)

data class LyricsWithProvider(
    val lyrics: String,
    val provider: String,
    /**
     * Review of row 1233: with [LYRICS_NOT_FOUND], true only when the device was online, no provider was muted, and every
     * provider asked really answered (none timed out, threw an unexpected error or failed with network trouble) without
     * lyrics for this song. False tells «could not ask» apart from «nobody has it».
     */
    val conclusive: Boolean = false,
)

/**
 * Review of row 1233: how the providers asked for one song in [LyricsHelper.getLyrics] answered. A provider counts as having
 * answered «no lyrics» only with lyrics, an empty text, a [LyricsSongMismatch] or a plain [IllegalStateException] with no
 * cause (the «no lyrics» signal every provider uses); a timeout, any other failure, or one with an I/O or HTTP error among its
 * causes leaves the search inconclusive.
 */
internal class SearchTally(someMuted: Boolean) {
    @Volatile var inconclusive = someMuted
    @Volatile var mismatched = false
    /** Per provider index of the round in progress: it threw a plain «no lyrics» rather than answering. */
    @Volatile var thrownMiss = BooleanArray(0)

    val conclusive: Boolean get() = !inconclusive

    fun record(index: Int, answer: Result<String>?) {
        val error = answer?.exceptionOrNull()
        when {
            answer == null -> if (!thrownMiss.getOrElse(index) { false }) inconclusive = true
            error == null -> Unit
            error is LyricsSongMismatch -> mismatched = true
            !isPlainMiss(error) -> inconclusive = true
        }
    }

    companion object {
        fun isPlainMiss(error: Throwable): Boolean =
            error is IllegalStateException && error.cause == null && !isNetworkTrouble(error)
    }
}