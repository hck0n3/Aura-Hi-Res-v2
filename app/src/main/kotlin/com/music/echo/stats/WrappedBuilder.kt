package iad1tya.echo.music.stats

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * Registry row 910 — «Tu año en Aura» / «Tu mes»: the sequence of full-screen cards, built on the phone from a
 * [ListeningStats.Summary]. Pure (tested on the JVM): no AI, no network; the only thing that can leave the phone is the
 * summary image the user chooses to share.
 */
object WrappedBuilder {
    /**
     * Below either of these the period «has too little data» and the screen says so instead of showing empty cards.
     * Chosen here (not measured): ten listens and half an hour are the least that makes a top 5 and a «top day» mean
     * something. [NO VERIFICADO con el dueño] — tune here if he prefers another floor.
     */
    const val MIN_PLAYS = 10
    const val MIN_MINUTES = 30L

    /** How many days into January the Home card still offers the year that just ended (and «Tu mes» the past month). */
    const val EARLY_DAYS = 7

    /**
     * Owner 2026-12-03 («que lo muestre así como Spotify, y todo el tiempo que Spotify lo muestra y tarda en quitarlo»): Spotify kept
     * its 2025 recap in the app until January 16, 2026. The Home card (and its banner on TV) offers the year until that day.
     */
    const val HOME_CARD_JANUARY_LAST_DAY = 16

    /** Rows of each «top» story card. The summary may carry longer lists (the hub's playable top songs, [WrappedHub]). */
    const val CARD_TOP = 5

    enum class Kind { YEAR, MONTH }

    /** The «personalidad» line, from the user's own numbers. Rules in [personality]. */
    enum class Personality { NIGHT_OWL, EARLY_BIRD, LOYAL_FAN, EXPLORER, MARATHON, ALL_ROUNDER }

    sealed interface Card {
        data object Intro : Card

        /** Owner 2026-12-06 (W1): how the period began — its first song and when that listen ended. */
        data class FirstSong(val song: ListeningStats.Entry, val at: LocalDateTime) : Card

        /**
         * [previousMinutes]: the period before's minutes (only up to the same point while this one runs, [previousRange]) at
         * this period's pace ([atSamePace]), only when that stretch had enough music ([hasEnough]); [since]: the day the phone's history begins, when it begins inside
         * this period after its first day.
         */
        data class Minutes(
            val minutes: Long,
            val plays: Int,
            val listeningDays: Int,
            val songs: Int,
            val artists: Int,
            val previousMinutes: Long? = null,
            val since: LocalDate? = null,
        ) : Card

        /** The day of the week with the most listening time, and that time. */
        data class TopWeekday(val day: DayOfWeek, val playTimeMs: Long) : Card

        /** The hour of the day (0..23) with the most listening time, and that time. */
        data class TopHour(val hour: Int, val playTimeMs: Long) : Card
        data class TopArtists(val entries: List<ListeningStats.Entry>) : Card

        /** How much of the listening time went to the #1 artist: [percent] is 1..100. */
        data class ArtistShare(val artist: ListeningStats.Entry, val percent: Int) : Card
        data class TopSongs(val entries: List<ListeningStats.Entry>) : Card

        /** The song with the most listens, at least two (the one with the most time leads [TopSongs]). */
        data class MostRepeated(val song: ListeningStats.Entry) : Card
        data class TopAlbums(val entries: List<ListeningStats.Entry>) : Card
        data class TopGenres(val entries: List<ListeningStats.Entry>) : Card
        data class TopDay(val day: ListeningStats.DayTotal) : Card
        data class LongestStreak(val streak: ListeningStats.Streak) : Card
        data class NewArtists(val count: Int, val first: ListeningStats.Entry) : Card

        /** Where the music played from: listening time on the phone, from the cloud and online ([sound]). */
        data class Sound(val phoneMs: Long, val cloudMs: Long, val onlineMs: Long) : Card
        data class PersonalityLine(val personality: Personality) : Card
        data class Final(
            val minutes: Long,
            val topArtist: String?,
            val topSong: String?,
            val topGenre: String?,
            val personality: Personality,
        ) : Card
    }

    sealed interface Story {
        data class TooLittle(val plays: Int, val minutes: Long) : Story
        data class Ready(val cards: List<Card>) : Story
    }

    fun hasEnough(summary: ListeningStats.Summary): Boolean = hasEnough(summary.plays, summary.minutes)

    /** The same floor from two plain numbers: Inicio offers the card only when the screen would show the summary. */
    fun hasEnough(plays: Int, minutes: Long): Boolean = plays >= MIN_PLAYS && minutes >= MIN_MINUTES

