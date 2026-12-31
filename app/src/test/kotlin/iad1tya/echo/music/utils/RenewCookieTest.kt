package iad1tya.echo.music.utils

import com.music.innertube.utils.renewCookie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Row 2372: what Google renews of the session is kept, and nothing an answer says can sign anybody out. */
class RenewCookieTest {
    private val cookie = "SID=s; SAPISID=a; __Secure-3PSIDTS=old"

    @Test
    fun `the renewed value replaces the old one and a new one is added`() {
        assertEquals(
            "SID=s; SAPISID=a; __Secure-3PSIDTS=new; __Secure-1PSIDTS=one",
            renewCookie(cookie, listOf("__Secure-3PSIDTS=new; Path=/; Secure; HttpOnly", "__Secure-1PSIDTS=one; Path=/")),
        )
    }

    @Test
    fun `a deletion, another cookie or the same value change nothing`() {
        assertNull(renewCookie(cookie, listOf("__Secure-3PSIDTS=; Max-Age=0", "__Secure-3PSIDTS=EXPIRED; Path=/")))
        assertNull(renewCookie(cookie, listOf("SAPISID=other; Path=/", "SID=EXPIRED", "YSC=x; Path=/")))
        assertNull(renewCookie(cookie, listOf("__Secure-3PSIDTS=old; Path=/")))
        assertNull(renewCookie(cookie, emptyList()))
    }
}
