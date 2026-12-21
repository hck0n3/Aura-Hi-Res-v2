package iad1tya.echo.music.chapters

import com.music.innertube.models.VideoChapter
import com.music.innertube.models.VideoChapters
import iad1tya.echo.music.chapters.VideoChapterLookup
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-21: the chapters of a long video, read from YouTube's WEB `next` answer. */
class VideoChaptersTest {

    private fun item(title: String, start: Int, runs: Boolean = false): String {
        val t = if (runs) """{"runs":[{"text":"$title"}]}""" else """{"simpleText":"$title"}"""
        return """{"macroMarkersListItemRenderer":{"title":$t,"onTap":{"watchEndpoint":{"startTimeSeconds":$start}}}}"""
    }

    private fun next(vararg items: String, panel: String = "engagement-panel-macro-markers-description-chapters") = Json.parseToJsonElement(
        """{"engagementPanels":[
            {"engagementPanelSectionListRenderer":{"panelIdentifier":"engagement-panel-comments-section"}},
            {"engagementPanelSectionListRenderer":{"panelIdentifier":"$panel",
              "content":{"macroMarkersListRenderer":{"contents":[${items.joinToString(",")}]}}}}
        ]}""",
    )

    @Test
    fun `reads the chapters in order with both title forms`() {
        val got = VideoChapters.parse(next(item("Intro", 0), item("Track 2", 185, runs = true), item("Outro", 3400)))
        assertEquals(listOf(VideoChapter("Intro", 0), VideoChapter("Track 2", 185), VideoChapter("Outro", 3400)), got)
    }

    @Test
    fun `chapters past the end are dropped`() {
        assertEquals(2, VideoChapters.parse(next(item("A", 0), item("B", 60), item("C", 999)), durationSeconds = 120).size)
    }

    @Test
    fun `no panel, another panel or a single chapter give nothing`() {
        assertEquals(emptyList<VideoChapter>(), VideoChapters.parse(Json.parseToJsonElement("{}")))
        assertEquals(emptyList<VideoChapter>(), VideoChapters.parse(next(item("A", 0), item("B", 60), panel = "other")))
        assertEquals(emptyList<VideoChapter>(), VideoChapters.parse(next(item("A", 0))))
    }

    @Test
    fun `items without a start, a title or in order are skipped`() {
        val broken = """{"macroMarkersListItemRenderer":{"title":{"simpleText":"X"}}}"""
        val got = VideoChapters.parse(next(item("A", 0), broken, item("", 30), item("B", 60), item("Back", 10)))
        assertEquals(listOf(VideoChapter("A", 0), VideoChapter("B", 60)), got)
    }

    @Test
    fun `the chapter playing is the last one that already started`() {
        val c = listOf(VideoChapter("A", 0), VideoChapter("B", 60), VideoChapter("C", 120))
        assertEquals(0, VideoChapterLookup.currentIndex(c, 0))
        assertEquals(0, VideoChapterLookup.currentIndex(c, 59_999))
        assertEquals(1, VideoChapterLookup.currentIndex(c, 60_000))
        assertEquals(2, VideoChapterLookup.currentIndex(c, 999_000))
        assertEquals(-1, VideoChapterLookup.currentIndex(listOf(VideoChapter("A", 30), VideoChapter("B", 60)), 10_000))
        assertEquals(-1, VideoChapterLookup.currentIndex(emptyList(), 10_000))
    }
}
