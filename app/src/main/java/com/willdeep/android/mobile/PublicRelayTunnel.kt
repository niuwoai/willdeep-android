package com.willdeep.android.mobile

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory
import kotlin.concurrent.thread

internal const val PUBLIC_TUNNEL_HOST = "127.0.0.1"
internal const val PUBLIC_TLS_TIMEOUT_MILLIS = 15_000
private const val READY_TIMEOUT_MILLIS = 8_000L
private const val OPEN_RETRY_MILLIS = 250L
private const val CLOSE_TIMEOUT_MILLIS = 500L
private const val MAX_PIPES = 4
private const val MAX_QUEUED_BYTES = 256 * 1024L
private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
private val outerWebSockets = OkHttpClient.Builder()
    .proxy(Proxy.NO_PROXY)
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .connectTimeout(5, SECONDS)
    .readTimeout(READY_TIMEOUT_MILLIS, MILLISECONDS)
    .pingInterval(5, SECONDS)
    .build()

/** The listener admits only source ports bound by this tunnel's SocketFactory. */
internal class PublicRelayTunnel(
    route: PublicRelayRoute,
    private val webSocketFactory: WebSocket.Factory = outerWebSockets,
    testOrigin: HttpUrl? = null,
) : Closeable {
    private val request = Request.Builder()
        .url(if (testOrigin == null) route.endpoint() else route.endpoint(testOrigin))
        .header("Authorization", "Bearer ${route.token}")
        .build()
    private val listener = ServerSocket(0, MAX_PIPES, loopback)
    private val pending = mutableMapOf<Int, Socket>()
    private val active = mutableSetOf<PublicRelayPipe>()
    private var closed = false
    val port: Int = listener.localPort
    val baseUrl = "https://$PUBLIC_TUNNEL_HOST:$port"

    val socketFactory: SocketFactory = object : SocketFactory() {
        override fun createSocket(): Socket = bindSocket()
        // OkHttp asks for an unconnected socket. Only that path gets an admission port.
        override fun createSocket(host: String, port: Int): Socket = throw SocketException("Unsupported socket address")
        override fun createSocket(host: InetAddress, port: Int): Socket = throw SocketException("Unsupported socket address")
        override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int): Socket =
            throw SocketException("Unsupported socket address")
        override fun createSocket(host: InetAddress, port: Int, local: InetAddress, localPort: Int): Socket =
            throw SocketException("Unsupported socket address")
    }

    init {
        thread(isDaemon = true, name = "MuseTerm loopback") { acceptConnections() }
    }

    @Synchronized
    private fun bindSocket(): Socket {
        pending.values.removeAll { it.isClosed }
        if (closed || pending.size + active.size >= MAX_PIPES) throw SocketException("Public tunnel unavailable")
        val socket = Socket(Proxy.NO_PROXY)
        try {
            socket.bind(InetSocketAddress(loopback, 0))
            pending[socket.localPort] = socket
            return socket
        } catch (error: IOException) {
            socket.closeQuietly()
            throw error
        }
    }

    private fun acceptConnections() {
        try {
            while (true) {
                val socket = listener.accept()
                val pipe = synchronized(this) {
                    val admitted = pending.remove(socket.port)
                    if (closed || admitted == null || admitted.isClosed) null
                    else PublicRelayPipe(socket, request, webSocketFactory).also(active::add)
                }
                if (pipe == null) {
                    socket.closeQuietly()
                } else {
                    thread(isDaemon = true, name = "MuseTerm TLS tunnel") {
                        try {
                            pipe.run()
                        } finally {
                            pipe.close()
                            synchronized(this) { active.remove(pipe) }
                        }
                    }
                }
            }
        } catch (_: IOException) {
            close() // Close all attached streams if the listener stops accepting connections.
        }
    }

    override fun close() {
        val sockets = synchronized(this) {
            if (closed) return
            closed = true
            (listOf(listener) + pending.values + active).also {
                pending.clear()
                active.clear()
            }
        }
        sockets.forEach { it.closeQuietly() }
    }
}

internal suspend fun <T> withPublicRelayTunnel(
    route: PublicRelayRoute,
    webSocketFactory: WebSocket.Factory? = null,
    testOrigin: HttpUrl? = null,
    block: suspend (PublicRelayTunnel) -> T,
): T = coroutineScope {
    val tunnel = if (webSocketFactory == null && testOrigin == null) PublicRelayTunnel(route)
    else PublicRelayTunnel(route, webSocketFactory ?: outerWebSockets, testOrigin)
    tunnel.use { opened ->
        val releaseOnCancellation = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                tunnel.close()
            }
        }
        try {
            block(tunnel)
        } finally {
            releaseOnCancellation.cancel()
        }
    }
}

private class PublicRelayPipe(
    private val socket: Socket,
    private val request: Request,
    private val webSocketFactory: WebSocket.Factory,
) : WebSocketListener(), Closeable {
    private val frames = PublicRelayFrames(UUID.randomUUID().toString())
    private val opened = CountDownLatch(1)
    private val ready = CountDownLatch(1)
    private val closedSignal = CountDownLatch(1)
    private val closed = AtomicBoolean(false)
    @Volatile private var webSocket: WebSocket? = null

    fun run() {
        if (closed.get()) return
        val ws = webSocketFactory.newWebSocket(request, this)
        webSocket = ws
        try {
            if (!opened.await(READY_TIMEOUT_MILLIS, MILLISECONDS) || closed.get()) return
            val deadline = System.nanoTime() + MILLISECONDS.toNanos(READY_TIMEOUT_MILLIS)
            val open = frames.open()
            do {
                if (closed.get() || !ws.send(open)) return
                if (ready.await(OPEN_RETRY_MILLIS, MILLISECONDS)) break
                if (System.nanoTime() >= deadline) return
            } while (true)
            val input = socket.getInputStream()
            val buffer = ByteArray(PUBLIC_TLS_FRAGMENT_BYTES)
            var sequence = 0L
            while (!closed.get()) {
                val length = input.read(buffer)
                if (length < 0) {
                    if (ws.send(frames.close(sequence))) {
                        ws.close(1000, null)
                        closedSignal.await(CLOSE_TIMEOUT_MILLIS, MILLISECONDS)
                    }
                    return
                }
                if (sequence == Long.MAX_VALUE || ws.queueSize() > MAX_QUEUED_BYTES ||
                    !ws.send(frames.data(sequence, buffer, length))
                ) return
                sequence++
            }
        } catch (_: IOException) {
            // The inner socket receives EOF and owns the user-visible connection outcome.
        } finally {
            ws.cancel()
        }
    }

    override fun onOpen(webSocket: WebSocket, response: Response) = opened.countDown()

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (closed.get()) return
        try {
            when (val frame = frames.incoming(text)) {
                PublicRelayFrame.Ready -> ready.countDown()
                is PublicRelayFrame.Data -> socket.getOutputStream().write(frame.bytes)
                PublicRelayFrame.Close -> close()
                null -> Unit
            }
        } catch (_: IOException) {
            close()
        }
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) = close()

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = close()

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = close()

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = close()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        socket.closeQuietly()
        webSocket?.cancel()
        opened.countDown()
        ready.countDown()
        closedSignal.countDown()
    }
}

private fun Closeable.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
        // Already shutting down. The peer sees the connection end.
    }
}
