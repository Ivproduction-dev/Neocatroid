package org.catrobat.catroid.content

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class PingResult(val ok: Boolean, val ms: Long)

class TcpNode(val name: String) {

    @Volatile var clientLimit: Int = 10
    @Volatile var serverIdleTimeoutSeconds: Int = 0
    @Volatile private var readTimeoutSecondsField: Int = 0
    var readTimeoutSeconds: Int
        get() = readTimeoutSecondsField
        set(value) {
            readTimeoutSecondsField = value
            applyReadTimeoutToLiveSockets()
        }
    var serverTimeoutSeconds: Int
        get() = serverIdleTimeoutSeconds
        set(value) {
            serverIdleTimeoutSeconds = value
            readTimeoutSeconds = value
        }

    @Volatile private var connectedPort: String? = null
    @Volatile private var connectedIP: String? = null
    @Volatile private var isRunning = false
    @Volatile private var clientSocket: Socket? = null

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var serverPort: String? = null
    @Volatile private var requestedServerPort: Int? = null
    private val clients = LinkedHashMap<Socket, ClientConnection>()
    private val pendingSends = ArrayDeque<PendingSend>()
    private var pendingJob: Job? = null
    private val sendLock = Any()
    private val droppedSendCount = AtomicLong(0)
    private var messageCount = 0L

    private class PendingPing(val socket: Socket, val deadlineNanos: Long) {
        val latch = CountDownLatch(1)
        @Volatile var ok = false
    }

    private val pendingPings = mutableMapOf<String, PendingPing>()

    private val recentMessages = ArrayDeque<NetworkMessage>()
    private var generation = nextGeneration()
    private var lastMessageAt = 0L
    @Volatile private var lastActivityAt = 0L
    @Volatile private var pendingTarget: String? = null
    @Volatile private var lastSenderSocket: Socket? = null
    @Volatile private var lastError: String = ""

    private var serverJob: Job? = null
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile private var sessionCounter = 0
    @Volatile private var clientGeneration = 0
    @Volatile private var destroyed = false

    @Synchronized
    fun startOrJoin(ip: String?, port: String) {
        if (destroyed) return
        val cleanIp = ip?.trim()?.takeIf { it.isNotEmpty() }
        val portInt = LocalServer.parseRoundedInt(port)
        if (cleanIp == null) {
            if (portInt == null || portInt !in 0..65535) {
                recordError("tcp start failed: invalid port " + port.trim())
                return
            }
            if (isRunning && requestedServerPort == portInt &&
                (serverSocket != null || serverJob?.isActive == true)) {
                return
            }
            stop()
            synchronized(recentMessages) {
                recentMessages.clear()
                generation = nextGeneration()
            }
            val session = ++sessionCounter
            requestedServerPort = portInt
            isRunning = true
            serverJob = coroutineScope.launch {
                try {
                    startServer(portInt, session)
                } catch (e: Exception) {
                    if (session == sessionCounter && e !is CancellationException) {
                        recordError("tcp start failed on port $portInt: " + e.message.orEmpty())
                    }
                    if (isRunning) {
                        Log.e(TAG, e.message.orEmpty(), e)
                    }
                } finally {
                    if (session == sessionCounter) {
                        stop()
                    }
                }
            }
        } else {
            if (portInt == null || portInt !in 1..65535) {
                recordError("tcp connect failed: invalid port " + port.trim())
                return
            }
            val portText = portInt.toString()
            val target = "$cleanIp:$portText"
            if (isRunning && (pendingTarget == target ||
                    (clientSocket != null && connectedIP == cleanIp && connectedPort == portText))) {
                return
            }
            clientGeneration++
            val generation = clientGeneration
            clientSocket?.let {
                clientSocket = null
                removeClient(it)
            }
            if (serverSocket == null) {
                connectedIP = null
                connectedPort = null
                isRunning = true
            } else {
                restoreServerConnectionInfo()
            }
            val session = sessionCounter
            pendingTarget = target
            coroutineScope.launch {
                try {
                    connectToServer(cleanIp, portInt, session, generation)
                } catch (e: Exception) {
                    if (session == sessionCounter && generation == clientGeneration &&
                        e !is CancellationException) {
                        recordError("tcp connect failed to $cleanIp:$portInt: " + e.message.orEmpty())
                    }
                    if (session == sessionCounter && generation == clientGeneration) {
                        resetClientConnectionState()
                        fireDisconnected("refused")
                    }
                    Log.e(TAG, e.message.orEmpty())
                } finally {
                    if (pendingTarget == target) {
                        pendingTarget = null
                    }
                }
            }
        }
    }

