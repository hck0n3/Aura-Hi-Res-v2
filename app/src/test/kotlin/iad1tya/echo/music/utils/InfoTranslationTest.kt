package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: the artist and album information is offered in the app's language — texts written by people in it first, machine
 * translation only for what does not exist in it, with «Traducido del inglés · Ver original». The pure parts, no network.
 */
class InfoTranslationTest {

    @Test
    fun `languages compare by their base, whatever the region`() {
        assertEquals("es", InfoLanguage.base("es-419"))
        assertEquals("es", InfoLanguage.base("es-MX"))
        assertEquals("he", InfoLanguage.base("iw"))
        assertEquals("pt", InfoLanguage.base("pt_BR"))
        assertNull(InfoLanguage.base(""))
        assertNull(InfoLanguage.base(null))
        assertTrue(InfoLanguage.same("es-MX", "es-419"))
        assertFalse(InfoLanguage.same("en-US", "es-419"))
        assertFalse("unknown is never the same", InfoLanguage.same(null, "es"))
    }

    @Test
    fun `a text is translated when its language is not the app's, or unknown`() {
        assertFalse(InfoLanguage.needsTranslation("es-MX", "es-419"))
        assertTrue(InfoLanguage.needsTranslation("en", "es-419"))
        assertTrue("Spotify or an unknown source: Google detects it", InfoLanguage.needsTranslation(null, "es-419"))
    }

    @Test
    fun `the target is the lyrics' variant of the app language, else the app language`() {
        assertEquals("es-419", InfoLanguage.translationTarget("es-MX", "es-419"))
        assertEquals("en-US", InfoLanguage.translationTarget("en-US", "es-419"))
        assertEquals("pt-BR", InfoLanguage.translationTarget("pt-BR", null))
    }

    @Test
    fun `albums look in the app language first, then in English`() {
        assertEquals(
            listOf(
                InfoSourceOrder.Step.Wikipedia("es"),
                InfoSourceOrder.Step.Apple("es"),
                InfoSourceOrder.Step.Wikipedia("en"),
                InfoSourceOrder.Step.Apple("en"),
            ),
            InfoSourceOrder.album("es-419"),
        )
        assertEquals(
            "an English app asks each source once",
            listOf(InfoSourceOrder.Step.Wikipedia("en"), InfoSourceOrder.Step.Apple("en")),
            InfoSourceOrder.album("en-US"),
        )
    }

    @Test
    fun `artists look at Wikipedia and Apple in the app language, then English Wikipedia`() {
        assertEquals(
            listOf(InfoSourceOrder.Step.Wikipedia("es"), InfoSourceOrder.Step.Apple("es"), InfoSourceOrder.Step.Wikipedia("en")),
            InfoSourceOrder.artist("es-MX"),
        )
        assertEquals(listOf(InfoSourceOrder.Step.Wikipedia("en"), InfoSourceOrder.Step.Apple("en")), InfoSourceOrder.artist("en"))
        assertEquals("no language: English", InfoSourceOrder.artist(null), InfoSourceOrder.artist("en"))
    }

    @Test
    fun `Wikipedia album titles follow each edition's naming, English as before`() {
        val en = InfoSourceOrder.wikipediaAlbumTitles("Thriller", "Michael Jackson", "en")
        assertEquals(listOf("Thriller (Michael Jackson album)", "Thriller (Michael Jackson)"), en.precise)
        assertEquals(listOf("Thriller (album)", "Thriller"), en.generic)
        val es = InfoSourceOrder.wikipediaAlbumTitles("Thriller", "Michael Jackson", "es")
        assertEquals(listOf("Thriller (álbum de Michael Jackson)", "Thriller (Michael Jackson)"), es.precise)
        assertEquals(listOf("Thriller (álbum)", "Thriller"), es.generic)
        val pt = InfoSourceOrder.wikipediaAlbumTitles("Thriller", null, "pt")
        assertTrue(pt.precise.isEmpty())
        assertEquals(listOf("Thriller"), pt.generic)
    }

    @Test
    fun `a saved album description is looked up again once per app language, unless it already is in it`() {
        assertTrue("saved before the record existed", AlbumDescriptionMemo.needsLookup(null, "es-419"))
        val english = AlbumDescriptionMemo("en", "es", fromApple = false)
        assertFalse("already looked up for Spanish", AlbumDescriptionMemo.needsLookup(english, "es-MX"))
        assertTrue("the app language changed", AlbumDescriptionMemo.needsLookup(english, "pt-BR"))
        assertFalse(AlbumDescriptionMemo.needsLookup(AlbumDescriptionMemo("es", "en", fromApple = true), "es-419"))
        assertEquals(english, AlbumDescriptionMemo.decode(english.encode()))
        val apple = AlbumDescriptionMemo(null, "es", fromApple = true)
        assertEquals(apple, AlbumDescriptionMemo.decode(apple.encode()))
        assertNull(AlbumDescriptionMemo.decode("garbage"))
        assertNull(AlbumDescriptionMemo.decode(null))
        val dated = AlbumDescriptionMemo(null, "es", fromApple = false, checkedDay = 20_600L)
        assertEquals(dated, AlbumDescriptionMemo.decode(dated.encode()))
        assertEquals("a record from before the day was kept", AlbumDescriptionMemo("en", "es", false, 0L), AlbumDescriptionMemo.decode("en|es|"))
    }

