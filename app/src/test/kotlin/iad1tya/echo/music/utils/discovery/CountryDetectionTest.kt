package iad1tya.echo.music.utils.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountryDetectionTest {

    private class Fake(
        val explicit: String? = null,
        val network: String? = null,
        val sim: String? = null,
        val internet: String? = null,
        val locale: String? = null,
    ) : CountryDetection.Sources {
        val asked = mutableListOf<String>()
        override fun explicit() = explicit.also { asked += "explicit" }
        override fun network() = network.also { asked += "network" }
        override fun sim() = sim.also { asked += "sim" }
        override fun internet() = internet.also { asked += "internet" }
        override fun locale() = locale.also { asked += "locale" }
    }

    @Test
    fun `the country picked in Ajustes wins over where the device is`() {
        assertEquals("mx", CountryDetection.resolve(Fake(explicit = "MX", network = "hn", sim = "hn", internet = "hn", locale = "es")))
    }

    @Test
    fun `the order is network, SIM, internet, locale, us`() {
        assertEquals("hn", CountryDetection.resolve(Fake(network = "hn", sim = "gt", internet = "us", locale = "es")))
        assertEquals("gt", CountryDetection.resolve(Fake(sim = "gt", internet = "us", locale = "es")))
        assertEquals("hn", CountryDetection.resolve(Fake(internet = "hn", locale = "es")))
        assertEquals("es", CountryDetection.resolve(Fake(locale = "es")))
        assertEquals("us", CountryDetection.resolve(Fake()))
    }

    @Test
    fun `the internet is not asked once the network answers`() {
        val phone = Fake(network = "hn", internet = "us")
        CountryDetection.resolve(phone)
        assertEquals(listOf("explicit", "network"), phone.asked)
    }

    @Test
    fun `blank, system default and invalid values are skipped, case normalized`() {
        assertEquals(
            "hn",
            CountryDetection.resolve(Fake(explicit = "system", network = " ", sim = "", internet = " HN ", locale = "es")),
        )
        assertEquals("hn", CountryDetection.resolve(Fake(explicit = "SYSTEM_DEFAULT", network = "h1", sim = "hnd", locale = "Hn")))
        assertNull(CountryDetection.normalize("ñu"))
        assertNull(CountryDetection.normalize(null))
    }

    private val hour = 60 * 60 * 1000L
    private val ttl = 12 * hour
    private val retry = 5 * 60 * 1000L

    @Test
    fun `a failed ask keeps the last internet country however old, and is not repeated for a while`() {
        val stale = CountryDetection.InternetMemory(country = "hn", seenAtMs = 0L)
        val now = 30 * hour
        assertTrue("older than the TTL: asked again", CountryDetection.shouldAsk(stale, now, ttl, retry))
        val failed = CountryDetection.afterAsk(stale, null, now)
        assertEquals("hn", failed.country)
        assertEquals(now, failed.failedAtMs)
        assertFalse("just failed: not asked again", CountryDetection.shouldAsk(failed, now + retry - 1, ttl, retry))
        assertTrue("the retry window is over", CountryDetection.shouldAsk(failed, now + retry, ttl, retry))
        val answered = CountryDetection.afterAsk(failed, "GT", now + retry)
        assertEquals(CountryDetection.InternetMemory("gt", now + retry), answered)
        assertFalse("a fresh answer is reused", CountryDetection.shouldAsk(answered, now + retry + ttl - 1, ttl, retry))
    }

    @Test
    fun `with no country ever known a failure gives none, and is remembered too`() {
        val failed = CountryDetection.afterAsk(CountryDetection.InternetMemory(), null, 1_000L)
        assertNull(failed.country)
        assertFalse(CountryDetection.shouldAsk(failed, 1_000L + retry - 1, ttl, retry))
        assertTrue("a clock moved back asks again", CountryDetection.shouldAsk(failed, 0L, ttl, retry))
        assertNull("an invalid answer is a failure", CountryDetection.afterAsk(CountryDetection.InternetMemory(), "usa", 5L).country)
    }

    @Test
    fun `the Apple Music redirect gives the storefront`() {
        assertEquals("us", CountryDetection.appleStorefront("https://music.apple.com/us/new"))
        assertEquals("hn", CountryDetection.appleStorefront("/HN/new"))
        assertEquals("hn", CountryDetection.appleStorefront("https://music.apple.com/hn"))
        assertEquals("es", CountryDetection.appleStorefront("https://music.apple.com/es?l=en"))
        assertNull(CountryDetection.appleStorefront(null))
        assertNull(CountryDetection.appleStorefront("https://music.apple.com/new"))
        assertNull(CountryDetection.appleStorefront("https://www.apple.com/us/"))
        assertNull(CountryDetection.appleStorefront("https://music.apple.com/usa/new"))
    }
}
