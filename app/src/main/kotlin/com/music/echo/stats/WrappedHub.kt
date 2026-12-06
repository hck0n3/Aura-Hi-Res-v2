package iad1tya.echo.music.stats

import iad1tya.echo.music.stats.WrappedBuilder.Card

/**
 * «Tu año en Aura» as a hub page plus stories (owner 2026-12-03: «algo así como lo que ofrece Spotify»). The pure part:
 * which story a hub tile opens, which songs sound under each story, which album can be opened, which artists still need
 * a photo. Tested on the JVM; the numbers themselves stay those of [WrappedBuilder] and [ListeningStats].
 */
object WrappedHub {
    /**
     * How long the summary's top lists are: the playable / saveable «Tus canciones más escuchadas» list takes up to this
     * many songs. Chosen here, not measured: [NO VERIFICADO con el dueño].
     */
    const val LIST_LIMIT = 50

    /** Artists and albums on the hub's shelves. Chosen here, not measured: [NO VERIFICADO con el dueño]. */
    const val SHELF_LIMIT = 10

    /** At most this many artist pages are asked for a missing photo each time the hub opens; never repeated, never polled. */
    const val PHOTO_FETCH_CAP = 10

    /** Songs queued under one story: as many as a story card lists. One that ends or cannot play gives way to the next. */
    const val PREVIEW_QUEUE = WrappedBuilder.CARD_TOP

    /** Discovered artists the stories draw (their photos are looked up with the top artists'). */
    const val NEW_ARTISTS_SHOWN = 6

    /** The shortcut tiles of the hub. [TOP_SONGS] opens the playable list; the others open the stories at their card. */
    enum class Tile { TOP_SONGS, TOP_ARTISTS, TOP_GENRES, MINUTES, TOP_ALBUMS, PERSONALITY }

    /** The tiles with something behind them, in the order the hub draws them. */
    fun tiles(cards: List<Card>, topSongs: List<ListeningStats.Entry>): List<Tile> = buildList {
        if (topSongs.isNotEmpty()) add(Tile.TOP_SONGS)
        if (cards.any { it is Card.TopArtists }) add(Tile.TOP_ARTISTS)
        if (cards.any { it is Card.TopGenres }) add(Tile.TOP_GENRES)
        if (cards.any { it is Card.Minutes }) add(Tile.MINUTES)
        if (cards.any { it is Card.TopAlbums }) add(Tile.TOP_ALBUMS)
        if (cards.any { it is Card.PersonalityLine }) add(Tile.PERSONALITY)
    }

    /** The story a tile opens: the index of its card, or the first card when the story has none of that kind. */
    fun storyIndex(cards: List<Card>, tile: Tile): Int {
        val index = cards.indexOfFirst { card ->
            when (tile) {
                Tile.TOP_SONGS -> card is Card.TopSongs
                Tile.TOP_ARTISTS -> card is Card.TopArtists
                Tile.TOP_GENRES -> card is Card.TopGenres
                Tile.MINUTES -> card is Card.Minutes
                Tile.TOP_ALBUMS -> card is Card.TopAlbums
                Tile.PERSONALITY -> card is Card.PersonalityLine
            }
        }
        return if (index >= 0) index else 0
    }

    /**
     * Owner 2026-12-05 («que salgan las canciones del artista que está posicionado como de primero en cada sección»): the
     * songs that sound under each story, in order (empty = nothing to preview). The opening, «Tus canciones» and the summary
     * play the top songs from the #1; the artists, albums, genres and discoveries cards the songs of THAT card's #1; the top
     * day and the streak the songs of those days; the minutes, the weekday, the hour and the personality the most repeated
     * songs; the #1 artist's share that artist's songs, and the most repeated song itself first. Those other cards
     * start at the first of their songs that has not opened an earlier card, so two stories do not open with the same song
     * while there is another one to play. Every list then goes on with the top songs (and is them when the card has no song
     * of its own that can be previewed). Only songs [canPreview] accepts, each once, at most [PREVIEW_QUEUE].
     * Owner 2026-12-06: the period's first song plays under its own card and the most repeated songs under «where your music
     * came from»; the first song is that card's own fact, so it does not take a song away from the cards that follow it.
     */
    fun previewQueues(cards: List<Card>, summary: ListeningStats.Summary, canPreview: (String) -> Boolean): List<List<String>> {
        val top = summary.topSongs.map { it.id }.filter(canPreview)
        val repeated = summary.topSongsByPlays.map { it.id }
        val opened = HashSet<String>()
        return cards.map { card ->
            val fromFirst = card == Card.Intro || card is Card.TopSongs || card is Card.MostRepeated || card is Card.Final ||
                card is Card.FirstSong
            val own = when (card) {
                Card.Intro, is Card.TopSongs, is Card.Final -> top
                is Card.FirstSong -> listOf(card.song.id)
                is Card.Minutes, is Card.TopWeekday, is Card.TopHour, is Card.PersonalityLine, is Card.Sound -> repeated
                is Card.MostRepeated -> listOf(card.song.id) + repeated
                is Card.ArtistShare -> summary.artistSongs[card.artist.key].orEmpty()
                is Card.TopArtists -> card.entries.firstOrNull()?.let { summary.artistSongs[it.key] }.orEmpty()
                is Card.TopAlbums -> card.entries.firstOrNull()?.let { summary.albumSongs[it.key] }.orEmpty()
                is Card.TopGenres -> card.entries.firstOrNull()?.let { summary.genreSongs[it.key] }.orEmpty()
                is Card.NewArtists -> summary.artistSongs[card.first.key].orEmpty()
                is Card.TopDay -> summary.topDaySongs
                is Card.LongestStreak -> summary.longestStreakSongs
            }.filter(canPreview).ifEmpty { top }
            val start = if (fromFirst) 0 else own.indexOfFirst { it !in opened }.coerceAtLeast(0)
            val queue = (own.drop(start) + own.take(start) + top).distinct().take(PREVIEW_QUEUE)
            if (card !is Card.FirstSong) queue.firstOrNull()?.let { opened += it }
            queue
        }
    }