    fun send(value: String) {
        sendAll(listOf(value))
    }

    fun sendAll(values: List<String>) {
        if (values.any { it.startsWith(ALL_ECHO_PREFIX) } && serverSocket != null) {
            synchronized(recentMessages) {
                for (v in values) {
                    if (v.startsWith(ALL_ECHO_PREFIX)) {
                        val clean = v.removePrefix(ALL_ECHO_PREFIX)
                        messageCount++
                        recentMessages.addLast(NetworkMessage(messageCount, clean))
                        while (recentMessages.size > MAX_MESSAGES) recentMessages.removeFirst()
                        lastMessageAt = System.currentTimeMillis()
                    }
                }
            }
        }
        if (values.isEmpty()) {
            return
        }
        lastActivityAt = System.currentTimeMillis()
        val datas = values.map { (it + "\n").toByteArray(Charsets.UTF_8) }
        synchronized(sendLock) {
            val targets: List<ClientConnection>
            synchronized(clients) {
                targets = clients.values.filter { !it.pingOnly }
            }
            if (targets.isNotEmpty() && pendingSends.isEmpty()) {
                for (data in datas) {
                    for (target in targets) {
                        target.enqueue(data)
                    }
                }
            } else if (isRunning) {
                val deadline = System.currentTimeMillis() + SEND_WAIT_MS
                for (data in datas) {
                    pendingSends.addLast(PendingSend(data, deadline))
                    while (pendingSends.size > PENDING_SEND_CAPACITY) {
                        pendingSends.removeFirst()
                        droppedSendCount.incrementAndGet()
                        recordError("tcp send dropped: queue full")
                    }
                }
                ensurePendingDispatcherLocked()
            } else {
                droppedSendCount.addAndGet(datas.size.toLong())
                recordError("tcp send failed: no connection")
                Log.e(TAG, "no connection")
            }
        }
    }

    fun pingPeer(timeoutMs: Int = PING_TIMEOUT_MS): PingResult {
        val startNanos = System.nanoTime()
        val deadlineNanos = startNanos +
            LocalServer.clampPingTimeoutMs(timeoutMs).toLong() * 1_000_000L
        val localPort = serverPort?.toIntOrNull()
        if (serverSocket != null && localPort != null) {
            return pingHostUntil("127.0.0.1", localPort, startNanos, deadlineNanos)
        }
        var ip = connectedIP
        var port = connectedPort?.toIntOrNull()
        while ((ip == null || port == null) && isRunning && System.nanoTime() < deadlineNanos) {
            val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
            if (remainingMs <= 0) {
                break
            }
            Thread.sleep(minOf(20L, remainingMs))
            ip = connectedIP
            port = connectedPort?.toIntOrNull()
        }
        if (ip == null || port == null || System.nanoTime() >= deadlineNanos) {
            return PingResult(false, -1)
        }
        val socket = clientSocket
        val connection = if (socket != null && !socket.isClosed) {
            synchronized(clients) { clients[socket] }
        } else {
            null
        }
        if (socket == null || connection == null) {
            return pingHostUntil(ip, port, startNanos, deadlineNanos)
        }
        return pingOverConnection(socket, connection, startNanos, deadlineNanos)
    }

    private fun pingOverConnection(
        socket: Socket,
        connection: ClientConnection,
        startNanos: Long,
        deadlineNanos: Long
    ): PingResult {
        val token = LocalServer.newPingToken() + LocalServer.PING_DATA_SUFFIX
        val pending = PendingPing(socket, deadlineNanos)
        synchronized(pendingPings) {
            pendingPings[token] = pending
        }
        try {
            if (socket.isClosed || clientSocket !== socket) {
                return PingResult(false, -1)
            }
            val data = (LocalServer.PING_PREFIX + token + "\n").toByteArray(Charsets.UTF_8)
            if (!connection.enqueue(data)) {
                return PingResult(false, -1)
            }
            while (System.nanoTime() < deadlineNanos) {
                val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
                if (remainingMs <= 0) {
                    break
                }
                if (pending.latch.await(minOf(20L, remainingMs), TimeUnit.MILLISECONDS)) {
                    return if (pending.ok) {
                        PingResult(true, (System.nanoTime() - startNanos) / 1_000_000L)
                    } else {
                        PingResult(false, -1)
                    }
                }
                if (socket.isClosed || clientSocket !== socket) {
                    return PingResult(false, -1)
                }
                val stillConnected = synchronized(clients) { clients[socket] === connection }
                if (!stillConnected) {
                    return PingResult(false, -1)
                }
            }
            return PingResult(false, -1)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return PingResult(false, -1)
        } finally {
            synchronized(pendingPings) {
                pendingPings.remove(token)
            }
        }
    }

