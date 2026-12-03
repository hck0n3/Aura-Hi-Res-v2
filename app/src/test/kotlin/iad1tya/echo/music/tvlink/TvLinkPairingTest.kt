package iad1tya.echo.music.tvlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-03: the TV QR also puts the TV among the phone's connected devices (its device-sync room). */
class TvLinkPairingTest {
    private val typed = "ABCD-EFGH-JKMN-PQRS-TUVW"
    private val typedNormalized = "ABCDEFGHJKMNPQRSTUVW"
    private val fresh = "XYZ23456789ABCDEFGHJ"

    @Test
    fun `the phone's typed code travels and wins over the license`() {
        assertEquals(TvLinkPairing.Plan.Code(typedNormalized, created = false), TvLinkPairing.plan(typed, autoPairOn = true, hasLicenseRoom = true) { fresh })
    }

    @Test
    fun `a phone paired by its license sends no code (the license puts the TV in the same room)`() {
        assertEquals(TvLinkPairing.Plan.License, TvLinkPairing.plan(null, autoPairOn = true, hasLicenseRoom = true) { fresh })
        assertEquals(TvLinkPairing.Plan.License, TvLinkPairing.plan("not a code", autoPairOn = true, hasLicenseRoom = true) { fresh })
    }

    @Test
    fun `with no room at all (master key, demo, license pairing off) a new code is made for both`() {
        assertEquals(TvLinkPairing.Plan.Code(fresh, created = true), TvLinkPairing.plan(null, autoPairOn = true, hasLicenseRoom = false) { fresh })
        assertEquals(TvLinkPairing.Plan.Code(fresh, created = true), TvLinkPairing.plan("", autoPairOn = false, hasLicenseRoom = true) { fresh })
    }

    @Test
    fun `the pairing code and server survive the sealed payload and an old payload has none`() {
        val session = TvLinkSession("SAPISID=abc", "v", "d", "Pixel", syncCode = typedNormalized, syncServer = "https://my.example")
        assertEquals(session, TvLinkPayload.parseSession(TvLinkPayload.session(session)))
        val old = TvLinkPayload.parseSession(TvLinkPayload.session(TvLinkSession("SAPISID=abc", "v", "d", "Pixel")))!!
        assertEquals("", old.syncCode)
        assertEquals("", old.syncServer)
        assertEquals("a code alone is a session", typedNormalized, TvLinkPayload.parseSession(TvLinkPayload.session(TvLinkSession("", "", "", "Pixel", syncCode = typedNormalized)))!!.syncCode)
        assertNull(TvLinkPayload.parseSession(TvLinkPayload.session(TvLinkSession("", "", "", "Pixel"))))
    }
}
