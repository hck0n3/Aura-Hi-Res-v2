package iad1tya.echo.music.tvlink

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyPair
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2311: the QR works over the Wi-Fi both devices share, with the relay out of the way. */
class TvLinkLocalTest {
    private val port = DatagramSocket().use { it.localPort }
    private val keys = TvLinkKeys.generate()
    private val code = TvLinkCode.of(keys.public.encoded)
    private val received = CompletableFuture<TvLinkSession>()

    private fun device(code: String = this.code, keys: KeyPair = this.keys) = TvLinkLocal.Device(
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
                assertEquals("aura-tvlink 1 ${TvLinkCode.localId(code)}", text)
                assertFalse(text.contains(code))
            }
        }
        device(TvLinkCode.of(TvLinkKeys.generate().public.encoded)).use {
            TvLinkLocal.Phone(code, port).use { assertNull(it.hello(2_500)) }
        }
    }

    @Test
    fun `whoever photographed the QR cannot pass for the device`() {
        device(keys = TvLinkKeys.generate()).use {
            TvLinkLocal.Phone(code, port).use { assertNull(it.hello(2_500)) }
        }
    }

    @Test
    fun `somebody who answers first and says nothing does not keep the phone out`() {
        ServerSocket(0).use { mute ->
            device().use {
                DatagramSocket(port).use { udp ->
                    val packet = DatagramPacket(ByteArray(512), 512)
                    udp.receive(packet)
                    val reply = "aura-tvlink 1 ${TvLinkSeal.seal(code, "local", mute.localPort.toString().toByteArray())}".toByteArray()
                    udp.send(DatagramPacket(reply, reply.size, packet.socketAddress))
                    mute.accept()
                }
                TvLinkLocal.Phone(code, port).use { phone -> assertTrue(phone.send(sealed(phone.hello(6_000)!!, "KEY"))) }
            }
        }
    }

    /** Runs [answer] as the device, with its real hello, on a connection somebody else on the Wi-Fi could have opened. */
    private fun sentTo(before: (Int) -> Unit = {}, answer: (String) -> String): Boolean = TvLinkLocal.Phone(code, port).use { phone ->
        val tcp = DatagramSocket().use { udp ->
            udp.soTimeout = 3_000
            val call = "aura-tvlink 1 ${TvLinkCode.localId(code)}".toByteArray()
            udp.send(DatagramPacket(call, call.size, InetAddress.getLoopbackAddress(), port))
            val packet = DatagramPacket(ByteArray(512), 512)
            udp.receive(packet)
            val text = String(packet.data, 0, packet.length).removePrefix("aura-tvlink 1 ")
            TvLinkSeal.open(code, "local", text)!!.decodeToString().toInt()
        }
        before(tcp)
        Socket(InetAddress.getLoopbackAddress(), tcp).use { s ->
            s.getOutputStream().write((TvLinkSeal.seal(code, TvLinkSeal.HELLO, TvLinkPayload.hello("Aura TV", keys.public.encoded)) + "\n").toByteArray())
            val hello = phone.hello(2_000)!!
            thread { runCatching { s.getOutputStream().write((answer(s.getInputStream().bufferedReader().readLine()) + "\n").toByteArray()); s.close() } }
            phone.send(sealed(hello, "KEY"))
        }
    }

    @Test
    fun `only the device can say that the session arrived`() {
        assertTrue(sentTo { TvLinkLocal.ack(code, it) })
        assertFalse(sentTo { "ack" })
        assertFalse(sentTo { TvLinkLocal.ack(code, "another session") })
    }

    @Test
    fun `whoever connects and says nothing does not keep the device waiting`() {
        val mute = mutableListOf<Socket>()
        assertTrue(sentTo(before = { tcp -> repeat(4) { mute += Socket(InetAddress.getLoopbackAddress(), tcp) } }) { TvLinkLocal.ack(code, it) })
        mute.forEach { it.close() }
    }

    @Test
    fun `a device whose code ran out is gone for the phone, and the phone's side ends by itself`() {
        val closed = CompletableFuture<Unit>()
        TvLinkLocal.Phone(code, port, lifeMs = 4_000) { closed.complete(Unit) }.use { phone ->
            device().use { assertEquals("Aura TV", phone.hello(3_000)!!.device) }
            Thread.sleep(200)
            assertNull(phone.hello(0))
            closed.get(6, TimeUnit.SECONDS)
            assertFalse(phone.isOpen)
        }
    }
}
