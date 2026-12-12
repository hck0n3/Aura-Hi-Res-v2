package iad1tya.echo.music.stats

import iad1tya.echo.music.stats.ListeningStats.ArtistInfo
import iad1tya.echo.music.stats.ListeningStats.Play
import iad1tya.echo.music.stats.ListeningStats.SongInfo
import iad1tya.echo.music.stats.WrappedBuilder.Card
import iad1tya.echo.music.stats.WrappedBuilder.Evidence
import iad1tya.echo.music.stats.WrappedBuilder.Personality
import iad1tya.echo.music.stats.WrappedBuilder.Story
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 964. Owner 2026-12-06: «Siento que en el apartado en tu año en aura es muy repetitivo y aburrido y simple en
 * general para todos los dispositivos». Root cause: four list stories in a row drew ONE template (label, the #1's artwork,
 * rows), every other story the same label / headline / detail block, the same artwork on several cards, and none of the
 * numbers the summary already had (hours, days, weekdays) as a picture. Now each card has its own picture, from numbers the
 * phone already keeps (nothing new leaves it), and a wide window puts the picture beside the words.
 */
class WrappedRedesignGuardTest {
    private val min = 60_000L
    private val year = ListeningStats.year(2026)

    private fun songs(n: Int) = (1..n).associate { i ->
        "s$i" to SongInfo("s$i", "Song $i", listOf(ArtistInfo("UC$i", "Artist $i")), "MPREb_$i", "Album $i", 180 + i * 7, null)
    }

    private fun plays(count: Int, minutesEach: Long, songCount: Int = 6): List<Play> =
        (0 until count).map { i -> Play("s${i % songCount + 1}", LocalDateTime.of(2026, 3, 1 + i % 25, 15, 0), minutesEach * min) }

    @Test
    fun `the story opens with how the period began, its first song and when`() {
        val early = Play("s4", LocalDateTime.of(2026, 2, 14, 8, 30), 3 * min)
        val summary = ListeningStats.summarize(year, plays(40, 4) + early, songs(6))
        assertEquals("s4", summary.firstPlay?.song?.id)
        assertEquals(LocalDateTime.of(2026, 2, 14, 8, 30), summary.firstPlay?.at)
        val cards = (WrappedBuilder.build(summary) as Story.Ready).cards
        assertEquals("right after the opening", Card.FirstSong(summary.firstPlay!!.song, summary.firstPlay!!.at), cards[1])
        val queues = WrappedHub.previewQueues(cards, summary) { true }
        assertEquals("its own song sounds under it first", "s4", queues[1].first())
        assertEquals("it can be named while it sounds", "Song 4", WrappedHub.songNamed(summary, "s4")?.name)
        assertNull("no listen, no first song", ListeningStats.summarize(year, emptyList(), songs(6)).firstPlay)
    }

    @Test
    fun `the minutes say since when, and against the period before only when it had a summary`() {
        val all = plays(40, 4)
        // The phone's history begins on March 1 2026 (the v2 identity started mid-year): «since March 1».
        val began = ListeningStats.artistFirstPlays(listOf(Triple("UC1", "Artist 1", LocalDateTime.of(2026, 3, 1, 15, 0))))
        val fresh = ListeningStats.summarize(year, all, songs(6), artistFirstPlayed = began)
        assertEquals(LocalDate.of(2026, 3, 1), WrappedBuilder.since(fresh))
        assertEquals(LocalDate.of(2026, 3, 1), (WrappedBuilder.build(fresh) as Story.Ready).cards.filterIsInstance<Card.Minutes>().single().since)
        val older = ListeningStats.artistFirstPlays(listOf(Triple("UC1", "Artist 1", LocalDateTime.of(2025, 6, 1, 15, 0))))
        assertNull("music before the period: a whole period", WrappedBuilder.since(ListeningStats.summarize(year, all, songs(6), artistFirstPlayed = older)))
        assertNull("nothing known", WrappedBuilder.since(ListeningStats.summarize(year, all, songs(6))))

        val minutes = (WrappedBuilder.build(fresh, previousMinutes = 100L) as Story.Ready).cards.filterIsInstance<Card.Minutes>().single()
        assertEquals(100L, minutes.previousMinutes)
        assertEquals(60, WrappedBuilder.changePercent(160L, 100L))
        assertEquals(-50, WrappedBuilder.changePercent(50L, 100L))
        assertNull(WrappedBuilder.changePercent(50L, null))
        assertNull(WrappedBuilder.changePercent(50L, 0L))
        assertEquals(WrappedBuilder.Period(WrappedBuilder.Kind.YEAR, 2025, null), WrappedBuilder.parse("2026")!!.previous())
        assertEquals(WrappedBuilder.parse("2025-12"), WrappedBuilder.parse("2026-01")!!.previous())
    }

