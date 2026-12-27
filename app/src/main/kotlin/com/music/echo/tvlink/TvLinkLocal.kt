package iad1tya.echo.music.tvlink

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

/**
 * Registry row 2311 (owner 2026-12-27: «necesito tener una alternativa para cuando pase eso de los QR»): the same QR over the Wi-Fi both
 * devices share, for when the relay fails. Pure JVM, tested as is; `crates/license/src/local.rs` in Aura PC speaks the same.
 *
 * The device that shows the code calls out on the network ([Device]) and the phone that scanned it answers ([Phone]): in this direction
 * the Windows firewall, which lets in the answer to a call, does not have to be opened. What travels is what the relay carries, sealed the same way (the hello with the code, the
 * session also to the key of the device that shows it), so whoever listens on the Wi-Fi reads as little as the relay does.
 *
 *   device -> everyone, UDP [PORT]:  `aura-tvlink 1 <localId>`
 *   phone  -> that device, UDP:      `aura-tvlink 1 <its TCP port, sealed with the code>`
 *   device -> phone, TCP, one line each: sealed hello; then phone -> device: sealed session; then device -> phone: a hash of that
 *                                  session line, sealed with the code, so nobody else on the Wi-Fi can say it arrived
 */
object TvLinkLocal {
    const val PORT = 47915
    private const val PREFIX = "aura-tvlink 1 "
    private const val SEAL = "local"
    private const val ACK = "ack"
    private const val MAX_HELLOS = 16
    private const val MAX_LINE = 48 * 1024
    private const val CALL_EVERY_MS = 2_000
    private const val CONNECT_MS = 3_000
    private const val ANSWER_MS = 8_000
    private const val MAX_TALKS = 4

    /**
     * The phone: answers the device that shows this code. [close] it when the code is done with; it closes itself when the code can no
     * longer be alive. [onClosed] runs once.
     */
    class Phone(
        private val normalized: String,
        port: Int = PORT,
        private val lifeMs: Long = TvLinkCode.TTL_MS,
        private val onClosed: () -> Unit = {},
    ) : Closeable {
        private class Link(val socket: Socket, val hello: TvLinkHello)

        private val lock = Object()
        private var link: Link? = null
        @Volatile private var closed = false
        private val tcp = ServerSocket(0)
        private val hellos = Semaphore(MAX_HELLOS)
        val isOpen: Boolean get() = !closed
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
            thread(isDaemon = true, name = "tvlink-answer") {
                runCatching { answer() }
                close()
            }
            thread(isDaemon = true, name = "tvlink-accept") { runCatching { accept() } }
        }

        private fun answer() {
            val call = PREFIX + TvLinkCode.localId(normalized)
            val reply = (PREFIX + TvLinkSeal.seal(normalized, SEAL, tcp.localPort.toString().toByteArray())).toByteArray()
            val packet = DatagramPacket(ByteArray(512), 512)
            val until = System.nanoTime() + lifeMs * 1_000_000
            while (!closed) {
                packet.length = packet.data.size
                udp.soTimeout = ((until - System.nanoTime()) / 1_000_000).toInt().coerceAtLeast(1)
                // Its timeout ends this loop, and with it the phone's side.
                udp.receive(packet)
                if (System.nanoTime() >= until) return
                if (packet.text() == call) runCatching { udp.send(DatagramPacket(reply, reply.size, packet.socketAddress)) }
            }
        }

        private fun accept() {
            while (!closed) {
                val socket = tcp.accept()
                // Each on its own: somebody who connects and says nothing must not keep the device waiting behind.
                if (!hellos.tryAcquire()) {
                    socket.quietly()
                    continue
                }
                thread(isDaemon = true, name = "tvlink-hello") {
                    try {
                        meet(socket)
                    } finally {
                        hellos.release()
                    }
                }
            }
        }

