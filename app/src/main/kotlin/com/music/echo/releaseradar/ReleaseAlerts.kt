package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.utils.NotificationTapIntents
import java.time.LocalDate

/**
 * Row 1686 (owner 2026-12-18, «Aviso de lanzamientos»): which of the radar's releases one notification announces, and how it is
 * worded. Pure: [ReleaseAlertWorker] reads the radar table, the favourites and the store, and posts.
 *
 * A release is announced once ([readAnnounced] keeps its id), only if it came out in the last [FRESH_DAYS] days with an exact date
 * (the year-only YouTube rows cannot tell new from old), and at most one notification a day ([mayPostToday]), never at night
 * ([isQuietHour]): what is held back goes in the next one.
 */
object ReleaseAlerts {
    /** The store of announced releases (owner only: the worker never runs for the guest). */
    const val PREFS = "release_alerts"
    const val KEY_ANNOUNCED = "announced"
    const val KEY_LAST_POSTED_DAY = "last_posted_day"

    /** Not a measured value: a release found up to two weeks late (a worker the phone held back) is still news. */
    const val FRESH_DAYS = 14L

    /** The radar keeps a release 60 days (`ReleaseRadarRetention.MAX_AGE_DAYS`): an id older than this can never come back. */
    const val KEEP_DAYS = 90L
    const val MAX_KEPT = 500

    /** No notification before 9:00 or from 22:00 (local): not measured, the usual quiet hours. */
    const val FIRST_HOUR = 9
    const val LAST_HOUR = 22

    /** The favourites read to order the names (most played in [FAVORITES_DAYS] days); also the most names ranked. */
    const val MAX_FAVORITES = 30
    const val FAVORITES_DAYS = 90L

    data class Candidate(
        val id: String,
        val artistId: String,
        val artistName: String,
        val title: String,
        val releaseDate: LocalDate,
        val yearOnly: Boolean,
        val seen: Boolean,
        val albumId: String = "",
        val cover: String? = null,
    )

    /** Stored «epochDay:id» entries → id to the day it was announced; older than [KEEP_DAYS] or malformed ones are dropped. */
    fun readAnnounced(stored: Set<String>, today: LocalDate): Map<String, Long> {
        val oldest = today.toEpochDay() - KEEP_DAYS
        val out = HashMap<String, Long>()
        for (entry in stored) {
            val day = entry.substringBefore(':', "").toLongOrNull() ?: continue
            val id = entry.substringAfter(':', "")
            if (id.isEmpty() || day < oldest) continue
            out[id] = maxOf(day, out[id] ?: Long.MIN_VALUE)
        }
        return out
    }

    /** [announced] plus [ids] on [today], as stored entries; at most [MAX_KEPT], the most recent kept. */
    fun writeAnnounced(announced: Map<String, Long>, ids: Collection<String>, today: LocalDate): Set<String> {
        val all = HashMap(announced)
        ids.forEach { all[it] = today.toEpochDay() }
        return all.entries.sortedByDescending { it.value }.take(MAX_KEPT).mapTo(LinkedHashSet()) { "${it.value}:${it.key}" }
    }

    /** The releases to announce: not yet announced, not seen in Novedades, with an exact date in the last [FRESH_DAYS] days. */
    fun pick(rows: List<Candidate>, announced: Set<String>, today: LocalDate): List<Candidate> = rows.filter {
        it.id !in announced && !it.seen && !it.yearOnly &&
            !it.releaseDate.isAfter(today) && !it.releaseDate.isBefore(today.minusDays(FRESH_DAYS))
    }

    /**
     * Owner 2026-12-21 («avisar cuando sale algo que guardaste»): the albums «Guardar al estrenarse» saved and not announced yet, stored
     * as «epochDay\talbumId\ttitle\tartist». Kept [SAVED_KEEP_DAYS] days (a phone that could not notify meanwhile does not get an old
     * notice), only the album id is ever logged (rule 4).
     */
    const val KEY_SAVED_PENDING = "saved_pending"
    const val SAVED_KEEP_DAYS = 7L

    data class Saved(val day: Long, val albumId: String, val title: String, val artist: String)

    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').trim()

