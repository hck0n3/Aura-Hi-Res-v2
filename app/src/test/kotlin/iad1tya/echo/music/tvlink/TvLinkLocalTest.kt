package iad1tya.echo.music.tvlink

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2311: the QR works over the Wi-Fi both devices share, with the relay out of the way. */
class TvLinkLocalTest {
    private val port = DatagramSocket().use { it.localPort }
    private val code = TvLinkCode.generate()
    private val keys = TvLinkKeys.generate()
    private val received = CompletableFuture<TvLinkSession>()

    private fun device(code: String = this.code) = TvLinkLocal.Device(
        normalized = code,
        hello = TvLinkSeal.seal(code, TvLinkSeal.HELLO, TvLinkPayload.hello("Aura TV", keys.public.encoded)),
        port = port,
        targets = { listOf(InetAddress.getLoopbackAddress()) },
        open = { blob -> TvLinkSessionSeal.open(code, keys.private, blob)?.let(TvLinkPayload::parseSession) },
        onSession = received::complete,
    )

    private fun sealed(hello: TvLinkHello, key: String) = TvLinkSessionSeal.seal(
        code,
        TvLinkKeys.publicFrom(hello.publicKey)!!,
        TvLinkPayload.session(TvLinkSession("SAPISID=a", "", "", "samsung", licenseKey = key)),
    )

    @Test
    fun `the phone finds the device that shows its code and hands it the session once`() {
        device().use {
            TvLinkLocal.Phone(code, port).use { phone ->
                val hello = phone.hello(8_000)!!
                assertEquals("Aura TV", hello.device)
                assertTrue(hello.publicKey.contentEquals(keys.public.encoded))
                assertTrue(phone.send(sealed(hello, "KEY")))
            }
            assertEquals("KEY", received.get(3, TimeUnit.SECONDS).licenseKey)
        }
    }

    @Test
    fun `a phone that closes and scans again still gets there`() {
        device().use {
            TvLinkLocal.Phone(code, port).use { assertEquals("Aura TV", it.hello(8_000)!!.device) }
            TvLinkLocal.Phone(code, port).use { phone -> assertTrue(phone.send(sealed(phone.hello(8_000)!!, "AGAIN"))) }
            assertEquals("AGAIN", received.get(3, TimeUnit.SECONDS).licenseKey)
        }
    }

    @Test
    fun `a session that is not for this device is never applied nor acknowledged`() {
        device().use {
            TvLinkLocal.Phone(code, port).use { phone ->
                val stranger = TvLinkHello("x", TvLinkKeys.generate().public.encoded)
                phone.hello(8_000)!!
                assertFalse(phone.send(sealed(stranger, "KEY")))
            }
        }
        assertFalse(received.isDone)
    }

    @Test
    fun `another code is not answered, and the network hears nothing but the hash`() {
        DatagramSocket(port).use { heard ->
            heard.soTimeout = 3_000
            device().use {
                val packet = DatagramPacket(ByteArray(512), 512)
                heard.receive(packet)
                val text = String(packet.data, 0, packet.length)
                assertEquals("aura-tvlink 1 ${TvLinkCode.relayId(code)}", text)
                assertFalse(text.contains(code))
            }
        }
        device(TvLinkCode.generate()).use {
            TvLinkLocal.Phone(code, port).use { assertNull(it.hello(2_500)) }
        }
    }
}