    /** [previousMinutes]: the minutes of the period before, when it had enough music (null otherwise). */
    fun build(summary: ListeningStats.Summary, previousMinutes: Long? = null): Story {
        if (!hasEnough(summary)) return Story.TooLittle(summary.plays, summary.minutes)
        val personality = personality(summary)
        val cards = buildList {
            add(Card.Intro)
            // Owner 2026-12-06 («muy repetitivo y aburrido»): the story opens with how the period began.
            summary.firstPlay?.let { add(Card.FirstSong(it.song, it.at)) }
            add(
                Card.Minutes(
                    summary.minutes, summary.plays, summary.listeningDays, summary.songs, summary.artists,
                    previousMinutes = previousMinutes,
                    since = since(summary),
                ),
            )
            // Owner 2026-12-05 («está muy básico»): four more stories, from numbers the summary already has. Never an empty one.
            summary.playTimeByDayOfWeek.take(7).withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0L }
                ?.let { add(Card.TopWeekday(DayOfWeek.of(it.index + 1), it.value)) }
            summary.playTimeByHour.take(24).withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0L }
                ?.let { add(Card.TopHour(it.index, it.value)) }
            if (summary.topArtists.isNotEmpty()) add(Card.TopArtists(summary.topArtists.take(CARD_TOP)))
            summary.topArtists.firstOrNull()?.let { artist ->
                val percent = (artist.playTimeMs * 100 / summary.playTimeMs).toInt().coerceAtMost(100)
                if (percent >= 1) add(Card.ArtistShare(artist, percent))
            }
            if (summary.topSongs.isNotEmpty()) add(Card.TopSongs(summary.topSongs.take(CARD_TOP)))
            summary.topSongsByPlays.firstOrNull()?.takeIf { it.plays >= 2 }?.let { add(Card.MostRepeated(it)) }
            if (summary.topAlbums.isNotEmpty()) add(Card.TopAlbums(summary.topAlbums.take(CARD_TOP)))
            if (summary.topGenres.isNotEmpty()) add(Card.TopGenres(summary.topGenres.take(CARD_TOP)))
            summary.topDay?.let { add(Card.TopDay(it)) }
            summary.longestStreak?.takeIf { it.days >= 2 }?.let { add(Card.LongestStreak(it)) }
            summary.newArtists.firstOrNull()?.let { add(Card.NewArtists(summary.newArtists.size, it)) }
            sound(summary)?.let { add(it) }
            add(Card.PersonalityLine(personality))
            add(
                Card.Final(
                    minutes = summary.minutes,
                    topArtist = summary.topArtists.firstOrNull()?.name,
                    topSong = summary.topSongs.firstOrNull()?.name,
                    topGenre = summary.topGenres.firstOrNull()?.name,
                    personality = personality,
                ),
            )
        }
        return Story.Ready(cards)
    }

    /**
     * First rule that holds, in this order (shares are of the listening TIME of the period):
     *  - NIGHT_OWL: at least 35 % between 22:00 and 04:59;
     *  - EARLY_BIRD: at least 25 % between 05:00 and 08:59;
     *  - LOYAL_FAN: the top artist alone is at least 30 %;
     *  - EXPLORER: at least 10 artists and at least 40 % of them heard for the first time in the period;
     *  - MARATHON: two hours or more on an average listening day;
     *  - ALL_ROUNDER otherwise.
     * The thresholds are this file's choice, not measured: [NO VERIFICADO con el dueño].
     */
    fun personality(summary: ListeningStats.Summary): Personality {
        val total = summary.playTimeMs
        if (total <= 0L) return Personality.ALL_ROUNDER
        val byHour = summary.playTimeByHour
        fun share(hours: Iterable<Int>) = hours.sumOf { byHour.getOrElse(it) { 0L } }.toDouble() / total
        val night = share((22..23) + (0..4))
        val morning = share(5..8)
        val topArtistShare = (summary.topArtists.firstOrNull()?.playTimeMs ?: 0L).toDouble() / total
        val newShare = if (summary.artists > 0) summary.newArtists.size.toDouble() / summary.artists else 0.0
        val perDayMinutes = if (summary.listeningDays > 0) summary.minutes.toDouble() / summary.listeningDays else 0.0
        return when {
            night >= 0.35 -> Personality.NIGHT_OWL
            morning >= 0.25 -> Personality.EARLY_BIRD
            topArtistShare >= 0.30 -> Personality.LOYAL_FAN
            summary.artists >= 10 && newShare >= 0.40 -> Personality.EXPLORER
            perDayMinutes >= 120.0 -> Personality.MARATHON
            else -> Personality.ALL_ROUNDER
        }
    }

    /**
     * The day the phone's history begins, when it begins inside [summary]'s range after its first day: the minutes are then
     * «since» that day, not a whole period. Null when there was music before the range (or nothing is known).
     */
    fun since(summary: ListeningStats.Summary): LocalDate? {
        val start = summary.historyStart ?: return null
        if (start !in summary.range) return null
        val first = summary.firstPlay?.at?.toLocalDate() ?: return null
        return first.takeIf { it.isAfter(summary.range.start.toLocalDate()) }
    }

    /** The «where it came from» card: only when at least two sources each hold 1 % or more of the time. */
    fun sound(summary: ListeningStats.Summary): Card.Sound? {
        val t = summary.playTimeBySource
        val total = t.sum()
        if (t.size != 3 || total <= 0L) return null
        if (t.count { it * 100 >= total } < 2) return null
        return Card.Sound(t[ListeningStats.SOURCE_PHONE], t[ListeningStats.SOURCE_CLOUD], t[ListeningStats.SOURCE_ONLINE])
    }

    /**
     * The [Card.Sound] sources as (source, whole percent), the biggest first: only those with 1 % or more of the time (the
     * rule of [sound]), never one at 0 %, rounded so that they add up to 100 and the ring closes.
     */
    fun soundShares(card: Card.Sound): List<Pair<Int, Int>> {
        val times = listOf(
            ListeningStats.SOURCE_PHONE to card.phoneMs,
            ListeningStats.SOURCE_CLOUD to card.cloudMs,
            ListeningStats.SOURCE_ONLINE to card.onlineMs,
        )
        val total = times.sumOf { it.second }
        if (total <= 0L) return emptyList()
        val shown = times.filter { it.second * 100 >= total }.sortedByDescending { it.second }
        val kept = shown.sumOf { it.second }
        val floors = shown.map { (it.second * 100 / kept).toInt() }
        // The points the rounding down lost go to the largest remainders.
        val extra = shown.indices.sortedByDescending { shown[it].second * 100 % kept }.take(100 - floors.sum()).toSet()
        return shown.mapIndexed { i, (source, _) -> source to floors[i] + if (i in extra) 1 else 0 }
    }

    /** How much [now] grew (+) or shrank (−) against [before], in whole percents; null without a period before. */
    fun changePercent(now: Long, before: Long?): Int? {
        if (before == null || before <= 0L) return null
        return ((now - before) * 100 / before).toInt()
    }

    /**
     * What [changePercent] weighs the minutes against: the whole period before once [period] is over; while [period] still
     * runs at [now], the period before only up to the same point (December 1–10 against November 1–10), so a month or a
     * year under way is never set against a whole one.
     */
    fun previousRange(period: Period, now: LocalDateTime): ListeningStats.Range {
        val before = period.previous().range
        if (now !in period.range) return before
        return ListeningStats.Range(before.start, if (period.month != null) now.minusMonths(1) else now.minusYears(1))
    }

    /**
     * [previousTime] (the listening time of [previousRange], in any unit) at the length of the stretch of [period] it is
     * weighed against (up to [now] while it runs), so the same pace is no change: 28 days against 31, or March 31 against
     * February 28. Null when the phone's history ([historyStart]) begins after the first day of the period before: a few days
     * of it are not that period.
     */
    fun atSamePace(previousTime: Long, period: Period, now: LocalDateTime, historyStart: LocalDateTime?): Long? {
        val before = previousRange(period, now)
        if (historyStart != null && historyStart.toLocalDate().isAfter(before.start.toLocalDate())) return null
        val current = Duration.between(period.range.start, minOf(now, period.range.endExclusive)).seconds
        val previous = Duration.between(before.start, before.endExclusive).seconds
        if (current <= 0L || previous <= 0L) return null
        return Math.multiplyExact(previousTime, current) / previous
    }

    /** The bars of the minutes card: the listening time of each month of a year, or of each day of a month. */
    fun timeline(period: Period, summary: ListeningStats.Summary): List<Long> {
        val month = period.month
        if (month != null) return (1..month.lengthOfMonth()).map { summary.playTimeByDay[month.atDay(it)] ?: 0L }
        val months = LongArray(12)
        for ((day, ms) in summary.playTimeByDay) if (day.year == period.year) months[day.monthValue - 1] += ms.coerceAtLeast(0L)
        return months.toList()
    }

    /** The numbers [personality] decides with, as whole percents of the listening time (and minutes per listening day). */
    data class Traits(
        val nightPercent: Int,
        val morningPercent: Int,
        val topArtistPercent: Int,
        val newArtistsPercent: Int,
        val minutesPerDay: Long,
    )

    enum class Evidence { NIGHT, MORNING, TOP_ARTIST, NEW_ARTISTS, PER_DAY }

    fun traits(summary: ListeningStats.Summary): Traits {
        val total = summary.playTimeMs
        val byHour = summary.playTimeByHour
        fun percent(ms: Long) = if (total > 0L) (ms * 100 / total).toInt() else 0
        return Traits(
            nightPercent = percent(((22..23) + (0..4)).sumOf { byHour.getOrElse(it) { 0L } }),
            morningPercent = percent((5..8).sumOf { byHour.getOrElse(it) { 0L } }),
            topArtistPercent = percent(summary.topArtists.firstOrNull()?.playTimeMs ?: 0L),
            newArtistsPercent = if (summary.artists > 0) summary.newArtists.size * 100 / summary.artists else 0,
            minutesPerDay = if (summary.listeningDays > 0) summary.minutes / summary.listeningDays else 0L,
        )
    }

    /** The personality card's proof: up to three of the user's numbers, the one that decided first, never one at zero. */
    fun evidence(personality: Personality, traits: Traits): List<Evidence> {
        val order = when (personality) {
            Personality.NIGHT_OWL -> listOf(Evidence.NIGHT, Evidence.PER_DAY, Evidence.TOP_ARTIST)
            Personality.EARLY_BIRD -> listOf(Evidence.MORNING, Evidence.PER_DAY, Evidence.TOP_ARTIST)
            Personality.LOYAL_FAN -> listOf(Evidence.TOP_ARTIST, Evidence.PER_DAY, Evidence.NEW_ARTISTS)
            Personality.EXPLORER -> listOf(Evidence.NEW_ARTISTS, Evidence.TOP_ARTIST, Evidence.PER_DAY)
            Personality.MARATHON -> listOf(Evidence.PER_DAY, Evidence.TOP_ARTIST, Evidence.NIGHT)
            Personality.ALL_ROUNDER -> listOf(Evidence.PER_DAY, Evidence.TOP_ARTIST, Evidence.NEW_ARTISTS)
        }
        return order.filter { e ->
            when (e) {
                Evidence.NIGHT -> traits.nightPercent > 0
                Evidence.MORNING -> traits.morningPercent > 0
                Evidence.TOP_ARTIST -> traits.topArtistPercent > 0
                Evidence.NEW_ARTISTS -> traits.newArtistsPercent > 0
                Evidence.PER_DAY -> traits.minutesPerDay > 0L
            }
        }
    }

    /** The year «Tu año en Aura» shows today: the one ending in December, and still that one in early January. */
    fun wrappedYear(today: LocalDate): Int =
        if (today.monthValue == 1 && today.dayOfMonth <= EARLY_DAYS) today.year - 1 else today.year

    /** The month «Tu mes» shows today: the current one, or the one just ended during the first days of a month. */
    fun wrappedMonth(today: LocalDate): YearMonth {
        val month = YearMonth.from(today)
        return if (today.dayOfMonth <= EARLY_DAYS) month.minusMonths(1) else month
    }

    /** The year the Home card offers today (December, and the first days of January), or null; never a dismissed one. */
    fun homeCardYear(today: LocalDate, dismissedYear: Int?): Int? {
        val year = when {
            today.monthValue == 12 -> today.year
            today.monthValue == 1 && today.dayOfMonth <= HOME_CARD_JANUARY_LAST_DAY -> today.year - 1
            else -> return null
        }
        return year.takeIf { it != dismissedYear }
    }

    // ── The route argument: «2026» for a year, «2026-11» for a month ──────────────────────────────────────────────────

    // Plain digits whatever the phone's language (a locale-aware format could write Arabic or Devanagari digits).
    fun yearArg(year: Int): String = year.toString().padStart(4, '0')

    fun monthArg(month: YearMonth): String = yearArg(month.year) + "-" + month.monthValue.toString().padStart(2, '0')

    data class Period(val kind: Kind, val year: Int, val month: YearMonth?) {
        val range: ListeningStats.Range
            get() = if (month != null) ListeningStats.month(month) else ListeningStats.year(year)

        /** The period before: last year, or last month. */
        fun previous(): Period = if (month != null) {
            val m = month.minusMonths(1)
            Period(Kind.MONTH, m.year, m)
        } else {
            Period(Kind.YEAR, year - 1, null)
        }
    }

    fun parse(arg: String?): Period? {
        val a = arg?.trim().orEmpty()
        Regex("""^(\d{4})$""").matchEntire(a)?.let { return Period(Kind.YEAR, it.groupValues[1].toInt(), null) }
        Regex("""^(\d{4})-(\d{2})$""").matchEntire(a)?.let {
            val m = it.groupValues[2].toInt()
            if (m !in 1..12) return null
            val ym = YearMonth.of(it.groupValues[1].toInt(), m)
            return Period(Kind.MONTH, ym.year, ym)
        }
        return null
    }
}
