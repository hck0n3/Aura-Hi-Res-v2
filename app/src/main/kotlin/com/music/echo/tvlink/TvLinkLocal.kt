package iad1tya.echo.music.tvlink

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/**
 * Registry row 2311 (owner 2026-12-27: «necesito tener una alternativa para cuando pase eso de los QR»): the same QR over the Wi-Fi both
 * devices share, for when the relay fails. Pure JVM, tested as is; `crates/license/src/local.rs` in Aura PC speaks the same.
 *
 * The device that shows the code calls out on the network ([Device]) and the phone that scanned it answers ([Phone]): in this direction
 * a computer's firewall has nothing to let in. What travels is what the relay carries, sealed the same way (the hello with the code, the
 * session also to the key of the device that shows it), so whoever listens on the Wi-Fi reads as little as the relay does.
 *
 *   device -> everyone, UDP [PORT]:  `aura-tvlink 1 <relayId>`
 *   phone  -> that device, UDP:      `aura-tvlink 1 <its TCP port, sealed with the code>`
 *   device -> phone, TCP, one line each: sealed hello; then phone -> device: sealed session; then device -> phone: `ack`
 */
object TvLinkLocal {
    const val PORT = 47915
    private const val PREFIX = "aura-tvlink 1 "
    private const val SEAL = "local"
    private const val ACK = "ack"
    private const val MAX_LINE = 48 * 1024
    private const val CALL_EVERY_MS = 2_000
    private const val CONNECT_MS = 3_000
    private const val ANSWER_MS = 8_000

    /** The phone: answers the device that shows this code, once each. [close] it when the code is done with. */
    class Phone(private val normalized: String, port: Int = PORT) : Closeable {
        private class Link(val socket: Socket, val hello: TvLinkHello)

