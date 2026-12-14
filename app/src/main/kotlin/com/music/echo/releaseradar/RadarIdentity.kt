package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Row 1266 (owner 2026-12-14: the releases of Apple Music, Spotify and YouTube Music «sin cosas que nada que ver con el artista»): the
 * radar finds a subscribed artist on Spotify and on Apple Music / iTunes by his NAME, so a namesake's releases reached «Estrenos» and
 * «Próximamente». A store's artist counts as the subscribed one only with the artist page's own proof ([proves]: at least two titles in
 * common with his YouTube Music channel, [ArtistExtraSources.provenSameArtist]). The verdict is kept per store artist and channel
 * ([read] / [write], `app_prefs`): proven, for good; not proven, asked again after [RECHECK_DAYS]; a read that failed is not kept.
 */
object RadarIdentity {

    /** The store of a verdict: Spotify's artist id. */
    const val SPOTIFY = "spotify"

    /** iTunes' artist id: the iTunes path and the Apple Music step use the same one, so they share the verdict. */
    const val APPLE = "apple"

    /** A store artist not proven is asked again after this many days: a newcomer's channel and catalogue grow. */
    const val RECHECK_DAYS = 7L

    data class Verdict(val proven: Boolean, val epochDay: Long)

    fun key(store: String, storeArtistId: String, channelId: String): String = "$store\t$storeArtistId\t$channelId"

    /** Only a YouTube Music channel lists the artist's own titles; another subscribed artist (local files) cannot be proven. */
    fun checkable(channelId: String): Boolean = channelId.startsWith("UC")

    /** Whether the store's titles prove the channel's artist — the artist page's rule, as it is ([ArtistExtraSources.provenSameArtist]). */
    fun proves(storeTitles: Collection<String>, channelTitles: Collection<String>, artistName: String): Boolean =
        ArtistExtraSources.provenSameArtist(storeTitles, channelTitles, artistName)

    /** The kept verdict that still holds on [today]: proven, always; not proven, for [RECHECK_DAYS]; null when none holds (ask). */
    fun known(verdict: Verdict?, today: LocalDate): Boolean? = when {
        verdict == null -> null
        verdict.proven -> true
        today.toEpochDay() - verdict.epochDay in 0 until RECHECK_DAYS -> false
        else -> null
    }

    /** Stored as "store\tstoreArtistId\tchannelId\t1|0\tepochDay"; unreadable entries are dropped. */
    fun read(stored: Set<String>): Map<String, Verdict> = stored.mapNotNull { entry ->
        val parts = entry.split('\t')
        if (parts.size != 5 || parts.take(3).any { it.isEmpty() } || parts[3] !in setOf("0", "1")) return@mapNotNull null
        val day = parts[4].toLongOrNull() ?: return@mapNotNull null
        key(parts[0], parts[1], parts[2]) to Verdict(parts[3] == "1", day)
    }.toMap()

    /**
     * Review of row 1266: the rows stored BEFORE the proof existed ([before], the first pass with it) by a store found by the name alone
     * — a namesake's releases stayed in «Estrenos» up to 60 days. A row is set aside only when its store artist is known not to be the
     * subscription: every verdict of that store for that channel ([Verdict.proven] false; at least one). Unknown, it stays; never a
     * YouTube row (no store), nor one in [kept] (an album saved in the library, a «Guardar al estrenarse» release; id or playId).
     * Second review: set aside, not lost — a «not proven» is asked again after [RECHECK_DAYS] ([park], [provenAgain]).
     */
    fun unprovenRows(
        rows: Collection<ReleaseRadarItem>,
        verdicts: Map<String, Verdict>,
        before: LocalDateTime,
        kept: Set<String>,
    ): List<ReleaseRadarItem> {
        val proven = provenByChannel(verdicts)
        return rows.filter { row ->
            val store = storeOf(row)
            store != null && row.artistId.isNotBlank() && row.fetchedAt.isBefore(before) &&
                proven[store to row.artistId] == false && row.id !in kept && row.playId !in kept
        }
    }

    /**
     * Third review of row 1266: a row set aside, with the store artists not proven for its channel when it was set aside ([storeIds]):
     * the row does not say which store artist brought it, so only one of THOSE proven later brings it back — not another artist of that
     * store proven for the channel since (iTunes' majority artist of a name can change from one pass to the next).
     */
    data class Parked(val row: ReleaseRadarItem, val storeIds: Set<String>)

