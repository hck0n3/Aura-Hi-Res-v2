package iad1tya.echo.music.utils

import iad1tya.echo.music.db.entities.ArtistEntity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2321 (owner 2026-12-27): «que los artistas de la nube muestren si está o no suscrito, al igual que el contenido local». */
class OwnArtistFollowTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `a name is the same whatever its accents and capitals, and never part of another`() {
        assertEquals(OwnArtistFollow.key("Álex  Zurdo"), OwnArtistFollow.key("alex zurdo"))
        assertNotEquals(OwnArtistFollow.key("Alex Campos & Angie Rose"), OwnArtistFollow.key("Alex Campos"))
        assertEquals("!!!", OwnArtistFollow.key("!!!"))
        assertNull(OwnArtistFollow.key("<unknown>"))
        assertNull(OwnArtistFollow.key(" "))
    }

    @Test
    fun `a tap takes back the own rows of that name and one channel only`() {
        val own = ArtistEntity(id = "LOCAL_ARTIST_1", name = "Vico C", isLocal = true)
        val channel = ArtistEntity(id = "UC1", name = "VICO C")
        val namesake = ArtistEntity(id = "UC2", name = "Vico C")
        val other = ArtistEntity(id = "UC3", name = "Vico")
        assertEquals(listOf(own, channel), OwnArtistFollow.toUnfollow("Vico C", listOf(other, channel, own, namesake)))
        assertEquals(emptyList<ArtistEntity>(), OwnArtistFollow.toUnfollow("<unknown>", listOf(channel)))
    }

    @Test
    fun `every place that shows an own artist says it`() {
        val tabs = main("ui/newui/AuraCloudPlayerTabs.kt")
        assertEquals("the grid and the search", 2, Regex("""below = .*AuraCloudFollowMark\(it\)""").findAll(tabs).count())
        assertTrue("the list", tabs.contains("songs + \" · \" + stringResource(if (followed) R.string.subscribed else R.string.not_subscribed)"))
        assertTrue(main("ui/newui/AuraContent.kt").contains("below?.invoke()"))
        assertTrue(main("ui/newui/AuraLibraryViewType.kt").contains("below = below,"))
        assertTrue(main("viewmodels/ArtistViewModel.kt").contains("database.isNameFollowed(it?.artist?.name.orEmpty())"))
        assertTrue(main("ui/menu/ArtistMenu.kt").contains("val isSubscribed = isSubscribedById || isSubscribedByName"))
    }

    @Test
    fun `it writes no follow of its own`() {
        val source = main("utils/OwnArtistFollow.kt")
        assertTrue(source.contains("toggleArtistFollow(it.id, it, shownFollowed = true)"))
        assertTrue("row 700", listOf("followedByUserAt", "insert(", "update(", "shownFollowed = false").none { it in source })
    }
}
