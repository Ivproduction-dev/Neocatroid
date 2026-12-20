package org.catrobat.catroid.content

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.io.IOException

class UdpJvmTransport(
    private val onError: (String) -> Unit = {}
) : UdpTransport {

    @Volatile private var running = false
    @Volatile private var boundPort: Int? = null
    @Volatile private var peerIp: String? = null
    @Volatile private var peerPort: Int? = null

    @Volatile private var socket: DatagramSocket? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var recvJob: Job? = null
    private val queue = ArrayDeque<UdpMessage>()
    private var lastSeq = -2L
    private var lastText = ""
    private var lastFromIp = ""
    private var lastFromPort = -1
    private var sendSeq = 0L

    @Synchronized
    override fun start(port: Int): Boolean {
        stop()
        return try {
            val s = DatagramSocket(null)
            s.broadcast = true
            s.bind(InetSocketAddress(port))
            socket = s
            boundPort = s.localPort
            synchronized(queue) {
                queue.clear()
            }
            lastSeq = -2L
            lastText = ""
            lastFromIp = ""
            lastFromPort = -1
            running = true
            recvJob = scope.launch { receiveLoop(s) }
            true
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
            try {
                socket?.close()
            } catch (ignored: Exception) {
            }
            socket = null
            running = false
            false
        }
    }

    @Synchronized
    override fun stop() {
        running = false
        recvJob?.cancel()
        recvJob = null
        try {
            socket?.close()
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
        }
        socket = null
        boundPort = null
    }

    @Synchronized
    override fun destroy() {
        stop()
        synchronized(queue) {
            queue.clear()
        }
        disconnectPeer()
        scope.cancel()
    }

    override fun connect(ip: String, port: Int) {
        peerIp = ip
        peerPort = port
    }

    override fun disconnectPeer() {
        peerIp = null
        peerPort = null
    }

    override fun getPeerIp(): String = peerIp ?: ""
    override fun getPeerPort(): Int = peerPort ?: -1

    @Synchronized
    override fun sendTo(ip: String, port: Int, text: String): Boolean {
        val payload = UDP_PREFIX + nextSeq() + ":" + text
        val data = payload.toByteArray(Charsets.UTF_8)
        if (data.size > MAX_DATAGRAM) {
            return false
        }
        return try {
            val target = InetSocketAddress(ip, port)
            ensureSocketLocked().send(DatagramPacket(data, data.size, target))
            true
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
            false
        }
    }

    private fun ensureSocketLocked(): DatagramSocket {
        var s = socket
        if (s == null || s.isClosed) {
            s = DatagramSocket()
            s.broadcast = true
            socket = s
        }
        boundPort = s.localPort.takeIf { it > 0 }
        running = true
        if (recvJob?.isActive != true) {
            val current = s
            recvJob = scope.launch { receiveLoop(current) }
        }
        return s
    }

    override fun sendToPeer(text: String): Boolean {
        val ip = peerIp
        val port = peerPort
        if (ip == null || port == null) {
            return false
        }
        return sendTo(ip, port, text)
    }

    override fun drain(): List<UdpMessage> {
        synchronized(queue) {
            val taken = queue.toList()
            queue.clear()
            return taken
        }
    }

    override fun getPort(): String = boundPort?.toString() ?: "NaN"
    override fun isRunning(): Boolean = running

    @Synchronized
    private fun nextSeq(): Long {
        sendSeq++
        return sendSeq
    }

    private suspend fun receiveLoop(s: DatagramSocket) = withContext(Dispatchers.IO) {
        val buf = ByteArray(MAX_DATAGRAM)
        var failures = 0
        while (!s.isClosed) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                s.receive(packet)
                val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                val addr = packet.socketAddress as? InetSocketAddress
                handleDatagram(text, addr?.hostString ?: "", addr?.port ?: -1, s)
                failures = 0
            } catch (e: SocketTimeoutException) {
                failures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (s.isClosed) {
                    break
                }
                failures++
                Log.w(TAG, e.message.orEmpty())
                onError("udp receive failed: " + (e.message ?: e.javaClass.simpleName))
                if (failures > MAX_RECV_RETRIES) {
                    markReceiveDead(s)
                    break
                }
                delay(recvBackoffMs(failures))
            } catch (e: Exception) {
                if (s.isClosed) {
                    break
                }
                failures++
                Log.w(TAG, e.message.orEmpty())
                onError("udp receive failed: " + (e.message ?: e.javaClass.simpleName))
                if (failures > MAX_RECV_RETRIES) {
                    markReceiveDead(s)
                    break
                }
                delay(recvBackoffMs(failures))
            }
        }
    }

    private fun recvBackoffMs(failures: Int): Long {
        var backoff = RECV_BACKOFF_BASE_MS
        repeat(failures - 1) {
            backoff = minOf(backoff * 2, RECV_BACKOFF_MAX_MS)
        }
        return backoff
    }

    @Synchronized
    private fun markReceiveDead(s: DatagramSocket) {
        if (socket !== s) {
            return
        }
        running = false
        boundPort = null
        socket = null
        recvJob = null
        try {
            s.close()
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
        }
    }

    private fun handleDatagram(text: String, fromIp: String, fromPort: Int, s: DatagramSocket) {
        if (text.isEmpty()) {
            return
        }
        var seq = -1L
        var payload = text
        if (text.startsWith(UDP_PREFIX)) {
            val cut = text.indexOf(':', 1)
            if (cut > 1) {
                val parsed = parseSeq(text.substring(1, cut))
                if (parsed != null) {
                    seq = parsed
                    payload = text.substring(cut + 1)
                }
            }
        }
        if (payload.startsWith(LocalServer.PING_PREFIX)) {
            try {
                val reply = (LocalServer.PONG_PREFIX + payload.removePrefix(LocalServer.PING_PREFIX))
                    .toByteArray(Charsets.UTF_8)
                s.send(DatagramPacket(reply, reply.size, InetSocketAddress(fromIp, fromPort)))
            } catch (e: Exception) {
                Log.w(TAG, e.message.orEmpty())
            }
            return
        }
        synchronized(queue) {
            if (seq >= 0 && seq == lastSeq && payload == lastText &&
                fromIp == lastFromIp && fromPort == lastFromPort) {
                return
            }
            lastSeq = seq
            lastText = payload
            lastFromIp = fromIp
            lastFromPort = fromPort
            queue.addLast(UdpMessage(seq, payload, fromIp, fromPort))
            while (queue.size > MAX_MESSAGES) {
                queue.removeFirst()
            }
        }
    }

    private fun parseSeq(raw: String): Long? {
        var index = 0
        while (index < raw.length && isAsciiSpace(raw[index])) {
            index++
        }
        var negative = false
        if (index < raw.length && (raw[index] == '+' || raw[index] == '-')) {
            negative = raw[index] == '-'
            index++
        }
        val digitsStart = index
        while (index < raw.length && raw[index] in '0'..'9') {
            index++
        }
        if (index == digitsStart || index != raw.length) {
            return null
        }
        val value = raw.substring(digitsStart, index).toLongOrNull()
            ?: return if (negative) Long.MIN_VALUE else Long.MAX_VALUE
        return if (negative) -value else value
    }

    private fun isAsciiSpace(c: Char): Boolean =
        c == ' ' || c == '\t' || c == '\n' || c == '\u000b' || c == '\u000c' || c == '\r'

    companion object {
        const val TAG = "UdpJvmTransport"
        const val UDP_PREFIX = "U"
        const val MAX_DATAGRAM = 8192
        const val MAX_MESSAGES = 200
        const val MAX_RECV_RETRIES = 8
        const val RECV_BACKOFF_BASE_MS = 100L
        const val RECV_BACKOFF_MAX_MS = 2000L
    }
}
