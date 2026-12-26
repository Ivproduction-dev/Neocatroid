package org.catrobat.catroid.devices.multiplayer

import org.apache.commons.lang3.SerializationUtils
import org.catrobat.catroid.formulaeditor.UserVariable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class MultiplayerSenderTest {
    private val device = Multiplayer()
    private val release = CountDownLatch(1)

    @After
    fun tearDown() {
        release.countDown()
        device.destroy()
    }

    @Test
    fun slowOutputDoesNotBlockChangesAndEachValueKeepsItsOriginalNameAndOrder() {
        val stream = RecordingStream(release)
        device.setStreams(null, stream)
        val variable = UserVariable("x", 1.0)
        device.sendChangedMultiplayerVariables(variable)
        assertTrue(stream.started.await(5, TimeUnit.SECONDS))
        assertNotSame(Thread.currentThread(), stream.writer)
        variable.value = 2.0
        device.sendChangedMultiplayerVariables(variable)
        variable.name = "y"
        variable.value = "three"
        device.sendChangedMultiplayerVariables(variable)
        variable.value = "after send"
        assertTrue(stream.messages.isEmpty())
        release.countDown()
        assertEquals("x" to 1.0, stream.next())
        assertEquals("x" to 2.0, stream.next())
        assertEquals("y" to "three", stream.next())
    }

    @Test
    fun unserializableValueDoesNotStopLaterWrites() {
        val stream = RecordingStream()
        device.setStreams(null, stream)
        device.sendChangedMultiplayerVariables(UserVariable("unsupported", Any()))
        device.sendChangedMultiplayerVariables(UserVariable("score", 5.0))
        assertEquals("score" to 5.0, stream.next())
    }

    @Test
    fun replacingStreamsNeverRedirectsPendingMessagesToTheNewPeer() {
        val first = RecordingStream(release)
        val second = RecordingStream()
        device.setStreams(null, first)
        device.sendChangedMultiplayerVariables(UserVariable("old", 1.0))
        assertTrue(first.started.await(5, TimeUnit.SECONDS))
        device.sendChangedMultiplayerVariables(UserVariable("queued", 2.0))
        device.setStreams(ByteArrayInputStream(byteArrayOf()), second)
        assertTrue(first.closed)
        device.sendChangedMultiplayerVariables(UserVariable("new", true))
        assertEquals("new" to true, second.next())
        release.countDown()
        assertEquals("old" to 1.0, first.next())
        device.sendChangedMultiplayerVariables(UserVariable("last", 3.0))
        assertEquals("last" to 3.0, second.next())
        device.destroy()
        assertFalse(device.isAlive())
        assertTrue(second.closed)
    }

    private class RecordingStream(private val gate: CountDownLatch? = null) : OutputStream() {
        val started = CountDownLatch(1)
        val messages = LinkedBlockingQueue<ByteArray>()
        var writer: Thread? = null
        var closed = false

        override fun write(b: Int) = error("Expected one serialized message per write")

        override fun write(bytes: ByteArray) {
            writer = Thread.currentThread()
            started.countDown()
            gate?.await(5, TimeUnit.SECONDS)
            messages.add(bytes)
        }

        fun next(): Pair<String, Any> {
            val bytes = checkNotNull(messages.poll(5, TimeUnit.SECONDS))
            val message = SerializationUtils.deserialize<MultiplayerVariableMessage>(bytes)
            return message.name to message.value
        }

        override fun close() {
            closed = true
        }
    }
}
