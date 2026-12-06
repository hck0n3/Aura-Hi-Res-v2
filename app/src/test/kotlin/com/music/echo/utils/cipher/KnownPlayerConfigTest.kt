package iad1tya.echo.music.utils.cipher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Row 944: player 05692067 ships inside the app with the values verified against the real player file
 * (scripts/verify/player_verify.mjs, sig PASS, n PASS) and published in player_configs.json on main.
 * They are never edited by hand: a different player gets a different entry.
 */
class KnownPlayerConfigTest {

    @Test
    fun player05692067KeepsItsVerifiedValues() {
        val config = FunctionNameExtractor.getHardcodedConfig("05692067")
        assertNotNull("05692067 must be in KNOWN_PLAYER_CONFIGS", config)
        config!!
        assertEquals(20788, config.signatureTimestamp)
        assertEquals("_expr_sig", config.sigFuncName)
        assertEquals("Ea(9,1545,Fa(25,7487,INPUT))", config.sigJsExpression)
        assertEquals("_expr_n", config.nFuncName)
        assertEquals(
            "(function(n){try{var u=new g.Ca('https://x.googlevideo.com/videoplayback?n='+n,true);" +
                "var t=u.get('n');return(t&&t!==n)?t:n;}catch(e){return n;}})(INPUT)",
            config.nJsExpression,
        )
    }
}
