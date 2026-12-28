package org.catrobat.catroid.content.actions

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity

class LoadSceneAction : RaptorSceneLoadAction(additive = false)

abstract class RaptorSceneLoadAction(private val additive: Boolean) : Action() {
    var scope: Scope? = null
    var fileName: Formula? = null
    private var source: FileHandle? = null
    private var submitted = false

    override fun act(delta: Float): Boolean {
        if (submitted) return true
        val listener = StageActivity.getActiveStageListener() ?: return true
        val file = source ?: resolveFile()?.also { source = it } ?: return true
        val manager = listener.sceneManager ?: return listener.isThreeDInitializationFailed
        if (manager.engine.isDisposed) return true
        submitted = true
        if (additive) manager.loadAndAddScene(file) else manager.loadAndReplaceScene(file)
        return true
    }

    private fun resolveFile(): FileHandle? {
        val project = scope?.project ?: return null
        val path = fileName?.interpretString(scope) ?: return null
        if (path.isEmpty()) return null
        val file = project.getFile(path) ?: return null
        return if (file.isFile) Gdx.files?.absolute(file.absolutePath) else null
    }

    override fun restart() {
        super.restart()
        source = null
        submitted = false
    }

    override fun reset() {
        super.reset()
        scope = null
        fileName = null
    }
}
