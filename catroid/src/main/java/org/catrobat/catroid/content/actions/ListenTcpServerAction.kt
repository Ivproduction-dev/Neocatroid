package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.LocalServer
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable

class ListenTcpServerAction() : Action() {
    companion object {
        private val listeners = NetworkListeners()

        fun stopAll() = listeners.stopAll()
    }

    var scope: Scope? = null
    var variables: List<UserVariable>? = null
    var listenMode: Int = 0
    var serverName: Formula? = null

    private var listener: NetworkListener? = null

    @Synchronized
    override fun act(delta: Float): Boolean {
        val vars = variables?.filterNotNull() ?: return true
        if (vars.isEmpty()) {
            return true
        }
        listener?.cancel()
        val node = LocalServer.node(serverName?.interpretString(scope))
        listener = listeners.listen(scope, vars, listenMode == 1, node.currentCursor(), node::nextMessageAfter)
        return true
    }

    @Synchronized
    fun poll() {
        listener?.run()
    }
}
