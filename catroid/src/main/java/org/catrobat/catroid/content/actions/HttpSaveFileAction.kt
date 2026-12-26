package org.catrobat.catroid.content.actions

import org.catrobat.catroid.common.NewCatroidHttpManager
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.io.HttpFileTransfer

class HttpSaveFileAction : SceneFileAction() {
    var requestId: Formula? = null
    var destinationFileName: Formula? = null

    internal override fun prepare(task: SceneFileTask): FileOperation? {
        val project = scope?.project ?: return null
        val idStr = requestId?.interpretString(scope) ?: ""
        val destStr = destinationFileName?.interpretString(scope) ?: ""

        if (idStr.isEmpty() || destStr.isEmpty()) return null
        val bytes = NewCatroidHttpManager.responseBytes(idStr) ?: return null
        return {
            HttpFileTransfer.write(project.getFile(destStr), bytes.inputStream(), job, bytes.size.toLong())
        }
    }

    override fun reset() {
        super.reset()
        requestId = null
        destinationFileName = null
    }
}
