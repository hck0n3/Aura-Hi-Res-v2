package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1684 — «Mi gusto» is wired where the effect is: both full taste builds (the player's and Inicio's) read the pins
 * and the forgotten artists, the player's cached taste is rebuilt after an edit, the store is per profile and in the backup, the
 * screen is reachable from Ajustes ▸ Contenido (and its search), «Poner menos» is the existing «Menos de esto», and nothing logs a name.
 */
class MyTasteWiringTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `both full taste builds pass the edits`() {
        val taste = main("playback/MusicService.kt").substringAfter("internal suspend fun tasteProfile()").substringBefore("cachedTaste = it")
        assertTrue(taste.contains("val tasteEdits = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.ArtistTasteEdits.read(this@MusicService) }"))
        assertTrue(taste.contains("softLikes = softLikes, tasteEdits = tasteEdits)"))
        assertTrue("an edit rebuilds the cached taste", taste.contains("cachedTaste?.takeIf { cachedTasteAt > iad1tya.echo.music.reco.ArtistTasteEdits.changedAtMs }?.let {"))
        val refresh = main("viewmodels/HomeViewModel.kt").substringAfter("private suspend fun refreshTasteProfile()")
            .substringBefore("private fun List<Song>.rankedByTaste()")
        assertTrue(refresh.contains("val tasteEdits = iad1tya.echo.music.reco.ArtistTasteEdits.read(context)"))
        assertTrue(refresh.contains("softLikes = softLikes, tasteEdits = tasteEdits)"))
        val screen = main("viewmodels/MyTasteViewModel.kt")
        assertTrue("the screen shows what ranks", screen.contains("tasteEdits = edits,"))
    }

    @Test
    fun `the engine honours both edits and the dislikes win`() {
        val engine = main("reco/AffinityEngine.kt")
        assertTrue(engine.contains("if (tasteEdits.forgets(a.id, a.name, playedAt)) return@forEach"))
        assertTrue(engine.contains("tasteEdits.pins.forEach { p ->"))
        assertTrue(engine.contains("if ((id != null && id in disliked.softArtists) || (nameKey != null && nameKey in disliked.softArtists)) return@forEach"))
        val pins = engine.substringAfter("tasteEdits.pins.forEach { p ->").substringBefore("return TasteProfile(")
        assertTrue("measured before the pins", engine.indexOf("val maxW = byId.values.maxOrNull()") < engine.indexOf("tasteEdits.pins.forEach { p ->"))
        assertFalse("a pin never touches the play history", pins.contains("database"))
    }

    @Test
    fun `the store is per profile, capped and in the backup`() {
        val store = main("reco/ArtistTasteEdits.kt")
        assertTrue(store.contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)"))
        assertTrue(store.contains("const val MAX_PINS = 20"))
        assertFalse("no logs in the store", store.contains("Timber"))
        assertTrue("artist_taste_edits" in LearnedBackup.PREFS)
    }

    @Test
    fun `the screen is reachable from Ajustes and searchable`() {
        assertTrue(main("ui/screens/settings/ContentSettings.kt").contains("navController.navigate(\"settings/content/my_taste\")"))
        assertTrue(main("ui/screens/NavigationBuilder.kt").contains("composable(\"settings/content/my_taste\")"))
        assertTrue(main("ui/newui/AuraSettingsPanes.kt").contains("\"settings/content/my_taste\" to \"settings/content\","))
        assertTrue(main("ui/screens/settings/SearchableSettings.kt").contains("Triple(stringResource(R.string.my_taste_title), stringResource(R.string.my_taste_title), \"settings/content/my_taste\")"))
    }

    @Test
    fun `less is the existing Menos de esto and nothing logs a name`() {
        val vm = main("viewmodels/MyTasteViewModel.kt")
        assertTrue(vm.contains("dislikeStore.softDislikeArtist(key)"))
        assertTrue(vm.contains("dislikeStore.undoSoftDislikeArtist(key)"))
        val logs = Regex("""Timber\.\w\(([^)]*)\)""").findAll(vm).map { it.groupValues[1] }.toList()
        assertTrue(logs.isNotEmpty())
        for (l in logs) assertFalse("no name in $l", l.contains("name") || l.contains("row."))
        assertFalse(main("ui/screens/settings/MyTasteScreen.kt").contains("Timber"))
    }
}
