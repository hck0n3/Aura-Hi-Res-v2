package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1736 (owner 2026-12-21): «lo del corazón me refiero a favoritos, no funciona cuando no hay conexión» and «el modo sin
 * conexión quiero que tenga portada y diga Sigue disfrutando de tu música sin conexión». Offline, Inicio and Biblioteca ARE
 * [DownloadedOnlyView]: without a liked door there, the favourites are unreachable with no network.
 */
class OfflineLikedAndPortadaGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun read(path: String) = File(root, path).also { assertTrue("$path se movió", it.isFile) }.readText()

    private val offline by lazy { read("app/src/main/kotlin/com/music/echo/ui/screens/OfflineHome.kt") }

    @Test
    fun `offline Inicio and Biblioteca are the offline view`() {
        assertTrue(read("app/src/main/kotlin/com/music/echo/ui/newui/AuraLibraryScreen.kt").contains("DownloadedOnlyView("))
        assertTrue(read("app/src/main/kotlin/com/music/echo/ui/newui/AuraHomeScreen.kt").contains("DownloadedOnlyView("))
    }

    @Test
    fun `the offline view has a door to the liked songs that play offline`() {
        assertTrue("solo las que suenan sin red", offline.contains("val likedOffline = remember(library) { library.allSongs.filter { it.song.liked } }"))
        assertTrue("la baldosa", offline.contains("ActionLog.tap(ActionId.OFFHOME_LIKED); ui.playSongs(likedTitle, likedOffline, 0, false)"))
        assertTrue("la sección", offline.contains("section(\"liked\", likedTitle, likedOffline, likedRows)"))
        assertTrue(
            "la sección de favoritos va antes de las descargadas",
            offline.indexOf("section(\"liked\"") in 0 until offline.indexOf("section(\"downloaded\""),
        )
    }

    @Test
    fun `the offline view opens with the portada and its line`() {
        assertTrue(offline.contains("item(key = \"offline_portada\""))
        assertTrue(offline.indexOf("item(key = \"offline_portada\"") < offline.indexOf("item(key = \"offline_search\""))
        val portada = offline.substringAfter("private fun OfflinePortada(").substringBefore("\n}\n")
        assertTrue(portada.contains("R.string.offline_portada_title"))
        assertTrue("el tamaño que guarda la descarga, para que se vea sin red", portada.contains("decodeTo = COVER_LIST_BUCKET"))
        assertTrue(
            read("app/src/main/res/values-es/offline_home_strings.xml")
                .contains("<string name=\"offline_portada_title\">Sigue disfrutando de tu música sin conexión</string>"),
        )
    }
}