    private fun completePendingPing(token: String) {
        val pending = synchronized(pendingPings) {
            pendingPings.remove(token)
        }
        if (pending != null) {
            pending.ok = true
            pending.latch.countDown()
        }
    }

    private fun failPendingPings(socket: Socket? = null) {
        val failed: List<PendingPing>
        synchronized(pendingPings) {
            failed = pendingPings.values.filter { socket == null || it.socket === socket }
            pendingPings.entries.removeIf { socket == null || it.value.socket === socket }
        }
        for (pending in failed) {
            pending.latch.countDown()
        }
    }

    @Synchronized
    fun stop() {
        sessionCounter++
        clientGeneration++
        requestedServerPort = null
        if (!isRunning && !destroyed) {
            return
        }
        isRunning = false
        try {
            synchronized(sendLock) {
                pendingSends.clear()
                pendingJob?.cancel()
                pendingJob = null
            }
            val connections: List<ClientConnection>
            synchronized(clients) {
                connections = clients.values.toList()
                clients.clear()
            }
            for (connection in connections) {
                connection.close(true)
            }
            serverSocket?.close()
        } catch (e: IOException) {
            Log.w(TAG, e.message.orEmpty())
        } finally {
            failPendingPings()
            serverSocket = null
            serverPort = null
            serverJob?.cancel()
            serverJob = null
            connectedIP = null
            connectedPort = null
            clientSocket = null
            pendingTarget = null
            lastSenderSocket = null
        }
    }

    @Synchronized
    internal fun shutdown() {
        destroyed = true
        stop()
        coroutineScope.cancel()
        clearRecentMessages()
    }

    @Synchronized
    private fun fireDisconnected(reason: String) {
        if (!destroyed) LocalServer.fireTcpDisconnectedEvent(reason, name)
    }

    @Synchronized
    fun disconnectFromServer() {
        clientGeneration++
        pendingTarget = null
        val socket = clientSocket
        if (socket == null) {
            resetClientConnectionState()
            return
        }
        clientSocket = null
        resetClientConnectionState()
        removeClient(socket)
    }

    fun getValue(): String {
        synchronized(recentMessages) {
            return recentMessages.lastOrNull()?.text ?: ""
        }
    }

    fun getMessages(): List<String> {
        synchronized(recentMessages) {
            return recentMessages.map { it.text }
        }
    }

    fun getMessageCount(): Long {
        synchronized(recentMessages) {
            return messageCount
        }
    }

    fun clearRecentMessages() {
        synchronized(recentMessages) {
            recentMessages.clear()
            generation = nextGeneration()
        }
    }

    fun currentCursor(): NetworkCursor {
        synchronized(recentMessages) {
            return NetworkCursor(generation, messageCount)
        }
    }

    fun nextMessageAfter(knownGeneration: Long, cursor: Long): NetworkMessageBatch {
        synchronized(recentMessages) {
            val fromOldest = knownGeneration != generation || cursor > messageCount
            val next = if (fromOldest) {
                recentMessages.firstOrNull()
            } else {
                recentMessages.firstOrNull { it.seq > cursor }
            }
            return NetworkMessageBatch(
                generation,
                next?.seq ?: messageCount,
                next?.text,
                next?.sceneId
            )
        }
    }

    fun getDroppedEventCount(): Long {
        return NetworkEventDelivery.droppedCount("tcp:$name")
    }

    fun getDroppedSendCount(): Long = droppedSendCount.get()

    fun getIP(): String = connectedIP ?: "NaN"
    fun getPort(): String = connectedPort ?: "NaN"

    fun getRunning(): Boolean = isRunning

    fun getLastError(): String = lastError

    fun recordError(message: String) {
        if (message.isNotEmpty() && message != lastError) {
            lastError = message
        }
    }

    fun getPeer(): String {
        val sender = lastSenderSocket
        if (sender != null && !sender.isClosed) {
            synchronized(clients) {
                if (clients.containsKey(sender)) {
                    val address = sender.remoteSocketAddress as? InetSocketAddress
                    if (address != null) {
                        return address.hostString + ":" + address.port
                    }
                }
            }
        }
        val client = clientSocket
        if (client != null && !client.isClosed) {
            val ip = connectedIP
            val port = connectedPort
            if (!ip.isNullOrEmpty() && !port.isNullOrEmpty()) {
                return "$ip:$port"
            }
            val address = client.remoteSocketAddress as? InetSocketAddress
            if (address != null) {
                return address.hostString + ":" + address.port
            }
        }
        synchronized(clients) {
            for ((socket, connection) in clients) {
                if (!socket.isClosed && !connection.pingOnly) {
                    val address = socket.remoteSocketAddress as? InetSocketAddress
                    if (address != null) {
                        return address.hostString + ":" + address.port
                    }
                }
            }
        }
        return ""
    }

