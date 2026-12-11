package iad1tya.echo.music.utils.cipher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner 2026-12-10: Aura table + Faraday/SimpMusic fallbacks. Pure parse only — no network.
 */
class RemotePlayerConfigParseTest {

    @Test
    fun `aura array still parses`() {
        val json =
            """[{"hash":"b6fad11a","signatureTimestamp":20795,"sigFuncName":"_expr_sig","sigJsExpression":"ig(2,6584,INPUT)","nFuncName":"_expr_n","nJsExpression":"(function(n){return n;})(INPUT)"}]"""
        val map = RemotePlayerConfig.parseConfigs(json)
        assertEquals(1, map.size)
        assertEquals(20795, map["b6fad11a"]?.signatureTimestamp)
        assertEquals("ig(2,6584,INPUT)", map["b6fad11a"]?.sigJsExpression)
    }

    @Test
    fun `faraday players convert to expressions and aliases`() {
        val json =
            """{"schemaVersion":1,"players":{"b6fad11a":{"sig":"Ae(17,8744,INPUT)","nClass":"op","sts":20795,"aliases":["9ffc6c7c"]}}}"""
        val map = RemotePlayerConfig.parseConfigs(json)
        assertEquals(2, map.size)
        val cfg = map["b6fad11a"]
        assertNotNull(cfg)
        assertEquals("Ae(17,8744,INPUT)", cfg!!.sigJsExpression)
        assertEquals(20795, cfg.signatureTimestamp)
        assertTrue(cfg.nJsExpression!!.contains("new g.op("))
        assertEquals(cfg, map["9ffc6c7c"])
    }

    @Test
    fun `rejects unsafe nClass`() {
        val json =
            """{"players":{"b6fad11a":{"sig":"Ae(17,8744,INPUT)","nClass":"op;evil()","sts":20795}}}"""
        assertTrue(RemotePlayerConfig.parseConfigs(json).isEmpty())
    }

    @Test
    fun `source keeps aura primary and lists faraday fallbacks`() {
        val root = File("").absoluteFile.let { if (File(it, "app").exists()) it else it.parentFile }
        val text = File(root, "app/src/main/kotlin/com/music/echo/utils/cipher/RemotePlayerConfig.kt").readText()
        assertTrue(text.contains("FALLBACK_CONFIG_URLS"))
        assertTrue(text.contains("maxrave-dev/simpmusic-files/main/registry/player_configs.json"))
        assertTrue(text.contains("MetrolistGroup/faraday/master/registry/player_configs.json"))
        assertTrue(text.contains("merged.putAll(primary)"))
        assertTrue(text.contains("replaceExisting: Boolean = false"))
        assertTrue(text.contains("if (replaceExisting) writeEtag(context, null)"))
    }
}
