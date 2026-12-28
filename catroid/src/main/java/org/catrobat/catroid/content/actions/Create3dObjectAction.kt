package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity

class Create3dObjectAction : Action() {
    var scope: Scope? = null
    var objectId: Formula? = null
    var modelPath: Formula? = null

    private var started = false
    private var finished = false
    private var generation = 0L

    override fun act(delta: Float): Boolean {
        if (started) return finished
        val listener = StageActivity.getActiveStageListener() ?: return true
        val engine = listener.threeDManager ?: return listener.isThreeDInitializationFailed
        val id = objectId?.interpretString(scope).orEmpty()
        val name = modelPath?.interpretString(scope).orEmpty()
        if (id.isEmpty() || name.isEmpty()) return true

        val file = scope?.project?.getFile(name)
        val path = if (file != null && file.isFile) file.absolutePath else name
        started = true
        val request = generation
        engine.createObjectAsync(id, path) {
            if (generation == request) finished = true
        }
        return finished
    }

    override fun restart() {
        super.restart()
        generation++
        started = false
        finished = false
    }

    override fun reset() {
        super.reset()
        scope = null
        objectId = null
        modelPath = null
    }
}
