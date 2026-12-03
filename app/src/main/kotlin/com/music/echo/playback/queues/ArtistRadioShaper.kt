package iad1tya.echo.music.playback.queues

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.reco.ArtistRadioMix
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * Owner-approved «Radio de artista mejorada»: the artist's radio rebuilt as Spotify's — his popular songs ([popular]: the
 * artist page's «Populares», in Spotify's / Apple's order when known) mixed ~1 to 2 with similar artists ([similarArtists]: the
 * page's «A los fans también les podría interesar», YouTube Music + Apple Music + Spotify) and with YouTube Music's own artist
 * radio, which keeps the radio going page after page. The mixing rules are [ArtistRadioMix]'s.
 *
 * Costs: the similar artists' top songs come from their YouTube Music artist page, [FIRST_SIMILAR] of them for the first page
 * (fetched while YouTube's first page is) and [NEXT_SIMILAR] more per page — a page is asked for only when about five songs are
 * left, so a few requests every hour or so of music. Nothing runs per song or per frame.
 *
 * Without the page's data (the artist's menu, the search pane) [popular] / [similarArtists] come from YouTube Music's artist
 * page, one request.
 */
class ArtistRadioShaper(
    private val artistId: String,
    private var artistName: String?,
    private var popular: List<SongItem>,
    private var similarArtists: List<ArtistItem>,
    private val disliked: suspend () -> DislikeStore.Disliked,
    private val loadArtist: suspend (String) -> ArtistPage? = { YouTube.artist(it).getOrNull() },
) : YouTubeQueue.PageShaper {
    private val lock = Mutex()
    private var nextSimilar = 0
    private var similarReady = false
    @Volatile private var pending = false

    private val mix = ArtistRadioMix<SongItem>(
        idOf = { it.id },
        songKeyOf = { ArtistRadioMix.sameSongKey(it.title, it.artists.firstOrNull()?.name) },
        artistOf = { ArtistRadioMix.artistKey(it.artists.firstOrNull()?.name) },
        isSeed = { song -> song.artists.firstOrNull()?.let { isArtist(it.id, it.name) } == true },
        isAlt = { ArtistRadioMix.isAltVersion(it.title, it.album?.name) },
        isVideo = { it.isVideoSong },
    )

    private fun isArtist(id: String?, name: String): Boolean =
        id == artistId || ArtistRadioMix.artistKey(artistName)?.let { it == ArtistRadioMix.artistKey(name) } == true

    override suspend fun warmUp() = lock.withLock {
        if (popular.isEmpty() || similarArtists.isEmpty()) {
            loadArtist(artistId)?.let { page ->
                if (artistName.isNullOrBlank()) artistName = page.artist.title
                if (popular.isEmpty()) popular = songsOf(page)
                if (similarArtists.isEmpty()) {
                    similarArtists = page.sections
                        .firstOrNull { s -> s.items.isNotEmpty() && s.items.all { it is ArtistItem } }
                        ?.items.orEmpty().filterIsInstance<ArtistItem>()
                }
            }
        }
        val no = disliked()
        similarArtists = similarArtists.filter { it.id !in no.artists && !isArtist(it.id, it.title) }.distinctBy { it.id }
        mix.addOwn(popular.filter { allowed(it, no) })
        addSimilar(FIRST_SIMILAR, no)
        similarReady = true
    }

    override suspend fun shapeFirst(page: List<SongItem>): List<SongItem> = lock.withLock {
        val no = disliked()
        mix.add(radioSongs(page, no))
        mix.nextBatch(last = false).also { log("first", page.size, it.size) }
    }

    override suspend fun shapeNext(page: List<SongItem>, last: Boolean): List<SongItem> = lock.withLock {
        val no = disliked()
        if (!similarReady) {
            similarArtists = similarArtists.filter { it.id !in no.artists && !isArtist(it.id, it.title) }.distinctBy { it.id }
            similarReady = true
        }
        mix.add(radioSongs(page, no))
        addSimilar(NEXT_SIMILAR, no)
        var batch = mix.nextBatch(last = last && nextSimilar >= similarArtists.size)
        // YouTube has no more pages: fetch further similar artists until something fits, else end (never an empty page
        // that still claims more, which would keep the end-of-queue continuation from taking over).
        while (last && batch.isEmpty() && nextSimilar < similarArtists.size) {
            addSimilar(NEXT_SIMILAR, no)
            batch = mix.nextBatch(last = nextSimilar >= similarArtists.size)
        }
        if (last && batch.isEmpty()) batch = mix.nextBatch(last = true)
        batch.also { log(if (last) "last" else "next", page.size, it.size) }
    }

    override fun hasPending(): Boolean = pending

    private suspend fun addSimilar(count: Int, no: DislikeStore.Disliked) {
        val wanted = similarArtists.drop(nextSimilar).take(count)
        nextSimilar += wanted.size
        if (wanted.isEmpty()) return
        val pages = coroutineScope { wanted.map { artist -> async { runCatching { loadArtist(artist.id) }.getOrNull() } }.awaitAll() }
        pages.forEach { page ->
            if (page != null) mix.add(songsOf(page).filter { allowed(it, no) }.take(ArtistRadioMix.PER_ARTIST))
        }
    }

    private fun log(page: String, input: Int, output: Int) {
        pending = mix.pending() > 0 || nextSimilar < similarArtists.size
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i(
            "ARTIST_RADIO %s page=%d out=%d pending=%d pendingSimilar=%d similarArtists=%d/%d",
            page, input, output, mix.pending(), mix.pendingSimilar(), nextSimilar, similarArtists.size,
        )
    }

    companion object {
        private const val TAG = "ArtistRadio"
        /** Similar artists whose top songs join the first page. */
        const val FIRST_SIMILAR = 3
        /** Similar artists added per further page. */
        const val NEXT_SIMILAR = 2

        /** The artist radio of [artistId] started from [endpoint] (YouTube Music's artist radio), shaped by [ArtistRadioShaper]. */
        fun queue(
            context: Context,
            endpoint: WatchEndpoint,
            artistId: String,
            artistName: String?,
            popular: List<SongItem> = emptyList(),
            similarArtists: List<ArtistItem> = emptyList(),
        ): YouTubeQueue {
            val store = DislikeStore(context.applicationContext)
            return YouTubeQueue(
                endpoint,
                shaper = ArtistRadioShaper(artistId, artistName, popular, similarArtists, { store.snapshot() }),
            )
        }

        /** An artist page's top songs: its first list of songs that is not only videos (its «Vídeos» shelf). */
        fun songsOf(page: ArtistPage): List<SongItem> =
            page.sections.firstOrNull { s ->
                s.items.isNotEmpty() && s.items.all { it is SongItem } && s.items.any { !(it as SongItem).isVideoSong }
            }?.items.orEmpty().filterIsInstance<SongItem>()

        private fun allowed(song: SongItem, no: DislikeStore.Disliked): Boolean =
            !song.unavailable && song.id !in no.songs && song.artists.none { it.id != null && it.id in no.artists }

        /** YouTube's radio rows that are songs: not a user upload ([MUSIC_VIDEO_TYPE_UGC]) nor a row with no music type. */
        private fun radioSongs(page: List<SongItem>, no: DislikeStore.Disliked): List<SongItem> =
            page.filter { it.musicVideoType != null && it.musicVideoType != MUSIC_VIDEO_TYPE_UGC && allowed(it, no) }
    }
}
