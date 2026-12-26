package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.LocalServer
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.UdpEndpoint
import org.catrobat.catroid.content.UdpManager
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable

class UdpPingAction() : Action() {
    var scope: Scope? = null
    var serverName: Formula? = null
    var ip: Formula? = null
    var port: Formula? = null
    var variable: UserVariable? = null
    var measure: Boolean = false
    var timeout: Formula? = null

    private var pending: NetworkPing? = null

    override fun act(delta: Float): Boolean {
        val active = pending ?: start(scope ?: return true).also { pending = it }
        return active.finished()
    }

    override fun reset() {
        pending?.cancel()
        pending = null
        super.reset()
    }

    override fun restart() {
        pending?.cancel()
        pending = null
        super.restart()
    }

    private fun start(scope: Scope): NetworkPing {
        val node = serverName?.let { UdpManager.node(it.interpretString(scope)) }
        val ipStr = ip?.interpretString(scope)?.trim()
        val portInt = LocalServer.parseRoundedInt(port?.interpretString(scope))
            ?.takeIf { it in 1..65535 }
        val timeoutMs = LocalServer.parseRoundedInt(timeout?.interpretString(scope))
            ?.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS) ?: UdpEndpoint.DEFAULT_PING_TIMEOUT_MS
        return NetworkPing(variable, measure) {
            when {
                node != null -> node.pingPeer(timeoutMs)
                !ipStr.isNullOrEmpty() && portInt != null -> UdpEndpoint.pingHost(ipStr, portInt, timeoutMs)
                else -> null
            }
        }
    }

    companion object {
        const val MIN_TIMEOUT_MS = 200
        const val MAX_TIMEOUT_MS = 60000
    }
}
