package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity

class CreateWebFileAction : Action() {
    var scope: Scope? = null
    var file: Formula? = null
    var name: Formula? = null
    var posX: Formula? = null
    var posY: Formula? = null
    var width: Formula? = null
    var height: Formula? = null
    var zindex: Formula? = null

    private var started = false
    @Volatile private var finished = false

    override fun act(delta: Float): Boolean {
        if (!started) {
            started = true
            runAsyncCreate()
        }
        return finished
    }

    private fun Formula?.interpretIntOrString(scope: Scope?): Int {
        return this?.interpretObject(scope)?.toString()?.toDoubleOrNull()?.toInt() ?: 0
    }

    private fun runAsyncCreate() {
        val activity = StageActivity.activeStageActivity?.get()
        if (activity == null) {
            finished = true
            return
        }

        val filev = file?.interpretString(scope) ?: ""
        val namev = name?.interpretString(scope) ?: ""
        val posXv = posX.interpretIntOrString(scope)
        val posYv = posY.interpretIntOrString(scope)
        val widthv = width.interpretIntOrString(scope)
        val heightv = height.interpretIntOrString(scope)
        val zIndexv = zindex?.interpretFloat(scope) ?: 1f

        if (namev.isEmpty()) {
            finished = true
            return
        }

        activity.runOnUiThread {
            try {
                activity.createWebViewWithHtml(namev, filev, posXv, posYv, widthv, heightv, zIndexv)
            } finally {
                finished = true
            }
        }
    }

    override fun restart() {
        super.restart()
        started = false
        finished = false
    }

    override fun reset() {
        super.reset()
        started = false
        finished = false
    }
}
