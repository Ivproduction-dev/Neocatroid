package org.catrobat.catroid.content.actions

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.stage.StageActivity

class LoadSceneAction : TemporalAction() {
    var scope: Scope? = null
    var fileName: Formula? = null

    override fun update(percent: Float) {
        loadRaptorScene(scope, fileName, additive = false)
    }
}

internal fun loadRaptorScene(scope: Scope?, fileName: Formula?, additive: Boolean) {
    val project = scope?.project ?: return
    val path = fileName?.interpretString(scope) ?: return
    if (path.isEmpty()) return
    val file = project.getFile(path) ?: return
    if (!file.isFile) return
    val handle = Gdx.files?.absolute(file.absolutePath) ?: return
    val manager = StageActivity.getActiveStageListener()?.sceneManager ?: return
    if (manager.engine.isDisposed) return
    if (additive) manager.loadAndAddScene(handle) else manager.loadAndReplaceScene(handle)
}
