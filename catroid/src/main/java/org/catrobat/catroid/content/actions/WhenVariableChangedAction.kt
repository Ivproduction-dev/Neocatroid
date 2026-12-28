package org.catrobat.catroid.content.actions

import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.VariableChangedEvents
import org.catrobat.catroid.formulaeditor.UserVariable

class WhenVariableChangedAction : LoopAction() {

    private var observedVariable: UserVariable? = null
    private var lastValue: Any? = null
    var scope: Scope? = null
        set(value) {
            field = value
            updateObservation()
        }
    var monitoredVariable: UserVariable? = null
        set(value) {
            field = value
            updateObservation()
        }
    var innerAction: ScriptSequenceAction? = null

    override fun loopDelegate(delta: Float): Boolean {
        val variable = observedVariable ?: return true
        val currentValue = variable.value

        if (currentValue != lastValue) {
            lastValue = currentValue
            val action = innerAction ?: return false
            scope?.sprite?.let { sprite ->
                sprite.look.removeAction(action)
                action.restart()
                sprite.look.addAction(action)
            }
        }
        return false
    }

    override fun restart() {
        super.restart()
        updateObservation()
        innerAction?.restart()
    }

    private fun updateObservation() {
        observedVariable = VariableChangedEvents.resolveVariable(monitoredVariable, scope)
        lastValue = observedVariable?.value
    }
}
