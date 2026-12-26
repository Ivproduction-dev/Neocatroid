package org.catrobat.catroid.content

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class UdpMessage(val seq: Long, val text: String, val fromIp: String, val fromPort: Int)

class UdpEndpoint(val name: String) {

    @Volatile var timeoutMs: Int = DEFAULT_PING_TIMEOUT_MS

    private val transportLock = Any()
    @Volatile private var peerIp: String? = null
    @Volatile private var peerPort: Int? = null
    @Volatile private var listeningPort: Int? = null
    @Volatile private var requestedPort: Int? = null
    @Volatile private var lastSenderIp: String? = null
    @Volatile private var lastSenderPort: Int? = null
    @Volatile private var transport: UdpTransport = createTransport()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var pollJob: Job? = null
    private var sendJob: Job? = null
    private val jobLock = Any()
    @Volatile private var pollingWanted = false
    @Volatile private var destroyed = false
    @Volatile private var sendGeneration = 0L
    @Volatile private var lastError: String = ""

    private class PendingPing(val latch: CountDownLatch, val deadlineNanos: Long) {
        @Volatile var ok = false
    }
    private data class PendingSend(val ip: String, val port: Int, val text: String, val generation: Long)
    private data class DnsEntry(val ip: String?, val expiresAtMs: Long)

    private val messages = ArrayDeque<NetworkMessage>()
    private var receivedCount = 0L
    private var generation = nextGeneration()

    private val sendQueue = Channel<PendingSend>(SEND_QUEUE_CAPACITY)
    private val queuedSendCount = AtomicInteger(0)
    private val droppedSendCount = AtomicLong(0)
    private val tokenLock = Any()
    private var tokens = SEND_BURST.toDouble()
    private var lastRefillNanos = System.nanoTime()
    private val dnsCache = mutableMapOf<String, DnsEntry>()
    private val drainLock = Any()
    private val pendingPings = mutableMapOf<String, PendingPing>()
    private val finishedPingTokens = mutableMapOf<String, Long>()

    private fun createTransport(): UdpTransport {
        if (UdpNative.available) {
            val native = UdpNativeTransport()
            if (native.isUsable()) {
                return native
            }
            native.destroy()
            Log.w(TAG, "UDP endpoint '$name': native unavailable, using jvm")
        }
        return UdpJvmTransport { message -> recordError(message) }
    }

    private fun activeTransport(rebindAfterSwap: Boolean = true): UdpTransport {
        synchronized(transportLock) {
            val current = transport
            if (destroyed || current !is UdpNativeTransport || current.isUsable()) {
                return current
            }
            val boundPort = listeningPort
            current.destroy()
            val jvm = UdpJvmTransport { message -> recordError(message) }
            val ip = peerIp
            val port = peerPort
            if (!ip.isNullOrEmpty() && port != null && port in 1..65535) {
                jvm.connect(ip, port)
            }
            transport = jvm
            Log.w(TAG, "UDP endpoint '$name': native failed, using jvm")
            if (rebindAfterSwap && boundPort != null && pollingWanted && !destroyed) {
                if (jvm.start(boundPort)) {
                    listeningPort = jvm.getPort().toIntOrNull()?.takeIf { it > 0 } ?: boundPort
                } else {
                    listeningPort = null
                    recordError("udp bind failed on port $boundPort")
                }
            }
            return jvm
        }
    }

