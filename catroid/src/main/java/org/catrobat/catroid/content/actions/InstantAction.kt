package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import com.badlogic.gdx.scenes.scene2d.Actor

class InstantAction : Action() {
    var action: Action? = null

    override fun act(delta: Float): Boolean {
        val innerAction = action ?: return true

        while (true) {
            val before = fileWaitCount
            if (innerAction.act(delta)) {
                return true
            }
            if (fileWaitCount != before || UpdateScreenSignal.checkAndResetYield()) {
                return false
            }
        }
    }

    override fun setActor(actor: Actor?) {
        super.setActor(actor)
        action?.actor = actor
    }

    override fun restart() {
        action?.restart()
        super.restart()
    }

    companion object {
        // Every enclosing instant block must yield, including nested ones.
        internal var fileWaitCount = 0L
    }
}