    private fun timeoutMillis(seconds: Int): Int {
        if (seconds <= 0) {
            return 0
        }
        return (seconds.toLong() * 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun applyReadTimeoutToLiveSockets() {
        val timeoutMs = timeoutMillis(readTimeoutSecondsField)
        val sockets: List<Socket>
        synchronized(clients) {
            sockets = clients.keys.toList()
        }
        for (socket in sockets) {
            try {
                socket.soTimeout = timeoutMs
            } catch (e: Exception) {
                Log.w(TAG, e.message.orEmpty())
            }
        }
    }

    private data class PendingSend(val data: ByteArray, val deadlineMs: Long)

    private inner class ClientConnection(
        val socket: Socket,
        val out: OutputStream,
        val serverSide: Boolean
    ) {
        val queue = Channel<ByteArray>(SEND_QUEUE_CAPACITY, BufferOverflow.DROP_OLDEST) {
            droppedSendCount.incrementAndGet()
            recordError("tcp send dropped: queue full")
        }
        @Volatile var writerJob: Job? = null
        @Volatile var suppressDisconnectEvent = false
        @Volatile var pingOnly = false
        @Volatile var sawRegularMessage = false
        @Volatile var disconnectEventFired = false
        private val queuedCount = AtomicInteger(0)

        fun enqueue(data: ByteArray): Boolean {
            if (queuedCount.incrementAndGet() > SEND_QUEUE_CAPACITY) {
                queuedCount.decrementAndGet()
                droppedSendCount.incrementAndGet()
                recordError("tcp send dropped: queue full")
                return false
            }
            if (queue.trySend(data).isFailure) {
                queuedCount.decrementAndGet()
                droppedSendCount.incrementAndGet()
                recordError("tcp send dropped: queue full")
                return false
            }
            return true
        }

        fun onDequeued() {
            queuedCount.decrementAndGet()
        }

        fun close(suppressDisconnectEvent: Boolean) {
            this.suppressDisconnectEvent = suppressDisconnectEvent
            queue.cancel()
            writerJob?.cancel()
            try {
                out.close()
            } catch (e: IOException) {
                Log.w(TAG, e.message.orEmpty())
            }
            try {
                socket.close()
            } catch (e: IOException) {
                Log.w(TAG, e.message.orEmpty())
            }
        }
    }

    private fun startWriter(connection: ClientConnection) {
        connection.writerJob = coroutineScope.launch {
            try {
                for (data in connection.queue) {
                    connection.onDequeued()
                    connection.out.write(data)
                    connection.out.flush()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordError("tcp send failed: " + e.message.orEmpty())
                if (!connection.socket.isClosed) {
                    Log.e(TAG, e.message.orEmpty())
                }
                removeClient(connection.socket, false)
            }
        }
    }

    private fun ensurePendingDispatcherLocked() {
        if (pendingJob?.isActive == true) {
            return
        }
        lateinit var job: Job
        job = coroutineScope.launch {
            try {
                while (true) {
                    var finished = false
                    synchronized(sendLock) {
                        val now = System.currentTimeMillis()
                        var expired = 0
                        while (pendingSends.isNotEmpty() && pendingSends.first().deadlineMs <= now) {
                            pendingSends.removeFirst()
                            expired++
                        }
                        if (expired > 0) {
                            droppedSendCount.addAndGet(expired.toLong())
                            recordError("tcp send failed: no connection")
                            Log.e(TAG, "no connection")
                        }
                        if (!isRunning) {
                            droppedSendCount.addAndGet(pendingSends.size.toLong())
                            pendingSends.clear()
                            finished = true
                        } else if (pendingSends.isEmpty()) {
                            finished = true
                        } else {
                            val targets: List<ClientConnection>
                            synchronized(clients) {
                                targets = clients.values.filter { !it.pingOnly }
                            }
                            if (targets.isNotEmpty()) {
                                val datas = pendingSends.map { it.data }
                                pendingSends.clear()
                                for (data in datas) {
                                    for (target in targets) {
                                        target.enqueue(data)
                                    }
                                }
                                finished = true
                            }
                        }
                        if (finished && pendingJob === job) {
                            pendingJob = null
                        }
                    }
                    if (finished) {
                        break
                    }
                    delay(10)
                }
            } finally {
                synchronized(sendLock) {
                    if (pendingJob === job) {
                        pendingJob = null
                    }
                }
            }
        }
        pendingJob = job
    }

    private suspend fun startServer(port: Int, session: Int) = withContext(Dispatchers.IO) {
        val server = synchronized(this@TcpNode) {
            if (session != sessionCounter || !isRunning) return@withContext
            val socket = ServerSocket(port)
            serverSocket = socket
            serverPort = socket.localPort.toString()
            lastError = ""
            lastActivityAt = System.currentTimeMillis()
            connectedPort = serverPort
            socket
        }
        val localIp = getLocalIPAddress()
        synchronized(this@TcpNode) {
            if (session != sessionCounter || !isRunning) return@withContext
            connectedIP = localIp
        }
        while (isRunning && session == sessionCounter) {
            val idleSeconds = serverIdleTimeoutSeconds
            if (idleSeconds > 0) {
                val idleLimitMs = idleSeconds.toLong() * 1000L
                val remaining = idleLimitMs - (System.currentTimeMillis() - lastActivityAt)
                if (remaining <= 0) {
                    break
                }
                server.soTimeout = remaining.coerceIn(1L, ACCEPT_POLL_MS).toInt()
            } else {
                server.soTimeout = ACCEPT_POLL_MS.toInt()
            }
            try {
                val socket = server.accept()
                lastActivityAt = System.currentTimeMillis()
                val connection = synchronized(this@TcpNode) {
                    if (session != sessionCounter || !isRunning) {
                        socket.close()
                        return@withContext
                    }
                    acceptClient(socket, true)
                }
                if (connection == null) {
                    launch { probeRejectedClient(socket) }
                    continue
                }
                launch { setupConnection(socket, connection) }
            } catch (e: java.net.SocketTimeoutException) {
            }
        }
    }

    private suspend fun probeRejectedClient(socket: Socket) = withContext(Dispatchers.IO) {
        try {
            try {
                socket.tcpNoDelay = true
            } catch (e: Exception) {
                Log.w(TAG, e.message.orEmpty())
            }
            val input = socket.getInputStream()
            val prefix = LocalServer.PING_PREFIX
            val line = ByteArrayOutputStream(64)
            var matched = 0
            var complete = false
            val deadlineNanos = System.nanoTime() + REJECT_PROBE_TIMEOUT_MS.toLong() * 1_000_000L
            while (!complete) {
                val remainingNanos = deadlineNanos - System.nanoTime()
                if (remainingNanos <= 0) {
                    break
                }
                socket.soTimeout = ((remainingNanos + 999_999L) / 1_000_000L)
                    .coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                val b = input.read()
                if (b == -1) {
                    break
                }
                if (matched < prefix.length) {
                    if (b != prefix[matched].code) {
                        break
                    }
                    matched++
                    line.write(b)
                    continue
                }
                if (b == 10) {
                    complete = true
                    break
                }
                line.write(b)
                if (line.size() > REJECT_PROBE_MAX_BYTES) {
                    break
                }
            }
            if (complete) {
                var bytes = line.toByteArray()
                if (bytes.isNotEmpty() && bytes[bytes.size - 1] == 13.toByte()) {
                    bytes = bytes.copyOf(bytes.size - 1)
                }
                val message = String(bytes, Charsets.UTF_8)
                val out = socket.getOutputStream()
                out.write((LocalServer.PONG_PREFIX + message.removePrefix(prefix) + "\n").toByteArray(Charsets.UTF_8))
                out.flush()
            }
        } catch (e: java.net.SocketTimeoutException) {
            Log.w(TAG, e.message.orEmpty())
        } catch (e: Exception) {
            Log.w(TAG, e.message.orEmpty())
        } finally {
            try {
                socket.close()
            } catch (e: IOException) {
                Log.w(TAG, e.message.orEmpty())
            }
        }
    }

    private suspend fun connectToServer(ip: String, port: Int, session: Int, generation: Int) = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(ip, port), 10000)
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (closeError: IOException) {
                Log.w(TAG, closeError.message.orEmpty())
            }
            throw e
        }
        val connection = synchronized(this@TcpNode) {
            if (session != sessionCounter || generation != clientGeneration || !isRunning) {
                null
            } else {
                val accepted = acceptClient(socket, false)
                if (accepted == null) {
                    resetClientConnectionState()
                    null
                } else {
                    connectedIP = ip
                    connectedPort = port.toString()
                    clientSocket = socket
                    lastError = ""
                    accepted
                }
            }
        }
        if (connection == null) {
            try {
                socket.close()
            } catch (e: IOException) {
                Log.w(TAG, e.message.orEmpty())
            }
            return@withContext
        }
        setupConnection(socket, connection)
    }