    fun start(port: Int): Boolean {
        if (destroyed) return false
        if (port !in 0..65535) {
            recordError("udp start failed: invalid port $port")
            return false
        }
        synchronized(transportLock) {
            val active = activeTransport(rebindAfterSwap = false)
            val bound = active.getPort().toIntOrNull()?.takeIf { it > 0 }
            if (active.isRunning() && bound != null &&
                (requestedPort == port || (port == 0 && listeningPort != null))) {
                listeningPort = bound
                ensurePolling()
                return true
            }
            if (port == 0 && bound != null && listeningPort == null) {
                requestedPort = 0
                listeningPort = bound
                lastError = ""
                ensurePolling()
                return true
            }
        }
        val ok = synchronized(transportLock) {
            val active = activeTransport(rebindAfterSwap = false)
            active.stop()
            val started = active.start(port)
            listeningPort = if (started) {
                active.getPort().toIntOrNull()?.takeIf { it > 0 }
                    ?: port.takeIf { it > 0 }
            } else {
                null
            }
            if (started) {
                requestedPort = port
            }
            started
        }
        if (!ok) {
            recordError("udp bind failed on port $port")
            pollingWanted = false
            if (queuedSendCount.get() > 0) {
                ensurePolling()
            }
            return false
        }
        clearMessages()
        lastError = ""
        ensurePolling()
        return true
    }

    fun stop() {
        stopTransport(false)
    }

    fun shutdown() {
        destroyed = true
        // DNS lookups in the sender may be blocking. Invalidate them without waiting on the render thread.
        scope.cancel()
        stopTransport(true)
        synchronized(drainLock) {
            clearMessages()
        }
    }

    private fun stopTransport(permanent: Boolean) {
        failPendingPings()
        sendGeneration++
        pollingWanted = false
        listeningPort = null
        requestedPort = null
        peerIp = null
        peerPort = null
        lastSenderIp = null
        lastSenderPort = null
        synchronized(jobLock) {
            pollJob?.cancel()
            pollJob = null
            if (permanent) sendJob = null
        }
        while (true) {
            if (sendQueue.tryReceive().getOrNull() == null) {
                break
            }
            queuedSendCount.decrementAndGet()
            droppedSendCount.incrementAndGet()
        }
        if (permanent) sendQueue.cancel()
        synchronized(transportLock) {
            if (permanent) {
                transport.destroy()
            } else {
                transport.stop()
                transport.disconnectPeer()
            }
        }
    }

    fun connect(ip: String, port: Int) {
        if (destroyed) return
        val host = ip.trim()
        if (host.isEmpty() || port !in 1..65535) {
            recordError("udp connect failed: invalid peer $host:$port")
            return
        }
        peerIp = host
        peerPort = port
        activeTransport().connect(host, port)
        lastError = ""
        if (!destroyed) {
            scope.launch {
                resolveHost(host)
            }
        }
    }

    fun disconnectPeer() {
        peerIp = null
        peerPort = null
        lastSenderIp = null
        lastSenderPort = null
        transport.disconnectPeer()
    }

    fun getPeerIp(): String = peerIp ?: lastSenderIp ?: ""
    fun getPeerPort(): Int = peerPort ?: lastSenderPort ?: -1

    fun sendTo(ip: String, port: Int, text: String): Boolean {
        val host = ip.trim()
        if (destroyed || host.isEmpty() || port !in 1..65535 || text.length > MAX_TEXT_LENGTH) {
            droppedSendCount.incrementAndGet()
            recordError(
                if (text.length > MAX_TEXT_LENGTH) {
                    "udp packet too large dropped"
                } else {
                    "udp send dropped: invalid target"
                }
            )
            return false
        }
        if (!takeToken()) {
            droppedSendCount.incrementAndGet()
            recordError("udp send dropped: rate limit")
            return false
        }
        ensureSender()
        ensurePolling()
        queuedSendCount.incrementAndGet()
        val item = PendingSend(host, port, text, sendGeneration)
        if (sendQueue.trySend(item).isFailure) {
            queuedSendCount.decrementAndGet()
            droppedSendCount.incrementAndGet()
            recordError("udp send dropped: queue full")
            return false
        }
        return true
    }

    fun sendToPeer(text: String): Boolean {
        val ip = getPeerIp()
        val port = getPeerPort()
        if (ip.isEmpty() || port !in 1..65535) {
            droppedSendCount.incrementAndGet()
            recordError("udp send failed: no peer, connect first")
            return false
        }
        return sendTo(ip, port, text)
    }

    fun getMessages(): List<String> {
        synchronized(messages) {
            return messages.map { it.text }
        }
    }

