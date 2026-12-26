package org.catrobat.catroid.content

import org.catrobat.catroid.content.bricks.WhenUdpMessageBrick

class UdpManager private constructor() {
    companion object {
        const val DEFAULT_NODE = ""

        private val nodes = mutableMapOf<String, UdpEndpoint>()

        @JvmStatic
        fun node(name: String?): UdpEndpoint {
            val key = LocalServer.normServerKey(name)
            synchronized(nodes) {
                return nodes.getOrPut(key) { UdpEndpoint(key) }
            }
        }

        @JvmStatic
        fun peek(name: String?): UdpEndpoint? {
            val key = LocalServer.normServerKey(name)
            synchronized(nodes) {
                return nodes[key]
            }
        }

        @JvmStatic
        fun stopAll() {
            synchronized(nodes) {
                for (n in nodes.values) {
                    n.stop()
                }
            }
        }

        @JvmStatic
        fun shutdown() {
            val stopped = synchronized(nodes) {
                nodes.values.toList().also { nodes.clear() }
            }
            for (endpoint in stopped) endpoint.shutdown()
        }

        @JvmStatic
        fun getDroppedEventCountNamed(name: String?): Long = node(name).getDroppedEventCount()

        @JvmStatic
        fun getDroppedSendCountNamed(name: String?): Long = node(name).getDroppedSendCount()

        @JvmStatic
        fun fireUdpMessageEvent(text: String, fromIp: String, fromPort: Int) {
            fireUdpMessageEvent(text, fromIp, fromPort, null)
        }

        @JvmStatic
        fun fireUdpMessageEvent(text: String, fromIp: String, fromPort: Int, endpointName: String?) {
            postUdpMessage(text, endpointName, NetworkEventDelivery.current?.id)
        }

        internal fun postUdpMessage(text: String, endpointName: String?, sceneId: Any?) {
            val nodeName = LocalServer.normServerKey(endpointName)
            val key = "udp:$nodeName"
            NetworkEventDelivery.post(key, sceneId = sceneId) { stage ->
                val listeners = NetworkEventDelivery.listeners(
                    "udp", stage.spritesFromStage, stage.spritesVersion, WhenUdpMessageScript::class.java
                )
                for ((sprite, script) in listeners) {
                    val brick = script.scriptBrick as? WhenUdpMessageBrick
                    if (brick != null && brick.resolveServerName(sprite) != nodeName) continue
                    val variables = brick?.variables?.filterNotNull().orEmpty()
                    NetworkEventDelivery.enqueue(sprite, sprite.createSequenceAction(script), variables, text, key)
                }
            }
        }
    }
}