    private fun acceptClient(socket: Socket, respectLimit: Boolean): ClientConnection? {
        synchronized(clients) {
            if (respectLimit) {
                val counted = clients.values.count { it.serverSide && !it.pingOnly }
                if (counted >= clientLimit.coerceAtLeast(1) ||
                    clients.size >= clientLimit.coerceAtLeast(1) + MAX_PING_CONNECTIONS) {
                    return null
                }
            }
            return try {
                try {
                    socket.keepAlive = true
                } catch (e: Exception) {
                    Log.w(TAG, e.message.orEmpty())
                }
                try {
                    socket.tcpNoDelay = true
                } catch (e: Exception) {
                    Log.w(TAG, e.message.orEmpty())
                }
                val connection = ClientConnection(socket, socket.getOutputStream(), respectLimit)
                clients[socket] = connection
                startWriter(connection)
                connection
            } catch (e: IOException) {
                recordError("tcp accept failed: " + e.message.orEmpty())
                Log.w(TAG, e.message.orEmpty())
                null
            }
        }
    }

    private fun removeClient(socket: Socket, suppressDisconnectEvent: Boolean = true) {
        failPendingPings(socket)
        val connection: ClientConnection?
        synchronized(clients) {
            connection = clients.remove(socket)
        }
        if (lastSenderSocket === socket) {
            lastSenderSocket = null
        }
        if (connection != null) {
            connection.close(suppressDisconnectEvent)
        } else {
            try {
                socket.close()
            } catch (e: IOException) {
                Log.w(TAG, e.message.orEmpty())
            }
        }
    }