    fun getValue(): String {
        synchronized(messages) {
            return messages.lastOrNull()?.text ?: ""
        }
    }

    fun clearMessages() {
        synchronized(messages) {
            messages.clear()
            generation = nextGeneration()
        }
    }

    fun getReceivedCount(): Long {
        synchronized(messages) {
            return receivedCount
        }
    }

    fun currentCursor(): NetworkCursor {
        synchronized(messages) {
            return NetworkCursor(generation, receivedCount)
        }
    }

    fun nextMessageAfter(knownGeneration: Long, cursor: Long): NetworkMessageBatch {
        synchronized(messages) {
            val fromOldest = knownGeneration != generation || cursor > receivedCount
            val next = if (fromOldest) {
                messages.firstOrNull()
            } else {
                messages.firstOrNull { it.seq > cursor }
            }
            return NetworkMessageBatch(
                generation,
                next?.seq ?: receivedCount,
                next?.text,
                next?.sceneId
            )
        }
    }

    fun getDroppedEventCount(): Long {
        return NetworkEventDelivery.droppedCount("udp:$name")
    }

    fun getDroppedSendCount(): Long = droppedSendCount.get()

    fun getQueuedSendCount(): Int = if (destroyed) 0 else queuedSendCount.get()

    fun getLastError(): String = lastError

    fun recordError(message: String) {
        if (message.isNotEmpty() && message != lastError) {
            lastError = message
        }
    }

    fun getPort(): String {
        val bound = transport.getPort().toIntOrNull()
        if (bound != null && bound > 0) {
            return bound.toString()
        }
        return listeningPort?.takeIf { it > 0 }?.toString() ?: "NaN"
    }
    fun isRunning(): Boolean = transport.isRunning()
    fun usesNative(): Boolean = transport is UdpNativeTransport

    fun pingPeer(timeout: Int = timeoutMs): PingResult {
        val ip = getPeerIp()
        val port = getPeerPort()
        if (destroyed || ip.isEmpty() || port !in 1..65535) {
            return PingResult(false, -1)
        }
        val token = LocalServer.newPingToken()
        val startNanos = System.nanoTime()
        val deadlineNanos = startNanos +
            LocalServer.clampPingTimeoutMs(timeout).toLong() * 1_000_000L
        val pending = PendingPing(CountDownLatch(1), deadlineNanos)
        synchronized(pendingPings) {
            pruneFinishedPingTokensLocked()
            pendingPings[token] = pending
        }
        var sentTransport: UdpTransport? = null
        try {
            val resolved = resolveHost(ip) ?: return PingResult(false, -1)
            if (destroyed || System.nanoTime() >= deadlineNanos) {
                return PingResult(false, -1)
            }
            val active = activeTransport()
            sentTransport = active
            if (!active.sendTo(resolved, port, LocalServer.PING_PREFIX + token)) {
                return PingResult(false, -1)
            }
            while (System.nanoTime() < deadlineNanos) {
                if (pending.latch.await(2, TimeUnit.MILLISECONDS)) {
                    return if (pending.ok) {
                        PingResult(true, (System.nanoTime() - startNanos) / 1_000_000L)
                    } else {
                        PingResult(false, -1)
                    }
                }
                if (destroyed) {
                    return PingResult(false, -1)
                }
                drainTransport()
                if (transport !== sentTransport) {
                    return PingResult(false, -1)
                }
            }
            return PingResult(false, -1)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return PingResult(false, -1)
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
            return PingResult(false, -1)
        } finally {
            finishPingToken(token)
        }
    }

    private fun finishPingToken(token: String) {
        synchronized(pendingPings) {
            pendingPings.remove(token)
            finishedPingTokens[token] =
                System.nanoTime() + FINISHED_PING_TOKEN_TTL_MS * 1_000_000L
            pruneFinishedPingTokensLocked()
        }
    }

    private fun pruneFinishedPingTokensLocked() {
        val now = System.nanoTime()
        finishedPingTokens.entries.removeIf { now >= it.value }
    }

