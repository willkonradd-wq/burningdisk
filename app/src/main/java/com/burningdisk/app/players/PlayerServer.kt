package com.burningdisk.app.players

import android.util.Base64
import android.util.Log
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * A deliberately tiny web server: it serves one page and speaks just enough
 * WebSocket for that page to talk to the app. Used for friends' controllers
 * and for showing the game in a TV's web browser. It only runs while that
 * feature is switched on and only listens on the local network. With a
 * [token], every request must carry it; without one (the TV page, whose
 * address is typed with a remote), the app asks the host to approve instead.
 */
internal class PlayerServer(
    private val page: ByteArray,
    private val token: String?,
    private val onSocket: (WebSocketConn) -> Unit,
) {
    private var server: ServerSocket? = null
    @Volatile private var running = false
    private val open = java.util.concurrent.atomic.AtomicInteger(0)

    val port: Int get() = server?.localPort ?: -1

    fun start(preferredPort: Int = 8723) {
        val s = ServerSocket()
        s.reuseAddress = true
        try {
            s.bind(InetSocketAddress(preferredPort))
        } catch (e: IOException) {
            s.bind(InetSocketAddress(0))  // someone else has ours; any free port works, it's in the QR code
        }
        server = s
        running = true
        thread(name = "bd-players", isDaemon = true) {
            while (running) {
                val socket = try { s.accept() } catch (e: IOException) { break }
                // Only devices on the same local network (Wi-Fi, hotspot) may connect: a
                // phone on mobile data can have a public address, and this refuses it.
                if (!isLocal(socket.inetAddress)) { runCatching { socket.close() }; continue }
                // A handful of controllers and a TV need only a few connections; cap them so
                // a misbehaving device can't tie the phone up with thousands.
                if (open.incrementAndGet() > MAX_CONNECTIONS) { open.decrementAndGet(); runCatching { socket.close() }; continue }
                thread(name = "bd-player-conn", isDaemon = true) {
                    try { handle(socket) } finally { open.decrementAndGet() }
                }
            }
        }
    }

    fun stop() {
        running = false
        runCatching { server?.close() }
        server = null
    }

    private fun handle(socket: Socket) {
        try {
            socket.tcpNoDelay = true  // send each button press immediately
            socket.soTimeout = 10_000
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()
            val requestLine = readLine(input) ?: return socket.close()
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLine(input) ?: return socket.close()
                if (line.isEmpty()) break
                val i = line.indexOf(':')
                if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
            }
            val parts = requestLine.split(' ')
            if (parts.size < 2 || parts[0] != "GET") return respond(out, 405, "text/plain", "Method not allowed".toByteArray(), socket)
            val path = parts[1].substringBefore('?')
            val query = parts[1].substringAfter('?', "")
            val key = query.split('&').firstOrNull { it.startsWith("k=") }?.substringAfter("k=")

            when {
                path == "/ws" && headers["upgrade"].equals("websocket", true) -> {
                    if (token != null && !sameSecret(key, token)) return respond(out, 403, "text/plain", "Old or missing join code".toByteArray(), socket)
                    // Browsers always say which site opened a WebSocket. Only our own page
                    // (served from this phone) may connect, so a web page someone happens to
                    // visit can't reach the controller or TV connection behind their back.
                    val origin = headers["origin"]
                    val host = headers["host"]
                    if (origin != null && (host == null || origin.removePrefix("http://") != host)) {
                        return respond(out, 403, "text/plain", "Wrong page".toByteArray(), socket)
                    }
                    val wsKey = headers["sec-websocket-key"] ?: return respond(out, 400, "text/plain", ByteArray(0), socket)
                    val accept = Base64.encodeToString(
                        MessageDigest.getInstance("SHA-1").digest((wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()),
                        Base64.NO_WRAP,
                    )
                    out.write(
                        ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                            "Sec-WebSocket-Accept: $accept\r\n\r\n").toByteArray(),
                    )
                    out.flush()
                    socket.soTimeout = 6_000  // the page sends a heartbeat every second
                    val conn = WebSocketConn(socket, input, out)
                    onSocket(conn)
                    conn.readLoop()
                }
                path == "/" || path == "/index.html" -> respond(out, 200, "text/html; charset=utf-8", page, socket)
                path == "/favicon.ico" -> respond(out, 204, "text/plain", ByteArray(0), socket)
                else -> respond(out, 404, "text/plain", "Not found".toByteArray(), socket)
            }
        } catch (e: IOException) {
            // Phones come and go; nothing to report.
        } catch (e: Exception) {
            Log.w("BdPlayers", "connection", e)
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun sameSecret(given: String?, expected: String): Boolean =
        given != null && MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())

    private fun respond(out: OutputStream, code: Int, type: String, body: ByteArray, socket: Socket) {
        val reason = when (code) { 200 -> "OK"; 204 -> "No Content"; 403 -> "Forbidden"; 404 -> "Not Found"; else -> "Error" }
        out.write(
            ("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray(),
        )
        out.write(body)
        out.flush()
        socket.close()
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(c.toChar())
        }
    }
}

