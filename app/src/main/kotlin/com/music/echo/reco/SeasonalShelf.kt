package iad1tya.echo.music.reco

import java.time.LocalDate

/**
 * Owner 2026-12-08: «Un apartado en el inicio según las épocas del año… desde que toque la playlist se empieza a reproducir», and
 * «la selección por épocas del año debe comportarse según el algoritmo del usuario: si el usuario solo escucha música cristiana, de
 * eso le recomiendas; y si es secular, en base a eso». Approved rule: over the last [LISTENING_DAYS] days of listening, at least
 * 90 % Christian (owner 2026-12-18; it was more than half) → Christian lists; less than a fifth → secular lists; in between → both kinds.
 *
 * The pure half of Inicio's seasonal shelf: which season a date belongs to, what the listening says, what to search for and how
 * two result lists are mixed. No clock, no I/O.
 */
object SeasonalShelf {

    enum class Season { NEW_YEAR, WINTER, VALENTINE, HOLY_WEEK, SPRING, MOTHERS_DAY, SUMMER, AUTUMN, CHRISTMAS }

    enum class Taste { CHRISTIAN, SECULAR, BOTH }

    /** The listening window the taste is measured over. */
    const val LISTENING_DAYS = 30L

    /** Fewer distinct songs of KNOWN faith than this in the window → both (the queue's rule, review D2 of row 999: 3). */
    const val FAITH_MIN_KNOWN_SONGS = 3

    /** Playlists the shelf keeps at most. */
    const val SHOWN = 10

