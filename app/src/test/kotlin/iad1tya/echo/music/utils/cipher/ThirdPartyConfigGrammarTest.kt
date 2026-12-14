package iad1tya.echo.music.utils.cipher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1203 (owner 2026-12-14, «AUTORIZO TODO ESTO», item 4): from SimpMusic/Faraday only what has the expected shape.
 * Their `sig` is executed as JS in the cipher WebView, so it must be `id(int,int,INPUT)` (nested at most 3 deep, as in
 * Aura's own verified table); `nClass` one identifier; `sts` a JSON integer; and Aura's free-JS array form is never
 * read from a third party. Pure parse, no network.
 */
class ThirdPartyConfigGrammarTest {

    private fun players(entry: String) = """{"schemaVersion":1,"players":{"b6fad11a":$entry}}"""

    private fun parse(entry: String) = RemotePlayerConfig.parseThirdPartyConfigs(players(entry), "test")

    @Test
    fun `real registry shapes are accepted`() {
        val map = parse("""{"sig":"dS(7,2166,INPUT)","nClass":"np","sts":20699,"aliases":["27a3833a"]}""")
        assertEquals(2, map.size)
        assertEquals("dS(7,2166,INPUT)", map["b6fad11a"]?.sigJsExpression)
        assertEquals(20699, map["b6fad11a"]?.signatureTimestamp)
        assertTrue(map["b6fad11a"]!!.nJsExpression!!.contains("new g.np("))
        assertEquals(map["b6fad11a"], map["27a3833a"])
    }

    @Test
    fun `sig grammar accepts the real forms`() {
        listOf(
            "dS(7,2166,INPUT)",
            "\$9(2,6487,INPUT)",
            "abc(91,8942,INPUT)",
            "Ae(18,8747,mp(40,4203,INPUT))",
            "a(1,2,b(3,4,c(5,6,INPUT)))",
        ).forEach { assertTrue(it, RemotePlayerConfig.THIRD_PARTY_SIG_RE.matches(it)) }
    }

    @Test
    fun `sig grammar rejects anything else`() {
        listOf(
            "Ae(17,8744,INPUT);fetch(1)",
            "eval('x')",
            "Ae(1,2,INPUT)//",
            "Ae(1,123456,INPUT)",
            "Ae(1.5,2,INPUT)",
            "Ae(-1,2,INPUT)",
            "Ae(17, 8744, INPUT)",
            "a(1,2,b(3,4,c(5,6,d(7,8,INPUT))))",
            "a(1,2,b(3,4,INPUT)",
            "a(1,2,INPUT))",
            "1a(1,2,INPUT)",
            "Ae(1,2,window)",
            "a.b(1,2,INPUT)",
            "(function(){return 1})(INPUT)",
            "",
        ).forEach { assertFalse(it, RemotePlayerConfig.THIRD_PARTY_SIG_RE.matches(it)) }
    }

    @Test
    fun `an entry with a bad sig is dropped`() {
        assertTrue(parse("""{"sig":"Ae(17,8744,INPUT);evil()","nClass":"op","sts":20795}""").isEmpty())
    }

    @Test
    fun `an entry with a bad nClass is dropped`() {
        assertTrue(parse("""{"sig":"Ae(17,8744,INPUT)","nClass":"op(1);evil","sts":20795}""").isEmpty())
    }

    @Test
    fun `sts must be a positive JSON integer`() {
        assertTrue(parse("""{"sig":"Ae(17,8744,INPUT)","nClass":"op","sts":"20795"}""").isEmpty())
        assertTrue(parse("""{"sig":"Ae(17,8744,INPUT)","nClass":"op","sts":20795.5}""").isEmpty())
        assertTrue(parse("""{"sig":"Ae(17,8744,INPUT)","nClass":"op","sts":0}""").isEmpty())
        assertTrue(parse("""{"sig":"Ae(17,8744,INPUT)","nClass":"op"}""").isEmpty())
    }

    @Test
    fun `a bad alias is dropped but the entry stays`() {
        val map = parse("""{"sig":"Ae(17,8744,INPUT)","nClass":"op","sts":20795,"aliases":["nothex!!","9ffc6c7c"]}""")
        assertEquals(setOf("b6fad11a", "9ffc6c7c"), map.keys)
    }

    @Test
    fun `a key that is not a player hash is dropped`() {
        val json = """{"players":{"not-a-hash":{"sig":"Ae(17,8744,INPUT)","nClass":"op","sts":20795}}}"""
        assertTrue(RemotePlayerConfig.parseThirdPartyConfigs(json, "test").isEmpty())
    }

    @Test
    fun `aura's free-JS array form is never read from a third party`() {
        val auraArray =
            """[{"hash":"b6fad11a","signatureTimestamp":20795,"sigFuncName":"_expr_sig","sigJsExpression":"ig(2,6584,INPUT)","nFuncName":"_expr_n","nJsExpression":"(function(n){return n;})(INPUT)"}]"""
        assertTrue(RemotePlayerConfig.parseThirdPartyConfigs(auraArray, "test").isEmpty())
        assertTrue(RemotePlayerConfig.parseThirdPartyConfigs("""{"configs":$auraArray}""", "test").isEmpty())
        assertTrue(RemotePlayerConfig.parseThirdPartyConfigs("not json", "test").isEmpty())
        // Aura's own table keeps its trust (part B adds the signature on top).
        assertEquals("ig(2,6584,INPUT)", RemotePlayerConfig.parseConfigs(auraArray)["b6fad11a"]?.sigJsExpression)
    }

    @Test
    fun `fallbacks go through the strict parser only`() {
        val root = File("").absoluteFile.let { if (File(it, "app").exists()) it else it.parentFile }
        val text = File(root, "app/src/main/kotlin/com/music/echo/utils/cipher/RemotePlayerConfig.kt").readText()
        assertTrue(text.contains("for ((hash, config) in parseThirdPartyConfigs(body, source))"))
        assertNull(Regex("""in parseConfigs\(body\)""").find(text))
    }
}
