package com.example.proxy

import android.util.Base64
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

enum class UpstreamProxyType {
    HTTP,
    HTTPS_TLS,
    SOCKS5
}

data class UpstreamProxyConfig(
    val type: UpstreamProxyType,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = ""
)

class LocalProxyBridge {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var executor: ExecutorService? = null

    @Volatile
    private var upstream: UpstreamProxyConfig? = null

    var localPort: Int = -1
        private set

    fun start(config: UpstreamProxyConfig): Int {
        stop()
        upstream = config
        val server = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        serverSocket = server
        localPort = server.localPort
        running.set(true)
        executor = Executors.newCachedThreadPool()

        acceptThread = Thread {
            while (running.get() && !server.isClosed) {
                try {
                    val client = server.accept()
                    executor?.execute { handleClient(client) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }.apply {
            name = "PRSocial-LocalProxyBridge"
            isDaemon = true
            start()
        }
        return localPort
    }

    fun stop() {
        running.set(false)
        localPort = -1
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        try {
            executor?.shutdownNow()
        } catch (_: Exception) {
        }
        executor = null
        acceptThread = null
    }

    private fun handleClient(client: Socket) {
        var remote: Socket? = null
        try {
            client.soTimeout = 30_000
            val clientIn = BufferedInputStream(client.getInputStream())
            val clientOut = client.getOutputStream()

            val headerBytes = readHttpHeaderBytes(clientIn) ?: return
            val headerStr = String(headerBytes, Charsets.ISO_8859_1)
            val lines = headerStr.split("\r\n")
            val requestLine = lines.firstOrNull() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 3) return

            val method = parts[0].uppercase()
            val target = parts[1]
            val cfg = upstream ?: return

            if (method == "CONNECT") {
                val hostPort = target.split(":")
                val destHost = hostPort[0]
                val destPort = hostPort.getOrNull(1)?.toIntOrNull() ?: 443

                remote = openUpstreamTunnel(cfg, destHost, destPort)
                clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                clientOut.flush()
                pumpBidirectional(client, clientIn, clientOut, remote)
            } else {
                val (destHost, destPort) = extractHostPort(target, lines)
                if (cfg.type == UpstreamProxyType.SOCKS5) {
                    remote = openSocks5Tunnel(cfg, destHost, destPort)
                    remote.getOutputStream().write(headerBytes)
                    remote.getOutputStream().flush()
                    pumpBidirectional(client, clientIn, clientOut, remote)
                } else {
                    remote = openHttpUpstreamSocket(cfg)
                    val modifiedHeaders = injectProxyAuthIfNeeded(headerStr, cfg)
                    val remoteOut = remote.getOutputStream()
                    remoteOut.write(modifiedHeaders.toByteArray(Charsets.ISO_8859_1))
                    remoteOut.flush()
                    pumpBidirectional(client, clientIn, clientOut, remote)
                }
            }
        } catch (e: Exception) {
            Log.d("LocalProxyBridge", "Connection closed: ${e.message}")
        } finally {
            try { client.close() } catch (_: Exception) {}
            try { remote?.close() } catch (_: Exception) {}
        }
    }

    private fun openUpstreamTunnel(cfg: UpstreamProxyConfig, destHost: String, destPort: Int): Socket {
        return when (cfg.type) {
            UpstreamProxyType.SOCKS5 -> openSocks5Tunnel(cfg, destHost, destPort)
            UpstreamProxyType.HTTP, UpstreamProxyType.HTTPS_TLS -> {
                val socket = openHttpUpstreamSocket(cfg)
                val out = socket.getOutputStream()
                val inp = BufferedInputStream(socket.getInputStream())
                val sb = StringBuilder()
                sb.append("CONNECT $destHost:$destPort HTTP/1.1\r\n")
                sb.append("Host: $destHost:$destPort\r\n")
                if (cfg.username.isNotBlank()) {
                    val creds = Base64.encodeToString("${cfg.username}:${cfg.password}".toByteArray(), Base64.NO_WRAP)
                    sb.append("Proxy-Authorization: Basic $creds\r\n")
                }
                sb.append("Proxy-Connection: Keep-Alive\r\n\r\n")
                out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                out.flush()

                val respBytes = readHttpHeaderBytes(inp)
                    ?: throw IllegalStateException("Upstream proxy closed during CONNECT")
                val respFirst = String(respBytes, Charsets.ISO_8859_1).lineSequence().firstOrNull().orEmpty()
                if (!respFirst.contains("200")) {
                    socket.close()
                    throw IllegalStateException("Upstream proxy rejected CONNECT: $respFirst")
                }
                socket
            }
        }
    }

    private fun openHttpUpstreamSocket(cfg: UpstreamProxyConfig): Socket {
        return if (cfg.type == UpstreamProxyType.HTTPS_TLS) {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val raw = Socket()
            raw.connect(InetSocketAddress(cfg.host, cfg.port), 15_000)
            val ssl = factory.createSocket(raw, cfg.host, cfg.port, true) as SSLSocket
            ssl.soTimeout = 30_000
            ssl.startHandshake()
            ssl
        } else {
            Socket().apply {
                connect(InetSocketAddress(cfg.host, cfg.port), 15_000)
                soTimeout = 30_000
            }
        }
    }

    private fun openSocks5Tunnel(cfg: UpstreamProxyConfig, destHost: String, destPort: Int): Socket {
        val sock = Socket()
        sock.connect(InetSocketAddress(cfg.host, cfg.port), 15_000)
        sock.soTimeout = 30_000
        val inp = BufferedInputStream(sock.getInputStream())
        val out = sock.getOutputStream()

        val hasAuth = cfg.username.isNotBlank()
        if (hasAuth) {
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()

        val methodResp = ByteArray(2)
        readFully(inp, methodResp)
        if (methodResp[0].toInt() != 0x05) throw IllegalStateException("Invalid SOCKS5 version")
        when (methodResp[1].toInt() and 0xFF) {
            0x00 -> Unit
            0x02 -> {
                val uBytes = cfg.username.toByteArray(Charsets.UTF_8)
                val pBytes = cfg.password.toByteArray(Charsets.UTF_8)
                val authBuf = ByteArray(3 + uBytes.size + pBytes.size)
                authBuf[0] = 0x01
                authBuf[1] = uBytes.size.toByte()
                System.arraycopy(uBytes, 0, authBuf, 2, uBytes.size)
                authBuf[2 + uBytes.size] = pBytes.size.toByte()
                System.arraycopy(pBytes, 0, authBuf, 3 + uBytes.size, pBytes.size)
                out.write(authBuf)
                out.flush()
                val authResp = ByteArray(2)
                readFully(inp, authResp)
                if (authResp[1].toInt() != 0x00) throw IllegalStateException("SOCKS5 authentication failed")
            }
            else -> throw IllegalStateException("SOCKS5 auth method unsupported")
        }

        val hostBytes = destHost.toByteArray(Charsets.UTF_8)
        val req = ByteArray(7 + hostBytes.size)
        req[0] = 0x05 // VER
        req[1] = 0x01 // CMD CONNECT
        req[2] = 0x00 // RSV
        req[3] = 0x03 // ATYP DOMAINNAME
        req[4] = hostBytes.size.toByte()
        System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
        req[5 + hostBytes.size] = ((destPort shr 8) and 0xFF).toByte()
        req[6 + hostBytes.size] = (destPort and 0xFF).toByte()
        out.write(req)
        out.flush()

        val head = ByteArray(4)
        readFully(inp, head)
        if (head[1].toInt() != 0x00) {
            throw IllegalStateException("SOCKS5 CONNECT failed code=${head[1].toInt() and 0xFF}")
        }
        when (head[3].toInt() and 0xFF) {
            0x01 -> readFully(inp, ByteArray(6))
            0x03 -> {
                val len = inp.read()
                if (len > 0) readFully(inp, ByteArray(len + 2))
            }
            0x04 -> readFully(inp, ByteArray(18))
        }
        return sock
    }

    private fun pumpBidirectional(client: Socket, clientIn: InputStream, clientOut: OutputStream, remote: Socket) {
        val remoteIn = remote.getInputStream()
        val remoteOut = remote.getOutputStream()

        val t = Thread {
            pipeRaw(clientIn, remoteOut)
            try { remote.shutdownOutput() } catch (_: Exception) {}
        }
        t.start()
        pipeRaw(remoteIn, clientOut)
        try { client.shutdownOutput() } catch (_: Exception) {}
        try { t.join(2000) } catch (_: Exception) {}
    }

    private fun pipeRaw(inp: InputStream, out: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                out.flush()
            }
        } catch (_: Exception) {
        }
    }

    private fun readHttpHeaderBytes(inp: InputStream): ByteArray? {
        val baos = ByteArrayOutputStream()
        var prev3 = 0
        var prev2 = 0
        var prev1 = 0
        while (baos.size() < 32 * 1024) {
            val b = inp.read()
            if (b == -1) return null
            baos.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                return baos.toByteArray()
            }
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }
        return null
    }

