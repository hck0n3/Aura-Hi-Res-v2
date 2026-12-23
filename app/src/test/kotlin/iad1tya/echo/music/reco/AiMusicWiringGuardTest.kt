package iad1tya.echo.music.reco

import iad1tya.echo.music.playlistimport.AiPlaylistGenerator
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2140: every place where Aura chooses music by itself leaves AI music out, and none where the user chooses it. */
class AiMusicWiringGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the smart queue leaves it out of its own batches only`() {
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (strictNoRepeat && artistLock == null) withoutAiMusic(kept, \"queue\") else kept"))
        assertTrue(service.contains(".let { radio -> withoutAiMusic(radio, \"tap\", TAP_AI_WAIT_MS, laneStatus.items[split - 1].metadata) }"))
        assertTrue(service.contains("withoutAiMusic(tail, \"radio\", iad1tya.echo.music.reco.AiMusic.SILENT_WAIT_MS"))
        assertTrue(service.contains("val pool = withoutAiMusic("))
        // an AI artist the user plays himself goes on, and the music never stops for it
        assertTrue(service.contains("keepIfNothingLeft = playsAi,"))
        val filter = service.substringAfter("private suspend fun withoutAiMusic(")
        assertTrue(filter.indexOf("AiMusic.learn(this, asked, waitMs)") in 0 until filter.indexOf("val playsAi = "))
        // the filter may wait on the network: a chip reads what is playing after it, or it would remove that song
        val chip = service.substringAfter("STYLE_GATE chip: nothing keeps the queue's faith").substringBefore("rememberSmartTail(toAppend)")
        assertTrue(chip.indexOf("gated.orderedByTaste(") in 0 until chip.indexOf("val liveIndex = player.currentMediaItemIndex"))
    }

    @Test
    fun `requests, mixes, lists and Home leave it out`() {
        val request = main("playlistimport/AiPlaylistGenerator.kt")
        assertTrue(request.contains("val aiWanted = context == null || iad1tya.echo.music.reco.AiMusic.asksForAi(prompt)"))
        assertTrue(request.contains("if (context == null || aiWanted || effectiveSolo != null || pool.isEmpty()) return"))
        for (site in listOf("request_ai", "request_radio")) assertTrue(site, request.contains("\"$site\""))
        val uses = mapOf(
            "viewmodels/LocalPlaylistViewModel.kt" to 1,
            "viewmodels/LikedSmartMixViewModel.kt" to 1,
            "reco/WeeklyDiscoveryWorker.kt" to 2,
            "reco/AutoRecoPlaylistWorker.kt" to 3,
            "viewmodels/DiscoveryViewModel.kt" to 1,
            "ui/newui/AuraTopPicksSource.kt" to 1,
        )
        for ((file, n) in uses) assertEquals(file, n, Regex("AiMusic\\.without\\(").findAll(main(file)).count())
        val home = main("viewmodels/HomeViewModel.kt")
        assertTrue(home.contains("aiMusic.isAi(item) || when (item) {"))
        assertTrue(home.contains("AiMusic.knowledge(context)"))
        // «Para ti»: the local list, YouTube's similar songs and the last song's related
        assertTrue(home.contains(".rested(\"quickPicks\") { it.id }.withoutKnownAi()"))
        assertTrue(home.contains("ytSimilarSongs.retainAll(ytSimilarSongs.withoutKnownAi().toSet())"))
        assertTrue(home.contains(".shuffled(Random(daySeed))\n                        .withoutKnownAi()"))
        // what the user already played stays
        assertTrue(home.contains("listenAgain = y.listenAgain.filterDisliked(d, judgeAi = false),"))
    }

    /** Row 2210: 1 of 60 was dropped, and 33 of the same 60 three seconds later: the answers did not arrive in time. */
    @Test
    fun `a request asks as it finds, refills between its steps, and leaves the unanswered for last`() {
        val request = main("playlistimport/AiPlaylistGenerator.kt")
        val search = request.substringAfter("private suspend fun searchFallbackPlaylist(").substringBefore("private data class SearchOutcome(")
        val absorb = search.substringAfter("fun absorb(items: List<SongItem>) {").substringBefore("suspend fun dropAi(")
        assertTrue(absorb.contains("AiMusic.prefetch(context, pool.drop(before)"))
        // before each source that only runs while there is room
        assertEquals(8, Regex("(?<!fun )dropAiBetweenSteps\\(\\)").findAll(search).count())
        assertTrue(search.contains("if (pool.size >= POOL_TARGET) dropAiBetweenSteps()"))
        assertTrue("never past the steps' own deadline", search.contains("minOf(aiWaitLeft, searchDeadline - from).coerceAtLeast(0L)"))
        val last = search.indexOf("dropAi((GATE_WAIT_MS")
        assertTrue(last in 0 until search.indexOf("MusicRequestStyleGate.judgeWithFallback("))
        assertTrue("AI only when nothing else was found, and once", search.contains("if (pool.isNotEmpty() || pinned != null) return\n            pool.addAll(aiLeftOut)\n            aiLeftOut.clear()"))
        val rescue = search.indexOf("if (pool.isEmpty() && aiLeftOut.isNotEmpty()) {\n            onlyAiWasFound()")
        assertTrue("after the faith check, before the years", rescue in search.indexOf("MUSIC_REQUEST faith pending=") until search.indexOf("MusicRequestEra.select("))
        assertTrue("the same checks as every song", search.indexOf("checkEachSong(if (eraRange == null) GATE_WAIT_MS else 0L)") > rescue)
        assertTrue("and in time for the years", AiPlaylistGenerator.SEARCH_STEPS_BUDGET_MS + 2 * AiPlaylistGenerator.GATE_WAIT_MS < AiPlaylistGenerator.MUSIC_REQUEST_SEARCH_BUDGET_MS)
        assertEquals(2, Regex("dropAiBetweenSteps\\(\\)\n +if \\(verified\\(\\) < target\\)").findAll(search).count())
        assertTrue("a list of AI songs is not enough", search.contains("fun verified(): Int = pool.count { it.id in styleVerified }"))
        // once before the checks, which an empty pool skips, once after the last answers, and once when the checks left nothing
        val refills = Regex("(?<!fun )onlyAiWasFound\\(\\)").findAll(search).map { it.range.first }.toList()
        assertEquals(3, refills.size)
        assertTrue(refills[0] < search.indexOf("if (context != null && pool.isNotEmpty()) {"))
        assertTrue(refills[1] in last until search.indexOf("MusicRequestStyleGate.judgeWithFallback("))
        assertTrue("the years keep their order", search.contains("effectiveSolo == null && !newestFirst && eraRange == null) {"))
        val order = search.indexOf("pool.sortBy { if (known.isAnswered(")
        assertTrue(order in last until search.indexOf("MusicRequestRanking.pick("))
    }

    @Test
    fun `sixty notes come in two rounds, not in twelve`() {
        val parallel = Regex("PARALLEL = (\\d+)").find(main("reco/AiMusic.kt"))!!.groupValues[1].toInt()
        val http = File(root, "innertube/src/main/kotlin/com/music/innertube/InnerTube.kt").readText()
        val perHost = Regex("maxRequestsPerHost = (\\d+)").find(http)!!.groupValues[1].toInt()
        assertTrue(parallel >= AiMusic.MAX_ASKED / 2)
        assertTrue("the notes never take every connection to YouTube", perHost >= parallel + 5)
        assertTrue("what another batch was told is not asked again", main("reco/AiMusic.kt").contains("if (notes != null) store(context)\n        val before = knowledge(context)"))
    }

    @Test
    fun `the artists of everything the user saved are his, those of Aura's own lists are not`() {
        val dao = main("db/DatabaseDao.kt").substringBefore("suspend fun ownArtists").takeLast(1_400)
        for (part in listOf("followedByUserAt IS NOT NULL", "s.liked = 1", "s.inLibrary IS NOT NULL", "s.isDownloaded = 1", "playlist_song_map", "album_artist_map")) {
            assertTrue(part, dao.contains(part))
        }
        val workers = listOf("reco/AutoRecoPlaylistWorker.kt", "reco/WeeklyDiscoveryWorker.kt", "releaseradar/RadarPlaylist.kt")
            .map { Regex("PLAYLIST_ID = \"(\\w+)\"").find(main(it))!!.groupValues[1] }
        for (id in workers) assertTrue(id, dao.contains("'$id'"))
        assertTrue(dao.contains("NOT LIKE 'LP${iad1tya.echo.music.db.entities.PlaylistEntity.AURA_ID_MARK}%'"))
    }

    @Test
    fun `what the user searches is not judged`() {
        for (file in listOf("viewmodels/OnlineSearchViewModel.kt", "viewmodels/LiveSearchViewModel.kt", "viewmodels/ArtistViewModel.kt", "viewmodels/AlbumViewModel.kt")) {
            assertFalse(file, main(file).contains("AiMusic"))
        }
    }

    @Test
    fun `the list holds channel ids only, and none of a real artist`() {
        val ids = File(root, "app/src/main/assets/ai_artists.txt").readLines().filter { it.isNotBlank() }
        assertTrue("list lost: ${ids.size}", ids.size >= 3_000)
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { Regex("UC[A-Za-z0-9_-]{22}").matches(it) })
        // Measured 2026-12-23 on YouTube Music: Ed Sheeran, Bad Bunny, Christian Nodal, Marcos Witt, Redimi2, Christine D'Clario, Aventura
        val real = listOf(
            "UClmXPfaYhXOYsNn_QUyheWQ", "UCiY3z8HAGD6BlSNKVn2kSvQ", "UC_nxbep6wWeIEVb1UKn4euw", "UC3mtHD1HICCpqgEfPVN5qoA",
            "UCe7tFgYMzJv5NSzHGLQMemg", "UCqYNJskchMbyNYkr3i86eAw", "UCDaQK4nrsvz27YzufrhJfgg",
        )
        assertEquals(emptyList<String>(), real.filter { it in ids })
        // Row 2210: human artists with YouTube's AI note on some of their clips: Millonario, Miguel Gallardo, Olga Tañón, Los Cadetes
        // De Linares, Panam Percy Paul, Luther Barnes
        val withAiClips = listOf(
            "UCGMXCDQwW6T_02_c-let9oQ", "UCytPN214l5qwIUu9hYdPaOA", "UCjwWnt9K3CXTZVj2o85ZeAA", "UCczkRfTxw-0es8dOumHTyLQ",
            "UC_zVnftCD71IsO3KXIgFjrg", "UCunkbnUPDH-fv3Izv-_TBIw",
        )
        assertEquals(emptyList<String>(), withAiClips.filter { it in ids })
        assertFalse("Lumipa Mc: AI clips over his own songs, since 2020", "UCdeJDSaEOLiTwvk2YG3kpVA" in ids)
        assertFalse("Antonio Neal: marked songs now, but releases since 1999", "UCRssLTlVgdCte5XyT2FkivQ" in ids)
        // registro37: the artist of most of «country cristiano en español», whose songs carry no note (15 of its 19 videos do, and YouTube shows it among AI artists)
        assertTrue("UCyxSBq4dOhqhZs-N5DDkfcQ" in ids)
        // and the known AI acts are there
        for (ai in listOf("UCi5lJ9LflY1Pn05ArHyQxEA", "UCTH2Iy0erLYQSPRILNaG2sg", "UCg7vw1Vm0kn1PHI8SXpac1A")) assertTrue(ai, ai in ids)
    }
}