/**
 * One connected controller page. Text frames only; that's all the page sends.
 * Sending and closing happen on the connection's own thread, so they're safe to
 * call from anywhere (Android forbids network traffic on the screen's thread).
 */
internal class WebSocketConn(private val socket: Socket, private val input: InputStream, private val out: OutputStream) {
    var onText: (String) -> Unit = {}
    var onClose: () -> Unit = {}
    @Volatile var open = true
        private set
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "bd-player-send").apply { isDaemon = true } }

    fun readLoop() {
        try {
            while (open) {
                val b0 = input.read()
                if (b0 < 0) break
                val b1 = input.read()
                if (b1 < 0) break
                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                var len = (b1 and 0x7F).toLong()
                if (len == 126L) len = ((input.read() shl 8) or input.read()).toLong()
                else if (len == 127L) { len = 0; repeat(8) { len = (len shl 8) or input.read().toLong() } }
                if (len > 65_536) break
                val mask = if (masked) ByteArray(4).also { readFully(it) } else null
                val data = ByteArray(len.toInt()).also { readFully(it) }
                if (mask != null) for (i in data.indices) data[i] = (data[i].toInt() xor mask[i % 4].toInt()).toByte()
                when (opcode) {
                    0x1 -> onText(String(data, Charsets.UTF_8))
                    0x8 -> break
                    0x9 -> runCatching { writer.execute { frame(0xA, data) } }
                }
            }
        } catch (e: SocketTimeoutException) {
            // No heartbeat: the phone went to sleep or left the Wi-Fi.
        } catch (e: IOException) {
        } finally {
            close()
        }
    }

    private fun readFully(buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) throw IOException("closed")
            off += n
        }
    }

    fun send(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        runCatching { writer.execute { frame(0x1, bytes) } }
    }

    @Synchronized
    private fun frame(opcode: Int, payload: ByteArray) {
        if (!open) return
        try {
            out.write(0x80 or opcode)
            when {
                payload.size < 126 -> out.write(payload.size)
                payload.size < 65_536 -> { out.write(126); out.write(payload.size shr 8); out.write(payload.size and 0xFF) }
                else -> { out.write(127); for (i in 7 downTo 0) out.write(((payload.size.toLong() shr (8 * i)) and 0xFF).toInt()) }
            }
            out.write(payload)
            out.flush()
        } catch (e: IOException) {
            shutdown()
        }
    }

    /** Closes after anything already queued (like a "you were removed" message) has gone out. */
    fun close() {
        if (!open) return
        runCatching { writer.execute { shutdown() } }.onFailure { shutdown() }
    }

    private fun shutdown() {
        if (!open) return
        open = false
        runCatching { socket.close() }
        writer.shutdown()
        onClose()
    }
}

private const val MAX_CONNECTIONS = 24

/** Private, link-local or loopback addresses (including IPv6 unique-local), never public ones. */
internal fun isLocal(a: java.net.InetAddress?): Boolean {
    if (a == null) return false
    if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress) return true
    val b = a.address
    if (a is java.net.Inet6Address) return (b[0].toInt() and 0xFE) == 0xFC          // fc00::/7
    // 100.64.0.0/10 (shared address space some hotspots and routers hand out).
    return b.size == 4 && (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
}
