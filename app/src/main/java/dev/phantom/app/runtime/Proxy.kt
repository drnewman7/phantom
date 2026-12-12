package dev.phantom.app.runtime

import android.util.Base64
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.URI
import java.net.URL
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** An upstream proxy a guest's traffic should leave through. */
class ProxyConfig(
    val type: String = "none",
    val host: String = "",
    val port: Int = 0,
    val user: String = "",
    val pass: String = "",
) {
    val enabled: Boolean get() = (type == "http" || type == "socks5") && host.isNotBlank() && port in 1..65535
    val needsAuth: Boolean get() = user.isNotEmpty()
    fun label(): String = if (!enabled) "Off" else "${if (type == "socks5") "SOCKS5" else "HTTP"} $host:$port"
}

/** Opens connections to a destination through an upstream proxy. Our own SOCKS5 and HTTP CONNECT client. */
object Upstream {
    private const val TIMEOUT = 15_000

    fun tunnel(cfg: ProxyConfig, host: String, port: Int): Socket =
        if (cfg.type == "socks5") socks5(cfg, host, port) else httpConnect(cfg, host, port)

    fun raw(cfg: ProxyConfig): Socket = Socket().apply { connect(InetSocketAddress(cfg.host, cfg.port), TIMEOUT) }

    fun basicAuth(cfg: ProxyConfig): String =
        Base64.encodeToString("${cfg.user}:${cfg.pass}".toByteArray(), Base64.NO_WRAP)

    fun readFully(inp: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = inp.read(buf, off, n - off)
            if (r < 0) throw IOException("connection closed")
            off += r
        }
        return buf
    }

    /** Reads up to and including the blank line that ends an HTTP header block, one byte at a time. */
    fun readHead(inp: InputStream, limit: Int = 16384): String {
        val sb = StringBuilder()
        while (sb.length < limit) {
            val b = inp.read()
            if (b < 0) throw IOException("connection closed")
            sb.append(b.toChar())
            if (sb.length >= 4 && sb.endsWith("\r\n\r\n")) return sb.toString()
        }
        throw IOException("header too large")
    }

    private fun socks5(cfg: ProxyConfig, host: String, port: Int): Socket {
        val s = raw(cfg)
        try {
            s.soTimeout = TIMEOUT
            val out = s.getOutputStream()
            val inp = s.getInputStream()
            out.write(if (cfg.needsAuth) byteArrayOf(5, 2, 0, 2) else byteArrayOf(5, 1, 0))
            out.flush()
            val choice = readFully(inp, 2)
            if (choice[0] != 5.toByte()) throw IOException("not a SOCKS5 proxy")
            when (choice[1].toInt() and 0xFF) {
                0 -> {}
                2 -> {
                    val u = cfg.user.toByteArray()
                    val p = cfg.pass.toByteArray()
                    out.write(byteArrayOf(1, u.size.toByte()) + u + byteArrayOf(p.size.toByte()) + p)
                    out.flush()
                    if (readFully(inp, 2)[1] != 0.toByte()) throw IOException("proxy login rejected")
                }
                else -> throw IOException("proxy wants an unsupported login method")
            }
            val h = host.toByteArray()
            out.write(byteArrayOf(5, 1, 0, 3, h.size.toByte()) + h + byteArrayOf((port shr 8).toByte(), port.toByte()))
            out.flush()
            val rep = readFully(inp, 4)
            if (rep[1] != 0.toByte()) throw IOException("proxy refused the connection (code ${rep[1]})")
            when (rep[3].toInt()) {
                1 -> readFully(inp, 6)
                3 -> readFully(inp, (readFully(inp, 1)[0].toInt() and 0xFF) + 2)
                4 -> readFully(inp, 18)
            }
            s.soTimeout = 0
            return s
        } catch (e: Exception) {
            s.close()
            throw e
        }
    }

    private fun httpConnect(cfg: ProxyConfig, host: String, port: Int): Socket {
        val s = raw(cfg)
        try {
            s.soTimeout = TIMEOUT
            val req = StringBuilder("CONNECT $host:$port HTTP/1.1\r\nHost: $host:$port\r\n")
            if (cfg.needsAuth) req.append("Proxy-Authorization: Basic ").append(basicAuth(cfg)).append("\r\n")
            req.append("\r\n")
            s.getOutputStream().write(req.toString().toByteArray())
            s.getOutputStream().flush()
            val head = readHead(s.getInputStream())
            val status = head.substringBefore("\r\n").split(" ").getOrNull(1)?.toIntOrNull() ?: 0
            if (status != 200) throw IOException("proxy answered $status")
            s.soTimeout = 0
            return s
        } catch (e: Exception) {
            s.close()
            throw e
        }
    }
}

/**
 * A tiny HTTP proxy that listens only on this device (127.0.0.1) and forwards to the real upstream
 * proxy. Apps then need no proxy login of their own, and host names are resolved by the proxy.
 */
