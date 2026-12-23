package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2131 (owner 2026-12-22): «estoy escuchando Marcos Witt y la cola va a cambiar a Pepe Aguilar». A Christian lane's
 * fill search («ranchera cristiana») also brings secular rancheras, and row 503 took everything that search brought as proven
 * Christian. A result whose artist is KNOWN secular no longer is; unknown ones and the context's own artists keep row 503's rule.
 */
class ChristianSearchKnownSecularGuardTest {
    private val gate: String by lazy {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("could not locate the repository root")
        File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
    }

    @Test
    fun `a Christian search never proves a known secular artist Christian`() {
        val line = gate.substringAfter("val christian = (christianEvidence(t) ||").substringBefore("\n        // Row 524")
        // Row 503 and the faith rebuild keep their own rule, word for word.
        assertTrue(line.contains("(lane.christian && (ownArtist || faithSource)) && !(startFaithRebuilt && !faithSource)"))
        // The search's proof stops at an artist the stored sources call secular; the context's own artists are untouched.
        assertTrue(line.contains("!(faithSource && !ownArtist && !christianEvidence(t) && iad1tya.echo.music.reco.ArtistFaith.searchVouchRevoked("))
        // The rule itself is pure and tested in SearchFaithVouchTest (rap/urban iTunes hints keep row 1720).
        assertTrue(line.contains("iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, t.primary),"))
        assertTrue(line.contains("GenreLane.lookupGenre(genres, t.primary),"))
    }
}
