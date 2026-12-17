package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.content.LocalServer
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula

class SetTcpServerClientLimitAction() : TemporalAction() {
    var scope: Scope? = null
    var limit: Formula? = null
    var serverName: Formula? = null

    override fun update(percent: Float) {
        val name = serverName?.interpretString(scope).orEmpty()
        val text = limit?.interpretString(scope)
        val value = LocalServer.parseRoundedInt(text)
        if (value == null || value !in 1..1000) {
            LocalServer.node(name).recordError(
                "tcp client limit failed: invalid limit " + text.orEmpty().trim())
            return
        }
        LocalServer.node(name).clientLimit = value
    }
}