    @Test
    fun `an album no source has a text for is looked up again only after a month`() {
        val today = 20_600L
        assertTrue("never looked up", AlbumDescriptionMemo.lookUpMissing(null, "es-419", today))
        val nothing = AlbumDescriptionMemo(null, "es", fromApple = false, checkedDay = today - 3)
        assertFalse(AlbumDescriptionMemo.lookUpMissing(nothing, "es-MX", today))
        assertTrue("another app language", AlbumDescriptionMemo.lookUpMissing(nothing, "en-US", today))
        assertTrue("a month later", AlbumDescriptionMemo.lookUpMissing(nothing.copy(checkedDay = today - 30), "es", today))
        assertTrue("an undated record", AlbumDescriptionMemo.lookUpMissing(nothing.copy(checkedDay = 0), "es", today))
        assertTrue(
            "a text was found but is not saved any more",
            AlbumDescriptionMemo.lookUpMissing(AlbumDescriptionMemo("es", "es", false, today), "es", today),
        )
    }

    @Test
    fun `a text goes in pieces of one line each and comes back with its paragraphs`() {
        val text = "First paragraph.\n\nSecond one.\nThird."
        val plan = TranslationText.plan(text, 4000)
        assertEquals(listOf("First paragraph.", "Second one.", "Third."), plan.pieces)
        assertEquals(
            "Primer párrafo.\n\nSegundo.\nTercero.",
            TranslationText.rebuild(plan, listOf("Primer párrafo.", "Segundo.", "Tercero.")),
        )
        assertNull("a short answer is never shifted onto other paragraphs", TranslationText.rebuild(plan, listOf("a", "b")))
    }

    @Test
    fun `a line longer than a batch is cut at its sentences, and joined again with a space`() {
        val line = "One two three. Four five six. Seven eight nine."
        val plan = TranslationText.plan(line, 20)
        assertTrue(plan.pieces.all { it.length <= 20 })
        assertEquals(listOf("One two three.", "Four five six.", "Seven eight nine."), plan.pieces)
        assertEquals(line, TranslationText.rebuild(plan, plan.pieces))
        val long = "x".repeat(45)
        assertEquals(listOf(20, 20, 5), TranslationText.plan(long, 20).pieces.map { it.length })
    }

    @Test
    fun `batches hold whole pieces up to the limit`() {
        val batches = TranslationText.batches(listOf("aaaa", "bbbb", "cccc"), 9)
        assertEquals(listOf(listOf("aaaa", "bbbb"), listOf("cccc")), batches)
        assertEquals(1, TranslationText.batches(listOf("a", "b", "c"), 4000).size)
    }

    @Test
    fun `the source's own language wins over Google's detection`() {
        val translated = TranslationDecision.decide("Hello world", "Hola mundo", detected = "fr", hint = "en", target = "es-419")
        assertEquals(TranslationEntry("Hola mundo", "en"), translated)
        assertEquals(
            "a source already in the target needs nothing",
            TranslationEntry(null, "es-MX"),
            TranslationDecision.decide("Hola", "Hola", detected = null, hint = "es-MX", target = "es-419"),
        )
    }

    @Test
    fun `an unknown source is decided by Google's detection`() {
        assertEquals(
            TranslationEntry(null, "es"),
            TranslationDecision.decide("Hola mundo", "Hola mundo!", detected = "es", hint = null, target = "es-419"),
        )
        assertEquals(
            TranslationEntry("Hola mundo", "en"),
            TranslationDecision.decide("Hello world", "Hola mundo", detected = "en", hint = null, target = "es-419"),
        )
        assertEquals(
            "an answer equal to the text is no translation",
            TranslationEntry(null, null),
            TranslationDecision.decide("Coldplay  ", "coldplay", detected = null, hint = null, target = "es"),
        )
    }

    @Test
    fun `the cache key never holds the text, and depends on the target language only by its base`() {
        val key = translationCacheKey("Coldplay is a British band", "es-419")
        assertFalse(key.contains("Coldplay"))
        assertEquals(key, translationCacheKey("Coldplay is a British band", "es-MX"))
        assertNotEquals(key, translationCacheKey("Coldplay is a British band", "pt-BR"))
        assertNotEquals(key, translationCacheKey("Coldplay is a band", "es-419"))
    }

    @Test
    fun `the memory cache keeps the most recently used entries`() {
        val lru = BoundedLru<String, Int>(2)
        lru["a"] = 1
        lru["b"] = 2
        assertEquals(1, lru["a"])
        lru["c"] = 3
        assertNull("b was the least recently used", lru["b"])
        assertEquals(listOf("a" to 1, "c" to 3), lru.entries())
        assertEquals(2, lru.size())
    }

    @Test
    fun `an unanswered text is not asked again for a while`() {
        val failures = RecentFailures(windowMs = 300_000L)
        assertFalse(failures.blocked("k", 1_000L))
        failures.record("k", 1_000L)
        assertTrue(failures.blocked("k", 1_000L))
        assertTrue(failures.blocked("k", 300_999L))
        assertFalse("asked again after the window", failures.blocked("k", 301_000L))
        assertFalse("another text is not held back", failures.blocked("other", 2_000L))
    }

    @Test
    fun `the disk cache round-trips texts with tabs, line breaks and backslashes`() {
        val entries = listOf(
            "k1|es" to TranslationEntry("Línea uno\n\nLínea\tdos \\ fin", "en"),
            "k2|es" to TranslationEntry(null, "es"),
            "k3|es" to TranslationEntry("Texto", null),
        )
        assertEquals(entries, TranslationCacheCodec.decode(TranslationCacheCodec.encode(entries)))
        assertTrue("a damaged line is skipped", TranslationCacheCodec.decode("broken line\n\t\t").isEmpty())
        val encoded = TranslationCacheCodec.encode(entries)
        val torn = encoded.substring(0, encoded.length - 4)
        assertEquals("a line cut by a torn write is skipped, the whole ones are kept", entries.dropLast(1), TranslationCacheCodec.decode(torn))
    }
}
