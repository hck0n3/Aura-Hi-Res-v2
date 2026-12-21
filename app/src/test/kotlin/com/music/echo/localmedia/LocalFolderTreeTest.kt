package iad1tya.echo.music.localmedia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-21: Biblioteca ▸ Local ▸ Carpetas, folder by folder. */
class LocalFolderTreeTest {

    private val tree = LocalFolderTree(
        mapOf(
            "a" to "Music/Rock/1985",
            "b" to "Music/Rock/1985",
            "c" to "Music/Rock",
            "d" to "Music/Pop",
            "e" to "Download",
        ),
    )

    @Test
    fun `the top lists the first folders with every song under them`() {
        val top = tree.level("")
        assertEquals(listOf("Download" to 1, "Music" to 4), top.subfolders.map { it.name to it.songCount })
        assertEquals(emptyList<String>(), top.songIds)
    }

    @Test
    fun `a folder lists its subfolders and the songs right inside it`() {
        val rock = tree.level("Music/Rock")
        assertEquals(listOf("Music/Rock/1985"), rock.subfolders.map { it.path })
        assertEquals(2, rock.subfolders.single().songCount)
        assertEquals(listOf("c"), rock.songIds)
    }

    @Test
    fun `folder names that differ only in case are one folder`() {
        val t = LocalFolderTree(mapOf("a" to "Music/Rock", "b" to "music/rock"))
        assertEquals(listOf(2), t.level("").subfolders.map { it.songCount })
        assertEquals(setOf("a", "b"), t.level("Music/Rock").songIds.toSet())
    }

    @Test
    fun `the view opens at the deepest folder all songs share`() {
        assertEquals("", tree.start())
        assertEquals("Music", LocalFolderTree(mapOf("a" to "Music/Rock", "b" to "Music/Pop")).start())
        assertEquals("Music/Rock", LocalFolderTree(mapOf("a" to "Music/Rock")).start())
        assertEquals("", LocalFolderTree(emptyMap()).start())
    }

    @Test
    fun `parent goes one folder up and stops at the top`() {
        assertEquals("Music", LocalFolderTree.parent("Music/Rock"))
        assertEquals("", LocalFolderTree.parent("Music"))
    }

    @Test
    fun `mediastore paths lose the storage volume`() {
        assertEquals("Music/Rock", LocalFolderTree.normalize("Music/Rock/", null))
        assertEquals("Music/Rock", LocalFolderTree.normalize(null, "/storage/emulated/0/Music/Rock/song.flac"))
        assertEquals("Music", LocalFolderTree.normalize(null, "/storage/1A2B-3C4D/Music/song.mp3"))
        assertNull(LocalFolderTree.normalize(null, null))
    }

    @Test
    fun `picked folder document ids give their folder`() {
        assertEquals("Music/Rock", LocalFolderTree.fromDocumentId("primary:Music/Rock/song.flac"))
        assertEquals("", LocalFolderTree.fromDocumentId("primary:song.flac"))
        assertNull(LocalFolderTree.fromDocumentId("no-colon"))
    }
}
