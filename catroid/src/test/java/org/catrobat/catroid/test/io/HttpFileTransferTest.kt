package org.catrobat.catroid.test.io

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.catrobat.catroid.common.NewCatroidHttpManager
import org.catrobat.catroid.io.HttpFileTransfer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket

class HttpFileTransferTest {
    @get:Rule val folder = TemporaryFolder()

    @Test(timeout = 10000)
    fun dependencyIsReadyWhenTheOperationReturns() = runBlocking {
        val destination = folder.root.resolve("libs/fixture.jar")
        val bytes = byteArrayOf(0, -1, 73, 10, 0)
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            launch(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) continue
                    val output = socket.getOutputStream()
                    output.write("HTTP/1.1 200 OK\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(bytes)
                    output.flush()
                }
            }
            HttpFileTransfer.download(
                "http://127.0.0.1:${server.localPort}/fixture.jar", destination,
                HttpFileTransfer.Destination.DEPENDENCY, coroutineContext[Job]!!
            )
            assertArrayEquals(bytes, destination.readBytes())
        }
    }

    @Test
    fun incompleteTransfersAndCancellationLeaveTheOldFileIntact() {
        val destination = folder.newFile("existing.bin").apply { writeText("old") }
        val bytes = ByteArray(16000)
        assertThrows(IOException::class.java) {
            HttpFileTransfer.write(destination, bytes.inputStream(), Job(), bytes.size + 1L)
        }
        val job = Job()
        assertThrows(CancellationException::class.java) {
            HttpFileTransfer.write(destination, bytes.inputStream(), job, bytes.size.toLong()) { job.cancel() }
        }
        assertEquals("old", destination.readText())
        assertEquals(listOf(destination), folder.root.listFiles()?.toList())
    }

    @Test
    fun replacingARequestRejectsTheOldResponseAndPreservesCapturedBinaryBytes() {
        val manager = NewCatroidHttpManager
        val id = "download-test"
        try {
            manager.createRequest(id, "GET", "http://127.0.0.1/old")
            val old = manager.beginRequest(id)
            manager.createRequest(id, "GET", "http://127.0.0.1/new")
            val current = manager.beginRequest(id)
            val bytes = byteArrayOf(0, -1, 73)
            val response = NewCatroidHttpManager.ResponseState(200, emptyMap(), bytes)
            assertFalse(manager.finishRequest(old, response))
            assertEquals(-1, manager.getResponseCode(id))
            assertTrue(manager.finishRequest(current, response))
            val captured = requireNotNull(manager.responseBytes(id))
            manager.clearRequest(id)
            assertArrayEquals(bytes, captured)
        } finally {
            manager.clearRequest(id)
        }
    }
}