        private val lock = Object()
        private var link: Link? = null
        @Volatile private var closed = false
        private val tcp = ServerSocket(0)
        private val udp = try {
            DatagramSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(port))
            }
        } catch (e: IOException) {
            tcp.close()
            throw e
        }

        init {
            thread(isDaemon = true, name = "tvlink-answer") { runCatching { answer() } }
            thread(isDaemon = true, name = "tvlink-accept") { runCatching { accept() } }
        }

        private fun answer() {
            val call = PREFIX + TvLinkCode.relayId(normalized)
            val reply = (PREFIX + TvLinkSeal.seal(normalized, SEAL, tcp.localPort.toString().toByteArray())).toByteArray()
            val packet = DatagramPacket(ByteArray(512), 512)
            while (!closed) {
                packet.length = packet.data.size
                udp.receive(packet)
                if (packet.text() == call) runCatching { udp.send(DatagramPacket(reply, reply.size, packet.socketAddress)) }
            }
        }

        private fun accept() {
            while (!closed) {
                val socket = tcp.accept()
                val hello = runCatching {
                    socket.soTimeout = CONNECT_MS
                    socket.getInputStream().line()?.let { TvLinkSeal.open(normalized, TvLinkSeal.HELLO, it) }?.let(TvLinkPayload::parseHello)
                }.getOrNull()
                synchronized(lock) {
                    val known = link
                    // As on the relay, the first hello stays: a later one is only the same device connecting again.
                    if (closed || hello == null || (known != null && !known.hello.publicKey.contentEquals(hello.publicKey))) {
                        socket.quietly()
                    } else {
                        known?.socket?.quietly()
                        link = Link(socket, hello)
                        lock.notifyAll()
                    }
                }
            }
        }

        private fun next(after: Link?, waitMs: Long): Link? = synchronized(lock) {
            val until = System.nanoTime() + waitMs * 1_000_000
            while (!closed && (link == null || link === after)) {
                val left = (until - System.nanoTime()) / 1_000_000
                if (left <= 0) return null
                lock.wait(left)
            }
            link.takeIf { !closed }
        }

        /** The device that shows the code, or null when none called within [waitMs]. Blocks. */
        fun hello(waitMs: Long): TvLinkHello? = next(null, waitMs)?.hello

        /** Hands over the sealed session; true once the device opened it. A connection that died meanwhile gets one more. Blocks. */
        fun send(sealed: String): Boolean {
            var used: Link? = null
            repeat(2) {
                val now = next(used, ANSWER_MS.toLong()) ?: return false
                used = now
                val answer = runCatching {
                    now.socket.soTimeout = ANSWER_MS
                    now.socket.say(sealed)
                    now.socket.getInputStream().line()
                }.getOrNull()
                if (answer == ACK) return true
            }
            return false
        }

        override fun close() {
            closed = true
            udp.close()
            tcp.quietly()
            synchronized(lock) {
                link?.socket?.quietly()
                lock.notifyAll()
            }
        }
    }

    /**
     * The device that shows the code: calls every two seconds until the phone answers, and [close] when the code leaves the screen.
     * [open] opens a sealed session (null when it is not for this device, which then keeps calling) and [onSession] gets it once.
     */
    class Device<T : Any>(
        private val normalized: String,
        private val hello: String,
        private val port: Int = PORT,
        private val targets: () -> List<InetAddress> = ::everyone,
        private val open: (String) -> T?,
        private val onSession: (T) -> Unit,
    ) : Closeable {
        @Volatile private var closed = false
        @Volatile private var socket: Socket? = null
        private val udp = DatagramSocket().apply { broadcast = true }

        init {
            thread(isDaemon = true, name = "tvlink-call") {
                while (!closed) {
                    val session = runCatching { call()?.let(::exchange) }.getOrNull()
                    if (session == null) {
                        // Never a tight loop, whatever the network answers.
                        if (!closed) Thread.sleep(500)
                        continue
                    }
                    if (!closed) onSession(session)
                    break
                }
                udp.close()
            }
        }

        private fun call(): InetSocketAddress? {
            val probe = (PREFIX + TvLinkCode.relayId(normalized)).toByteArray()
            for (to in runCatching(targets).getOrDefault(emptyList())) {
                runCatching { udp.send(DatagramPacket(probe, probe.size, to, port)) }
            }
            val packet = DatagramPacket(ByteArray(512), 512)
            val until = System.nanoTime() + CALL_EVERY_MS * 1_000_000L
            while (!closed) {
                val left = ((until - System.nanoTime()) / 1_000_000).toInt()
                if (left <= 0) return null
                udp.soTimeout = left
                packet.length = packet.data.size
                try {
                    udp.receive(packet)
                } catch (_: SocketTimeoutException) {
                    return null
                }
                val text = packet.text()
                if (!text.startsWith(PREFIX)) continue
                // Only a phone that scanned this code can write this.
                val tcp = TvLinkSeal.open(normalized, SEAL, text.removePrefix(PREFIX))?.decodeToString()?.toIntOrNull()
                if (tcp != null && tcp in 1..65535) return InetSocketAddress(packet.address, tcp)
            }
            return null
        }

        private fun exchange(phone: InetSocketAddress): T? = Socket().use { s ->
            socket = s
            if (closed) return null
            s.connect(phone, CONNECT_MS)
            s.say(hello)
            // The person is still deciding on the phone.
            s.soTimeout = TvLinkCode.TTL_MS.toInt()
            val session = s.getInputStream().line()?.let(open)
            if (session != null) s.say(ACK)
            session
        }

        override fun close() {
            closed = true
            udp.close()
            socket?.quietly()
        }
    }

    /** Every network this device is on. The general address alone leaves by one of them only. */
    private fun everyone(): List<InetAddress> =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")

    private fun DatagramPacket.text() = String(data, offset, length, Charsets.UTF_8)

    private fun Socket.say(line: String) = getOutputStream().run {
        write((line + "\n").toByteArray())
        flush()
    }

    private fun InputStream.line(): String? {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (out.size() <= MAX_LINE) {
            val n = read(chunk)
            if (n < 0) return null
            val end = (0 until n).firstOrNull { chunk[it] == '\n'.code.toByte() }
            out.write(chunk, 0, end ?: n)
            if (end != null) return out.toString("UTF-8")
        }
        return null
    }

    private fun Closeable.quietly() {
        runCatching { close() }
    }
}
