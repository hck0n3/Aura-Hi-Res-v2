package iad1tya.echo.music.utils

import iad1tya.echo.music.db.entities.ArtistEntity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2330 (owner 2026-12-27): «que los artistas de la nube muestren si está o no suscrito, al igual que el contenido local». */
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
    fun `a tap takes back the own rows of that name and its one channel`() {
        val own = ArtistEntity(id = "LOCAL_ARTIST_1", name = "Vico C", isLocal = true)
        val page = ArtistEntity(id = "UC1", name = "VICO C", channelId = "UC9")
        val channel = ArtistEntity(id = "UC9", name = "Vico C")
        val other = ArtistEntity(id = "UC3", name = "Vico")
        assertEquals(listOf(own, page), OwnArtistFollow.toUnfollow(own, listOf(other, page, own, channel), null))
        val generated = ArtistEntity(id = "LAabc", name = "Vico C")
        assertEquals(listOf(generated, page), OwnArtistFollow.toUnfollow(own, listOf(generated, page), null))
    }

    @Test
    fun `of two artists with one name none is unfollowed at random`() {
        val own = ArtistEntity(id = "LOCAL_ARTIST_1", name = "Vico C", isLocal = true)
        val one = ArtistEntity(id = "UC1", name = "Vico C")
        val two = ArtistEntity(id = "UC2", name = "Vico C")
        assertEquals(emptyList<ArtistEntity>(), OwnArtistFollow.toUnfollow(own, listOf(one, two), null))
        assertEquals(listOf(two), OwnArtistFollow.toUnfollow(own, listOf(one, two), "UC2"))
    }

    @Test
    fun `the unknown artist's own follow can always be taken back`() {
        val unknown = ArtistEntity(id = "LOCAL_ARTIST_0", name = "<unknown>", isLocal = true)
        assertEquals(listOf(unknown), OwnArtistFollow.toUnfollow(unknown, listOf(unknown, ArtistEntity(id = "UC1", name = "<unknown>")), null))
    }

    @Test
    fun `a follow taken back is followed again on the same channel`() {
        val tap = main("utils/OwnArtistFollow.kt").substringAfter("fun MusicDatabase.toggleOwnArtistFollow(")
        assertTrue(tap.indexOf("OwnArtistFollow.takenBack[it]") in 0 until tap.indexOf("CloudStreamingLink.artistId(own.name)"))
        assertTrue(main("ui/menu/ArtistMenu.kt").contains("isSubscribed || OwnArtistFollow.canFollowAgain(artist.artist.name)"))
        for (path in listOf("ui/menu/ArtistMenu.kt", "viewmodels/ArtistViewModel.kt")) assertTrue(path, main(path).contains("database.toggleOwnArtistFollow("))
        assertTrue("leaving the page keeps the tap", main("viewmodels/ArtistViewModel.kt").contains("(if (own) context.applicationScope else viewModelScope).launch(Dispatchers.IO) {"))
    }

    @Test
    fun `every place that shows an own artist says it`() {
        val tabs = main("ui/newui/AuraCloudPlayerTabs.kt")
        assertEquals("the grid and the search", 2, Regex("""below = \{ AuraCloudFollowMark\(""").findAll(tabs).count())
        assertTrue("the list", tabs.contains("songs + \" · \" + stringResource(if (followed) R.string.subscribed else R.string.not_subscribed)"))
        assertTrue(main("ui/newui/AuraContent.kt").contains("below?.invoke()"))
        assertTrue(main("ui/newui/AuraLibraryViewType.kt").contains("below = below,"))
        assertTrue(main("viewmodels/ArtistViewModel.kt").contains("database.isNameFollowed(it?.artist?.name.orEmpty())"))
        assertTrue(main("ui/menu/ArtistMenu.kt").contains("val isSubscribed = isSubscribedById || isSubscribedByName"))
    }

    @Test
    fun `it writes no follow of its own`() {
        val source = main("utils/OwnArtistFollow.kt")
        assertTrue(source.contains("toggleArtistFollow(channel.id, channel, shownFollowed = false)"))
        assertTrue("row 700", listOf("followedByUserAt", "insert(", "update(").none { it in source })
    }
}
