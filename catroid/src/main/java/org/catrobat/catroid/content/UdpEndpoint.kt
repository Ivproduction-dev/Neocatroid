package org.catrobat.catroid.content

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicLong

data class UdpMessage(val seq: Long, val text: String, val fromIp: String, val fromPort: Int)

class UdpEndpoint(val name: String) {

    @Volatile var timeoutMs: Int = DEFAULT_PING_TIMEOUT_MS

    private val transport: UdpTransport =
        if (UdpNative.available) UdpNativeTransport() else UdpJvmTransport()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var pollJob: Job? = null
    private data class StoredMessage(val seq: Long, val text: String)

    private val messages = ArrayDeque<StoredMessage>()
    private var receivedCount = 0L
    private var generation = nextGeneration()

    fun start(port: Int): Boolean {
        pollJob?.cancel()
        pollJob = null
        transport.stop()
        val ok = transport.start(port)
        if (!ok) {
            return false
        }
        clearMessages()
        pollJob = scope.launch {
            while (transport.isRunning()) {
                drainTransport()
                delay(POLL_MS)
            }
            drainTransport()
        }
        return true
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        transport.stop()
    }

    fun shutdown() {
        runBlocking {
            pollJob?.cancelAndJoin()
        }
        pollJob = null
        transport.destroy()
        scope.cancel()
        clearMessages()
    }

    fun connect(ip: String, port: Int) {
        transport.connect(ip, port)
    }

    fun disconnectPeer() {
        transport.disconnectPeer()
    }

    fun getPeerIp(): String = transport.getPeerIp()
    fun getPeerPort(): Int = transport.getPeerPort()

    fun sendTo(ip: String, port: Int, text: String): Boolean {
        return transport.sendTo(ip, port, text)
    }

    fun sendToPeer(text: String): Boolean {
        return transport.sendToPeer(text)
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
                next?.text
            )
        }
    }

    fun getDroppedEventCount(): Long {
        return NetworkEventDelivery.droppedCount("udp:$name")
    }

    fun getPort(): String = transport.getPort()
    fun isRunning(): Boolean = transport.isRunning()
    fun usesNative(): Boolean = transport is UdpNativeTransport

    fun pingPeer(timeout: Int = timeoutMs): PingResult {
        val ip = transport.getPeerIp()
        val port = transport.getPeerPort()
        if (ip.isEmpty() || port < 0) {
            return PingResult(false, -1)
        }
        return pingHost(ip, port, timeout)
    }

    private suspend fun drainTransport() {
        val fresh = try {
            transport.drain()
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
            return
        }
        if (fresh.isEmpty()) {
            return
        }
        synchronized(messages) {
            for (m in fresh) {
                receivedCount++
                messages.addLast(StoredMessage(receivedCount, m.text))
                while (messages.size > MAX_MESSAGES) {
                    messages.removeFirst()
                }
            }
        }
        for (m in fresh) {
            UdpManager.fireUdpMessageEvent(m.text, m.fromIp, m.fromPort, name)
        }
    }

    companion object {
        const val TAG = "UdpEndpoint"
        const val POLL_MS = 30L
        const val MAX_MESSAGES = 50
        const val DEFAULT_PING_TIMEOUT_MS = 3000

        private val generationCounter = AtomicLong(0)

        internal fun nextGeneration(): Long = generationCounter.incrementAndGet()

        fun pingHost(ip: String, port: Int, timeoutMs: Int = DEFAULT_PING_TIMEOUT_MS): PingResult {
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
