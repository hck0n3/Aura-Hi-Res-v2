package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1622 (owner 2026-12-18, «Mix según la hora»): the morning / afternoon / night mix leans on what the user plays
 * at those hours, from a bounded read of the local history; with too little at that hour it is exactly as before.
 */
class TimeOfDayTasteTest {
    private fun at(day: Int, hour: Int): Long = LocalDateTime.of(2026, 12, day, hour, 30).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun `a stored timestamp's hour is its local wall-clock hour, in the mix's own buckets`() {
        assertEquals(7, TimeOfDayTaste.hourOfStored(at(3, 7)))
        assertEquals(23, TimeOfDayTaste.hourOfStored(at(3, 23)))
        assertEquals(listOf(2, 0, 0, 1, 1, 2), listOf(4, 5, 11, 12, 18, 19).map(TimeOfDayTaste::bucketOf))
    }

    @Test
    fun `the hour's songs are ranked by plays at that part of the day only`() {
        val plays = listOf(
            StatsPlayRow("night", at(1, 23), 1), StatsPlayRow("night", at(2, 23), 1), StatsPlayRow("night", at(3, 2), 1),
            StatsPlayRow("morning", at(1, 8), 1), StatsPlayRow("both", at(1, 9), 1), StatsPlayRow("both", at(1, 22), 1),
            StatsPlayRow("old", at(1, 7), 1), StatsPlayRow("new", at(4, 7), 1),
        )
        assertEquals(listOf("night", "both"), TimeOfDayTaste.topIds(plays, 2))
        // A tie goes to the latest played.
        assertEquals(listOf("new", "both", "morning", "old"), TimeOfDayTaste.topIds(plays, 0))
        val many = (1..50).map { StatsPlayRow("s$it", at(1, 15), 1) }
        assertEquals(TimeOfDayTaste.CANDIDATES, TimeOfDayTaste.topIds(many, 1).size)
    }

    @Test
    fun `too little at that hour leaves the mix as before, enough leans it on the hour`() {
        val pool = (1..20).map { "p$it" }
        assertNull(TimeOfDayTaste.mix(listOf("a", "b", "c"), pool, 7L) { it })
        assertNull("the same song twice is one", TimeOfDayTaste.mix(listOf("a", "a", "b", "c"), pool, 7L) { it })
        val hour = (1..10).map { "h$it" }
        val mix = TimeOfDayTaste.mix(hour, pool, 7L) { it }!!
        assertEquals(TimeOfDayTaste.SIZE, mix.size)
        assertEquals(TimeOfDayTaste.HOUR_SHARE, mix.count { it.startsWith("h") })
        val shared = TimeOfDayTaste.mix(hour, pool + hour, 7L) { it }!!
        assertEquals("no song twice", shared.size, shared.toSet().size)
        assertEquals("stable within the bucket and day", shared, TimeOfDayTaste.mix(hour, pool + hour, 7L) { it })
        // A small pool: the hour's songs and what the pool has, nothing more.
        assertEquals(setOf("h1", "h2", "h3", "h4", "p1"), TimeOfDayTaste.mix(hour.take(4), listOf("p1", "h1"), 3L) { it }!!.toSet())
    }

    @Test
    fun `Inicio reads a bounded window, off the main thread, and keeps the old mix with too little`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val vm = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/HomeViewModel.kt").readText()
        val favorites = vm.substringAfter("private suspend fun hourFavorites(hour: Int)").substringBefore("\n    }\n")
        assertTrue("the last DAYS only", favorites.contains("java.time.LocalDateTime.now().minusDays(iad1tya.echo.music.reco.TimeOfDayTaste.DAYS)"))
        assertTrue(favorites.contains("database.statsPlaysInRange(from, "))
        assertTrue("bounded by id", favorites.contains("database.getSongsByIds(ids)"))
        assertTrue("the pool's filters", favorites.contains(".filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false)).withoutDisliked()"))
        for (gone in listOf("Timber", "AppLogger", "YouTube.", "println")) assertFalse(gone, favorites.contains(gone))
        val build = vm.substringAfter("private fun buildTimeOfDayMix(").substringBefore("\n    }\n")
        // Too little at the hour: exactly the old mix.
        assertTrue(build.contains("iad1tya.echo.music.reco.TimeOfDayTaste.mix(hourSongs, pool, seed) { it.id }?.let { songs ->"))
        assertTrue(build.indexOf("TimeOfDayTaste.mix(") < build.indexOf("if (pool.size < 4) return"))
        assertTrue(build.contains("songs = pool.shuffled(Random(seed)).take(12),"))
        assertTrue(build.contains("val seed = (LocalDate.now().dayOfYear * 10 + bucket).toLong()"))
        assertTrue(vm.contains("buildTimeOfDayMix(hourFavorites(mixHour), mixHour)"))
        // The restore on the main thread only rebuilds in memory; the history is read on IO.
        assertTrue(vm.contains(
            "                buildTimeOfDayMix(hour = mixHour)\n                viewModelScope.launch(Dispatchers.IO) {\n" +
                "                    val hourSongs = hourFavorites(mixHour)",
        ))
        val pure = File(root, "app/src/main/kotlin/com/music/echo/reco/TimeOfDayTaste.kt").readText()
        assertFalse("pure", pure.contains("import android") || pure.contains("MusicDatabase"))
    }
}
