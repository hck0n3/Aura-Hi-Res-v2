package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import iad1tya.echo.music.releaseradar.FollowedReleaseSave.Have

/**
 * Registry row 1268 — owner 2026-12-14: a NEW option, OFF by default, «Guardar en mi Biblioteca los estrenos de los artistas que sigo».
 * Each radar pass saves the followed artists' new releases through «Guardar al estrenarse»'s own save; never twice, never removing.
 */
class FollowedReleaseSaveTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val since = LocalDate.of(2026, 11, 10)

    private fun row(
        playId: String,
        day: LocalDate = today.minusDays(1),
        source: String = "spotify",
        artistId: String = "UCx",
        artist: String = "Artist",
        title: String = "Title $playId",
        type: String = ReleaseRadarMatching.TYPE_ALBUM,
    ) = ReleaseRadarItem(
        id = "artist|$playId", artistId = artistId, title = title, artist = artist, type = type,
        releaseDate = day.atStartOfDay(), source = source, playId = playId, fetchedAt = today.atStartOfDay(),
    )

    private fun due(
        rows: List<ReleaseRadarItem>,
        handled: Set<String> = emptySet(),
        disliked: Set<String> = emptySet(),
        followedOn: Map<String, LocalDate> = mapOf("UCx" to since.minusDays(30)),
        provenSince: java.time.LocalDateTime = since.atStartOfDay(),
    ) = FollowedReleaseSave.due(rows, since, followedOn, handled, provenSince, { it.playId in disliked }).map { it.playId }

    @Test
    fun `only exact-dated releases out since the option was turned on`() {
        val rows = listOf(
            row("MPREb_new"),
            row("MPREb_apple", source = "apple"),
            row("MPREb_onTheDay", day = since),
            row("MPREb_before", day = since.minusDays(1)),
            row("MPREb_yearOnly", source = ReleaseRadarRetention.SOURCE_YT),
            row(""),
        )
        assertEquals(listOf("MPREb_new", "MPREb_apple", "MPREb_onTheDay"), due(rows))
    }

    @Test
    fun `a release the radar finds weeks late is still saved`() {
        // Out 20 days before this pass, found only now (rotating share of many artists, a delayed weekly pass).
        assertEquals(listOf("MPREb_late"), due(listOf(row("MPREb_late", day = today.minusDays(20)))))
    }

    @Test
    fun `an artist followed later does not bring his earlier records`() {
        val followed = mapOf("UCnew" to today.minusDays(2))
        val rows = listOf(
            row("MPREb_backlog", day = today.minusDays(10), artistId = "UCnew"),
            row("MPREb_fresh", day = today.minusDays(1), artistId = "UCnew"),
            row("MPREb_other", day = today.minusDays(10), artistId = ""),
        )
        assertEquals(listOf("MPREb_fresh", "MPREb_other"), due(rows, followedOn = followed))
    }

    @Test
    fun `an artist unfollowed in Aura brings nothing more, a Spotify follow goes by the day it was turned on`() {
        val rows = listOf(
            row("MPREb_unfollowed", artistId = "UCgone"),
            row("MPREb_spotifyOnly", artistId = ""),
            row("MPREb_followed", artistId = "UCx"),
        )
        assertEquals(listOf("MPREb_spotifyOnly", "MPREb_followed"), due(rows))
    }

    @Test
    fun `never twice, never one taken out again, never a hidden one`() {
        val rows = listOf(row("MPREb_a"), row("MPREb_a"), row("MPREb_b"), row("MPREb_c"))
        assertEquals(listOf("MPREb_a"), due(rows, handled = setOf("MPREb_b"), disliked = setOf("MPREb_c")))
        assertEquals(setOf("MPREb_a"), FollowedReleaseSave.keep(setOf("MPREb_a", "MPREb_gone"), rows))
    }

    @Test
    fun `only a row stored once the identity proof existed`() {
        val proof = today.minusDays(3).atStartOfDay()
        val rows = listOf(row("MPREb_after"), row("MPREb_before").copy(fetchedAt = proof.minusMinutes(1)))
        assertEquals(listOf("MPREb_after"), due(rows, provenSince = proof))
    }

    private fun facts(songs: Int, year: Int? = today.year, artists: List<String> = listOf("Bad Bunny"), ids: List<String> = emptyList()) =
        FollowedReleaseSave.AlbumFacts(artists, ids, year, songs)

    @Test
    fun `another edition of the same release is the same, a single never stands for the album`() {
        val row = row("MPREb_clean", artist = "Bad Bunny", title = "Nadie Sabe")
        assertTrue(FollowedReleaseSave.sameRelease(row, facts(5), facts(5)))
        // Fifth review: a YouTube clean edition can lack songs (14 against 16), a stored count is never updated: still the same.
        assertTrue(FollowedReleaseSave.sameRelease(row, facts(16), facts(14)))
        // Third review (d), restored by the sixth: a single of 2 or 3 songs or an EP of 5 never stands for the album of 12.
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(5)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(2)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(3)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(5), facts(12)))
        assertTrue(FollowedReleaseSave.sameRelease(row, facts(1), facts(1)))
        assertTrue(FollowedReleaseSave.sameRelease(row, facts(24), facts(20)))
        assertTrue("his channel is enough", FollowedReleaseSave.sameRelease(row.copy(artistId = "UCbb"), facts(12), facts(12, artists = listOf("BB"), ids = listOf("UCbb"))))
        assertTrue("or a channel of the row's YouTube album", FollowedReleaseSave.sameRelease(row, facts(12, ids = listOf("UCyt")), facts(12, artists = listOf("BB"), ids = listOf("UCyt"))))
        assertTrue("an unknown count or year is no difference", FollowedReleaseSave.sameRelease(row, facts(0), facts(12, year = null)))
        // A single «X» (one song) never stands for the album «X», nor the album for it; another year, another artist, never.
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(1)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(1), facts(12)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(12, year = today.year - 1)))
        assertFalse(FollowedReleaseSave.sameRelease(row, facts(12), facts(12, artists = listOf("Rosalía"))))
        assertTrue("the row's page without a year: the release's own", FollowedReleaseSave.sameRelease(row, facts(12, year = null), facts(12, year = today.minusDays(1).year)))
    }

    @Test
    fun `titles are compared in every script, without the guest credit, version kept`() {
        val key = FollowedReleaseSave::titleKey
        assertNotEquals(key("사랑 (Japanese ver.)"), key("이별 (Japanese ver.)"))
        assertTrue(key("봄날").isNotBlank())
        assertEquals(key("Instagram"), key("Instagram (feat. Blessd & Wisin)"))
        assertEquals(key("Instagram"), key("Instagram [ft. Wisin]"))
        assertEquals(key("NADIE SABE"), key("Nadie Sabe - Single"))
        assertEquals(key("Nadie Sabe"), key("Nadie Sabe (Explicit)"))
        assertNotEquals(key("X"), key("X (Remix)"))
        assertNotEquals(key("X"), key("X (Live)"))
        assertNotEquals(key("X"), key("X (Acoustic)"))
    }

    private fun lib(id: String, title: String, facts: FollowedReleaseSave.AlbumFacts, local: Boolean = false) =
        FollowedReleaseSave.LibraryAlbum(id, title, facts, local)

    private val unknown = FollowedReleaseSave.AlbumFacts(emptyList(), emptyList(), null, 0)

    @Test
    fun `only library albums of the row's title are compared - the store's or YouTube's - never its own album`() {
        val library = FollowedReleaseSave.libraryByTitle(
            listOf(
                lib("MPREb_explicit", "NADIE SABE", facts(22)),
                lib("MPREb_clean", "Nadie Sabe", facts(22)),
                // A Spotify import: no artist, no year, no song count (its page is read before deciding).
                lib("MPREb_import", "Nadie Sabe", unknown),
                lib("MPREb_ko", "사랑 (Japanese ver.)", facts(1)),
                lib("MPREb_ig", "Instagram", facts(1)),
                lib("MPREb_dots", "...", facts(1)),
            ),
        )
        assertTrue("a title with no letter gives none", library.keys.none { it.isBlank() })
        val copies = FollowedReleaseSave.copiesOf(row("MPREb_clean", artist = "Bad Bunny", title = "Nadie Sabe"), null, library)
        assertEquals(listOf("MPREb_explicit", "MPREb_import"), copies.map { it.id })
        assertFalse(FollowedReleaseSave.needsPage(copies[0]))
        assertTrue(FollowedReleaseSave.needsPage(copies[1]))
        assertTrue(FollowedReleaseSave.copiesOf(row("MPREb_other", title = "Otro"), null, library).isEmpty())
        // Fifth review: «이별 (Japanese ver.)» is not «사랑 (Japanese ver.)»; «사랑 (Japanese ver.)»'s copy is found.
        assertTrue(FollowedReleaseSave.copiesOf(row("MPREb_new", title = "이별 (Japanese ver.)"), null, library).isEmpty())
        assertEquals(listOf("MPREb_ko"), FollowedReleaseSave.copiesOf(row("MPREb_new", title = "사랑 (Japanese ver.)"), null, library).map { it.id })
        // Apple's title with its guest credit finds YouTube's «Instagram»; so does a store title YouTube writes otherwise, by its page.
        assertEquals(listOf("MPREb_ig"), FollowedReleaseSave.copiesOf(row("MPREb_new", title = "Instagram (feat. Blessd & Wisin)"), null, library).map { it.id })
        assertTrue(FollowedReleaseSave.copiesOf(row("MPREb_new", title = "Insta"), null, library).isEmpty())
        assertEquals(listOf("MPREb_ig"), FollowedReleaseSave.copiesOf(row("MPREb_new", title = "Insta"), "Instagram", library).map { it.id })
    }

    /** A page read in a test: the facts given, else not read (a 404 or any other failure: tenth review, the same doubt). */
    private fun read(pages: Map<String, FollowedReleaseSave.AlbumFacts>, id: String): FollowedReleaseSave.AlbumFacts? = pages[id]

    @Test
    fun `the first copy that is the release ends the search, and a page is read only when the library cannot tell`() {
        val row = row("MPREb_new", artist = "Bad Bunny", title = "Nadie Sabe")
        val reads = ArrayList<String>()
        fun have(copies: List<FollowedReleaseSave.LibraryAlbum>, pages: Map<String, FollowedReleaseSave.AlbumFacts> = emptyMap()) =
            FollowedReleaseSave.haveCopy(row, facts(22), copies) { id -> reads += id; read(pages, id) }
        // Lazy: a matching copy first, the import after it is never read.
        assertEquals(Have.YES, have(listOf(lib("MPREb_explicit", "Nadie Sabe", facts(22)), lib("MPREb_import", "Nadie Sabe", unknown))))
        assertTrue(reads.isEmpty())
        // The import is read; once it is the release, the next one is not.
        assertEquals(Have.YES, have(listOf(lib("MPREb_import", "Nadie Sabe", unknown), lib("MPREb_import2", "Nadie Sabe", unknown)), mapOf("MPREb_import" to facts(22))))
        assertEquals(listOf("MPREb_import"), reads)
        reads.clear()
        // An album of the device's files: never read; his → had, another artist's → not a copy.
        assertEquals(Have.YES, have(listOf(lib("local1", "Nadie Sabe", facts(0, year = null), local = true))))
        assertEquals(Have.YES, have(listOf(lib("local4", "Nadie Sabe", facts(21), local = true))))
        // Sixth review: by its tags too — a one-song FLAC «X» or a 2014 local record of the title is not the new album.
        assertEquals(Have.NO, have(listOf(lib("local5", "Nadie Sabe", facts(1), local = true))))
        assertEquals(Have.NO, have(listOf(lib("local6", "Nadie Sabe", facts(22, year = 2014), local = true))))
        assertEquals(Have.NO, have(listOf(lib("local2", "Nadie Sabe", facts(0, year = null, artists = listOf("Otro")), local = true))))
        assertEquals(Have.NO, have(listOf(lib("local3", "Nadie Sabe", unknown, local = true))))
        assertTrue(reads.isEmpty())
        // A copy that could not be read and no other one: undecided; a later one that is the release still decides.
        assertEquals(Have.UNKNOWN, have(listOf(lib("MPREb_gone", "Nadie Sabe", unknown))))
        assertEquals(Have.YES, have(listOf(lib("MPREb_gone", "Nadie Sabe", unknown), lib("MPREb_explicit", "Nadie Sabe", facts(22)))))
        assertEquals(Have.NO, have(listOf(lib("MPREb_single", "Nadie Sabe", facts(1)))))
    }

    @Test
    fun `song counts of one work are close ones, an unknown one is no difference`() {
        assertTrue(FollowedReleaseSave.closeCounts(14, 16))
        assertTrue(FollowedReleaseSave.closeCounts(1, 3))
        assertTrue(FollowedReleaseSave.closeCounts(20, 24))
        assertTrue(FollowedReleaseSave.closeCounts(0, 12))
        assertTrue(FollowedReleaseSave.closeCounts(12, 0))
        assertFalse(FollowedReleaseSave.closeCounts(1, 4))
        assertFalse(FollowedReleaseSave.closeCounts(2, 12))
        assertFalse(FollowedReleaseSave.closeCounts(5, 12))
        assertTrue("20 % of the larger", FollowedReleaseSave.closeCounts(20, 25))
        assertFalse(FollowedReleaseSave.closeCounts(20, 26))
    }

    @Test
    fun `an edition the user saved and took out keeps every edition of that release out`() {
        val row = row("MPREb_clean", artistId = "UCbb", artist = "Bad Bunny", title = "Nadie Sabe (feat. X)")
        val explicit = lib("MPREb_explicit", "Nadie Sabe", facts(22, ids = listOf("UCbb")))
        val reads = ArrayList<String>()
        fun have(stored: List<FollowedReleaseSave.LibraryAlbum>, pages: Map<String, FollowedReleaseSave.AlbumFacts> = emptyMap(), r: ReleaseRadarItem = row) =
            FollowedReleaseSave.haveCopy(r, facts(22), stored) { id -> reads += id; read(pages, id) }
        // Stored in the database, saved and taken out (no bookmark): still that release.
        assertEquals(Have.YES, have(listOf(explicit)))
        assertEquals(Have.NO, have(listOf(lib("MPREb_s", "Nadie Sabe", facts(1, ids = listOf("UCbb"))))))
        assertEquals(Have.NO, have(listOf(lib("MPREb_y", "Nadie Sabe", facts(22, year = 2014, ids = listOf("UCbb"))))))
        assertEquals(Have.NO, have(listOf(lib("MPREb_o", "Nadie Sabe", facts(22, artists = listOf("Otro"), ids = listOf("UCo"))))))
        assertTrue(reads.isEmpty())
        // Seventh review: the option saved K, the pass was cancelled before its last write, the user took K out — K stays stored without
        // its bookmark: another edition is not saved (and K itself is set aside by the stored-album check, pinned below).
        assertEquals(Have.YES, have(listOf(lib("MPREb_K", "Nadie Sabe", facts(22, ids = listOf("UCbb")))), r = row.copy(playId = "MPREb_other")))
        // Eighth review: one stored without its artist (a device sync's shell, a compilation) is read, never taken by its title alone —
        // another artist's single «Perdón» from the other phone does not keep his album out.
        assertEquals(Have.NO, have(listOf(lib("MPREb_shell", "Nadie Sabe", unknown)), mapOf("MPREb_shell" to facts(1, artists = listOf("Otro"), ids = listOf("UCo")))))
        assertEquals(listOf("MPREb_shell"), reads)
        assertEquals(Have.YES, have(listOf(lib("MPREb_shell2", "Nadie Sabe", facts(0, artists = emptyList()))), mapOf("MPREb_shell2" to facts(22, ids = listOf("UCbb")))))
        // Not readable: undecided this pass — a try (tenth review), set aside after MAX_TRIES, never saved.
        assertEquals(Have.UNKNOWN, have(listOf(lib("MPREb_shell3", "Nadie Sabe", unknown))))
        // Those that tell come first: the shell is not read when an edition already decides.
        reads.clear()
        assertEquals(Have.YES, have(listOf(lib("MPREb_shell4", "Nadie Sabe", unknown), explicit)))
        assertTrue(reads.isEmpty())
        // By its title's key, the store's or YouTube's.
        assertTrue(FollowedReleaseSave.sameTitle(row, null, "NADIE SABE"))
        assertTrue("by YouTube's title", FollowedReleaseSave.sameTitle(row.copy(title = "NS"), "Nadie Sabe", "Nadie Sabe (Explicit)"))
        assertFalse("a LIKE hit of a longer title", FollowedReleaseSave.sameTitle(row, "Nadie Sabe", "Nadie Sabe Lo Que Va a Pasar Mañana"))
        assertFalse(FollowedReleaseSave.sameTitle(row, null, "..."))
    }

    @Test
    fun `a copy not read - a 404 too - or too many to read leave the row undecided`() {
        val row = row("MPREb_new", artist = "Bad Bunny", title = "Nadie Sabe")
        val reads = ArrayList<String>()
        fun have(copies: List<FollowedReleaseSave.LibraryAlbum>, pages: Map<String, FollowedReleaseSave.AlbumFacts> = emptyMap()) =
            FollowedReleaseSave.haveCopy(row, facts(22), copies) { id -> reads += id; read(pages, id) }
        // Tenth review: the user took the shell «Nadie Sabe» (MPREb_old) out, the label took it down (404) and put it up again as
        // MPREb_new — the 404 is no proof there is no copy: undecided, never saved.
        assertEquals(Have.UNKNOWN, have(listOf(lib("MPREb_old", "Nadie Sabe", unknown))))
        // The first copy not read ends the search (nothing more read for a row that cannot be saved this pass).
        reads.clear()
        assertEquals(Have.UNKNOWN, have(listOf(lib("MPREb_old", "Nadie Sabe", unknown), lib("MPREb_429", "Nadie Sabe", unknown))))
        assertEquals(listOf("MPREb_old"), reads)
        // At most MAX_COPY_READS copies read for a row: «Greatest Hits» against eleven imports of other artists' is undecided, not 12 reads.
        reads.clear()
        val imports = (1..11).map { lib("MPREb_gh$it", "Greatest Hits", unknown) }
        val others = imports.associate { it.id to facts(15, artists = listOf("Otro ${it.id}"), ids = listOf("UC${it.id}")) }
        assertEquals(Have.UNKNOWN, have(imports, others))
        assertEquals(FollowedReleaseSave.MAX_COPY_READS, reads.size)
        assertEquals(4, FollowedReleaseSave.MAX_COPY_READS)
        // Within the cap it decides; one found within it still counts.
        assertEquals(Have.NO, have(imports.take(4), others))
        assertEquals(Have.YES, have(imports.take(3) + lib("MPREb_his", "Greatest Hits", unknown), others + ("MPREb_his" to facts(22))))
        assertEquals(Have.UNKNOWN, have(imports.take(2) + lib("MPREb_fail", "Greatest Hits", unknown) + imports.drop(2), others))
        // A row takes at most its page and MAX_COPY_READS copies'; a pass always has room for two of them.
        assertEquals(5, FollowedReleaseSave.MAX_ROW_READS)
        assertTrue(2 * FollowedReleaseSave.MAX_ROW_READS <= FollowedReleaseSave.MAX_PAGE_READS)
    }

    @Test
    fun `a title with no letter or digit has no key - its row is set aside, never saved`() {
        for (title in listOf("-", "=", "÷", "+", "×", "...", " ")) assertTrue(title, FollowedReleaseSave.titleKey(title).isBlank())
        for (title in listOf("X", "30", "Tú", "봄날")) assertFalse(title, FollowedReleaseSave.titleKey(title).isBlank())
        val pass = main("releaseradar/ReleaseRadarWorker.kt").substringAfter("private suspend fun saveFollowedReleasesLocked(").substringBefore("\n    }\n")
        assertTrue("the store's title", pass.contains(
            "if (FollowedReleaseSave.titleKey(row.title).isBlank()) {\n                setAside += row.playId\n                continue"))
        assertTrue("YouTube's title", pass.contains(
            "if (rowPage != null && FollowedReleaseSave.titleKey(rowPage.album.title).isBlank()) {\n                setAside += row.playId\n                continue"))
        assertTrue("before anything is compared", pass.indexOf("FollowedReleaseSave.titleKey(rowPage.album.title).isBlank()") < pass.indexOf("val have:"))
    }

    @Test
    fun `every stored album of the title is found - short, accented, in any script, among thousands`() {
        fun t(id: String, title: String) = iad1tya.echo.music.db.entities.AlbumIdTitle(id, title)
        // Ninth review: compared in Kotlin by the title's key, not by SQLite's LIKE (no fragment, no limit).
        val noise = (1..5000).map { t("MPREb_n$it", "The Album $it") }
        val index = FollowedReleaseSave.titleIndex(
            noise + listOf(
                t("MPREb_am", "AM"), t("MPREb_tu", "TÚ"), t("MPREb_cancion", "Canción"), t("MPREb_ru", "ЛЮБОВЬ"), t("MPREb_end", "The End"),
                t("MPREb_x", "X (Explicit)"), t("MPREb_30", "30"), t("MPREb_dots", "..."),
            ),
        )
        fun stored(title: String, yt: String? = null, playId: String = "MPREb_new") =
            FollowedReleaseSave.storedTitled(row(playId, title = title), yt, index)
        assertEquals(listOf("MPREb_am"), stored("AM"))
        assertEquals(listOf("MPREb_tu"), stored("Tú"))
        assertEquals("accents ignored", listOf("MPREb_cancion"), stored("Cancion"))
        assertEquals(listOf("MPREb_ru"), stored("Любовь"))
        assertEquals("a common word among thousands is not cut off", listOf("MPREb_end"), stored("The End"))
        assertEquals(listOf("MPREb_x"), stored("X"))
        assertEquals(listOf("MPREb_30"), stored("30"))
        assertEquals("by YouTube's title", listOf("MPREb_am"), stored("A.M.", yt = "AM"))
        assertTrue("never its own album", stored("AM", playId = "MPREb_am").isEmpty())
        assertTrue(stored("Otro").isEmpty())
        assertTrue(index.keys.none { it.isBlank() })
    }

    @Test
    fun `an undecided pass is a try whatever the reason, unless the network failed or nothing answered`() {
        // Tenth review: one rule — neither saved nor set aside, and the network did not fail one of its reads, and some read of the pass
        // was answered (a page or a 404): a try.
        assertTrue(FollowedReleaseSave.countsAsTry(networkFailed = false, answeredThisPass = 1))
        assertFalse(FollowedReleaseSave.countsAsTry(networkFailed = true, answeredThisPass = 5))
        assertFalse("an expired cookie or a throttled hour on every read", FollowedReleaseSave.countsAsTry(networkFailed = false, answeredThisPass = 0))
        // Eighth review: only a 404 is an answer among the failures — a 401/403 or a 429 fails every read alike.
        assertTrue(FollowedReleaseSave.isNotFound(404))
        for (status in listOf(400, 401, 403, 429, 500, null)) assertFalse("$status", FollowedReleaseSave.isNotFound(status))
        assertTrue(FollowedReleaseSave.isNetworkError(java.net.UnknownHostException("x")))
        assertTrue(FollowedReleaseSave.isNetworkError(RuntimeException(java.net.SocketTimeoutException("x"))))
        assertFalse(FollowedReleaseSave.isNetworkError(IllegalStateException("NOT_FOUND")))
        assertFalse(FollowedReleaseSave.isNetworkError(null))
    }

    @Test
    fun `a single is up to three songs, and a release that never answers is given up after three passes`() {
        assertTrue(FollowedReleaseSave.isSingle(facts(1)))
        assertTrue(FollowedReleaseSave.isSingle(facts(3)))
        assertFalse(FollowedReleaseSave.isSingle(facts(4)))
        assertFalse(FollowedReleaseSave.isSingle(facts(0)))
        assertEquals(3, FollowedReleaseSave.MAX_TRIES)
        val stored = FollowedReleaseSave.writeTries(mapOf("MPREb_a" to 2, "MPREb_gone" to 1), listOf(row("MPREb_a")))
        assertEquals(mapOf("MPREb_a" to 2), FollowedReleaseSave.readTries(stored + "broken" + "x\tnope"))
    }

    @Test
    fun `a release set aside keeps its mark, so put back or taken out it is not saved again`() {
        val rows = listOf(row("MPREb_a"))
        assertEquals(setOf("MPREb_a", "MPREb_parked"), FollowedReleaseSave.keep(setOf("MPREb_a", "MPREb_parked", "MPREb_gone"), rows, setOf("MPREb_parked")))
        assertTrue(due(listOf(row("MPREb_parked")), handled = setOf("MPREb_parked")).isEmpty())
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the option is off by default, findable, and saves through the presave path inside the pass`() {
        val worker = main("releaseradar/ReleaseRadarWorker.kt")
        val pass = worker.substringAfter("private suspend fun saveFollowedReleasesLocked(").substringBefore("\n    }\n")
        assertTrue(pass.contains("?: 0L\n        if (sinceMs <= 0L) return"))
        assertTrue("data saver waits for Wi-Fi (row 994)", pass.contains("DataSaverEnabledKey] == true && RadarPlaylist.metered(context)) return"))
        assertTrue("the «Guardar al estrenarse» save, without download-on-like, with the page already read",
            pass.contains("saveAlbumToLibrary(database, row.playId, download = false, known = rowPage)"))
        assertTrue("counts only (rule 4)", pass.contains("\"RADAR_AUTOSAVE due=%d saved=%d had=%d undecided=%d reads=%d\", due.size, saved.size, setAside.size, undecided, reads,"))
        assertTrue(pass.contains("FollowedReleaseSave.due(rows, since, followedOn, handled, provenSince, disliked)"))
        assertTrue("only rows stored once the proof existed", pass.contains("val provenSinceMs = prefs.getLong(IDENTITY_SINCE_KEY, 0L).takeIf { it > 0L } ?: return"))
        assertTrue("a set-aside row keeps its mark", pass.contains("FollowedReleaseSave.keep(handled + saved + setAside, rows, parked)"))
        assertTrue("YouTube's own page", pass.contains("FollowedReleaseSave.AlbumFacts(artists.map { it.name }, artists.mapNotNull { it.id }, page.album.year, page.songs.size)"))
        // Fifth review.
        assertTrue("an album the user had in hand (saved, opened, or taken out) is never saved by the option", pass.contains(
            "if (database.album(row.playId).first() != null) {\n                setAside += row.playId\n                continue"))
        // Sixth and seventh reviews.
        // Eighth review: the stored editions go with the library's copies (one without its artist is read).
        assertTrue("another edition stored", pass.contains(
            "val copies = (FollowedReleaseSave.copiesOf(row, found.album.title, library) + stored).distinctBy { it.id }\n                    FollowedReleaseSave.haveCopy(row, rowAlbum, copies) { id ->"))
        assertTrue("a copy not read, a 404 too, leaves the row undecided", pass.contains(
            "FollowedReleaseSave.haveCopy(row, rowAlbum, copies) { id -> page(id)?.let { factsOf(it) } }"))
        assertFalse(pass.contains("PageRead"))
        assertTrue("set aside only when it has it", pass.contains(
            "if (have == FollowedReleaseSave.Have.YES) {\n                setAside += row.playId\n                continue"))
        assertTrue("saved only when it has none", pass.contains("if (have == FollowedReleaseSave.Have.NO &&\n                try {"))
        assertTrue("anything else: a try unless the network failed one of its reads", pass.contains(
            "            failed += row.playId to rowReads.any { it in offline }\n        }\n"))
        assertTrue("each row's reads", pass.contains("rowReads.clear()\n            val rowPage = page(row.playId)"))
        assertTrue(pass.contains("suspend fun page(albumId: String): AlbumPage? {\n            rowReads += albumId"))
        assertTrue("a row starts only with all its reads left", pass.contains(
            "if (reads + FollowedReleaseSave.MAX_ROW_READS > FollowedReleaseSave.MAX_PAGE_READS) {\n                undecided++\n                continue"))
        assertTrue("the rows tried before go last", pass.contains("for (row in due.sortedBy { tries[it.playId] ?: 0 }) {"))
        assertTrue("by title among every stored album", pass.contains(
            "val titled = titleIndex(database)?.let { FollowedReleaseSave.storedTitled(row, found.album.title, it) }"))
        assertTrue("an incomplete lookup never saves (a try)", pass.contains("} else if (titled == null) {\n                    FollowedReleaseSave.Have.UNKNOWN"))
        assertTrue("read once a pass", pass.contains("index ?: try {\n            FollowedReleaseSave.titleIndex(database.albumIdsAndTitles()).also { index = it }"))
        assertTrue(pass.contains("val byTitle = titled.mapNotNull { database.album(it).first() }"))
        assertTrue("and by the artist's stored albums", pass.contains(".flatMap { database.artistAlbumsPreview(it, Int.MAX_VALUE).first() }"))
        assertFalse(pass.contains("likeFragment"))
        assertTrue(pass.contains("val stored = (byTitle + byArtist).distinctBy { it.album.id }.filter { it.album.id != row.playId }"))
        assertTrue("a plain read of two columns, no schema change, no LIKE, no limit", main("db/DatabaseDao.kt").contains(
            "@Query(\"SELECT id, title FROM album\")\n    suspend fun albumIdsAndTitles(): List<AlbumIdTitle>"))
        assertFalse(pass.contains("hadInHand"))
        assertFalse("no marker lets the option past a removal", pass.contains("radarStored"))
        assertFalse(worker.contains("release_radar_auto_save_stored"))
        assertTrue("its mark on disk right after each save", pass.contains(
            "saved += row.playId\n                tries -= row.playId\n                // Seventh review: on disk at once"))
        assertTrue(pass.contains("prefs.edit().putStringSet(AUTO_SAVED_KEY, FollowedReleaseSave.keep(handled + saved + setAside, rows, parked)).commit()"))
        assertTrue("a cancel is never swallowed", pass.contains(
            "} catch (e: kotlin.coroutines.cancellation.CancellationException) {\n                    throw e\n                } catch (e: Exception) {\n                    false"))
        assertFalse(pass.contains("runCatching { saveAlbumToLibrary"))
        assertTrue("nor in a read", pass.contains("if (error is kotlin.coroutines.cancellation.CancellationException) throw error"))
        assertTrue(pass.contains("if (FollowedReleaseSave.isNetworkError(error)) offline += albumId"))
        assertTrue("a page or YouTube's «no such album» (a 404 only) is an answer", pass.contains(
            "if (it != null || FollowedReleaseSave.isNotFound(status)) answered++"))
        assertFalse(pass.contains("ClientRequestException"))
        assertFalse(pass.contains("notFound"))
        assertTrue("decided with every read of the pass known", pass.indexOf("for ((playId, networkFailed) in failed) {") > pass.lastIndexOf("page(id)?.let { factsOf(it) }").also { assertTrue(it > 0) })
        assertTrue(pass.contains("if (!FollowedReleaseSave.countsAsTry(networkFailed, answeredThisPass = answered)) {\n                undecided++\n                continue"))
        assertTrue("pages read a pass are bounded", pass.contains("if (reads >= FollowedReleaseSave.MAX_PAGE_READS) return null"))
        assertTrue("by the store's title and YouTube's", pass.contains("FollowedReleaseSave.copiesOf(row, found.album.title, library)"))
        assertTrue("a single's songs already his", pass.contains("database.getSongsByIds(songs).any { it.song.liked || it.song.inLibrary != null }"))
        assertTrue("given up after MAX_TRIES passes, never saved", pass.contains(
            "if (count >= FollowedReleaseSave.MAX_TRIES) {\n                tries -= playId\n                setAside += playId"))
        assertFalse(pass.contains("outOfReads"))
        assertTrue("saved this pass: in the library for the next rows", pass.contains(
            "rowPage?.let { libraryAlbums += FollowedReleaseSave.LibraryAlbum(row.playId, it.album.title, factsOf(it)) }\n                library = FollowedReleaseSave.libraryByTitle(libraryAlbums)"))
        assertTrue(pass.contains(".putStringSet(AUTO_SAVE_TRIES_KEY, FollowedReleaseSave.writeTries(tries, due))"))
        // Owner asked to SAVE, not to download: the no-download branch is the bookmark (and account save) alone.
        val save = worker.substringAfter("private suspend fun saveAlbumToLibrary(").substringBefore("\n    }\n")
        assertTrue(save.startsWith("\n        database: MusicDatabase,\n        albumId: String,\n        download: Boolean = true,\n        known: AlbumPage? = null,\n    ): Boolean {"))
        assertTrue("the page read is not read again", save.contains("val page = known ?: YouTube.album(albumId).getOrNull() ?: return false"))
        assertTrue(save.contains("if (download) {\n                iad1tya.echo.music.ui.newui.auraToggleAlbumSaved("))
        assertTrue(save.contains("} else {\n                val entity = album.album\n                database.query { update(entity.toggleLike()) }"))
        // «Guardar al estrenarse» keeps its whole save (download-on-like included).
        assertTrue(worker.contains("runCatching { saveAlbumToLibrary(database, albumId) }.getOrDefault(false)"))
        // An album already in the library is left as it is (never toggled off).
        assertTrue(save.contains("if (album.album.bookmarkedAt == null) {"))
        val run = worker.substringAfter("// Row 969: the presaved releases that are out now go to the library.")
            .substringBefore("// Row 968: the worker retries")
        assertTrue("inside the radar pass, after the presave", run.contains("saveFollowedReleases(database, dislikedRelease)"))
        assertTrue("a watched pass does not wait for it", run.contains(
            "if (notify) {\n                saveFollowedReleases(database, dislikedRelease)\n            } else {\n                context.applicationScope.launch(Dispatchers.IO) { saveFollowedReleases(database, dislikedRelease) }"))
        assertTrue("one at a time", worker.contains("AUTO_SAVE_LOCK.withLock { saveFollowedReleasesLocked(database, disliked) }"))

        val settings = main("ui/screens/settings/ContentSettings.kt")
        assertTrue(settings.contains("iad1tya.echo.music.constants.SaveFollowedReleasesSinceKey,\n        defaultValue = 0L"))
        assertTrue(settings.contains("title = { Text(stringResource(R.string.save_followed_releases_title)) }"))
        val index = main("ui/screens/settings/SearchableSettings.kt")
        for (id in listOf("save_followed_releases_title", "save_followed_releases_desc")) {
            assertTrue(index.contains("Triple(stringResource(R.string.$id), \"Contenido\", \"settings/content\")"))
            for (lang in listOf("values", "values-es", "values-es-rUS")) {
                assertTrue("$lang/$id", File(root, "app/src/main/res/$lang/strings.xml").readText().contains("<string name=\"$id\">"))
            }
        }
    }
}
