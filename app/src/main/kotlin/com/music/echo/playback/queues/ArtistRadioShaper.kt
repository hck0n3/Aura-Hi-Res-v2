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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * Owner-approved «Radio de artista mejorada»: the artist's radio rebuilt as Spotify's — his popular songs ([popular]: the
 * artist page's «Populares», in Spotify's / Apple's order when known) mixed ~1 to 2 with similar artists ([similarArtists]: the
 * page's «A los fans también les podría interesar», YouTube Music + Apple Music + Spotify) and with YouTube Music's own artist
 * radio, which keeps the radio going page after page. The mixing rules are [ArtistRadioMix]'s.
 *
 * The first song never waits on the similar artists: the first page is YouTube's radio + the popular songs. The similar
 * artists' top songs (their YouTube Music artist page) join from the second page: [FIRST_SIMILAR] of them, then
 * [NEXT_SIMILAR] more per page — a page is asked for only when about five songs are left, so a few requests every hour or so
 * of music. Nothing runs per song or per frame. Every download runs outside [lock]; only what it brings is merged under it.
 *
 * Without the page's data (the artist's menu, the search pane) [popular] / [similarArtists] come from YouTube Music's artist
 * page, one request, started with the first page ([warmUp], whose wait [YouTubeQueue] bounds) or else made with the next one.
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
    private val similarAsked = HashSet<String>()
    /** The artist page was read, or was not needed. */
    @Volatile private var pageDone = false
    private var ownAdded = false
    @Volatile private var pending = false
    @Volatile private var heard: (SongItem) -> Boolean = { false }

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

    override fun useHeard(heard: (SongItem) -> Boolean) {
        this.heard = heard
    }

    /**
     * Heard, as the smart queue counts it (rows 645/650). Only the pages after the first are judged by it, as the service
     * judges them: the service drops a heard song from those pages anyway, and leaving it out of the pools before the pattern
     * is fixed keeps the 1-to-2 order intact. The first page and «Populares» are never judged by it (a fan's radio opens with
     * his hits, as before).
     */
    private fun isHeard(song: SongItem): Boolean = runCatching { heard(song) }.getOrDefault(false)

    /** YouTube's radio rows that are songs: not a user upload ([MUSIC_VIDEO_TYPE_UGC]) nor a row with no music type. */
    private fun radioSongs(page: List<SongItem>, no: DislikeStore.Disliked): List<SongItem> =
        page.filter { it.musicVideoType != null && it.musicVideoType != MUSIC_VIDEO_TYPE_UGC && allowed(it, no) }

    override suspend fun warmUp() = prepare(network = true)

    /** The artist page when the screen had none ([network]: read it now; else only what is already known joins the mix). */
    private suspend fun prepare(network: Boolean) {
        val needPage = !pageDone && (popular.isEmpty() || similarArtists.isEmpty())
        val page = if (needPage && network) loadArtist(artistId) else null
        currentCoroutineContext().ensureActive()
        val no = disliked()
        lock.withLock {
            if (needPage && network && !pageDone) {
                page?.let {
                    if (artistName.isNullOrBlank()) artistName = it.artist.title
                    if (popular.isEmpty()) popular = songsOf(it)
                    if (similarArtists.isEmpty()) {
                        similarArtists = it.sections
                            .firstOrNull { s -> s.items.isNotEmpty() && s.items.all { item -> item is ArtistItem } }
                            ?.items.orEmpty().filterIsInstance<ArtistItem>()
                    }
                }
                pageDone = true
            }
            if (!needPage) pageDone = true
            if (!ownAdded && popular.isNotEmpty()) {
                mix.addOwn(popular.filter { allowed(it, no) })
                ownAdded = true
            }
        }
    }

    override suspend fun shapeFirst(page: List<SongItem>): List<SongItem> {
        prepare(network = false)
        val no = disliked()
        return lock.withLock {
            val songs = radioSongs(page, no)
            mix.add(songs)
            val batch = mix.nextBatch(last = false, similarComing = !pageDone || nextSimilar < similarArtists.size)
            // Too short to start a radio (the similar artists come with the next page): YouTube's page goes on after it.
            (if (batch.size < ArtistRadioMix.MIN_FIRST_BATCH) batch + mix.takeRest(songs) else batch)
                .also { log("first", page.size, it.size) }
        }
    }

    override suspend fun shapeNext(page: List<SongItem>, last: Boolean): List<SongItem> {
        // Without YouTube's pages only this call can claim more: a failure below leaves «nothing pending», so the queue
        // ends and the end-of-queue continuation takes over instead of hasNextPage staying true forever.
        if (last) pending = false
        prepare(network = true)
        val no = disliked()
        var fresh = radioSongs(page, no)
        var count = if (nextSimilar == 0) FIRST_SIMILAR else NEXT_SIMILAR
        var batch: List<SongItem>
        while (true) {
            val similar = fetchSimilar(count, no)
            count = NEXT_SIMILAR
            var exhausted = false
            batch = lock.withLock {
                mix.add(fresh)
                similar.forEach(mix::add)
                exhausted = nextSimilar >= similarArtists.size
                mix.dropWhere(::isHeard)
                mix.nextBatch(last = last && exhausted, similarComing = !exhausted)
            }
            fresh = emptyList()
            // YouTube has no more pages: fetch further similar artists until something fits, else end (never an empty page
            // that still claims more, which would keep the end-of-queue continuation from taking over).
            if (!last || batch.isNotEmpty() || exhausted) break
        }
        return lock.withLock {
            if (last && batch.isEmpty()) {
                mix.dropWhere(::isHeard)
                batch = mix.nextBatch(last = true)
            }
            batch.also { log(if (last) "last" else "next", page.size, it.size) }
        }
    }

    override fun hasPending(): Boolean = pending

    /** The next [count] similar artists' top songs: chosen under [lock], downloaded outside it. */
    private suspend fun fetchSimilar(count: Int, no: DislikeStore.Disliked): List<List<SongItem>> {
        val wanted = lock.withLock {
            val out = ArrayList<ArtistItem>()
            while (out.size < count && nextSimilar < similarArtists.size) {
                val artist = similarArtists[nextSimilar++]
                if (artist.id !in no.artists && !isArtist(artist.id, artist.title) && similarAsked.add(artist.id)) out.add(artist)
            }
            out
        }
        if (wanted.isEmpty()) return emptyList()
        val pages = coroutineScope { wanted.map { artist -> async { runCatching { loadArtist(artist.id) }.getOrNull() } }.awaitAll() }
        return pages.mapNotNull { page -> page?.let { songsOf(it).filter { s -> allowed(s, no) && !isHeard(s) }.take(ArtistRadioMix.PER_ARTIST) } }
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
        /** Similar artists whose top songs join the second page. */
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
    }
}
