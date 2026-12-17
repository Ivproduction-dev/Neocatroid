package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.content.LocalServer
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula

class SetTcpServerTimeoutAction() : TemporalAction() {
    var scope: Scope? = null
    var timeout: Formula? = null
    var serverName: Formula? = null

    override fun update(percent: Float) {
        val name = serverName?.interpretString(scope).orEmpty()
        val text = timeout?.interpretString(scope)
        val value = LocalServer.parseRoundedInt(text)
        if (value == null || value !in 0..86400) {
            LocalServer.node(name).recordError(
                "tcp timeout failed: invalid timeout " + text.orEmpty().trim())
            return
        }
        LocalServer.node(name).serverTimeoutSeconds = value
    }
}