    @Test
    fun `a period under way is weighed against the same stretch of the one before, never a whole one`() {
        val now = LocalDateTime.of(2026, 12, 10, 15, 0)
        val december = WrappedBuilder.parse("2026-12")!!
        assertEquals(
            "December 1-10 against November 1-10",
            ListeningStats.Range(LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 11, 10, 15, 0)),
            WrappedBuilder.previousRange(december, now),
        )
        assertEquals(
            "a year under way: up to the same day of the year before",
            ListeningStats.Range(LocalDateTime.of(2025, 1, 1, 0, 0), LocalDateTime.of(2025, 12, 10, 15, 0)),
            WrappedBuilder.previousRange(WrappedBuilder.parse("2026")!!, now),
        )
        assertEquals("a month that is over: the whole month before", ListeningStats.month(YearMonth.of(2026, 10)), WrappedBuilder.previousRange(WrappedBuilder.parse("2026-11")!!, now))
        assertEquals("a year that is over: the whole year before", ListeningStats.year(2024), WrappedBuilder.previousRange(WrappedBuilder.parse("2025")!!, now))
        assertEquals(
            "March 31 against the last day of February",
            LocalDateTime.of(2026, 2, 28, 9, 0),
            WrappedBuilder.previousRange(WrappedBuilder.parse("2026-03")!!, LocalDateTime.of(2026, 3, 31, 9, 0)).endExclusive,
        )
        // The same 30 minutes every day: 300 by December 10, 900 in the whole of November. The same pace is no change.
        val daily = (1..30).map { Play("s1", LocalDateTime.of(2026, 11, it, 12, 0), 30 * min) } +
            (1..10).map { Play("s1", LocalDateTime.of(2026, 12, it, 12, 0), 30 * min) }
        val current = ListeningStats.summarize(december.range, daily, songs(6)).minutes
        val before = ListeningStats.summarize(WrappedBuilder.previousRange(december, now), daily, songs(6)).minutes
        assertEquals(300L, current)
        assertEquals(300L, before)
        assertEquals("not «66 % less than in November»", 0, WrappedBuilder.changePercent(current, before))
    }

    @Test
    fun `the period before is weighed at the same pace, and only when the phone's history covers it`() {
        // March 31 at 9:00 against February 1-28 at 9:00 (30.4 days against 27.4): 30 minutes a day in both is no change.
        val march = WrappedBuilder.parse("2026-03")!!
        val now = LocalDateTime.of(2026, 3, 31, 9, 0)
        val before = WrappedBuilder.atSamePace(821L, march, now, historyStart = null)!!
        assertEquals("not «10 % more than in February»", 0, WrappedBuilder.changePercent(911L, before))
        // A month that is over: April's 30 days against March's 31, at the same pace.
        assertEquals(900L, WrappedBuilder.atSamePace(930L, WrappedBuilder.parse("2026-04")!!, LocalDateTime.of(2026, 5, 3, 12, 0), null))
        // Scaled before rounding: 46.5 minutes of March (31 days) are 45 of April's 30, not «2 % more».
        assertEquals(45L * 60_000L, WrappedBuilder.atSamePace(2_790_000L, WrappedBuilder.parse("2026-04")!!, LocalDateTime.of(2026, 5, 3, 12, 0), null))
        // The same length: nothing changes.
        assertEquals(300L, WrappedBuilder.atSamePace(300L, WrappedBuilder.parse("2026-12")!!, LocalDateTime.of(2026, 12, 10, 15, 0), null))
        // The history begins on November 20: a few days of November are not November.
        val december = WrappedBuilder.parse("2026-12")!!
        val christmas = LocalDateTime.of(2026, 12, 25, 12, 0)
        assertNull(WrappedBuilder.atSamePace(300L, december, christmas, LocalDateTime.of(2026, 11, 20, 15, 0)))
        assertEquals("history from the first day of the period before", 300L, WrappedBuilder.atSamePace(300L, december, christmas, LocalDateTime.of(2026, 11, 1, 15, 0)))
        assertNull("a period still to come", WrappedBuilder.atSamePace(300L, WrappedBuilder.parse("2027-01")!!, christmas, null))
        // While the period runs, the pill says so: «… que a estas alturas de noviembre».
        val stories = main("ui/newui/AuraWrappedStories.kt")
        assertTrue(stories.contains("val underWay = remember(period) { LocalDateTime.now() in period.range }"))
        for (key in listOf("more", "less", "same")) assertTrue(key, stories.contains("if (underWay) R.string.wrapped_minutes_${key}_so_far else R.string.wrapped_minutes_$key"))
    }

    @Test
    fun `the bars are a month each for a year and a day each for a month`() {
        val summary = ListeningStats.summarize(year, plays(40, 4) + Play("s1", LocalDateTime.of(2026, 7, 4, 10, 0), 30 * min), songs(6))
        val months = WrappedBuilder.timeline(WrappedBuilder.parse("2026")!!, summary)
        assertEquals(12, months.size)
        assertEquals(160 * min, months[2])
        assertEquals(30 * min, months[6])
        assertEquals(summary.playTimeMs, months.sum())
        val march = WrappedBuilder.timeline(WrappedBuilder.parse("2026-03")!!, summary)
        assertEquals(31, march.size)
        assertEquals("March 1 and 26: listens 0 and 25", 8 * min, march[0])
        assertEquals(0L, march[30])
        assertEquals("every day with a listen, for the calendar", summary.listeningDays, summary.playTimeByDay.size)
    }

    @Test
    fun `where the music came from needs two sources, each with one percent or more`() {
        val all = plays(40, 4)
        fun sound(sourceOf: (String) -> Int) =
            WrappedBuilder.build(ListeningStats.summarize(year, all, songs(6), sourceOf = sourceOf)).let { (it as Story.Ready).cards }
        val mixed = sound { id -> if (id == "s1") ListeningStats.SOURCE_PHONE else ListeningStats.SOURCE_ONLINE }
        val card = mixed.filterIsInstance<Card.Sound>().single()
        assertEquals("s1: 7 of the 40 listens", 28 * min, card.phoneMs)
        assertEquals(0L, card.cloudMs)
        assertEquals(132 * min, card.onlineMs)
        assertEquals("before the personality", mixed.indexOfFirst { it is Card.PersonalityLine } - 1, mixed.indexOf(card))
        assertTrue("all online: no card", sound { ListeningStats.SOURCE_ONLINE }.none { it is Card.Sound })
        assertTrue("without sources: no card", (WrappedBuilder.build(ListeningStats.summarize(year, all, songs(6))) as Story.Ready).cards.none { it is Card.Sound })
        val tiny = all + Play("cloud", LocalDateTime.of(2026, 3, 2, 15, 0), min / 2)
        val crumbs = ListeningStats.summarize(year, tiny, songs(6), sourceOf = { if (it == "cloud") ListeningStats.SOURCE_CLOUD else ListeningStats.SOURCE_ONLINE })
        assertNull("half a minute in 160 is less than one percent", WrappedBuilder.sound(crumbs))

        // 70 % online, 29.6 % on the phone, 0.4 % from the cloud: the card shows two sources, never «Tu nube: 0 %».
        assertEquals(
            "under one percent left out; the rest adds up to 100",
            listOf(ListeningStats.SOURCE_ONLINE to 70, ListeningStats.SOURCE_PHONE to 30),
            WrappedBuilder.soundShares(Card.Sound(phoneMs = 296L, cloudMs = 4L, onlineMs = 700L)),
        )
        val thirds = WrappedBuilder.soundShares(Card.Sound(1L, 1L, 1L))
        assertEquals("the ring closes", 100, thirds.sumOf { it.second })
        assertTrue(thirds.all { it.second >= 33 })
        assertEquals(listOf(ListeningStats.SOURCE_ONLINE to 83, ListeningStats.SOURCE_PHONE to 17), WrappedBuilder.soundShares(card))
    }

    @Test
    fun `the personality shows the numbers that decided it, never one at zero`() {
        val night = ListeningStats.summarize(year, (0 until 20).map { Play("s${it % 6 + 1}", LocalDateTime.of(2026, 3, 1 + it, 23, 0), 5 * min) }, songs(6))
        assertEquals(Personality.NIGHT_OWL, WrappedBuilder.personality(night))
        val traits = WrappedBuilder.traits(night)
        assertEquals(100, traits.nightPercent)
        assertEquals(0, traits.morningPercent)
        assertEquals(listOf(Evidence.NIGHT, Evidence.PER_DAY, Evidence.TOP_ARTIST), WrappedBuilder.evidence(Personality.NIGHT_OWL, traits))
        assertEquals("the morning is 0 %: left out", listOf(Evidence.PER_DAY, Evidence.TOP_ARTIST), WrappedBuilder.evidence(Personality.EARLY_BIRD, traits))
        assertEquals(5L, traits.minutesPerDay)
    }

    // ── The cards each have their own picture ─────────────────────────────────────────────────────────────────────────

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()
    private fun code(src: String) = src.lines().filterNot { val t = it.trimStart(); t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") }
        .joinToString("\n") { it.substringBefore("// ") }

    @Test
    fun `no two story cards share a template`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        val card = stories.substringAfter("private fun AuraWrappedStoryCard(").substringBefore("private val AURA_WRAPPED_COLUMN_MAX")
        for (kind in listOf(
            "TopArtists", "TopSongs", "TopAlbums", "TopGenres", "FirstSong", "Minutes", "TopWeekday", "TopHour", "ArtistShare",
            "MostRepeated", "NewArtists", "TopDay", "LongestStreak", "Sound", "PersonalityLine", "Final",
        )) {
            assertTrue("$kind has a branch of its own", card.contains("is WrappedBuilder.Card.$kind -> {"))
        }
        assertTrue(card.contains("WrappedBuilder.Card.Intro -> {"))
        for (picture in listOf(
            "AuraWrappedCollage(", "AuraWrappedTopArtist(", "AuraWrappedSongBar(", "AuraWrappedAlbumCollage(", "AuraWrappedSegments(",
            "AuraWrappedBars(", "AuraWrappedClock(", "AuraWrappedRing(", "AuraWrappedCalendar(", "AuraWrappedDaySheet(",
            "AuraWrappedFaceGrid(", "AuraWrappedEmblem(", "AuraWrappedFinal(", "AuraWrappedStats(",
        )) {
            assertTrue("the cards draw $picture", card.contains(picture))
        }
        assertTrue("the shared pictures have their texts", stories.contains("is WrappedBuilder.Card.FirstSong -> {\n        val locale") &&
            stories.contains("is WrappedBuilder.Card.Sound -> {\n        val parts = auraWrappedSoundParts(card)"))
        assertFalse("the count is written once", stories.contains("wrapped_new_artists_detail"))
    }

    @Test
    fun `the charts grow once when the card settles, and a wide window puts the picture beside the words`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue(
            "one finite tween per card, none with reduced motion",
            stories.contains("animationSpec = if (reducedMotion) snap() else tween(durationMillis = 900, delayMillis = 240),"),
        )
        assertTrue("read where it is drawn", stories.contains("val progress = { grown }"))
        val charts = code(main("ui/newui/AuraWrappedCharts.kt"))
        for (word in listOf("animate", "Animatable", "LaunchedEffect", "rememberInfiniteTransition", "withFrameNanos", "delay(", ".blur(", "AsyncImage", "imageLoader")) {
            assertFalse("the charts have no $word of their own", charts.contains(word))
        }
        // The progress is handed down as a function, never as a value: a composable never reads it while composing.
        assertFalse(charts.contains("progress: Float"))
        assertTrue(Regex("""progress: \(\) -> Float""").findAll(charts).count() >= 6)
        // Row 1104 (owner 2026-12-12, style B): the podium gave way to the #1 in giant type with its tilted photo; the songs'
        // thick rules are the bar that grows while drawn.
        assertTrue("the songs' rules fill while drawn", stories.contains("AuraWrappedMeter(fraction, ink, progress)"))
        assertTrue(stories.contains("val twoColumns = storyWidth >= AURA_WRAPPED_TWO_COLUMNS_MIN && maxHeight < storyWidth"))
        assertTrue(stories.contains("private val AURA_WRAPPED_TWO_COLUMNS_MIN = 720.dp"))
        assertTrue("wide enough for the two columns", stories.contains("internal val AURA_WRAPPED_STORY_MAX_WIDTH = 960.dp"))
        assertTrue("one column keeps a readable width", stories.contains(".widthIn(max = if (twoColumns) Dp.Unspecified else AURA_WRAPPED_COLUMN_MAX),"))
        // Row 1104: a flat colour per card (no longer the artwork's), its ink black or white by contrast.
        assertTrue(
            "the cards' ink is readable on their colour",
            stories.contains("val ink: Color = if (contrastRatio(Color.White, ground) >= contrastRatio(AURA_WRAPPED_BLACK, ground)) Color.White else AURA_WRAPPED_BLACK"),
        )
        assertTrue("one colour per card, in turn", stories.contains("AURA_WRAPPED_SWATCHES[page.mod(AURA_WRAPPED_SWATCHES.size)]"))
    }

    @Test
    fun `the albums keep their time, the sources their shares, and a short window the collage and the month on screen`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("albums 2 to 5 with their time, as in 2.0.70-beta1", stories.contains("time = StatsFormat.hoursMinutes(entry.playTimeMs),"))
        assertTrue("the time after the name, never cut by it", stories.contains("modifier = Modifier.weight(1f, fill = false),\n        )\n        Text(time,"))
        assertTrue("the ring and its legend from the shares", stories.contains("WrappedBuilder.soundShares(card).map { (source, percent) ->"))
        assertTrue("the room a card has inside its padding", stories.contains("room = (viewport - 48.dp).coerceAtLeast(0.dp),"))
        assertTrue("the collage never taller than that room", stories.contains("val cap = min(340.dp, room)") && stories.contains(".widthIn(max = cap)"))
        assertTrue("its year shrinks with it", stories.contains("style = label.copy(fontSize = label.fontSize * shrink, lineHeight = label.lineHeight * shrink),"))
        assertTrue("a month's calendar neither", stories.contains("Box(Modifier.widthIn(max = if (period.month == null) 460.dp else min(460.dp, room))) {"))
    }

    @Test
    fun `the new numbers come from the phone - the period before is read once, and only shown with enough music`() {
        val vm = code(main("viewmodels/WrappedViewModel.kt"))
        assertTrue("the same stretch while the period runs", vm.contains("val now = LocalDateTime.now()\n        val range = WrappedBuilder.previousRange(p, now)"))
        assertTrue("at the same pace, scaled before rounding to minutes, only when the history covers it", vm.contains("?.let { WrappedBuilder.atSamePace(it, p, now, historyStart) }?.div(60_000L)"))
        assertTrue(vm.contains("previousMinutes(p, summary.historyStart)"))
        assertTrue(vm.contains("database.statsPlayCountInRange(range.startStored, range.endStored)"))
        assertTrue(vm.contains("val playTimeMs = database.statsPlayTimeInRange(range.startStored, range.endStored)"))
        assertTrue("only when that period had its own summary", vm.contains("playTimeMs.takeIf { WrappedBuilder.hasEnough(plays, it / 60_000L) }"))
        assertTrue("logs the class name only", vm.contains("Timber.w(\"Wrapped previous period failed: %s\", e.javaClass.simpleName)"))
        assertTrue("the source of each song, from its id", vm.contains("when (BestSourcePolicy.sourceOf(id)) {"))
        assertTrue("the discovered artists' pictures, still capped", vm.contains("summary.newArtists.take(WrappedHub.NEW_ARTISTS_SHOWN)") && vm.contains("val missing = WrappedHub.artistsNeedingPhoto("))
        for (res in listOf("values", "values-es")) {
            val strings = File(root, "app/src/main/res/$res/strings.xml").readText()
            for (key in listOf(
                "wrapped_first_song_title_year", "wrapped_first_song_title_month", "wrapped_first_song_at", "wrapped_stat_plays",
                "wrapped_minutes_since", "wrapped_minutes_more", "wrapped_minutes_less", "wrapped_minutes_same", "wrapped_minutes_peak_month",
                "wrapped_minutes_more_so_far", "wrapped_minutes_less_so_far", "wrapped_minutes_same_so_far",
                "wrapped_sound_title", "wrapped_sound_line", "wrapped_evidence_night", "wrapped_evidence_per_day", "wrapped_new_artists_most",
                "wrapped_final_artists", "wrapped_final_songs",
            )) {
                assertTrue("$res has $key", strings.contains("<string name=\"$key\">"))
            }
        }
    }
}
