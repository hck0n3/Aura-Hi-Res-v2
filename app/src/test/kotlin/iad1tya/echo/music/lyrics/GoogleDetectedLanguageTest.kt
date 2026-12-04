package iad1tya.echo.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The detected source language of the two keyless Google shapes (the ones [GoogleTranslatedAlignmentTest] pins for the text):
 * dict-chrome-ex with `sl=auto` answers `[["text","lang"]]`, gtx `single` carries the language as its third element. The lyrics keep
 * reading only the text ([parseGoogleTResponse] / [parseGtxSingleResponse] are unchanged).
 */
class GoogleDetectedLanguageTest {

    @Test
    fun `the dict-chrome-ex pair shape gives its language`() {
        assertEquals("en", parseGoogleTDetectedLanguage("""[["Hola Mundo","en"]]"""))
        assertEquals("fr", parseGoogleTDetectedLanguage("""[["Hola ","fr"],["mundo","fr"]]"""))
    }

    @Test
    fun `the plain shape, an html page or garbage give no language`() {
        assertNull(parseGoogleTDetectedLanguage("""["hola mundo"]"""))
        assertNull(parseGoogleTDetectedLanguage("<html><head><title>Sorry...</title>"))
        assertNull(parseGoogleTDetectedLanguage("[]"))
        assertNull(parseGoogleTDetectedLanguage("""[["Hola",""]]"""))
    }

    @Test
    fun `a deadline already passed asks nothing`() {
        // Review fix: the information translation's 30 s hold over blocking calls; the lyrics pass no deadline.
        val start = System.nanoTime()
        assertNull(GoogleKeylessTranslate.batch("hello", "es", okhttp3.OkHttpClient(), deadlineNanos = start - 1))
        assertTrue("no request was started", System.nanoTime() - start < 1_000_000_000L)
    }

    @Test
    fun `gtx gives the language of its third element`() {
        val body = """[[["primera línea de letra\n","first line of lyrics\n",null,null,3],["y un tercero","and a third one",null,null,3]],null,"en",null,null,null,null,[]]"""
        assertEquals("en", parseGtxDetectedLanguage(body))
        assertEquals(listOf("primera línea de letra", "y un tercero"), parseGtxSingleResponse(body))
        assertNull(parseGtxDetectedLanguage("""[[],null,null]"""))
        assertNull(parseGtxDetectedLanguage("<html>429</html>"))
    }
}
