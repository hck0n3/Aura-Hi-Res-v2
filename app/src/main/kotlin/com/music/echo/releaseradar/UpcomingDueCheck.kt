package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import java.time.LocalDate

/**
 * Owner 2026-12-14 («en Próximamente me aparece que no ha estrenado, y cuando me voy al artista ya estrenó, y allí me sigue saliendo sin
 * estrenar»). An Apple card whose day came says «No disponible aún» until a radar pass finds its album with the strict YouTube Music
 * search — and a pass runs on entry only every 6 h, covers 80 artists, and its search keeps Apple's «(feat. X)» in the title. Meanwhile
 * the artist's own YouTube Music page («Ir al artista») already lists it. Here, on opening Novedades, each such card is looked for on
 * that same page, matched as the artist page matches Apple's releases ([ArtistExtraSources.albumKey]); found, it becomes a normal radar
 * row (it is out and playable: the page only lists a release with its play button) and leaves «Próximamente». Pure rules (JVM-tested);
 * the requests are [ReleaseRadarWorker.checkDueUpcoming].
 */
object UpcomingDueCheck {

    /** A card already looked for is not looked for again for this long on a later entry (a pull, or «Ir al artista», asks again). */
    const val RECHECK_MS = 30 * 60 * 1000L

    /** Artist pages read per check at most (one request each), newest cards first. */
    const val MAX_ARTISTS = 10

    /**
     * The Apple cards to look for: their day came in the user's own time zone ([today]), still inside the days the radar keeps
     * searching ([AppleReleases.unavailableKeptSince]), with a subscribed YouTube Music artist, and not looked for within [RECHECK_MS]
     * ([checkedAt], card id → ms; a clock set back does not hold a card longer) unless [force]. Newest first.
     */
    fun due(
        rows: List<UpcomingReleaseEntity>,
        today: LocalDate,
        checkedAt: Map<String, Long>,
        nowMs: Long,
        force: Boolean,
    ): List<UpcomingReleaseEntity> {
        val oldest = AppleReleases.unavailableKeptSince(today)
        return rows.filter { row ->
            val day = AppleReleases.dayOf(row)
            AppleReleases.isAppleUpcoming(row) && row.artistId.startsWith("UC") &&
                !day.isAfter(today) && !day.isBefore(oldest) &&
                (force || checkedAt[row.id]?.let { nowMs - it in 0L until RECHECK_MS } != true)
        }.sortedByDescending { it.releaseEpochMs }
    }

    /**
     * The albums of a radar row older than the card's day (a day early for the stores' time zones, as [AppleReleases.visibleUpcoming]):
     * a single out weeks before its album, under the album's name, is not the album.
     */
    fun earlierPlayIds(card: UpcomingReleaseEntity, radar: List<ReleaseRadarItem>): Set<String> {
        val from = AppleReleases.dayOf(card).minusDays(1)
        return radar.filter { it.playId.isNotBlank() && it.releaseDate.toLocalDate().isBefore(from) }.mapTo(HashSet()) { it.playId }
    }

    /**
     * [yt], from the artist's own page, is the card's release: the same title once Apple's «- Single», «(feat. X)» and edition words
     * are folded away ([ArtistExtraSources.albumKey]), live only with live, the same version («Versión Salsa», «Remix»: what the
     * brackets say besides a credit), the card's year when the page gives one, and not an album the radar already had before the card's
     * day ([earlier]).
     */
    fun sameRelease(cardTitle: String, cardDay: LocalDate, yt: AlbumItem, earlier: Set<String>): Boolean {
        val key = ArtistExtraSources.albumKey(cardTitle)
        if (key.isEmpty() || key != ArtistExtraSources.albumKey(yt.title)) return false
        if (yt.id in earlier) return false
        if (ArtistExtraSources.isLive(cardTitle) != ArtistExtraSources.isLive(yt.title)) return false
        if (yt.year != null && yt.year != cardDay.year) return false
        return ArtistExtraSources.versionMarkers(cardTitle) - "feat" == ArtistExtraSources.versionMarkers(yt.title) - "feat"
    }

    /** The card's release on the artist page's own shelves (never «Aparece en»), or null. */
    fun findOnArtistPage(card: UpcomingReleaseEntity, sections: List<ArtistSection>, earlier: Set<String>): AlbumItem? {
        val day = AppleReleases.dayOf(card)
        return sections.filterNot { isArtistGuestSectionTitle(it.title) }
            .flatMap { it.items }
            .filterIsInstance<AlbumItem>()
            .firstOrNull { sameRelease(card.title, day, it, earlier) }
    }
}
