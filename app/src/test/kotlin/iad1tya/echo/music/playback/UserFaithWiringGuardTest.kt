package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1725 (owner 2026-12-20, registro28; chose «Recordar tu corrección», «Fuente cristiana al corregir», «La mitad de Aura sigue tu
 * corrección»; and «Evita los nombres como cristiano y cristiano ronaldo»).
 */
class UserFaithWiringGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    private val gate by lazy { src("playback/ExactStyleGate.kt") }

    private fun body(signature: String) = gate.substringAfter(signature).substringBefore("\n}\n")

    @Test
    fun `the user's correction is remembered for the seed artist and forgotten by «Detectado»`() {
        assertTrue(body("internal fun MusicService.setExactFaithOverride(christian: Boolean) {")
            .contains("iad1tya.echo.music.reco.UserFaith.record(this@setExactFaithOverride, artist, christian)"))
        assertTrue(body("internal fun MusicService.clearExactFaithOverride() {")
            .contains("iad1tya.echo.music.reco.UserFaith.forget(this@clearExactFaithOverride, artist)"))
        assertTrue(src("reco/ArtistFaith.kt").contains("user = runCatching { UserFaith.snapshot(context) }.getOrDefault(emptyMap()),"))
        assertTrue(src("reco/ArtistFaith.kt").contains("e.user?.let { return it }"))
        // Review: the queue's starting song only, and «Detectado» forgets also when the remembered word alone decided.
        assertTrue(gate.contains("    else radioAnchorMetadata?.trackText()?.primary"))
        val clear = body("internal fun MusicService.clearExactFaithOverride() {")
        assertTrue(clear.indexOf("UserFaith.forget(") in 0 until clear.indexOf("if (st.faithOverride == null) return"))
    }

    @Test
    fun `a Christian lane asks Christian artists and never a proven-secular one`() {
        assertTrue(gate.contains("if (gateTarget.christian && iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, name) == false) return false"))
        assertTrue(gate.contains("val artists = if (!gateTarget.christian) seeds else {"))
        assertTrue(gate.contains("(seeds + service.christianPlayedArtists(faithSources, christianTags)).distinctBy { it.second }"))
        val own = src("playback/AuraOwnCandidates.kt")
        assertTrue(own.contains("val faith = if (exactStyle.seedFaith != true) null else runCatching {"))
        assertTrue(own.contains("excluded = dislikedNames + secular,"))
        assertTrue(own.contains("(DeezerRelated.relatedOrdered(this, relatedSeeds) + ListenBrainzSimilar.relatedOrdered(this, relatedSeeds))"))
    }

    @Test
    fun `a Christian search proves nothing of a song that only names Cristiano`() {
        assertTrue(gate.contains("val searchFaith = faithSource && !GenreLane.namesCristiano(t.text + \", \" + t.artists.joinToString(\", \"))"))
        assertTrue(gate.contains("judged.add(judge(mi, fromSearch, searchFaith, genericSearch))"))
        assertTrue(src("reco/GenreLane.kt").contains("val t = withoutCristianoName(normalize(parts.joinToString(\" \")))"))
    }
}
