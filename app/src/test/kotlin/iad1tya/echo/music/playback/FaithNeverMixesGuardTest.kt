package iad1tya.echo.music.playback

import iad1tya.echo.music.reco.ArtistFaith
import iad1tya.echo.music.reco.ContextLane
import iad1tya.echo.music.reco.StyleContinuity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1903 (owner 2026-12-21: «un vigilante para que nunca mezcle secular con cristiano y cristiano con secular»). The one place
 * that holds both directions of the smart queue's faith rule; each piece already had its own row (503, 999, 1141, 1725), this test makes
 * them fail together if any of them is undone:
 *  · Christian queue: a song with no proof of faith never gets a step in a Christian lane, whatever its style, language or family, and
 *    the gate never stands down for a Christian lane;
 *  · secular queue: a proven-Christian song is turned away (judged path, stand-down path and the user's «No es cristiana»);
 *  · the user's own word on an artist decides alone, both ways.
 */
class FaithNeverMixesGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private val gate = File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()

    private val languages = listOf(
        ContextLane.LangEvidence.NONE, ContextLane.LangEvidence("es", true), ContextLane.LangEvidence("es", false),
        ContextLane.LangEvidence("en", true),
    )

    private fun lanes(christian: Boolean) = listOf(null, "es").flatMap { lang ->
        listOf(emptySet(), setOf("urbano"), setOf("tropical")).flatMap { fam ->
            listOf(true, false).flatMap { styles ->
                listOf(true, false).map { seed -> ContextLane.Lane(lang, false, christian, fam, stylesKnown = styles, familyFromSeed = seed) }
            }
        }
    }

    private fun candidates(christian: Boolean) = StyleContinuity.Verdict.entries.flatMap { verdict ->
        languages.flatMap { lang ->
            listOf(null, "urbano", "tropical").flatMap { family ->
                listOf(true, false).flatMap { generic ->
                    listOf(true, false).map { langOnly -> ContextLane.Candidate(verdict, lang, family, christian, generic, langOnly) }
                }
            }
        }
    }

    @Test
    fun `a Christian lane gives no step to a song without proof of faith, in any combination`() {
        for (lane in lanes(christian = true)) for (c in candidates(christian = false)) {
            assertNull("$lane / $c", ContextLane.tier(lane, c))
        }
    }

    @Test
    fun `choose never lets an excluded song in, however few the proven ones are`() {
        val lane = ContextLane.Lane("es", false, true, emptySet())
        val secular = candidates(christian = false)
        val christian = candidates(christian = true).filter { ContextLane.tier(lane, it) != null }.take(1)
        val all = secular + christian
        for (enough in listOf(1, 5, 50, 10_000)) {
            val tiers = all.map { ContextLane.tier(lane, it) }
            val kept = ContextLane.choose(all, tiers, all.map { it.christian }, enough)
            assertTrue("enough=$enough", kept.all { it.christian })
            assertTrue(ContextLane.keepStyle(kept, { ContextLane.tier(lane, it) }, { false }).all { it.christian })
        }
    }

    @Test
    fun `the user's word on an artist decides alone, both ways`() {
        val strongChristian = ArtistFaith.FaithEvidence(itunesAlbums = true, itunesArtist = true, study = true, musicBrainz = true, lastFm = true)
        val strongSecular = ArtistFaith.FaithEvidence(itunesAlbums = false, itunesArtist = false, study = false, musicBrainz = false, lastFm = false)
        assertEquals(false, ArtistFaith.vote(strongChristian.copy(user = false)))
        assertEquals(true, ArtistFaith.vote(strongSecular.copy(user = true)))
        // Strong sources in conflict prove nothing: never a mix by a guess (row 999: unknown is never secular).
        assertNull(ArtistFaith.vote(ArtistFaith.FaithEvidence(itunesAlbums = true, study = false)))
    }

    @Test
    fun `unknown is never secular, and a known secular genre never hides Christian evidence`() {
        assertFalse(knownSecularFaith(christianEvidence = false, christianTag = null, genre = null))
        assertFalse(knownSecularFaith(christianEvidence = true, christianTag = false, genre = "Pop"))
        assertTrue(knownSecularFaith(christianEvidence = false, christianTag = false, genre = null))
    }

    @Test
    fun `the gate holds both directions on every path`() {
        // Christian: faith is a gate in the lane (row 503), the lane never stands down, and the stand-down that skips the lane needs a
        // queue that is not Christian.
        val lane = File(root, "app/src/main/kotlin/com/music/echo/reco/ContextLane.kt").readText()
        assertTrue(lane.contains("if (lane.christian && !c.christian) return null"))
        assertTrue(gate.contains("val gateOff = !gateTarget.active && lane.families.isEmpty() && !lane.christian"))
        assertTrue(gate.contains("if (languageOnly && target.language == null && !target.christian &&"))
        assertTrue(gate.contains("if (gateTarget.christian && iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, name) == false) return false"))
        // Secular: a proven-Christian song is rejected on the judged path, also after «Cambiar la cola a secular».
        assertTrue(gate.contains("(secularContext && provenChristian(t) && !t.artists.any { it.trim().lowercase() in ownArtists }) ||"))
        assertTrue(gate.contains("(startFaithRebuilt && secularContext && provenChristian(t))"))
        assertTrue(gate.contains("(seedSecular || seedPageSecular) || faithOverride == false"))
        // Row 1903: and where the gate stands down, for «No es cristiana» and for a seed known secular.
        assertTrue(gate.contains("return@withContext withoutSkipRunStyles(if (faithOverride == false || seedSecularStandDown) secularOnly() else null)"))
        assertTrue(gate.contains("if (faithOverride == false || seedSecularStandDown) return@withContext withoutSkipRunStyles(secularOnly())"))
        val standDown = gate.substringAfter("val seedSecularStandDown by lazy {").substringBefore("\n    }\n")
        assertTrue(standDown.contains("requested == null && !st.faithSeen"))
        // Fresh review: the judged path's context rule too (a twentieth of a list proven Christian, a seed with Christian evidence).
        assertTrue(standDown.contains("* 20 >= poolTexts.size"))
        assertTrue(standDown.contains("seedKnownSecularNow && anchor?.let { seedEvidenceChristian(it.trackText()) } != true"))
        assertTrue(standDown.contains("faithKnownSecular(poolTexts.count { knownSecular(it) }, poolTexts.count { christianEvidence(it) })"))
        assertTrue(standDown.contains("seedKnownSecularNow"))
        val secularOnly = gate.substringAfter("fun secularOnly(): List<MediaItem> = items.filter { mi ->").substringBefore("}.also")
        assertTrue(secularOnly.contains("ArtistFaith.of(faithSources, christianTags, t.primary) != true"))
        // The order of the queue never lifts a song of the other faith (row 309), both ways.
        val mismatch = gate.substringAfter("internal suspend fun MusicService.faithMismatchIds(").substringBefore("\n}\n")
        assertTrue(mismatch.contains("faith == false && GenreLane.laneOf(t.text) != GenreLane.CHRISTIAN"))
        assertTrue(mismatch.contains("proven"))
        // Aura's own proposals for a Christian queue never search an artist proven secular.
        val own = File(root, "app/src/main/kotlin/com/music/echo/playback/AuraOwnCandidates.kt").readText()
        assertTrue(own.contains("related.filterTo(HashSet()) { iad1tya.echo.music.reco.ArtistFaith.of(sources, lastFm, it) == false }"))
        assertTrue(own.contains("excluded = dislikedNames + secular,"))
    }
}
