package org.catrobat.catroid.content

class UdpNativeTransport : UdpTransport {

    private val lock = Any()
    private var broken = false
    private var handle: Long = try {
        UdpNative.nativeCreate()
    } catch (e: UnsatisfiedLinkError) {
        broken = true
        0L
    }

    fun isUsable(): Boolean = synchronized(lock) {
        handle != 0L && !broken
    }

    override fun start(port: Int): Boolean = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized false
        }
        try {
            UdpNative.nativeStart(handle, port)
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            false
        }
    }

    override fun stop() {
        synchronized(lock) {
            if (handle == 0L || broken) {
                return
            }
            try {
                UdpNative.nativeStop(handle)
            } catch (e: UnsatisfiedLinkError) {
                broken = true
            }
        }
    }

    override fun destroy() {
        synchronized(lock) {
            val current = handle
            handle = 0L
            if (current == 0L) {
                return
            }
            try {
                UdpNative.nativeDestroy(current)
            } catch (e: UnsatisfiedLinkError) {
                broken = true
            }
        }
    }

    override fun connect(ip: String, port: Int) {
        synchronized(lock) {
            if (handle == 0L || broken) {
                return
            }
            try {
                UdpNative.nativeConnect(handle, ip, port)
            } catch (e: UnsatisfiedLinkError) {
                broken = true
            }
        }
    }

    override fun disconnectPeer() {
        synchronized(lock) {
            if (handle == 0L || broken) {
                return
            }
            try {
                UdpNative.nativeDisconnectPeer(handle)
            } catch (e: UnsatisfiedLinkError) {
                broken = true
            }
        }
    }

    override fun getPeerIp(): String = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized ""
        }
        try {
            UdpNative.nativeGetPeerIp(handle)
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            ""
        }
    }

    override fun getPeerPort(): Int = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized -1
        }
        try {
            UdpNative.nativeGetPeerPort(handle)
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            -1
        }
    }

    override fun sendTo(ip: String, port: Int, text: String): Boolean = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized false
        }
        try {
            UdpNative.nativeSendTo(handle, ip, port, text)
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            false
        }
    }

    override fun sendToPeer(text: String): Boolean = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized false
        }
        try {
            UdpNative.nativeSendToPeer(handle, text)
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            false
        }
    }

    override fun drain(): List<UdpMessage> = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized emptyList()
        }
        try {
            UdpNative.nativeDrain(handle)?.toList() ?: emptyList()
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            emptyList()
        }
    }

    override fun getPort(): String = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized "NaN"
        }
        try {
            val port = UdpNative.nativeGetBoundPort(handle)
            if (port < 0) "NaN" else port.toString()
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            "NaN"
        }
    }

    override fun isRunning(): Boolean = synchronized(lock) {
        if (handle == 0L || broken) {
            return@synchronized false
        }
        try {
            UdpNative.nativeIsRunning(handle)
        } catch (e: UnsatisfiedLinkError) {
            broken = true
            false
        }
    }
}