    /** Third review of row 1266: [row]'s store artists with a verdict for its channel (all not proven, when [unprovenRows] took it). */
    fun storeIdsOf(row: ReleaseRadarItem, verdicts: Map<String, Verdict>): Set<String> {
        val store = storeOf(row) ?: return emptySet()
        return verdicts.keys.mapNotNullTo(HashSet()) { key ->
            key.split('\t').takeIf { it.size == 3 && it[0] == store && it[2] == row.artistId }?.get(1)
        }
    }

    /**
     * Second review of row 1266: a set-aside row goes back to «Estrenos» once its store artist is proven for its channel. Third review:
     * only one of [Parked.storeIds]; an entry without them stays aside until it expires.
     */
    fun provenAgain(parked: Parked, verdicts: Map<String, Verdict>): Boolean {
        val store = storeOf(parked.row) ?: return false
        return parked.storeIds.any { verdicts[key(store, it, parked.row.artistId)]?.proven == true }
    }

    private fun storeOf(row: ReleaseRadarItem): String? = when (row.source) {
        "spotify" -> SPOTIFY
        "itunes", AppleReleases.SOURCE_APPLE -> APPLE
        else -> null
    }

    /** (store, channel) → whether any verdict of that store for that channel is proven. */
    private fun provenByChannel(verdicts: Map<String, Verdict>): Map<Pair<String, String>, Boolean> {
        val proven = HashMap<Pair<String, String>, Boolean>()
        verdicts.forEach { (key, verdict) ->
            val parts = key.split('\t')
            if (parts.size == 3) proven.merge(parts[0] to parts[2], verdict.proven, Boolean::or)
        }
        return proven
    }

    /**
     * Second review of row 1266: the set-aside rows as stored (`app_prefs`, one entry each, every column of the row; tabs, newlines and
     * backslashes escaped), so a row can be put back as it was (its «seen» and first `fetchedAt` included). Third review: and its
     * [Parked.storeIds], comma-separated, last.
     */
    fun park(parked: Collection<Parked>): Set<String> = parked.mapTo(HashSet()) { (r, ids) ->
        listOf(
            r.id, r.artistId, r.title, r.artist, r.type, r.releaseDate.toString(), r.artworkUri.orEmpty(), r.source, r.playId,
            r.fetchedAt.toString(), if (r.seen) "1" else "0", ids.sorted().joinToString(","),
        ).joinToString("\t") { it.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n") }
    }

    /** [park]'s entries back; an unreadable entry is dropped, one without its store artists (11 columns) has none. */
    fun unpark(stored: Set<String>): List<Parked> = stored.mapNotNull { entry ->
        val f = splitEscaped(entry)
        if ((f.size != 11 && f.size != 12) || f[0].isEmpty()) return@mapNotNull null
        runCatching {
            Parked(
                ReleaseRadarItem(
                    id = f[0], artistId = f[1], title = f[2], artist = f[3], type = f[4], releaseDate = LocalDateTime.parse(f[5]),
                    artworkUri = f[6].ifEmpty { null }, source = f[7], playId = f[8], fetchedAt = LocalDateTime.parse(f[9]), seen = f[10] == "1",
                ),
                f.getOrNull(11).orEmpty().split(',').filterTo(HashSet()) { it.isNotEmpty() },
            )
        }.getOrNull()
    }

    private fun splitEscaped(entry: String): List<String> {
        val fields = ArrayList<String>()
        val current = StringBuilder()
        var i = 0
        while (i < entry.length) {
            val c = entry[i]
            when {
                c == '\\' && i + 1 < entry.length -> {
                    current.append(when (val n = entry[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> n })
                    i++
                }
                c == '\t' -> {
                    fields += current.toString()
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        fields += current.toString()
        return fields
    }

    /** [verdicts] as stored, only those of a channel still subscribed ([channels]). */
    fun write(verdicts: Map<String, Verdict>, channels: Set<String>): Set<String> =
        verdicts.filterKeys { it.substringAfterLast('\t') in channels }
            .map { (key, v) -> "$key\t${if (v.proven) "1" else "0"}\t${v.epochDay}" }
            .toSet()
}
