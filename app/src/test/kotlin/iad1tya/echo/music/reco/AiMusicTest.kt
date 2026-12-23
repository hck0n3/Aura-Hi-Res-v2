package iad1tya.echo.music.reco

import com.music.innertube.models.ArtistItem
import com.music.innertube.pages.readMadeWithAi
import iad1tya.echo.music.reco.AiMusic.Artist
import iad1tya.echo.music.reco.AiMusic.Knowledge
import iad1tya.echo.music.reco.AiMusic.Note
import iad1tya.echo.music.reco.AiMusic.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2140 (owner 2026-12-23: «que no salga tanta música hecha con IA»): what counts as AI music, and who never does. */
class AiMusicTest {
    private val today = 20_000L
    private fun id(n: Int) = "song%07d".format(n)
    private fun track(n: Int, vararg artists: Pair<String?, String>) = Track(id(n), artists.map { Artist(it.first, it.second) })
    private fun known(
        listed: Set<String> = emptySet(),
        notes: Map<String, Note> = emptyMap(),
        ownIds: Set<String> = emptySet(),
        ownNames: Set<String> = emptySet(),
        ownNamesWithoutChannel: Set<String> = emptySet(),
    ) = Knowledge(listed, notes, ownIds, ownNames, ownNamesWithoutChannel)

    @Test
    fun `a song YouTube marks, or by a listed channel, is AI music`() {
        val k = known(listed = setOf("UC-ai"), notes = mapOf(id(1) to Note(true, "UC-x", today)))
        assertTrue(k.isAi(track(1, "UC-x" to "X")))
        assertTrue(k.isAi(track(2, "UC-ai" to "Bot")))
        assertFalse(k.isAi(track(3, "UC-x" to "X")))
        assertFalse(Knowledge.EMPTY.isAi(track(2, "UC-ai" to "Bot")))
    }

    @Test
    fun `a real artist who shares the name of a listed one, or is only a guest's host, is not judged by it`() {
        val k = known(listed = setOf("UC-ai"))
        assertFalse(k.isAi(track(1, "UC-real" to "Bot")))
        assertFalse(k.isAi(track(2, null to "Bot")))
        assertFalse(k.isAi(track(3, "UC-real" to "Real", "UC-ai" to "Bot")))
    }

    @Test
    fun `an artist the user follows or likes is never left out`() {
        val notes = (1..5).associate { id(it) to Note(true, "UC-mine", today) }
        val k = known(listed = setOf("UC-mine", "UC-ai"), notes = notes, ownIds = setOf("UC-mine"), ownNames = setOf("mine"))
        assertFalse(k.isAi(track(1, "UC-mine" to "Mine")))
        assertFalse(k.isAi(track(9, "UC-ai" to "Bot", "UC-mine" to "Mine")))
        assertFalse(k.isAi(track(1, null to " Mine ")))
        // another channel that took the name is not his artist
        assertTrue(k.isAi(track(9, "UC-ai" to "Mine")))
        // unless his was saved with no channel (a local file): then only the name can tell
        assertFalse(known(listed = setOf("UC-ai"), ownNames = setOf("mine"), ownNamesWithoutChannel = setOf("mine")).isAi(track(9, "UC-ai" to "Mine")))
        assertFalse(k.isAi(ArtistItem(id = "UC-mine", title = "Mine", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)))
    }

    @Test
    fun `an artist is learned from three marked songs that are most of what was seen, never from fewer`() {
        fun notes(marked: Int, clean: Int) = (1..marked + clean).associate { id(it) to Note(it <= marked, "UC-a", today) }
        assertFalse(known(notes = notes(2, 0)).isAi(track(99, "UC-a" to "A")))
        assertTrue(known(notes = notes(3, 0)).isAi(track(99, "UC-a" to "A")))
        assertTrue(known(notes = notes(3, 2)).isAi(track(99, "UC-a" to "A")))
        assertFalse(known(notes = notes(3, 3)).isAi(track(99, "UC-a" to "A")))
    }

    @Test
    fun `YouTube is asked once per song, again after two weeks, and never about what is already decided`() {
        val k = known(
            listed = setOf("UC-ai"),
            notes = mapOf(id(1) to Note(false, "UC-x", today - 13), id(2) to Note(false, "UC-x", today - 14)),
            ownIds = setOf("UC-mine"),
        )
        val asked = k.toAsk(
            listOf(
                track(1, "UC-x" to "X"), track(2, "UC-x" to "X"), track(3, "UC-x" to "X"), track(3, "UC-x" to "X"),
                track(4, "UC-ai" to "Bot"), track(5, "UC-mine" to "Mine"), Track("LOCAL_1", emptyList()),
            ),
            today,
        )
        assertEquals(listOf(id(2), id(3)), asked.map { it.id })
        assertEquals(AiMusic.MAX_ASKED, k.toAsk((10..200).map { track(it, "UC-x" to "X") }, today).size)
    }

    @Test
    fun `a song YouTube has not answered for is told apart from a clean one`() {
        val k = known(notes = mapOf(id(1) to Note(false, "UC-x", today)), ownIds = setOf("UC-mine"))
        assertTrue(k.isAnswered(track(1, "UC-x" to "X")))
        assertTrue(k.isAnswered(track(2, "UC-mine" to "Mine")))
        assertFalse(k.isAnswered(track(3, "UC-x" to "X")))
    }

    @Test
    fun `the notes survive being stored`() {
        val notes = linkedMapOf(id(1) to Note(true, "UC-x", today), id(2) to Note(false, null, today))
        assertEquals(notes, AiMusic.decode(AiMusic.encode(notes)))
        assertTrue(AiMusic.decode("").isEmpty())
        assertTrue(AiMusic.decode("broken\n\nx y z").isEmpty())
    }

    @Test
    fun `YouTube's note is read by its help article in any language, and no answer is not a clean answer`() {
        fun answer(items: String) = """{"engagementPanels":[{"engagementPanelSectionListRenderer":{"content":{"structuredDescriptionContentRenderer":{"items":[$items]}}}}]}"""
        fun note(article: String) = """{"howThisWasMadeSectionViewModel":{"sectionTitle":{"content":"Cómo se hizo"},"url":"//support.google.com/youtube/$article?hl=es"}}"""
        assertEquals(true, readMadeWithAi(answer("{}," + note("answer/15447836"))))
        assertEquals(false, readMadeWithAi(answer("{}," + note("answer/15446725"))))
        assertEquals(false, readMadeWithAi(answer("{},{}")))
        assertNull(readMadeWithAi("{}"))
    }

    @Test
    fun `a request that names AI music gets it, and no ordinary word is read as one`() {
        for (p in listOf("música hecha con IA", "canciones de Suno", "AI covers", "inteligencia artificial")) assertTrue(p, AiMusic.asksForAi(p))
        for (p in listOf("reggaeton sin IA", "nada de IA", "que no sea hecha con IA", "without AI music")) assertFalse(p, AiMusic.asksForAi(p))
        for (p in listOf("reggaeton cristiano", "alegría", "Maria", "bailar", "salsa para la tía")) assertFalse(p, AiMusic.asksForAi(p))
    }
}
