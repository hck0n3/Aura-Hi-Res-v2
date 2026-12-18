package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1679 — the named day mix is only worth anything if Inicio learns the slot from the bounded read it already does, falls
 * back to the old mix and title with too few plays, reads the name from stored data off the main thread, and shows the mix where the
 * user sees it (its own shelf on the phone and the TV, and the hero's title). Pinned in source.
 */
class DayMixWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun res(path: String) = File(root, "app/src/main/res/$path").readText()

    @Test
    fun `the slot comes from the same read, with the old behaviour as its fallback`() {
        val vm = main("viewmodels/HomeViewModel.kt")
        val favorites = vm.substringAfter("private suspend fun hourFavorites(hour: Int)").substringBefore("\n    }\n")
        // Fresh review: the slot and its songs travel together (no field shared by concurrent loads), and a slot left with too few
        // songs after the filters falls back to the hour's part as before.
        assertFalse(vm.contains("hourLabel"))
        assertTrue(favorites.contains("val slot = iad1tya.echo.music.reco.DayMixName.slotIds(plays, weekday, part)"))
        assertTrue(favorites.contains("usable(slot).takeIf { it.size >= iad1tya.echo.music.reco.TimeOfDayTaste.MIN_SONGS }"))
        assertTrue(favorites.contains("HourFavorites(bySlot, weekday, part)"))
        assertTrue(favorites.contains(
            "val ids = iad1tya.echo.music.reco.TimeOfDayTaste.topIds(plays, iad1tya.echo.music.reco.TimeOfDayTaste.bucketOf(hour))",
        ))
        assertTrue(vm.contains("timeOfDayMix.value = TimeOfDayMix(bucket = bucket, songs = songs, byHour = true, slot = slot)"))
        val label = vm.substringAfter("private suspend fun dayMixSlot(").substringBefore("\n    }\n")
        assertTrue(label.contains("kotlinx.coroutines.withContext(Dispatchers.IO)"))
        assertTrue(label.contains("iad1tya.echo.music.reco.ArtistFaith.of(faith, lastFm, artist)"))
        assertTrue(label.contains("iad1tya.echo.music.reco.DayMixName.isSlow(measured.bpmA, measured.bpmZ)"))
        for (gone in listOf("Timber", "AppLogger", "YouTube.", "println")) assertFalse(gone, label.contains(gone))
        assertFalse("pure", main("reco/DayMixName.kt").contains("import android"))
    }

    @Test
    fun `the mix is a shelf of its own on the phone and the TV, and the hero says its name`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("AuraHeroKind.TIME_OF_DAY -> auraDayMixTitle(timeOfDayMix, feed.heroDayMixLabel)"))
        assertTrue(home.contains("HomeSection.DayMix -> dayMixShown = claimDayMix()"))
        assertTrue(home.contains("item(key = \"aura_day_mix\", contentType = \"aura_day_mix\") {"))
        assertTrue(home.contains("hasDayMix = !timeOfDayMix?.songs.isNullOrEmpty(),"))
        val title = home.substringAfter("internal fun auraDayMixTitle(").substringBefore("\n}\n")
        for (s in listOf("home_mix_morning", "home_day_mix_late_night", "home_day_mix_praise", "home_day_mix_calm", "home_day_mix_named")) {
            assertTrue(s, title.contains("R.string.$s"))
        }
        assertTrue(title.contains("iad1tya.echo.music.reco.MusicStyle.displayName(label.style)"))
        val tv = main("ui/tv/TvHomeScreen.kt")
        assertTrue(tv.contains("HomeSection.DayMix -> feed.dayMix?.let { songShelf(\"tv_day_mix\", dayMixTitle, it, null) }"))
        assertTrue(tv.contains("hasDayMix = !timeOfDayMix?.songs.isNullOrEmpty(),"))
        assertTrue(main("ui/screens/HomeShelfRotation.kt").contains("HomeSection.DayMix.id"))
        assertTrue(main("ui/newui/AuraDiscoveryShelves.kt").contains("feed.monthTop, feed.dayMix"))
        for (file in listOf("values/echo_strings.xml", "values-es/echo_strings.xml")) {
            val xml = res(file)
            for (s in listOf("home_day_mix_morning", "home_day_mix_afternoon", "home_day_mix_night", "home_day_mix_late_night", "home_day_mix_named", "home_day_mix_praise", "home_day_mix_calm")) {
                assertTrue("$file $s", xml.contains("name=\"$s\""))
            }
        }
    }
}