    private fun resetClientConnectionState() {
        if (serverSocket != null) {
            restoreServerConnectionInfo()
        } else {
            connectedIP = null
            connectedPort = null
            isRunning = false
        }
    }

    private fun restoreServerConnectionInfo() {
        connectedIP = getLocalIPAddress()
        connectedPort = serverPort
    }

    private suspend fun setupConnection(socket: Socket, connection: ClientConnection) = withContext(Dispatchers.IO) {
        var sawEof = false
        try {
            val reader = FramedLineReader(socket, socket.getInputStream())
            while (isRunning && !socket.isClosed) {
                val message = reader.readLine()
                if (message == null) {
                    sawEof = true
                    break
                }
                if (message.isEmpty()) {
                    continue
                }
                lastActivityAt = System.currentTimeMillis()
                if (message == "nil") {
                    continue
                }
                if (message.startsWith(LocalServer.PING_PREFIX)) {
                    val pingToken = message.removePrefix(LocalServer.PING_PREFIX)
                    if (connection.serverSide && !connection.sawRegularMessage &&
                        !pingToken.endsWith(LocalServer.PING_DATA_SUFFIX)) {
                        connection.pingOnly = true
                    }
                    val data = (LocalServer.PONG_PREFIX + message.removePrefix(LocalServer.PING_PREFIX) + "\n").toByteArray(Charsets.UTF_8)
                    val target: ClientConnection?
                    synchronized(clients) {
                        target = clients[socket]
                    }
                    if (target == null) {
                        break
                    }
                    target.enqueue(data)
                    continue
                }
                if (message.startsWith(LocalServer.PONG_PREFIX)) {
                    completePendingPing(message.removePrefix(LocalServer.PONG_PREFIX))
                    continue
                }
                connection.sawRegularMessage = true
                connection.pingOnly = false
                val isBroadcastEcho = message.startsWith(ALL_ECHO_PREFIX)
                val isBroadcast = isBroadcastEcho || message.startsWith(ALL_PREFIX)
                val cleanMessage = when {
                    isBroadcastEcho -> message.removePrefix(ALL_ECHO_PREFIX)
                    isBroadcast -> message.removePrefix(ALL_PREFIX)
                    else -> message
                }
                synchronized(recentMessages) {
                    if (destroyed) return@withContext
                    lastSenderSocket = socket
                    messageCount++
                    val received = NetworkMessage(messageCount, cleanMessage)
                    recentMessages.addLast(received)
                    while (recentMessages.size > MAX_MESSAGES) {
                        recentMessages.removeFirst()
                    }
                    lastMessageAt = System.currentTimeMillis()
                    LocalServer.postTcpMessage(received.text, name, received.sceneId)
                }
                if (isBroadcast && serverSocket != null) {
                    val data = (cleanMessage + "\n").toByteArray(Charsets.UTF_8)
                    val targets = synchronized(clients) { clients.entries.toList() }
                    for (entry in targets) {
                        if (entry.value.pingOnly) {
                            continue
                        }
                        if (!isBroadcastEcho && entry.key === socket) {
                            continue
                        }
                        entry.value.enqueue(data)
                    }
                }
            }
            if (sawEof && isRunning && !socket.isClosed && !connection.pingOnly &&
                !connection.disconnectEventFired) {
                connection.disconnectEventFired = true
                fireDisconnected("eof")
            }
        } catch (e: Exception) {
            if (isRunning && !connection.pingOnly && !connection.disconnectEventFired &&
                (!socket.isClosed || !connection.suppressDisconnectEvent)) {
                connection.disconnectEventFired = true
                if (e is java.net.SocketTimeoutException) {
                    fireDisconnected("timeout")
                } else {
                    Log.e(TAG, e.message.orEmpty())
                    fireDisconnected("eof")
                }
            } else {
                Log.e(TAG, e.message.orEmpty())
            }
        } finally {
            removeClient(socket)
            synchronized(this@TcpNode) {
                if (socket === clientSocket) {
                    clientSocket = null
                    pendingTarget = null
                    resetClientConnectionState()
                }
            }
        }
    }

