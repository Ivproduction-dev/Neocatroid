/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.devices.multiplayer

import android.bluetooth.BluetoothSocket
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.apache.commons.lang3.SerializationException
import org.apache.commons.lang3.SerializationUtils
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.bluetooth.ConnectBluetoothDeviceActivity.AcceptThread
import org.catrobat.catroid.bluetooth.base.BluetoothConnection
import org.catrobat.catroid.bluetooth.base.BluetoothDevice
import org.catrobat.catroid.formulaeditor.UserVariable
import org.koin.java.KoinJavaComponent.inject
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.Serializable
import java.util.UUID

class Multiplayer : MultiplayerInterface {
    @Volatile private var connectedThread: Thread? = null
    private var inputStream: InputStream? = null
    @Volatile private var sender: Sender? = null
    private var bluetoothConnection: BluetoothConnection? = null
    private var bluetoothSocket: BluetoothSocket? = null
    private var acceptThread: AcceptThread? = null

    val projectManager: ProjectManager by inject(ProjectManager::class.java)

    override fun getName(): String = "MULTIPLAYER"

    override fun setConnection(connection: BluetoothConnection) {
        bluetoothConnection = connection
    }

    fun setBluetoothSocket(bluetoothSocket: BluetoothSocket?) {
        this.bluetoothSocket = bluetoothSocket
    }

    fun setAcceptThread(acceptThread: AcceptThread?) {
        this.acceptThread = acceptThread
    }

    override fun getDeviceType(): Class<out BluetoothDevice?> = BluetoothDevice.MULTIPLAYER

    @Synchronized
    override fun disconnect() {
        closeStreams()
        bluetoothConnection?.disconnect()
        bluetoothConnection = null
        close(bluetoothSocket)
        bluetoothSocket = null

        if (acceptThread?.isAlive == true) {
            acceptThread?.cancel()
            acceptThread?.interrupt()
        }
        acceptThread = null
    }

    @Synchronized
    fun closeStreams() {
        setStreams(null, null)
    }

    private fun close(stream: Closeable?) {
        try {
            stream?.close()
        } catch (exception: IOException) {
            Log.d(TAG, exception.message, exception)
        }
    }

    @Synchronized
    override fun isAlive(): Boolean = inputStream != null && sender != null

    override fun getBluetoothDeviceUUID(): UUID = MULTIPLAYER_UUID

    override fun initialise() = Unit

    @Synchronized
    override fun start() {
        val input = inputStream ?: return
        if (connectedThread?.isAlive == true) return
        connectedThread = object : Thread() {
            override fun run() {
                val buffer = ByteArray(READ_BLOCKSIZE)
                try {
                    while (!isInterrupted && connectedThread === this) {
                        val numberOfBytes = input.read(buffer)
                        if (numberOfBytes < 0) break
                        if (numberOfBytes > 0 && connectedThread === this) {
                            getChangedMultiplayerVariables(buffer)
                        }
                    }
                } catch (exception: IOException) {
                    Log.d(TAG, "Input stream was disconnected", exception)
                }
                synchronized(this@Multiplayer) {
                    if (connectedThread === this) disconnect()
                }
            }
        }
        connectedThread?.start()
    }

    @Synchronized
    override fun pause() {
        val reader = connectedThread
        connectedThread = null
        reader?.interrupt()
    }

    override fun destroy() = disconnect()

    override fun sendChangedMultiplayerVariables(multiplayerVariable: UserVariable?) {
        val destination = sender ?: return
        val variable = multiplayerVariable ?: return
        destination.send(MultiplayerVariableMessage(variable.name, variable.value))
    }

    private inner class Sender(val output: OutputStream) {
        // Every variable change matters, including consecutive writes to the same name.
        private val messages = Channel<MultiplayerVariableMessage>(Channel.UNLIMITED)

        init {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    for (message in messages) {
                        try {
                            val bytes = SerializationUtils.serialize(message)
                            if (sender !== this@Sender) break
                            output.write(bytes)
                        } catch (exception: SerializationException) {
                            Log.e(TAG, "Cannot serialize multiplayer variable", exception)
                        }
                    }
                } catch (exception: IOException) {
                    Log.d(TAG, "Error occurred when sending data", exception)
                    synchronized(this@Multiplayer) {
                        if (sender === this@Sender) disconnect()
                    }
                }
            }
        }

        fun send(message: MultiplayerVariableMessage) {
            messages.trySend(message)
        }

        fun cancel() {
            messages.cancel()
        }
    }

    override fun getChangedMultiplayerVariables(receivedData: ByteArray?) {
        try {
            val message = SerializationUtils.deserialize<MultiplayerVariableMessage>(receivedData)
            val multiplayerVariable = projectManager.currentProject?.getMultiplayerVariable(message.name)
            multiplayerVariable?.value = message.value
        } catch (_: SerializationException) {
            return
        }
    }

    @Synchronized
    override fun setStreams(inputStream: InputStream?, outputStream: OutputStream?) {
        val oldSender = sender
        if (oldSender?.output !== outputStream) {
            oldSender?.cancel()
            sender = outputStream?.let { Sender(it) }
            close(oldSender?.output)
        }
        if (this.inputStream !== inputStream) {
            pause()
            close(this.inputStream)
            this.inputStream = inputStream
        }
    }

    companion object {
        val MULTIPLAYER_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private val TAG = Multiplayer::class.simpleName
        private const val READ_BLOCKSIZE = 1024
    }
}

class MultiplayerVariableMessage internal constructor(val name: String, val value: Any) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}