    /** Easter Sunday of [year] (Gregorian calendar), by the anonymous Gregorian computus (Meeus/Jones/Butcher). */
    fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val n = h + l - 7 * m + 114
        return LocalDate.of(year, n / 31, n % 31 + 1)
    }

    /**
     * Content countries (ISO 3166-1 alpha-2) that lie south of the equator (Brazil almost wholly), where the seasons of the year are
     * the opposite of the northern ones. Countries the equator crosses or tropical ones in doubt are left out: they keep the
     * northern calendar, as before.
     */
    private val SOUTHERN_COUNTRIES = setOf(
        "AR", "CL", "UY", "PY", "BO", "PE", "BR", "AU", "NZ", "ZA", "NA", "BW", "ZW", "MZ", "LS", "SZ", "MG",
    )

    /** Whether [country] (a two-letter code, any case) has the southern seasons; null or unknown = northern. */
    fun isSouthern(country: String?): Boolean = country?.trim()?.uppercase(java.util.Locale.ROOT) in SOUTHERN_COUNTRIES

    /**
     * The season [date] is in. Holy Week runs from the Friday nine days before Easter Sunday to Easter Monday and wins over the
     * calendar windows; every other day of the year falls in exactly one window (month × 100 + day, both ends included).
     * With [southern] the four seasons of the year are the opposite ones (winter ↔ summer, spring ↔ autumn); the dated
     * celebrations (New Year, Valentine, Holy Week, Mother's Day, Christmas) stay where they are.
     */
    fun seasonOf(date: LocalDate, southern: Boolean = false): Season {
        val season = northernSeasonOf(date)
        if (!southern) return season
        return when (season) {
            Season.WINTER -> Season.SUMMER
            Season.SUMMER -> Season.WINTER
            Season.SPRING -> Season.AUTUMN
            Season.AUTUMN -> Season.SPRING
            else -> season
        }
    }

    private fun northernSeasonOf(date: LocalDate): Season {
        val easter = easterSunday(date.year)
        if (!date.isBefore(easter.minusDays(9)) && !date.isAfter(easter.plusDays(1))) return Season.HOLY_WEEK
        val md = date.monthValue * 100 + date.dayOfMonth
        return when {
            md >= 1226 || md <= 106 -> Season.NEW_YEAR
            md >= 1201 -> Season.CHRISTMAS
            md <= 131 -> Season.WINTER
            md <= 214 -> Season.VALENTINE
            md <= 319 -> Season.WINTER
            md <= 430 -> Season.SPRING
            md <= 531 -> Season.MOTHERS_DAY
            md <= 620 -> Season.SPRING
            md <= 922 -> Season.SUMMER
            else -> Season.AUTUMN
        }
    }

    /** One listen of the window: the song and the time it played. */
    class Play(val songId: String, val playTimeMs: Long)

    /**
     * The Christian part and the whole of the listening whose faith is known, in ms of play time (negatives as 0). When no listen
     * carries time (a listen another device heard arrives with 0, row 558) every listen counts as one instead. [isChristian] answers
     * null for a song nothing is known of: it is left out of both (row 999: unknown faith is not secular).
     */
    fun christianShare(plays: List<Play>, isChristian: (String) -> Boolean?): Pair<Long, Long> {
        val timed = plays.any { it.playTimeMs > 0 }
        var christian = 0L
        var total = 0L
        for (play in plays) {
            val weight = if (timed) play.playTimeMs.coerceAtLeast(0L) else 1L
            if (weight <= 0) continue
            val faith = isChristian(play.songId) ?: continue
            total += weight
            if (faith) christian += weight
        }
        return christian to total
    }

    /**
     * The owner's rule: at least [SuggestionFit.TASTE_FAITH_SHARE] (90 %) Christian → [Taste.CHRISTIAN] (owner 2026-12-18: «90 % en
     * los dos», the same bar as «Para ti»; it was more than half), less than a fifth → [Taste.SECULAR], else (or no listening) both.
     */
    fun tasteOf(christian: Long, total: Long): Taste = when {
        total <= 0L -> Taste.BOTH
        christian >= SuggestionFit.TASTE_FAITH_SHARE * total -> Taste.CHRISTIAN
        christian * 5 < total -> Taste.SECULAR
        else -> Taste.BOTH
    }

    /** The searches for [season] and [taste]: the Christian one first when both are asked. */
    fun queries(season: Season, taste: Taste, spanish: Boolean): List<String> = when (taste) {
        Taste.CHRISTIAN -> listOf(query(season, christian = true, spanish = spanish))
        Taste.SECULAR -> listOf(query(season, christian = false, spanish = spanish))
        Taste.BOTH -> listOf(query(season, christian = true, spanish = spanish), query(season, christian = false, spanish = spanish))
    }

    /** The playlist search for [season], in Spanish or (any other language) in English. */
    fun query(season: Season, christian: Boolean, spanish: Boolean): String = if (spanish) {
        when (season) {
            Season.NEW_YEAR -> if (christian) "alabanzas de año nuevo" else "música para año nuevo"
            Season.WINTER -> if (christian) "música cristiana de invierno" else "música de invierno"
            Season.VALENTINE -> if (christian) "canciones cristianas de amor" else "canciones de amor san valentín"
            Season.HOLY_WEEK -> if (christian) "alabanzas de semana santa" else "música para semana santa"
            Season.SPRING -> if (christian) "música cristiana de primavera" else "música de primavera"
            Season.MOTHERS_DAY -> if (christian) "canciones cristianas para las madres" else "canciones para el día de las madres"
            Season.SUMMER -> if (christian) "música cristiana de verano" else "música de verano"
            Season.AUTUMN -> if (christian) "música cristiana de otoño" else "música de otoño"
            Season.CHRISTMAS -> if (christian) "música cristiana de navidad" else "música navideña"
        }
    } else {
        when (season) {
            Season.NEW_YEAR -> if (christian) "christian new year worship" else "new year party songs"
            Season.WINTER -> if (christian) "christian winter songs" else "winter songs"
            Season.VALENTINE -> if (christian) "christian love songs" else "valentine's day love songs"
            Season.HOLY_WEEK -> if (christian) "easter worship songs" else "easter songs"
            Season.SPRING -> if (christian) "christian spring songs" else "spring songs"
            Season.MOTHERS_DAY -> if (christian) "christian mother's day songs" else "mother's day songs"
            Season.SUMMER -> if (christian) "christian summer songs" else "summer hits"
            Season.AUTUMN -> if (christian) "christian autumn songs" else "autumn songs"
            Season.CHRISTMAS -> if (christian) "christian christmas songs" else "christmas songs"
        }
    }

    /** The result lists taken in turns (one of each, then the next of each), each [key] once, at most [limit]. */
    fun <T> interleave(lists: List<List<T>>, key: (T) -> String, limit: Int = SHOWN): List<T> {
        val seen = HashSet<String>()
        val out = ArrayList<T>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) {
            for (list in lists) {
                if (out.size >= limit) return out
                val item = list.getOrNull(i) ?: continue
                if (seen.add(key(item))) out += item
            }
        }
        return out
    }
}