    private inner class FramedLineReader(
        private val socket: Socket,
        private val input: InputStream
    ) {
        private val chunk = ByteArray(READ_CHUNK_BYTES)
        private var chunkStart = 0
        private var chunkEnd = 0
        private var eof = false

        fun readLine(maxBytes: Int = MAX_LINE_BYTES): String? {
            while (true) {
                val buf = ByteArrayOutputStream(512)
                var anyByte = false
                var discarded = false
                var deadlineNanos = 0L
                var lineComplete = false
                while (!lineComplete) {
                    if (!anyByte && chunkStart < chunkEnd) {
                        anyByte = true
                        deadlineNanos = System.nanoTime() + lineDeadlineMs() * 1_000_000L
                    }
                    if (chunkStart >= chunkEnd) {
                        if (eof) {
                            if (!anyByte || discarded) {
                                return null
                            }
                            lineComplete = true
                            break
                        }
                        socket.soTimeout = nextReadTimeoutMs(anyByte, deadlineNanos)
                        val count = try {
                            input.read(chunk)
                        } catch (e: java.net.SocketTimeoutException) {
                            if (anyByte && System.nanoTime() >= deadlineNanos) {
                                recordError("tcp line timeout")
                            }
                            throw e
                        }
                        if (count == -1) {
                            eof = true
                            continue
                        }
                        chunkStart = 0
                        chunkEnd = count
                        continue
                    }
                    var newlineIndex = chunkStart
                    while (newlineIndex < chunkEnd && chunk[newlineIndex] != 10.toByte()) {
                        newlineIndex++
                    }
                    val segmentLength = newlineIndex - chunkStart
                    if (!discarded && segmentLength > 0) {
                        if (buf.size() + segmentLength > maxBytes) {
                            discarded = true
                            buf.reset()
                            recordError("tcp message too large dropped")
                        } else {
                            buf.write(chunk, chunkStart, segmentLength)
                        }
                    }
                    if (newlineIndex < chunkEnd) {
                        chunkStart = newlineIndex + 1
                        lineComplete = true
                    } else {
                        chunkStart = chunkEnd
                        if (System.nanoTime() >= deadlineNanos) {
                            recordError("tcp line timeout")
                            throw java.net.SocketTimeoutException("tcp line timeout")
                        }
                    }
                }
                if (discarded) {
                    continue
                }
                var bytes = buf.toByteArray()
                if (bytes.isNotEmpty() && bytes[bytes.size - 1] == 13.toByte()) {
                    bytes = bytes.copyOf(bytes.size - 1)
                }
                return String(bytes, Charsets.UTF_8)
            }
        }

        private fun lineDeadlineMs(): Long {
            return maxOf(LINE_DEADLINE_MS, timeoutMillis(readTimeoutSecondsField).toLong())
        }

        private fun nextReadTimeoutMs(anyByte: Boolean, deadlineNanos: Long): Int {
            if (!anyByte) {
                return timeoutMillis(readTimeoutSecondsField)
            }
            val remainingNanos = deadlineNanos - System.nanoTime()
            if (remainingNanos <= 0) {
                recordError("tcp line timeout")
                throw java.net.SocketTimeoutException("tcp line timeout")
            }
            val remainingMs = ((remainingNanos + 999_999L) / 1_000_000L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val readTimeoutMs = timeoutMillis(readTimeoutSecondsField)
            return if (readTimeoutMs > 0) minOf(readTimeoutMs, remainingMs) else remainingMs
        }
    }

    private fun getLocalIPAddress(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val TAG = "LocalServer"
        const val DUPLICATE_WINDOW_MS = 100L
        const val MAX_LINE_BYTES = 262144
        const val MAX_MESSAGES = 50
        const val ALL_PREFIX = "ALL:"
        const val ALL_ECHO_PREFIX = "ALL_ECHO:"
        const val PING_TIMEOUT_MS = 3000
        const val REJECT_PROBE_TIMEOUT_MS = 1000
        const val REJECT_PROBE_MAX_BYTES = 1024
        const val READ_CHUNK_BYTES = 8192
        const val LINE_DEADLINE_MS = 30000L
        const val SEND_QUEUE_CAPACITY = 256
        const val PENDING_SEND_CAPACITY = 256
        const val SEND_WAIT_MS = 2000L
        const val ACCEPT_POLL_MS = 1000L
        const val MAX_PING_CONNECTIONS = 8

        private val generationCounter = AtomicLong(0)

        internal fun nextGeneration(): Long = generationCounter.incrementAndGet()

        fun pingHost(ip: String, port: Int, timeoutMs: Int = PING_TIMEOUT_MS): PingResult {
            val startNanos = System.nanoTime()
            val deadlineNanos = startNanos +
                LocalServer.clampPingTimeoutMs(timeoutMs).toLong() * 1_000_000L
            return pingHostUntil(ip, port, startNanos, deadlineNanos)
        }

        internal fun pingHostUntil(
            ip: String,
            port: Int,
            startNanos: Long,
            deadlineNanos: Long
        ): PingResult {
            if (port !in 1..65535) {
                return PingResult(false, -1)
            }
            val token = LocalServer.newPingToken()
            var socket: Socket? = null
            try {
                socket = Socket()
                socket.connect(InetSocketAddress(ip, port), remainingMs(deadlineNanos))
                try {
                    socket.tcpNoDelay = true
                } catch (e: Exception) {
                    Log.w(TAG, e.message.orEmpty())
                }
                val out = socket.getOutputStream()
                out.write((LocalServer.PING_PREFIX + token + "\n").toByteArray(Charsets.UTF_8))
                out.flush()
                val reply = readSingleLine(socket, 256, deadlineNanos)
                if (reply == LocalServer.PONG_PREFIX + token) {
                    return PingResult(true, (System.nanoTime() - startNanos) / 1_000_000L)
                }
            } catch (e: Exception) {
                Log.w(TAG, e.message.orEmpty())
            } finally {
                try {
                    socket?.close()
                } catch (e: IOException) {
                    Log.w(TAG, e.message.orEmpty())
                }
            }
            return PingResult(false, -1)
        }

        private fun remainingMs(deadlineNanos: Long): Int {
            val remainingNanos = deadlineNanos - System.nanoTime()
            if (remainingNanos <= 0) {
                return 1
            }
            return ((remainingNanos + 999_999L) / 1_000_000L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

        private fun readSingleLine(socket: Socket, maxBytes: Int, deadlineNanos: Long): String? {
            val input = socket.getInputStream()
            val buf = ByteArrayOutputStream(64)
            while (true) {
                if (System.nanoTime() >= deadlineNanos) {
                    return null
                }
                socket.soTimeout = remainingMs(deadlineNanos)
                val b = try {
                    input.read()
                } catch (e: IOException) {
                    return if (buf.size() == 0) null else String(buf.toByteArray(), Charsets.UTF_8).trimEnd('\r')
                }
                if (b == -1) {
                    return if (buf.size() == 0) null else String(buf.toByteArray(), Charsets.UTF_8).trimEnd('\r')
                }
                if (b == 10) {
                    break
                }
                buf.write(b)
                if (buf.size() > maxBytes) {
                    return null
                }
            }
            var bytes = buf.toByteArray()
            if (bytes.isNotEmpty() && bytes[bytes.size - 1] == 13.toByte()) {
                bytes = bytes.copyOf(bytes.size - 1)
            }
            return String(bytes, Charsets.UTF_8)
        }
    }
}
