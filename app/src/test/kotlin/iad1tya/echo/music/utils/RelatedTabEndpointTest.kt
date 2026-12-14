package iad1tya.echo.music.utils

import com.music.innertube.models.Tabs
import com.music.innertube.pages.NextPage
import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1205: the «Related» tab of a watch page is found by its endpoint, not by its place. YouTube Music now sends four tabs
 * (Up next · Lyrics · Comments · Related, checked on 14 watch pages on 2026-12-14); the third, read before, is Comments and has no
 * endpoint, so every «related» of the app (the foot of the pages, radio, autoplay chips, Inicio) came back empty. Fixtures are the
 * tab shapes of those answers, trimmed (no user data), decoded with InnerTube's JSON settings.
 */
class RelatedTabEndpointTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun tabs(raw: String): List<Tabs.Tab> = json.decodeFromString(ListSerializer(Tabs.Tab.serializer()), raw)

    private fun browse(id: String, pageType: String?): String {
        val config = pageType?.let { ", \"browseEndpointContextSupportedConfigs\": {\"browseEndpointContextMusicConfig\": {\"pageType\": \"$it\"}}" }.orEmpty()
        return "{\"tabRenderer\": {\"title\": \"t\", \"endpoint\": {\"browseEndpoint\": {\"browseId\": \"$id\"$config}}}}"
    }

    private val upNext = """{"tabRenderer": {"title": "A continuación"}}"""
    private val comments = """{"tabRenderer": {"title": "Comentarios"}}"""

    @Test
    fun `four tabs - the related tab is the fourth`() {
        val four = tabs("[$upNext, ${browse("MPLYt_lyrics", "MUSIC_PAGE_TYPE_TRACK_LYRICS")}, $comments, ${browse("MPTRt_related", "MUSIC_PAGE_TYPE_TRACK_RELATED")}]")
        assertEquals("MPTRt_related", NextPage.relatedTabEndpoint(four)?.browseId)
        // Its id alone is enough when the page type is missing.
        val noType = tabs("[$upNext, ${browse("MPLYt_lyrics", null)}, $comments, ${browse("MPTRt_related", null)}]")
        assertEquals("MPTRt_related", NextPage.relatedTabEndpoint(noType)?.browseId)
    }

    @Test
    fun `three tabs - the old layout keeps working`() {
        val three = tabs("[$upNext, ${browse("MPLYt_lyrics", "MUSIC_PAGE_TYPE_TRACK_LYRICS")}, ${browse("MPTRt_related", "MUSIC_PAGE_TYPE_TRACK_RELATED")}]")
        assertEquals("MPTRt_related", NextPage.relatedTabEndpoint(three)?.browseId)
        // Nothing recognisable: the third tab, as before.
        val unknown = tabs("[$upNext, ${browse("MPLYt_lyrics", null)}, ${browse("XXold", null)}]")
        assertEquals("XXold", NextPage.relatedTabEndpoint(unknown)?.browseId)
    }

    @Test
    fun `a podcast episode or a page without the tab gives nothing, never the lyrics`() {
        val podcast = tabs(
            "[$upNext, ${browse("MPPEepisode", "MUSIC_PAGE_TYPE_NON_MUSIC_AUDIO_DETAILS")}, $comments, " +
                "${browse("MPPRepisode", "MUSIC_PAGE_TYPE_NON_MUSIC_AUDIO_RELATED")}]",
        )
        assertNull(NextPage.relatedTabEndpoint(podcast))
        assertNull(NextPage.relatedTabEndpoint(tabs("[$upNext, ${browse("MPLYt_lyrics", "MUSIC_PAGE_TYPE_TRACK_LYRICS")}]")))
        assertNull(NextPage.relatedTabEndpoint(null))
    }

    @Test
    fun `pin - YouTube next reads the related tab through relatedTabEndpoint`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val youtube = File(root, "innertube/src/main/kotlin/com/music/innertube/YouTube.kt").readText()
        assertEquals(2, Regex(Regex.escape("relatedEndpoint = NextPage.relatedTabEndpoint(")).findAll(youtube).count())
        assertFalse(youtube.contains("tabs?.getOrNull(2)?.tabRenderer?.endpoint?.browseEndpoint"))
        assertTrue(File(root, "innertube/src/main/kotlin/com/music/innertube/pages/NextPage.kt").readText().contains("endpoint.browseId.startsWith(\"MPTRt\")"))
    }
}
