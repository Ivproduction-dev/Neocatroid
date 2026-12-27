package org.catrobat.catroid.content.actions

import android.util.Log
import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity
import java.io.File


class Create3dObjectAction : Action() {
    var scope: Scope? = null
    var objectId: Formula? = null
    var modelPath: Formula? = null

    private var started = false
    private var finished = false

    override fun act(delta: Float): Boolean {
        if (!started) {
            started = true
            try {
                create()
            } finally {
                finished = true
            }
        }
        return finished
    }

    override fun restart() {
        super.restart()
        started = false
        finished = false
    }

    override fun reset() {
        super.reset()
        scope = null
        objectId = null
        modelPath = null
        started = false
        finished = false
    }

    private fun create() {
        val threeDManager = StageActivity.activeStageActivity.get()?.stageListener?.threeDManager ?: return

        val id = objectId?.interpretString(scope) ?: return
        val modelFileName = modelPath?.interpretString(scope) ?: return

        if (id.isEmpty() || modelFileName.isEmpty()) {
            return
        }

        val project = scope?.project ?: return
        val projectModelFile = project.getFile(modelFileName)
        val modelFile = if (projectModelFile != null && projectModelFile.exists()) {
            projectModelFile
        } else {
            File(modelFileName).takeIf { it.isAbsolute && it.exists() }
        }

        if (modelFile == null || !modelFile.exists()) {
            return
        }

        Log.d("3D", modelFile.absolutePath)
        threeDManager.createObject(id, modelFile.absolutePath)
    }
}