    private fun failPendingPings() {
        val pending: List<PendingPing>
        synchronized(pendingPings) {
            pending = pendingPings.values.toList()
            for (token in pendingPings.keys) {
                finishedPingTokens[token] =
                    System.nanoTime() + FINISHED_PING_TOKEN_TTL_MS * 1_000_000L
            }
            pendingPings.clear()
            pruneFinishedPingTokensLocked()
        }
        for (item in pending) {
            item.latch.countDown()
        }
    }

    private fun consumePingReply(text: String): Boolean {
        if (!text.startsWith(LocalServer.PONG_PREFIX)) {
            return false
        }
        val token = text.removePrefix(LocalServer.PONG_PREFIX)
        val pending: PendingPing?
        synchronized(pendingPings) {
            pending = pendingPings.remove(token)
            if (pending != null) {
                finishedPingTokens[token] =
                    System.nanoTime() + FINISHED_PING_TOKEN_TTL_MS * 1_000_000L
                pruneFinishedPingTokensLocked()
            } else {
                pruneFinishedPingTokensLocked()
                if (!finishedPingTokens.containsKey(token)) {
                    return false
                }
            }
        }
        if (pending != null) {
            pending.ok = true
            pending.latch.countDown()
        }
        return true
    }

    private fun ensurePolling() {
        pollingWanted = true
        synchronized(jobLock) {
            if (pollJob?.isActive == true) {
                return
            }
            pollJob = scope.launch {
                while (pollingWanted) {
                    try {
                        drainTransport()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, e.message.orEmpty())
                        recordError(
                            "udp poll failed: " + (e.message ?: e.javaClass.simpleName)
                        )
                    }
                    delay(POLL_MS)
                }
                try {
                    drainTransport()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, e.message.orEmpty())
                    recordError(
                        "udp poll failed: " + (e.message ?: e.javaClass.simpleName)
                    )
                }
            }
        }
    }

    private fun ensureSender() {
        synchronized(jobLock) {
            if (sendJob?.isActive == true) {
                return
            }
            sendJob = scope.launch {
                for (item in sendQueue) {
                    queuedSendCount.decrementAndGet()
                    if (item.generation != sendGeneration) {
                        droppedSendCount.incrementAndGet()
                        continue
                    }
                    val resolved = resolveHost(item.ip)
                    if (resolved == null) {
                        droppedSendCount.incrementAndGet()
                        recordError("udp dns failed for " + item.ip)
                        Log.w(TAG, "UDP endpoint '$name': cannot resolve '${item.ip}'")
                        continue
                    }
                    if (item.generation != sendGeneration) {
                        droppedSendCount.incrementAndGet()
                        continue
                    }
                    if (!activeTransport().sendTo(resolved, item.port, item.text)) {
                        droppedSendCount.incrementAndGet()
                        recordError("udp send failed to " + item.ip + ":" + item.port)
                        Log.w(TAG, "UDP endpoint '$name': send to ${item.ip}:${item.port} failed")
                    }
                }
            }
        }
    }

    private fun takeToken(): Boolean {
        synchronized(tokenLock) {
            val now = System.nanoTime()
            val elapsedSeconds = (now - lastRefillNanos).toDouble() / 1_000_000_000.0
            if (elapsedSeconds > 0) {
                tokens = minOf(SEND_BURST.toDouble(), tokens + elapsedSeconds * SEND_RATE_PER_SECOND)
                lastRefillNanos = now
            }
            if (tokens < 1.0) {
                return false
            }
            tokens -= 1.0
            return true
        }
    }

    private fun resolveHost(host: String): String? {
        val key = host.trim().lowercase()
        if (key.isEmpty()) {
            return null
        }
        val now = System.currentTimeMillis()
        synchronized(dnsCache) {
            val cached = dnsCache[key]
            if (cached != null && now < cached.expiresAtMs) {
                return cached.ip
            }
        }
        val resolved = try {
            val addresses = InetAddress.getAllByName(key)
            val chosen = addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull()
            chosen?.hostAddress
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
            null
        }
        val ttl = if (resolved != null) DNS_TTL_MS else DNS_FAILURE_TTL_MS
        synchronized(dnsCache) {
            if (dnsCache.size >= DNS_CACHE_CAPACITY) {
                dnsCache.entries.removeIf { now >= it.value.expiresAtMs }
                if (dnsCache.size >= DNS_CACHE_CAPACITY) {
                    dnsCache.clear()
                }
            }
            dnsCache[key] = DnsEntry(resolved, now + ttl)
        }
        return resolved
    }

    private fun drainTransport() {
        synchronized(drainLock) {
            drainTransportLocked()
        }
    }

    private fun drainTransportLocked() {
        if (destroyed) return
        val fresh = try {
            activeTransport().drain()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
            recordError("udp poll failed: " + (e.message ?: e.javaClass.simpleName))
            return
        }
        if (fresh.isEmpty()) {
            return
        }
        val visible = fresh.filter { !consumePingReply(it.text) }
        if (visible.isEmpty()) {
            return
        }
        val sceneId = NetworkEventDelivery.current?.id
        synchronized(messages) {
            for (m in visible) {
                receivedCount++
                messages.addLast(NetworkMessage(receivedCount, m.text, sceneId))
                while (messages.size > MAX_MESSAGES) {
                    messages.removeFirst()
                }
            }
        }
        for (m in visible) {
            if (m.fromIp.isNotEmpty() && m.fromPort > 0) {
                lastSenderIp = m.fromIp
                lastSenderPort = m.fromPort
            }
            try {
                UdpManager.postUdpMessage(m.text, name, sceneId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, e.message.orEmpty())
                recordError(
                    "udp event delivery failed: " + (e.message ?: e.javaClass.simpleName)
                )
            }
        }
    }

    companion object {
        const val TAG = "UdpEndpoint"
        const val POLL_MS = 30L
        const val MAX_MESSAGES = 50
        const val DEFAULT_PING_TIMEOUT_MS = 3000
        const val SEND_QUEUE_CAPACITY = 256
        const val SEND_RATE_PER_SECOND = 240
        const val SEND_BURST = 240
        const val MAX_TEXT_LENGTH = 8192
        const val DNS_TTL_MS = 60_000L
        const val DNS_FAILURE_TTL_MS = 5_000L
        const val DNS_CACHE_CAPACITY = 64
        const val FINISHED_PING_TOKEN_TTL_MS = 60_000L

        private val generationCounter = AtomicLong(0)

        internal fun nextGeneration(): Long = generationCounter.incrementAndGet()

        fun pingHost(ip: String, port: Int, timeoutMs: Int = DEFAULT_PING_TIMEOUT_MS): PingResult {
            if (ip.isBlank() || port !in 1..65535) {
                return PingResult(false, -1)
            }
            val token = LocalServer.newPingToken()
            val startNanos = System.nanoTime()
            val deadlineNanos = startNanos +
                LocalServer.clampPingTimeoutMs(timeoutMs).toLong() * 1_000_000L
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                socket.broadcast = true
                val out = (LocalServer.PING_PREFIX + token).toByteArray(Charsets.UTF_8)
                socket.send(DatagramPacket(out, out.size, InetSocketAddress(ip, port)))
                val expected = LocalServer.PONG_PREFIX + token
                while (System.nanoTime() < deadlineNanos) {
                    val remainingNanos = deadlineNanos - System.nanoTime()
                    socket.soTimeout = ((remainingNanos + 999_999L) / 1_000_000L)
                        .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                    val buf = ByteArray(256)
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                    } catch (e: SocketTimeoutException) {
                        break
                    }
                    val reply = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    if (reply == expected) {
                        return PingResult(true, (System.nanoTime() - startNanos) / 1_000_000L)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, e.message.orEmpty())
            } finally {
                try {
                    socket?.close()
                } catch (e: Exception) {
                    Log.w(TAG, e.message.orEmpty())
                }
            }
            return PingResult(false, -1)
        }
    }
}