        private fun meet(socket: Socket) {
            val hello = runCatching {
                socket.line(CONNECT_MS)?.let { TvLinkSeal.open(normalized, TvLinkSeal.HELLO, it) }?.let(TvLinkPayload::parseHello)
            }.getOrNull()
            synchronized(lock) {
                // Only the device the code was made by ([TvLinkCode.of]), not whoever else has seen the code.
                if (closed || hello == null || TvLinkCode.of(hello.publicKey) != normalized) {
                    socket.quietly()
                } else {
                    link?.socket?.quietly()
                    link = Link(socket, hello)
                    lock.notifyAll()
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
        fun hello(waitMs: Long): TvLinkHello? {
            synchronized(lock) { link?.takeUnless { it.alive() }?.let { it.socket.quietly(); link = null } }
            return next(null, waitMs)?.hello
        }

        /** The device says nothing until it gets the session: anything but silence is a connection that ended. */
        private fun Link.alive(): Boolean = try {
            socket.soTimeout = 1
            socket.getInputStream().read()
            false
        } catch (_: SocketTimeoutException) {
            true
        } catch (_: IOException) {
            false
        }

        /** Hands over the sealed session; true once the device opened it. A connection that died meanwhile gets one more. Blocks. */
        fun send(sealed: String): Boolean {
            var used: Link? = null
            repeat(2) {
                val now = next(used, ANSWER_MS.toLong()) ?: return false
                used = now
                val answer = runCatching {
                    now.socket.soTimeout = ANSWER_MS
                    now.socket.say(sealed)
                    now.socket.line()
                }.getOrNull()
                if (answer != null && isAck(normalized, answer, sealed)) return true
            }
            return false
        }

        override fun close() {
            synchronized(lock) {
                if (closed) return
                closed = true
                link?.socket?.quietly()
                lock.notifyAll()
            }
            udp.close()
            tcp.quietly()
            onClosed()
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
        private val udp = DatagramSocket().apply { broadcast = true }

        /** Who answered and is being waited for: more than one, or whoever answers first could keep the phone out. */
        private val talking = HashMap<InetSocketAddress, Socket>()

        init {
            thread(isDaemon = true, name = "tvlink-call") {
                while (!closed) {
                    runCatching { call() }.getOrNull()?.let(::talk)
                    // Never a tight loop, whatever the network answers.
                    if (!closed) Thread.sleep(500)
                }
            }
        }

        private fun talk(phone: InetSocketAddress) {
            val socket = Socket()
            synchronized(talking) {
                if (closed || talking.size >= MAX_TALKS || phone in talking) return
                talking[phone] = socket
            }
            thread(isDaemon = true, name = "tvlink-talk") {
                val session = runCatching { socket.use { exchange(it, phone) } }.getOrNull()
                val first = synchronized(talking) {
                    talking -= phone
                    (session != null && !closed).also { if (it) closed = true }
                }
                if (first) {
                    close()
                    onSession(session!!)
                }
            }
        }

        private fun call(): InetSocketAddress? {
            val probe = (PREFIX + TvLinkCode.localId(normalized)).toByteArray()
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
                val phone = tcp?.takeIf { it in 1..65535 }?.let { InetSocketAddress(packet.address, it) } ?: continue
                if (synchronized(talking) { phone !in talking }) return phone
            }
            return null
        }

        private fun exchange(s: Socket, phone: InetSocketAddress): T? {
            s.connect(phone, CONNECT_MS)
            s.say(hello)
            // The person is still deciding on the phone.
            s.soTimeout = TvLinkCode.TTL_MS.toInt()
            val sealed = s.line() ?: return null
            val session = open(sealed) ?: return null
            // The session is here already: a phone that went away does not undo it.
            runCatching { s.say(ack(normalized, sealed)) }
            return session
        }

        override fun close() {
            closed = true
            udp.close()
            synchronized(talking) { talking.values.toList() }.forEach { it.quietly() }
        }
    }

    /** Every network this device is on. The general address alone leaves by one of them only. */
    private fun everyone(): List<InetAddress> =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.interfaceAddresses }
            .mapNotNull { it.broadcast } + InetAddress.getByName("255.255.255.255")

    private fun digest(sealed: String) = MessageDigest.getInstance("SHA-256").digest(sealed.toByteArray())

    internal fun ack(normalized: String, sealed: String): String = TvLinkSeal.seal(normalized, ACK, digest(sealed))

    private fun isAck(normalized: String, answer: String, sealed: String) =
        TvLinkSeal.open(normalized, ACK, answer)?.contentEquals(digest(sealed)) == true

    private fun DatagramPacket.text() = String(data, offset, length, Charsets.UTF_8)

    private fun Socket.say(line: String) = getOutputStream().run {
        write((line + "\n").toByteArray())
        flush()
    }

    /** One line, or null when it never comes whole: within [withinMs] when given, however slowly it is dripped. */
    private fun Socket.line(withinMs: Int? = null): String? {
        val until = withinMs?.let { System.nanoTime() + it * 1_000_000L }
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (out.size() <= MAX_LINE) {
            if (until != null) soTimeout = ((until - System.nanoTime()) / 1_000_000).toInt().takeIf { it > 0 } ?: return null
            val n = getInputStream().read(chunk)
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