    fun encodeSaved(saved: Saved): String = listOf(saved.day.toString(), saved.albumId, clean(saved.title), clean(saved.artist)).joinToString("\t")

    /** The pending entries still fresh on [today], one per album, oldest first; malformed ones are dropped. */
    fun readSaved(stored: Set<String>, today: LocalDate): List<Saved> = stored.mapNotNull { entry ->
        val parts = entry.split('\t')
        if (parts.size != 4) return@mapNotNull null
        val day = parts[0].toLongOrNull() ?: return@mapNotNull null
        if (parts[1].isBlank() || day < today.toEpochDay() - SAVED_KEEP_DAYS) return@mapNotNull null
        Saved(day, parts[1], parts[2], parts[3])
    }.distinctBy { it.albumId }.sortedBy { it.day }

    fun mayPostToday(lastPostedDay: Long, today: LocalDate): Boolean = lastPostedDay != today.toEpochDay()

    fun isQuietHour(hour: Int): Boolean = hour < FIRST_HOUR || hour >= LAST_HOUR

    /**
     * The artists of [picked], each once: the most played first ([favoriteRank]: artist id or lower-case name → rank, 0 = most
     * played), then the newest release.
     */
    fun artistNames(picked: List<Candidate>, favoriteRank: Map<String, Int>): List<String> {
        fun rank(c: Candidate): Int = minOf(
            c.artistId.takeIf { it.isNotBlank() }?.let { favoriteRank[it] } ?: Int.MAX_VALUE,
            favoriteRank[c.artistName.trim().lowercase()] ?: Int.MAX_VALUE,
        )
        return picked
            .filter { it.artistName.isNotBlank() }
            .sortedWith(compareBy<Candidate> { rank(it) }.thenByDescending { it.releaseDate })
            .map { it.artistName.trim() }
            .distinctBy { it.lowercase() }
    }

    /** «Nuevo de A», «Nuevo de A y B» or «Nuevo de A y N más»: the first name, the second, and how many more. */
    data class Title(val first: String, val second: String?, val more: Int)

    fun title(names: List<String>): Title? = when (names.size) {
        0 -> null
        1 -> Title(names[0], null, 0)
        2 -> Title(names[0], names[1], 0)
        else -> Title(names[0], null, names.size - 1)
    }

    /**
     * Row 2032 (owner 2026-12-22: «que sea capaz de mandarlo a donde tiene que mandarlo»): what the notice's tap opens. One
     * release: that release. Several of one artist: the artist. Several artists: the radar, which lists them all.
     */
    fun tapRoute(picked: List<Candidate>): String {
        val oneArtist = picked.map { it.artistName.trim().lowercase() }.distinct().size == 1
        val albums = picked.sortedByDescending { it.releaseDate }.map { it.albumId }.filter { it.isNotBlank() }.distinct()
        val artist = picked.map { it.artistId }.firstOrNull { it.isNotBlank() }
        val wanted = when {
            albums.size == 1 && picked.all { it.albumId.isNotBlank() } -> NotificationTapIntents.albumRoute(albums.first())
            !oneArtist -> null
            artist != null -> NotificationTapIntents.artistRoute(artist)
            else -> albums.firstOrNull()?.let(NotificationTapIntents::albumRoute)
        }
        return wanted?.takeIf(NotificationTapIntents::isAllowed) ?: NotificationTapIntents.ROUTE_RELEASE_RADAR
    }

    /** The cover shown with the notice: the newest release of the artist it names first, else any. */
    fun cover(picked: List<Candidate>, firstName: String): String? {
        val newest = picked.filter { !it.cover.isNullOrBlank() }.sortedByDescending { it.releaseDate }
        return (newest.firstOrNull { it.artistName.trim().equals(firstName, ignoreCase = true) } ?: newest.firstOrNull())?.cover
    }

    /** The release titles under the title, newest first, at most [max]. */
    fun body(picked: List<Candidate>, max: Int = 3): String =
        picked.sortedByDescending { it.releaseDate }.map { it.title.trim() }.filter { it.isNotEmpty() }.distinct().take(max)
            .joinToString(" · ")
}
