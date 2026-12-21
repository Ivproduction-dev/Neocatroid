package org.catrobat.catroid.content

import android.util.Log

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
            var endpoints: List<UdpEndpoint> = emptyList()
            synchronized(nodes) {
                endpoints = nodes.values.toList()
                nodes.clear()
            }
            for (n in endpoints) {
                n.shutdown()
            }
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
            val listener = org.catrobat.catroid.stage.StageActivity.getActiveStageListener() ?: return
            val activity = org.catrobat.catroid.stage.StageActivity.activeStageActivity.get() ?: return
            val project = org.catrobat.catroid.ProjectManager.getInstance().currentProject ?: return
            val have = LocalServer.normServerKey(endpointName)
            if (!NetworkEventDelivery.allowEvent("udp:$have")) {
                return
            }
            activity.runOnUiThread {
                try {
                    for ((sprite, script) in NetworkEventDelivery.listeners(
                        "udp", listener.spritesFromStage, listener.spritesVersion,
                        WhenUdpMessageScript::class.java)) {
                            if (true) {
                                val brick = script.scriptBrick as? org.catrobat.catroid.content.bricks.WhenUdpMessageBrick
                                if (brick != null && LocalServer.normServerKey(brick.resolveServerName(sprite)) != have) {
                                    continue
                                }
                                val vars = brick?.getVariables()?.filterNotNull().orEmpty()
                                val sequence = sprite.createSequenceAction(script)
                                NetworkEventDelivery.enqueue(
                                    sprite, sequence, vars, text, "udp:$have")
                            }
                    }
                } catch (e: Exception) {
                    Log.e("UdpManager", e.message.orEmpty())
                }
            }
        }
    }
}
