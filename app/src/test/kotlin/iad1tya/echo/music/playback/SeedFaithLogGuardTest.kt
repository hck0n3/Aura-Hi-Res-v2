package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1671 (owner 2026-12-18, «Registro de la fe de la canción»): a shared log said `seedSecular=false` for a secular salsa seed
 * and nobody could tell which source kept it from being secular. Every judged batch now logs, for its seed, what each stored faith
 * source says (c/s/-), the vote, whether the seed's own words read Christian and whether its iTunes genre is known — flags and
 * counts only, never a name, a title or a genre (AGENTS.md rule 4: the log is the file the user shares).
 */
class SeedFaithLogGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private val gate by lazy { File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText() }

    @Test
    fun `the seed's faith evidence is logged next to the secular decision, as flags only`() {
        val decision = gate.indexOf("\"STYLE_GATE faith seedSecular=%b seedPage=%b faithSeen=%b batchFaith=%b secular=%b\"")
        val seedLine = gate.indexOf("\"STYLE_GATE faith seed: %s vote=%s ownWords=%b itunesGenreKnown=%b\"")
        assertTrue(decision > 0 && seedLine > decision)
        val call = gate.substring(seedLine).substringBefore("\n        )\n")
        assertTrue(call.contains("iad1tya.echo.music.reco.ArtistFaith.sourceFlags(seedEvidence)"))
        assertTrue(call.contains("iad1tya.echo.music.reco.ArtistFaith.flag(iad1tya.echo.music.reco.ArtistFaith.vote(seedEvidence))"))
        assertTrue(call.contains("iad1tya.echo.music.reco.SeedArtistStudy.ownWordsChristian(seedText.text)"))
        assertTrue(call.contains("GenreLane.lookupGenre(genres, seedText.primary) != null,"))
        // Nothing the user typed or listened to: no name, title or genre text reaches the line.
        assertFalse(call.contains("seedText.primary,"))
        assertFalse(call.contains("seedText.text,"))
        assertFalse(call.contains("lookupGenre(genres, seedText.primary),"))
        assertTrue(gate.contains("val seedEvidence = iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, seedText.primary)"))
        // A list's seed is its songs: counted.
        assertTrue(gate.contains("\"STYLE_GATE faith seed list: secular=%d christian=%d of %d\""))
    }
}