    private fun readFully(inp: InputStream, dst: ByteArray) {
        var offset = 0
        while (offset < dst.size) {
            val n = inp.read(dst, offset, dst.size - offset)
            if (n <= 0) throw IllegalStateException("Unexpected EOF")
            offset += n
        }
    }

    private fun extractHostPort(target: String, headers: List<String>): Pair<String, Int> {
        val hostHeader = headers.firstOrNull { it.startsWith("Host:", ignoreCase = true) }
            ?.substringAfter(":")?.trim().orEmpty()
        val raw = if (hostHeader.isNotBlank()) hostHeader else target.removePrefix("http://").substringBefore("/")
        val parts = raw.split(":")
        return parts[0] to (parts.getOrNull(1)?.toIntOrNull() ?: 80)
    }

    private fun injectProxyAuthIfNeeded(rawHeaders: String, cfg: UpstreamProxyConfig): String {
        if (cfg.username.isBlank() || rawHeaders.contains("Proxy-Authorization:", ignoreCase = true)) {
            return rawHeaders
        }
        val creds = Base64.encodeToString("${cfg.username}:${cfg.password}".toByteArray(), Base64.NO_WRAP)
        val idx = rawHeaders.indexOf("\r\n")
        return if (idx > 0) {
            rawHeaders.substring(0, idx + 2) +
                "Proxy-Authorization: Basic $creds\r\n" +
                rawHeaders.substring(idx + 2)
        } else rawHeaders
    }
}