    /** One of «Tus listas por género»: a genre and its most listened songs of the period. */
    data class GenreList(val genre: ListeningStats.Entry, val songs: List<ListeningStats.Entry>)

    /**
     * Owner 2026-12-06 («quiero una lista por cada género más escuchado y que esa lista tenga las canciones que más haya
     * escuchado de ese género»): one list per genre the hub shows ([WrappedBuilder.CARD_TOP], as many as its genre tiles), in
     * the genres' order, each with that genre's songs most listened first, at most [LIST_LIMIT]
     * ([ListeningStats.Summary.genreSongEntries]). A genre with no song makes no list.
     */
    fun genreLists(summary: ListeningStats.Summary): List<GenreList> = summary.topGenres.take(WrappedBuilder.CARD_TOP)
        .mapNotNull { genre ->
            summary.genreSongEntries[genre.key].orEmpty().take(LIST_LIMIT).takeIf { it.isNotEmpty() }?.let { GenreList(genre, it) }
        }

    /** The song [id] by name and artist, when it is one the stories play: a top song or one of the first of a card's list. */
    fun songNamed(summary: ListeningStats.Summary, id: String?): ListeningStats.Entry? {
        if (id == null) return null
        return summary.listedSongs[id]
            ?: summary.topSongs.firstOrNull { it.id == id }
            ?: summary.topSongsByPlays.firstOrNull { it.id == id }
            ?: summary.firstPlay?.song?.takeIf { it.id == id }
    }

    /**
     * The id the album page opens for a top-album row, or null when the album has no id of its own (the row was grouped by
     * title and artist only, [ListeningStats.summarize]: its id is then its key).
     */
    fun albumRouteId(entry: ListeningStats.Entry): String? = entry.id.takeIf { it.isNotBlank() && it != entry.key }

    /**
     * Owner 2026-12-04 (Wrapped with no empty boxes): artist id -> the picture the hub and the stories draw for that artist:
     * its photo ([photos]) or, while it has none (not fetched yet, not on its page, a local artist), the cover of the
     * artist's most listened song of the period ([ListeningStats.Summary.artistCovers]). A real photo always wins.
     */
    fun artistArtwork(photos: Map<String, String>, summary: ListeningStats.Summary): Map<String, String> {
        val out = HashMap<String, String>()
        for (artist in summary.topArtists + summary.newArtists) {
            if (artist.id in out) continue
            (photos[artist.id] ?: summary.artistCovers[artist.key])?.let { out[artist.id] = it }
        }
        return photos + out
    }

    /**
     * The artists whose photo the hub asks for: online channels ([ids] starting with `UC`), stored as an artist row
     * ([storedThumbnails] holds every stored row, with its photo or null), with no photo yet and not local; first [cap] of
     * them in ranking order.
     */
    fun artistsNeedingPhoto(
        ids: List<String>,
        storedThumbnails: Map<String, String?>,
        localIds: Set<String>,
        cap: Int = PHOTO_FETCH_CAP,
    ): List<String> = ids.asSequence()
        .distinct()
        .filter { id -> id.startsWith("UC") && id !in localIds && storedThumbnails.containsKey(id) && storedThumbnails[id].isNullOrBlank() }
        .take(cap)
        .toList()
}
