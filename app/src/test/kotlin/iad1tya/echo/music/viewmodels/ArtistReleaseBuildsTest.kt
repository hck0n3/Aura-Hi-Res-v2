package iad1tya.echo.music.viewmodels

import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistGuestBacklog
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.AppleMusicArtistPage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1288 (owner, point 16: «Álbumes que no están completos en YouTube Music: se mostrarán armados con las canciones encontradas una a
 * una»): the releases a «Ver todo» list found nothing for, built from their songs at its end as it is scrolled, a batch at a time, each
 * answer kept; and the wiring that keeps the artist page and the completion itself from building anything (rule 7).
 */
class ArtistReleaseBuildsTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun read(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    // Each test its own store: the answers are the process's.
    private fun candidate(id: Int, store: String = "mx") =
        ArtistReleaseBuilds.Candidate(ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, store, "$id")!!, "Release $id", "A", null, 2020)

    @Test
    fun `the backlog builds a batch at a time, keeps an unanswered release for later and never builds an answered one again`() = runBlocking {
        val list = ArtistReleaseBuilds.ownList("UCbuilds", "MPAD_test")
        ArtistReleaseBuilds.offer(list, "UCbuilds", (1..30).map(::candidate))
        val asked = ArrayList<String>()
        // Only release 20 is on YouTube Music; release 5 does not answer.
        val build: suspend (ArtistReleaseBuilds.Candidate) -> ArtistReleaseBuilds.Built = { release ->
            asked += release.key.id
            when (release.key.id) {
                "20" -> ArtistReleaseBuilds.Built(true, ArtistLists.tile(release.key, release.title, release.author, null, "2020"))
                "5" -> ArtistReleaseBuilds.Built(false, null)
                else -> ArtistReleaseBuilds.Built(true, null)
            }
        }
        val first = ArtistReleaseBuilds.next(list, build = build)
        assertEquals("one batch: a build went unanswered", 1, first.batches)
        assertEquals((1..ArtistGuestBacklog.BATCH).map { "$it" }, asked)
        assertTrue(first.found.isEmpty())
        assertFalse(first.more)
        assertTrue(ArtistReleaseBuilds.hasMore(list))
        asked.clear()
        val second = ArtistReleaseBuilds.next(list, build = build)
        assertEquals(listOf("Release 20"), second.found.map { it.title })
        assertEquals("the unanswered one first, again; the answered ones never", "5", asked.first())
        assertEquals(asked.size, asked.distinct().size)
        assertTrue(ArtistReleaseBuilds.answersOf("UCbuilds").values.filterNotNull().map { it.id } == listOf(ArtistLists.ID_PREFIX + "ar~mx~20"))
        // Offered again (the list opened again): an answered release is shown from its answer, with no build.
        ArtistReleaseBuilds.offer(list, "UCbuilds", listOf(candidate(20)))
        asked.clear()
        assertEquals(listOf("Release 20"), ArtistReleaseBuilds.next(list, build = build).found.map { it.title })
        assertTrue(asked.isEmpty())
        assertFalse(ArtistReleaseBuilds.hasMore(list))
        // An answer kept on the phone is one too.
        ArtistReleaseBuilds.restore(mapOf(candidate(99).key.value to ArtistCompletedData.GuestAnswer(null, 1L)))
        ArtistReleaseBuilds.offer(list, "UCbuilds", listOf(candidate(99)))
        assertTrue(ArtistReleaseBuilds.next(list, build = build).found.isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a sighting builds at most three batches with nothing, and a record keeps the store's kind of list`() = runBlocking {
        val list = ArtistReleaseBuilds.guestList("UCsighting")
        ArtistReleaseBuilds.offer(list, "UCsighting", (1..100).map { candidate(it, "us") })
        var built = 0
        val page = ArtistReleaseBuilds.next(list) { built++; ArtistReleaseBuilds.Built(true, null) }
        assertEquals(ArtistGuestBacklog.MAX_EMPTY_BATCHES, page.batches)
        assertEquals(ArtistGuestBacklog.MAX_EMPTY_BATCHES * ArtistGuestBacklog.BATCH, built)
        assertFalse(page.more)
        assertEquals("sr~-~abc", ArtistReleaseBuilds.keyOf("sp:abc", "mx")?.value)
        assertEquals("dz~-~12", ArtistReleaseBuilds.keyOf("dz:12", "mx")?.value)
        assertEquals("ar~mx~12", ArtistReleaseBuilds.keyOf("12", "mx")?.value)
        assertTrue(ArtistExtraSources.isVariousArtistsRecord(AppleMusicArtistPage.Album("1", "Navidad", "Various Artists")))
        assertTrue(ArtistExtraSources.isVariousArtistsRecord(AppleMusicArtistPage.Album("sp:1", "Navidad", "Varios Artistas", leadArtists = listOf("Varios Artistas"))))
        assertFalse(ArtistExtraSources.isVariousArtistsRecord(AppleMusicArtistPage.Album("2", "Colaboración", "Otro Artista & Él")))
    }

    @Test
    fun `review - answers given before are no batches, and a release that cannot be read goes last and is left after two tries`() = runBlocking {
        // 40 releases answered «none» before (kept on the phone), then one that is on YouTube Music: found in the first page.
        val list = ArtistReleaseBuilds.ownList("UCmemo", "MPAD_memo")
        ArtistReleaseBuilds.restore((1..40).associate { candidate(it, "fr").key.value to ArtistCompletedData.GuestAnswer(null, 1L) })
        ArtistReleaseBuilds.offer(list, "UCmemo", (1..41).map { candidate(it, "fr") })
        val asked = ArrayList<String>()
        val first = ArtistReleaseBuilds.next(list) { release ->
            asked += release.key.id
            ArtistReleaseBuilds.Built(true, ArtistLists.tile(release.key, release.title, release.author, null, "2020"))
        }
        assertEquals(listOf("Release 41"), first.found.map { it.title })
        assertEquals(listOf("41"), asked)
        assertEquals(1, first.batches)
        // Release 1's tracklist cannot be read: the rest of the batch and the next one go on, it is not asked twice in a page.
        val unread = ArtistReleaseBuilds.guestList("UCunread")
        ArtistReleaseBuilds.offer(unread, "UCunread", (1..14).map { candidate(it, "de") })
        asked.clear()
        val build: suspend (ArtistReleaseBuilds.Candidate) -> ArtistReleaseBuilds.Built = { release ->
            asked += release.key.id
            when (release.key.id) {
                "1" -> ArtistReleaseBuilds.Built(false, null, unreadable = true)
                "14" -> ArtistReleaseBuilds.Built(true, ArtistLists.tile(release.key, release.title, release.author, null, "2020"))
                else -> ArtistReleaseBuilds.Built(true, null)
            }
        }
        val page = ArtistReleaseBuilds.next(unread, build = build)
        assertEquals(listOf("Release 14"), page.found.map { it.title })
        assertEquals(2, page.batches)
        assertEquals(1, asked.count { it == "1" })
        assertTrue(ArtistReleaseBuilds.hasMore(unread))
        asked.clear()
        // Second review: alone in its batch, nothing proves the network answered — the page stops and nothing is counted.
        val alone = ArtistReleaseBuilds.next(unread, build = build)
        assertTrue(alone.found.isEmpty())
        assertFalse(alone.more)
        assertEquals(listOf("1"), asked)
        assertTrue("not counted without an answer", ArtistReleaseBuilds.hasMore(unread))
        // With another release answered in its batch: its second failed read, left for the process.
        ArtistReleaseBuilds.offer(unread, "UCunread", listOf(candidate(1, "de"), candidate(15, "de")))
        asked.clear()
        assertTrue(ArtistReleaseBuilds.next(unread, build = build).found.isEmpty())
        assertEquals(listOf("1", "15"), asked)
        assertFalse("left after its second failed read", ArtistReleaseBuilds.hasMore(unread))
        ArtistReleaseBuilds.offer(unread, "UCunread", listOf(candidate(1, "de")))
        asked.clear()
        ArtistReleaseBuilds.next(unread, build = build)
        assertTrue("not again this process", asked.isEmpty())
    }

    @Test
    fun `second review - offline, a page reads one batch and stops, and no release is given up for it`() = runBlocking {
        val list = ArtistReleaseBuilds.ownList("UCoffline", "MPAD_offline")
        val asked = ArrayList<String>()
        val offline: suspend (ArtistReleaseBuilds.Candidate) -> ArtistReleaseBuilds.Built = { asked += it.key.id; ArtistReleaseBuilds.Built(false, null, unreadable = true) }
        repeat(2) {
            ArtistReleaseBuilds.offer(list, "UCoffline", (1..30).map { candidate(it, "pt") })
            asked.clear()
            val page = ArtistReleaseBuilds.next(list, build = offline)
            assertEquals(1, page.batches)
            assertEquals((1..ArtistGuestBacklog.BATCH).map { "$it" }, asked)
            assertFalse(page.more)
        }
        // Back online: the same releases are built (none was given up), the first one first.
        asked.clear()
        ArtistReleaseBuilds.next(list) { asked += it.key.id; ArtistReleaseBuilds.Built(true, null) }
        assertEquals("1", asked.first())
    }

    @Test
    fun `second review - what is written to the phone is the page's answers, even if a bound cleared them meanwhile`() = runBlocking {
        val list = ArtistReleaseBuilds.ownList("UCsnapshot", "MPAD_snapshot")
        ArtistReleaseBuilds.offer(list, "UCsnapshot", listOf(candidate(1, "nl"), candidate(2, "nl")))
        var written: Map<String, YTItem?> = emptyMap()
        ArtistReleaseBuilds.next(list, onAnswered = { _, answers -> written = answers }) { release ->
            // While release 2 is built, 201 other artists are opened: the process's answers are cleared.
            if (release.key.id == "2") (0..200).forEach { ArtistReleaseBuilds.firstRead("UCsnap$it") }
            ArtistReleaseBuilds.Built(true, null)
        }
        assertEquals(setOf(candidate(1, "nl").key.value, candidate(2, "nl").key.value), written.keys)
    }

    @Test
    fun `review - past 200 artists the process forgets its answers, read again from the phone`() = runBlocking {
        val list = ArtistReleaseBuilds.ownList("UCbound", "MPAD_bound")
        ArtistReleaseBuilds.restore(mapOf(candidate(1, "it").key.value to ArtistCompletedData.GuestAnswer(null, 1L)))
        (0..200).forEach { ArtistReleaseBuilds.firstRead("UCbound$it") }
        ArtistReleaseBuilds.offer(list, "UCbound", listOf(candidate(1, "it")))
        var built = 0
        ArtistReleaseBuilds.next(list) { built++; ArtistReleaseBuilds.Built(true, null) }
        assertEquals(1, built)
        assertTrue(ArtistReleaseBuilds.firstRead("UCbound0"))
    }

    @Test
    fun `only the Ver todo lists build, from what their searches answered with nothing, the page's own check untouched`() {
        val builds = read("viewmodels/ArtistReleaseBuilds.kt")
        assertTrue(builds.contains("const val CHECK_TRACKS = 3"))
        assertTrue(builds.contains("for (upTo in 1..CHECK_TRACKS) {"))
        assertTrue(builds.contains("val batch = synchronized(entry.pending) { entry.pending.filter { it.key.value !in tried }.take(ArtistGuestBacklog.BATCH) }"))
        // Review: a throttled search of the uploads pass keeps its earlier row — not «none» for a week.
        assertTrue(builds.contains("if (state.failed || state.stalled || ArtistListResolver.unanswered(key, CHECK_TRACKS)) return Built(false, null)"))
        assertTrue(read("viewmodels/ArtistListResolver.kt").contains("synchronized(entry) { entry.recheck.any { it < upTo } }"))
        assertTrue(read("ui/screens/artist/ArtistExtraSources.kt").contains("const val BUILT_CHECK_TRACKS = 1"))
        val items = read("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(items.contains("val builds = missing.filter { reconKey(it) in answered && reconKey(it) !in emitted }"))
        // Review: answered only when both searches did (offline is no «nothing»); the album's own tracks, never the single's; one store.
        assertTrue(items.contains("if (albumSearch.isSuccess && playlistSearch.isSuccess) answered.add(key)"))
        assertTrue(items.contains("val apple = buildHitFor(title, itunesMeta.filter { it.collectionId?.let(storeOfRelease::containsKey) == true }, isSinglesSection)"))
        // Second review: the memoized answers read once, so a bound meanwhile never drops a tile.
        assertTrue(builds.contains("val known = entry.pending.mapNotNull { candidate -> answers[candidate.key.value]?.let { candidate to it } }"))
        assertTrue(items.contains("            .awaitAll()\n            // Review: in the stores' order"))
        assertTrue(items.contains(".onEach { (store, hits) -> hits.forEach { hit -> hit.collectionId?.let { storeOfRelease.putIfAbsent(it, store) } } }"))
        // The completion only lists them: nothing is built before the list's end is in sight.
        val completion = items.substringAfter("private suspend fun buildCompleteDiscography(").substringBefore("private suspend fun <T> withBudget(")
        assertFalse(completion.contains("nextBuilds(") || completion.contains("ArtistReleaseBuilds.build("))
        assertTrue(items.contains("                if (continuation == ArtistReleaseBuilds.MORE) {\n                    loadBuildMore()\n"))
        // The «Aparece en» list builds only once its records' backlog is over, only records row 1239 accepted and answered «none».
        assertTrue(items.contains("if (guestEntry?.records != true || ArtistGuestBacklog.hasMore(id)) return null"))
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains(".filter { appleMatchMemo.lookup(ArtistExtraSources.appearsMemoKey(records.store, it.appleId))?.let { answer -> answer.match == null } == true }"))
        assertTrue(page.contains(".filterNot(ArtistExtraSources::isVariousArtistsRecord)"))
        // Never from the artist page itself (rule 7): its pass, its screen.
        val instance = page.substringBefore("    companion object {")
        assertFalse(instance.contains("nextBuilds(") || instance.contains("offerGuestBuilds(") || instance.contains("ArtistReleaseBuilds.build("))
        assertFalse(read("ui/screens/artist/ArtistExtraSources.kt").contains("ArtistReleaseBuilds"))
        val screen = read("ui/newui/AuraArtistScreen.kt")
        assertFalse(screen.contains("nextBuilds(") || screen.contains("ArtistReleaseBuilds.build("))
        // Kept a week with the page's copy, never lost by its rewrite.
        assertTrue(page.contains("kept?.builtAnswers.orEmpty(), ArtistReleaseBuilds.answersOf(id), System.currentTimeMillis(),"))
        assertTrue(items.contains("Timber.tag(TAG).i(\"RELEASES_TO_BUILD %d\", builds.size)"))
    }
}
