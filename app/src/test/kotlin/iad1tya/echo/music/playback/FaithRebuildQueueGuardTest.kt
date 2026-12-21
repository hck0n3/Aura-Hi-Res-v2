package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1730 (owner 2026-12-20, shared log with 2.0.79-beta1: a merengue queue went secular and «Es cristiana» kept it fed from the
 * secular song's radio; chose «Botones nuevos aparte» and «Corregir todo» of both reviews): «Cambiar la cola a cristiana / secular»
 * rebuilds the queue in that faith, and the first radio batch and the style fill keep at most two songs per artist.
 */
class FaithRebuildQueueGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    private val gate by lazy { main("playback/ExactStyleGate.kt") }
    private val service by lazy { main("playback/MusicService.kt") }

    @Test
    fun `the two options sit next to the old correction, which stays`() {
        val chip = main("ui/newui/AuraStyleFollow.kt")
        assertTrue(chip.contains("option(stringResource(R.string.style_follow_is_christian), false) { onFaith(true) }"))
        assertTrue(chip.contains("option(stringResource(R.string.style_follow_rebuild_christian), false) { onRebuildFaith(true) }"))
        assertTrue(chip.contains("option(stringResource(R.string.style_follow_rebuild_secular), false) { onRebuildFaith(false) }"))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("onRebuildFaith = { playerConnection.rebuildQueueForFaith(it) },"))
        assertTrue(main("playback/PlayerConnection.kt").contains("service.rebuildQueueForFaith(christian)"))
        for (loc in listOf("values", "values-es")) {
            val res = File(root, "app/src/main/res/$loc/echo_strings.xml").readText()
            assertTrue(res.contains("name=\"style_follow_rebuild_christian\""))
            assertTrue(res.contains("name=\"style_follow_rebuild_secular\""))
        }
    }

    @Test
    fun `the rebuild changes the queue, never an artist's remembered faith`() {
        val body = gate.substringAfter("internal fun MusicService.rebuildQueueForFaith(christian: Boolean) {").substringBefore("\n}\n")
        assertFalse(body.contains("UserFaith"))
        assertFalse(body.contains("setExactFaithOverride("))
        assertFalse(body.contains("setExactStyleOverride("))
        assertTrue(body.contains("st.faithRebuilds++"))
        assertTrue(body.contains("st.faithRebuilt = true"))
        assertTrue(body.contains(".filter { it in queueAddedIds || it in st.gatedIds }"))
        assertTrue(body.contains("if (smartRadio) currentQueue = iad1tya.echo.music.playback.queues.EmptyQueue"))
        assertTrue(body.contains("val emptied = !player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE"))
        assertTrue(body.contains("if (emptied && currentQueue.hasNextPage()) {"))
        // The start song's own artists prove no faith once the user chose it (a list's still do).
        assertTrue(gate.contains("val startFaithRebuilt = st.faithRebuilt && !collection"))
        assertTrue(gate.contains("(lane.christian && (ownArtist || faithSource)) && !(startFaithRebuilt && !faithSource)"))
        assertTrue(gate.contains("(startFaithRebuilt && secularContext && provenChristian(t))"))
        assertTrue(gate.contains("if (!styleFree && requested == null && !st.faithRebuilt) {"))
    }

    @Test
    fun `no batch judged before the press is appended after it`() {
        assertTrue(service.contains("(!styleGateQueue || exactStyle.faithRebuilds == pageFaithRebuilds)"))
        assertTrue(service.contains("if (exactStyle.faithRebuilds != chipFaithRebuilds) return@launch"))
        assertTrue(service.contains("!player.hasNextMediaItem() && player.repeatMode != REPEAT_MODE_ONE && !currentQueue.hasNextPage()"))
        assertTrue(main("playback/RadioContinuationEngine.kt").contains("if (exactStyle.faithRebuilds != faithRebuilds) {\n                sourceFailed = true\n                faithRebuiltMidway = true"))
    }

    @Test
    fun `a seed of unknown faith takes its first known batch's Christian faith once, never secular`() {
        assertTrue(gate.contains("internal fun faithKnownChristian(christian: Int, secular: Int): Boolean = faithKnownSecular(christian, secular)"))
        assertTrue(gate.contains(".let { if (faithOverride == null && requested == null && !collection && !seedKnownSecularNow && st.startFaith == true) it.copy(christian = true) else it }"))
        // Decided before the batch is judged, by distinct artists across batches.
        assertTrue(gate.indexOf("    decideStartFaith()\n    val target = ") > 0)
        // Only the artists earlier batches brought decide, each judged at decision time.
        assertTrue(gate.contains("val earlier = st.startFaithArtists.values.toList()"))
        assertTrue(gate.contains("st.startFaithArtists.putIfAbsent(key, primary)"))
        assertTrue(gate.contains("val votes = earlier.mapNotNull { iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, it) }"))
        assertTrue(gate.indexOf("val earlier = st.startFaithArtists.values.toList()") < gate.indexOf("st.startFaithArtists.putIfAbsent(key, primary)"))
        // A batch that read the start before it was undone does not bring the faith back.
        assertTrue(gate.contains("if (st.faithOverride == userFaith && st.startFaithUndos == startFaithUndos) {"))
        assertTrue(gate.contains("if (st.startFaithDecided || st.faithOverride != null || st.startFaithUndos != startFaithUndos) return@writeFor false"))
        assertTrue(gate.contains("(target.christian && st.startFaithUndos == startFaithUndos) || (st.faithOverride == null && st.startFaith == true)"))
        assertTrue(gate.contains("if (christianVotes + secularVotes < SEED_FAITH_MIN_KNOWN || !faithKnownChristian(christianVotes, secularVotes)) return"))
        assertTrue(gate.contains("\"STYLE_GATE faith start decided christian=true artists=%d/%d\""))
        assertFalse(gate.contains("st.startFaith = false"))
        // Row 309: not while the seed's own lookups run, and undone once the seed is proven secular.
        assertTrue(gate.contains("if (site == \"playQueue\" || st.seedStudy?.isActive == true ||"))
        assertTrue(gate.contains("(seedName != null && GenreLane.lookupGenre(genres, seedName) == null && (GenreCache.failedNow(seedName) || st.seedGenreRetry.get() != 0))"))
        assertTrue(gate.contains("if (seedKnownSecularNow && st.startFaith == true) st.writeFor(generation) {"))
        // What the queue already holds that is proven secular leaves when the Christian start is decided.
        assertTrue(gate.contains("scope.launch(Dispatchers.IO + SilentHandler) { dropQueuedProvenSecular(generation) }"))
        assertTrue(gate.contains("iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == false\n    }.mapTo(HashSet()) { it.mediaId }"))
        assertTrue(Regex("""decideStartFaith\(\)\n""").findAll(gate).count() == 1)
        assertTrue(faithKnownChristianFor(14, 6))
        assertFalse(faithKnownChristianFor(6, 14))
        assertFalse(faithKnownChristianFor(1, 1))
    }

    private fun faithKnownChristianFor(christian: Int, secular: Int) = faithKnownChristian(christian, secular)

    @Test
    fun `two songs per artist in the first batch and in the fill's count`() {
        assertTrue(service.contains("\"QUEUE_ARTIST_CAP playQueue dropped=%d of %d\""))
        assertTrue(gate.contains("perArtist.merge(a, 1, Int::plus)!! <= ArtistSpacing.MAX_PER_ARTIST"))
    }
}
