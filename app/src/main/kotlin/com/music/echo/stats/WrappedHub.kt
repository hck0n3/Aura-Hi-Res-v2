package iad1tya.echo.music.stats

import iad1tya.echo.music.stats.WrappedBuilder.Card

/**
 * «Tu año en Aura» as a hub page plus stories (owner 2026-12-03: «algo así como lo que ofrece Spotify»). The pure part:
 * which story a hub tile opens, which song sounds under each story, which album can be opened, which artists still need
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
     * The song previewed under each story (null = nothing to preview). Only songs [canPreview] accepts (the preview player
     * streams online songs only). The opening, «Tus canciones» and the summary play the #1; the artists card plays the best
     * song of the #1 artist and the discoveries card one of the discovered artist; every other card the next song of the
     * top list not used yet, so the stories walk down the user's own ranking (the #1 again once the list runs out).
     */
    fun previewSongs(cards: List<Card>, topSongs: List<ListeningStats.Entry>, canPreview: (String) -> Boolean): List<String?> {
        val candidates = topSongs.filter { canPreview(it.id) }
        if (candidates.isEmpty()) return cards.map { null }
        val first = candidates.first().id

        fun byArtist(name: String?): String? {
            val key = name?.let { StatsDedupe.artistKey("", it) }?.takeUnless { it.startsWith("id:") } ?: return null
            return candidates.firstOrNull { song -> song.subtitle?.let { StatsDedupe.artistKey("", it) } == key }?.id
        }

        val out = arrayOfNulls<String>(cards.size)
        val used = mutableSetOf(first)
        cards.forEachIndexed { i, card ->
            out[i] = when (card) {
                Card.Intro, is Card.TopSongs, is Card.Final -> first
                is Card.TopArtists -> byArtist(card.entries.firstOrNull()?.name)
                is Card.NewArtists -> byArtist(card.first.name)
                else -> null
            }?.also { used += it }
        }
        val rest = candidates.map { it.id }.iterator()
        fun next(): String {
            while (rest.hasNext()) {
                val id = rest.next()
                if (used.add(id)) return id
            }
            return first
        }
        for (i in cards.indices) if (out[i] == null) out[i] = next()
        return out.toList()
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
