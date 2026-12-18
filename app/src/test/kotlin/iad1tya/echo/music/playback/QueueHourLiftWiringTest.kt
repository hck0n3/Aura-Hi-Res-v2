package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1683 — «Que la cola mire la hora»: the hour's artists are read once per part of the day (never per song), lift only
 * the infinite queue's own batches inside the existing cap, never a song held back by genre or faith nor a keepOrder page, and the
 * reason «a esta hora» is said only when that lift moved the song. Pinned in source, like the other guard tests.
 */
class QueueHourLiftWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val service by lazy { main("playback/MusicService.kt") }
    private val ordered by lazy {
        service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
    }

    @Test
    fun `read once per batch from a cache per part of the day, only for the smart queue's own batches`() {
        assertTrue(ordered.contains("val hourArtists = if (!strictNoRepeat || keepOrder) emptySet() else hourArtistsNow()"))
        val keyed = ordered.substringAfter("val keyed = filtered.mapIndexed { index, mi ->").substringBefore("Triple(mi, orderKey, heard)")
        assertFalse("never a read per song", keyed.contains("hourArtistsNow()") || keyed.contains("statsPlaysInRange"))
        val now = service.substringAfter("private suspend fun hourArtistsNow(): Set<String> {").substringBefore("\n    }\n")
        assertTrue(now.contains("hourArtistsCache?.takeIf { it.first == key }?.let { return it.second }"))
        assertTrue(now.contains("val key = \"\${now.toLocalDate()}:\$bucket\""))
        assertTrue(now.contains("iad1tya.echo.music.reco.TimeOfDayTaste.topIds(plays, bucket)"))
        assertTrue(now.contains("withContext(Dispatchers.IO)"))
        assertFalse("nothing logged", now.contains("Timber"))
    }

    @Test
    fun `a small lift inside the existing cap, never for offGenre or offFaith`() {
        val keyed = ordered.substringAfter("val keyed = filtered.mapIndexed { index, mi ->").substringBefore("Triple(mi, orderKey, heard)")
        val hour = keyed.substringAfter("val hourLift = ").substringBefore("if (hourLift > 0.0) hourLifted++")
        assertTrue(hour.contains("if (m == null || offGenre || offFaith ||"))
        assertTrue(hour.contains("TimeOfDayTaste.artistKey(m.artists.firstOrNull()?.name) !in hourArtists"))
        assertTrue(hour.contains("TimeOfDayTaste.QUEUE_RANKS"))
        assertTrue(hour.contains(".coerceAtMost(((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift).coerceAtLeast(0.0))"))
        assertTrue(keyed.indexOf("val lift = (") < keyed.indexOf("val hourLift = "))
        assertTrue(keyed.contains("lift - hourLift - learned.coerceAtMost(0.0)"))
        // keepOrder's own key never reads it
        assertTrue(keyed.contains("val orderKey = if (keepOrder) index.toDouble() + soft + sunk + skipDemotion + versionDemotion else key"))
        assertTrue(ordered.contains("Timber.tag(TAG).i(\"TASTE hour lift=%d of %d candidates\", hourLifted, filtered.size)"))
    }

    @Test
    fun `the reason only when that lift moved the song, drawn in the queue`() {
        val block = ordered.substringAfter("// Row 1681: what decided this song").substringBefore("Triple(mi, orderKey, heard)")
        assertTrue(block.contains("hourArtist = if (hourLift > 0.0) m.artists.firstOrNull()?.name else null"))
        val reason = main("playback/QueueReason.kt")
        val pick = reason.substringAfter("): QueueReason = when {")
        assertTrue(pick.indexOf("Kind.CHAIN_ARTIST") < pick.indexOf("Kind.HOUR_ARTIST"))
        assertTrue(pick.indexOf("Kind.HOUR_ARTIST") < pick.indexOf("Kind.LIKED_ARTIST"))
        val queue = main("ui/newui/AuraQueue.kt").substringAfter("private fun auraQueueReasonText(").substringBefore("\n}\n")
        assertTrue(queue.contains("QueueReason.Kind.HOUR_ARTIST -> stringResource(R.string.queue_reason_hour_artist, reason.artist.orEmpty())"))
        for (loc in listOf("values", "values-es")) {
            val res = File(root, "app/src/main/res/$loc/echo_strings.xml").readText()
            assertTrue(loc, res.contains("name=\"queue_reason_hour_artist\""))
        }
        assertTrue(File(root, "app/src/main/res/values-es/echo_strings.xml").readText()
            .contains("<string name=\"queue_reason_hour_artist\">Sueles escuchar a %1\$s a esta hora</string>"))
    }

    @Test
    fun `review - steady artists only, «Olvidar» and «Menos de esto» respected`() {
        val now = service.substringAfter("private suspend fun hourArtistsNow(): Set<String> {").substringBefore("\n    }\n")
        assertTrue(now.contains("if (hourArtistsReadAt <= iad1tya.echo.music.reco.ArtistTasteEdits.changedAtMs) hourArtistsCache = null"))
        assertTrue(now.indexOf("hourArtistsCache = null") < now.indexOf("hourArtistsCache?.takeIf"))
        assertTrue(now.contains("TimeOfDayTaste.steadyArtists(plays, bucket, artistOf)"))
        assertTrue(now.contains("edits.forgottenAt(null, artist)"))
        assertTrue(now.contains("TimeOfDayTaste.hourArtists(ids, artistOf).intersect(steady)"))
        val keyed = ordered.substringAfter("val keyed = filtered.mapIndexed { index, mi ->").substringBefore("Triple(mi, orderKey, heard)")
        val hour = keyed.substringAfter("val hourLift = ").substringBefore("if (hourLift > 0.0) hourLifted++")
        assertTrue(hour.contains("if (m == null || offGenre || offFaith || soft > 0.0 ||"))
    }
}
