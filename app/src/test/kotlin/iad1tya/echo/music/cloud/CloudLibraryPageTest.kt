package iad1tya.echo.music.cloud

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1212 (owner 2026-12-14: «NECESITO QUE EN LA BIBLIOTECA HAYA UN APARTADO PARA ESA MÚSICA DE NUBE, QUE SE
 * SINCRONICE DESDE ALLÍ») — Biblioteca ▸ «Nube».
 */
class CloudLibraryPageTest {
    private data class Row(val id: String, val title: String)

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the page lists the cloud's songs only, by title`() {
        val rows = listOf(
            Row("LOCAL_123", "a phone song"),
            Row(CloudSongIds.of("aura-onedrive", "Music/b.flac"), "beta"),
            Row(CloudSongIds.of("aura-dropbox", "Music/a.mp3"), "Alpha"),
            Row("dQw4w9WgXcQ", "an online song"),
            Row(CloudSongIds.of("aura-dropbox", "Music/c.mp3"), "gamma"),
        )
        val listed = CloudLibraryPage.songsOf(rows, Row::id, Row::title)
        assertEquals(listOf("Alpha", "beta", "gamma"), listed.map(Row::title))
        assertTrue(listed.all { it.id.isCloudSongId() })
        assertEquals(emptyList<Row>(), CloudLibraryPage.songsOf(emptyList(), Row::id, Row::title))
    }

    @Test
    fun `there is something to sync only with a folder chosen`() {
        assertFalse(CloudLibraryPage.hasFolders(emptyMap()))
        assertFalse(CloudLibraryPage.hasFolders(mapOf("aura-onedrive" to emptyList(), "aura-dropbox" to emptyList())))
        assertTrue(CloudLibraryPage.hasFolders(mapOf("aura-onedrive" to emptyList(), "aura-dropbox" to listOf(""))))
    }

    @Test
    fun `the Library hub opens it, next to Local, and every earlier shortcut stays`() {
        val hub = main("ui/newui/AuraLibraryTabs.kt")
        val local = hub.indexOf("add(AuraLibraryShortcut(AuraIcons.Device, localLabel, onOpenLocal))")
        val cloud = hub.indexOf("add(AuraLibraryShortcut(AuraIcons.Cloud, cloudLibraryLabel) { ActionLog.tap(ActionId.LIB_CLOUD); navController.navigate(\"cloud_library\") })")
        assertTrue(local > 0 && cloud > local)
        // Review of row 1212: one cloud only in the hub; «En caché» keeps the classic «cached» arrows, not a cloud.
        assertEquals(1, Regex("""AuraLibraryShortcut\(AuraIcons\.Cloud,""").findAll(hub).count())
        assertTrue(hub.contains("val cachedIcon = ImageVector.vectorResource(R.drawable.cached)"))
        assertTrue(hub.contains("if (showCached) add(AuraLibraryShortcut(cachedIcon, cachedLabel) { navController.navigate(\"cache_playlist/cached\") })"))
        assertTrue(hub.contains("val cloudLibraryLabel = stringResource(R.string.cloud_library_title)"))
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("composable(\"cloud_library\") {\n        iad1tya.echo.music.ui.newui.CloudLibraryScreenHost(navController)\n    }"))
    }

    @Test
    fun `the page is a player of its own, plays the songs and syncs only when asked`() {
        val screen = main("ui/newui/AuraCloudLibraryScreen.kt")
        assertTrue(screen.contains("AuraPaletteSync()"))
        // Owner 2026-12-21 («que sea como otro reproductor donde se pueda explorar por álbumes, y carpetas y canciones»): no longer the
        // flat list of Descargado / En caché / Mi top, a player with its own pages.
        assertFalse(screen.contains("AuraSongCollectionScaffold("))
        for (page in listOf("AuraCloudHomeTab(", "AuraCloudAlbumsTab(", "AuraCloudArtistsTab(", "AuraCloudFoldersTab(", "AuraCloudSongsTab(", "AuraCloudSearchResults(")) {
            assertTrue(page, screen.contains(page))
        }
        assertTrue("the shuffle memory it always had", screen.contains("val contextId = \"AP:cloud\""))
        assertTrue("a pull syncs only with folders chosen", screen.contains("enabled = hasFolders,"))
        assertTrue(screen.contains("onRefresh = { ActionLog.tap(ActionId.CLOUDLIB_PULL_SYNC); viewModel.sync() },"))
        assertTrue(screen.contains("onClick = { ActionLog.tap(ActionId.CLOUDLIB_SYNC); viewModel.sync() },"))
        assertTrue(screen.contains("navController.navigate(\"settings/cloud\")"))
        assertTrue("re-read when the page shows, a file read", screen.contains("LaunchedEffect(Unit) { viewModel.loadFolders() }"))

        val vm = main("viewmodels/CloudLibraryViewModel.kt")
        assertTrue(vm.contains("database.localSongs()\n        .map { rows -> CloudLibraryPage.songsOf(rows, { it.id }, { it.song.title }) }"))
        // Battery rule 7: the index runs only from «Sincronizar» or a pull, in the app's scope, never on a timer or on opening.
        assertEquals(1, Regex("""indexer\.index\(""").findAll(vm).count())
        assertTrue(vm.contains("val job = appScope.async { indexer.index(CloudLibraryIndexer.Trigger.USER) }"))
        val init = vm.substringAfter("    init {").substringBefore("\n    }\n")
        assertFalse("nothing syncs by itself", init.contains("sync(") || init.contains("index("))
        assertFalse(vm.contains("delay(") || vm.contains("while (true)"))
        assertTrue(vm.contains("Timber.tag(\"Cloud\").w(\"cloud: library sync failed (%s)\", CloudLogLabel.of(e))"))
        assertFalse("the daemon stays inside the cloud package", vm.contains("RcloneDaemon") || screen.contains("RcloneDaemon"))
    }

    @Test
    fun `its texts exist in both languages and never name the tool`() {
        val names = Regex("""R\.string\.(cloud_\w+)""").findAll(main("ui/newui/AuraCloudLibraryScreen.kt") + main("ui/newui/AuraCloudPlayerTabs.kt") + main("ui/newui/AuraLibraryTabs.kt"))
            .map { it.groupValues[1] }.toSet()
        assertTrue(names.containsAll(listOf("cloud_library_title", "cloud_library_setup", "cloud_library_empty", "cloud_index_running")))
        for (dir in listOf("values", "values-es")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (n in names) {
                val text = Regex("""<string name="$n">([^<]*)</string>""").find(xml)?.groupValues?.get(1)
                assertTrue("$n in $dir", !text.isNullOrBlank() && !text.contains("rclone", ignoreCase = true))
            }
        }
    }
}
