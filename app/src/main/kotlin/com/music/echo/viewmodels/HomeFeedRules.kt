package iad1tya.echo.music.viewmodels

/**
 * The rules of the Aura Inicio feed (owner 2026-12-02: «no quiero contenido repetitivo» and «todo lo que puedas tomar
 * directamente de YouTube Music para el inicio… úsalo»). Pure on purpose — no Android, no innertube types — so the unit job
 * pins every rule without an emulator.
 *
 * Three rules live here:
 * 1. [planYtmHome]: which shelf of the personalised home feed plays which role, decided by CONTENT, never by the title
 *    (titles are localised).
 * 2. [AuraHomeShown]: one «already shown» set for the whole Inicio, filled top to bottom. A shelf that dedupes to fewer than
 *    [AURA_HOME_MIN_SHELF] items is hidden, never refilled with what the screen already showed.
 * 3. [auraHomeFeedIsStale]: the feed shelves are reloaded when Inicio comes back after [AURA_HOME_FEED_STALE_MS].
 */

/** What one card of a feed shelf is. */
internal enum class YtmItemKind { SONG, ALBUM, PLAYLIST, ARTIST, OTHER }

/** The role of one shelf of the personalised home feed. */
internal enum class YtmShelfRole {
    /** Every item is a song, and there are at least [YTM_SONGS_GRID_MIN]: the «Para ti» hero. */
    SONGS_GRID,

    /** Mixed albums / artists / playlists (songs allowed) near the top: «Seguir escuchando». */
    LISTEN_AGAIN,

    /** Mostly mix playlists ([YTM_MIX_ID_PREFIXES]): «Tus mixes». */
    MIXES,

    /** Mostly albums: release shelves, not used (Inicio has its own «Novedades de tus artistas»). */
    NEW_RELEASES,

    /** Anything else: candidates for «Descubre». */
    OTHER,
}

/** The kinds of a shelf's items, in order, and their ids (same order and size). */
internal class YtmShelfShape(val kinds: List<YtmItemKind>, val ids: List<String>) {
    init {
        require(kinds.size == ids.size) { "kinds and ids must have the same size" }
    }
}

/** Indexes (into the shelf list given to [planYtmHome]) of the shelves each Inicio section takes. Null = none. */
internal class YtmHomePlan(
    val forYou: Int?,
    val listenAgain: Int?,
    val mixes: Int?,
    val discover: List<Int>,
) {
    val used: Set<Int> get() = (listOfNotNull(forYou, listenAgain, mixes) + discover).toSet()
}

/** Personal mixes only: RDCLAK lists are editorial playlists (the same for everybody), so they are not «Tus mixes». */
internal val YTM_MIX_ID_PREFIXES = listOf("RDTMAK", "RDAMPL")
internal const val YTM_SONGS_GRID_MIN = 6

/** «Among the first shelves»: a listen-again shelf is only recognised at index 0..this. */
internal const val YTM_LISTEN_AGAIN_MAX_INDEX = 3
internal const val YTM_DISCOVER_MAX = 2

private val COLLECTION_KINDS = setOf(YtmItemKind.ALBUM, YtmItemKind.ARTIST, YtmItemKind.PLAYLIST)

internal fun ytmShelfRole(shape: YtmShelfShape, index: Int): YtmShelfRole {
    val kinds = shape.kinds
    val n = kinds.size
    if (n == 0) return YtmShelfRole.OTHER
    if (n >= YTM_SONGS_GRID_MIN && kinds.all { it == YtmItemKind.SONG }) return YtmShelfRole.SONGS_GRID
    val mixes = kinds.indices.count { i ->
        kinds[i] == YtmItemKind.PLAYLIST && YTM_MIX_ID_PREFIXES.any { shape.ids[i].startsWith(it) }
    }
    if (mixes * 2 > n) return YtmShelfRole.MIXES
    val distinct = kinds.toSet()
    if (index <= YTM_LISTEN_AGAIN_MAX_INDEX && distinct.size >= 2 && YtmItemKind.OTHER !in distinct &&
        distinct.any { it in COLLECTION_KINDS }
    ) {
        return YtmShelfRole.LISTEN_AGAIN
    }
    if (kinds.count { it == YtmItemKind.ALBUM } * 2 > n) return YtmShelfRole.NEW_RELEASES
    return YtmShelfRole.OTHER
}

/**
 * The first shelf of each role feeds its section; «Descubre» takes up to [maxDiscover] of the remaining shelves in feed order,
 * skipping release shelves and empty ones.
 */
internal fun planYtmHome(shapes: List<YtmShelfShape>, maxDiscover: Int = YTM_DISCOVER_MAX): YtmHomePlan {
    val roles = shapes.mapIndexed { i, s -> ytmShelfRole(s, i) }
    val forYou = roles.indexOf(YtmShelfRole.SONGS_GRID).takeIf { it >= 0 }
    val listenAgain = roles.indexOf(YtmShelfRole.LISTEN_AGAIN).takeIf { it >= 0 }
    val mixes = roles.indexOf(YtmShelfRole.MIXES).takeIf { it >= 0 }
    val taken = setOfNotNull(forYou, listenAgain, mixes)
    val discover = shapes.indices
        .filter { it !in taken && roles[it] != YtmShelfRole.NEW_RELEASES && shapes[it].kinds.isNotEmpty() }
        .take(maxDiscover)
    return YtmHomePlan(forYou = forYou, listenAgain = listenAgain, mixes = mixes, discover = discover)
}

/** A shelf left with fewer items than this after the dedupe is hidden. */
internal const val AURA_HOME_MIN_SHELF = 3

/**
 * The one «already shown» set of Inicio. Claim the shelves in the order they are drawn, top to bottom: each id is shown at
 * most once. A shelf that keeps fewer than [min] items is NOT shown (returns null) and claims nothing, so a later shelf may
 * still show those items.
 */
internal class AuraHomeShown {
    private val ids = HashSet<String>()

    /**
     * Row 1678: what Inicio showed often and the user never touched ([iad1tya.echo.music.reco.HomeImpressions]). [claim] picks the
     * same items as without it and only puts these last in their shelf.
     */
    var sunk: Set<String> = emptySet()

    operator fun contains(id: String): Boolean = id in ids

    /** Marks ids as shown without any size rule (what the user pinned himself). */
    fun markAll(shown: Iterable<String>) {
        ids.addAll(shown)
    }

    fun <T> claim(
        items: List<T>?,
        limit: Int = Int.MAX_VALUE,
        min: Int = AURA_HOME_MIN_SHELF,
        idOf: (T) -> String,
    ): List<T>? {
        if (items.isNullOrEmpty()) return null
        val mine = LinkedHashSet<String>()
        val out = ArrayList<T>()
        for (item in items) {
            if (out.size >= limit) break
            val id = idOf(item)
            if (id in ids || !mine.add(id)) continue
            out += item
        }
        if (out.size < min) return null
        ids.addAll(mine)
        return iad1tya.echo.music.reco.HomeImpressions.sinkLast(out, sunk, idOf)
    }
}

/** Inicio reloads its feed shelves (the personalised feed and the mixes) when it comes back after this long. */
internal const val AURA_HOME_FEED_STALE_MS = 4L * 60 * 60 * 1000

/** [loadedAtMs] 0 = nothing loaded yet (the first load is already on its way). */
internal fun auraHomeFeedIsStale(loadedAtMs: Long, nowMs: Long): Boolean =
    loadedAtMs > 0L && nowMs - loadedAtMs > AURA_HOME_FEED_STALE_MS