class LocalProxy(private val upstream: ProxyConfig) {
    private val server = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "phantom-proxy-conn").apply { isDaemon = true } }
    val port: Int get() = server.localPort

    fun start() {
        thread(isDaemon = true, name = "phantom-proxy") {
            while (!server.isClosed) {
                try {
                    val c = server.accept()
                    pool.execute { handle(c) }
                } catch (_: IOException) {
                    break
                }
            }
        }
    }

    private fun splitHostPort(target: String, defaultPort: Int): Pair<String, Int> {
        if (target.startsWith("[")) {
            val end = target.indexOf(']')
            val host = target.substring(1, end)
            val port = target.substring(end + 1).removePrefix(":").toIntOrNull() ?: defaultPort
            return host to port
        }
        val i = target.lastIndexOf(':')
        return if (i < 0) target to defaultPort else target.substring(0, i) to (target.substring(i + 1).toIntOrNull() ?: defaultPort)
    }

    private fun handle(client: Socket) {
        var remote: Socket? = null
        try {
            client.soTimeout = 30_000
            val cin = BufferedInputStream(client.getInputStream())
            val cout = client.getOutputStream()
            val head = Upstream.readHead(cin)
            client.soTimeout = 0
            val first = head.substringBefore("\r\n").split(" ")
            if (first.size < 3) throw IOException("bad request")
            val method = first[0]
            val target = first[1]

            if (method.equals("CONNECT", ignoreCase = true)) {
                val (host, port) = splitHostPort(target, 443)
                remote = Upstream.tunnel(upstream, host, port)
                cout.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                cout.flush()
            } else {
                val url = URL(target)
                val host = url.host
                val port = if (url.port == -1) 80 else url.port
                val headers = head.split("\r\n").drop(1).filter { it.isNotEmpty() }.filterNot {
                    val l = it.lowercase()
                    l.startsWith("proxy-connection:") || l.startsWith("connection:") || l.startsWith("proxy-authorization:")
                }
                val out = StringBuilder()
                if (upstream.type == "socks5") {
                    remote = Upstream.tunnel(upstream, host, port)
                    out.append(method).append(' ').append(url.file.ifEmpty { "/" }).append(" HTTP/1.1\r\n")
                } else {
                    remote = Upstream.raw(upstream)
                    out.append(method).append(' ').append(target).append(" HTTP/1.1\r\n")
                    if (upstream.needsAuth) out.append("Proxy-Authorization: Basic ").append(Upstream.basicAuth(upstream)).append("\r\n")
                }
                headers.forEach { out.append(it).append("\r\n") }
                out.append("Connection: close\r\n\r\n")
                remote.getOutputStream().write(out.toString().toByteArray())
                remote.getOutputStream().flush()
            }
            relay(client, remote, cin)
        } catch (e: Exception) {
            try {
                client.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray())
            } catch (_: Exception) {
            }
            try { remote?.close() } catch (_: Exception) {}
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun relay(client: Socket, remote: Socket, clientIn: InputStream) {
        val remoteOut = remote.getOutputStream()
        thread(isDaemon = true, name = "phantom-proxy-up") {
            pipe(clientIn, remoteOut)
            try { remote.shutdownOutput() } catch (_: Exception) {}
        }
        pipe(remote.getInputStream(), client.getOutputStream())
        try { client.close() } catch (_: Exception) {}
        try { remote.close() } catch (_: Exception) {}
    }

    private fun pipe(inp: InputStream, out: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = inp.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                out.flush()
            }
        } catch (_: IOException) {
        }
    }
}

object ProxyHook {
    /** Sends this process's Java HTTP(S) traffic through [cfg] via a local relay. */
    fun install(cfg: ProxyConfig): String {
        val relay = LocalProxy(cfg).also { it.start() }
        val local = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", relay.port))
        ProxySelector.setDefault(object : ProxySelector() {
            override fun select(uri: URI?): MutableList<Proxy> {
                val host = uri?.host?.lowercase() ?: return mutableListOf(Proxy.NO_PROXY)
                if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]") {
                    return mutableListOf(Proxy.NO_PROXY)
                }
                return when (uri.scheme?.lowercase()) {
                    "http", "https" -> mutableListOf(local)
                    else -> mutableListOf(Proxy.NO_PROXY)
                }
            }

            override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {}
        })
        System.setProperty("http.proxyHost", "127.0.0.1")
        System.setProperty("http.proxyPort", relay.port.toString())
        System.setProperty("https.proxyHost", "127.0.0.1")
        System.setProperty("https.proxyPort", relay.port.toString())
        System.setProperty("http.nonProxyHosts", "localhost|127.*|[::1]")
        return "ok, ${cfg.label()} via 127.0.0.1:${relay.port}"
    }

    /** Asks a public "what is my IP" page through the proxy and returns the answer. */
    fun test(cfg: ProxyConfig): String {
        val started = System.currentTimeMillis()
        return try {
            Upstream.tunnel(cfg, "api.ipify.org", 80).use { s ->
                s.soTimeout = 15_000
                s.getOutputStream().write("GET / HTTP/1.1\r\nHost: api.ipify.org\r\nConnection: close\r\n\r\n".toByteArray())
                s.getOutputStream().flush()
                val text = s.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
                val body = text.substringAfter("\r\n\r\n", "").trim().lines().last().trim()
                "Exit IP: ${body.take(64)}  (${System.currentTimeMillis() - started} ms)"
            }
        } catch (e: Exception) {
            "Failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }
}
