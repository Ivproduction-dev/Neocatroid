package org.catrobat.catroid.content.actions

import org.catrobat.catroid.common.NewCatroidHttpManager
import org.catrobat.catroid.formulaeditor.Formula

class HttpAttachFileAction : SceneFileAction() {
    var requestId: Formula? = null
    var fileName: Formula? = null
    var parameterName: Formula? = null
    var mimeType: Formula? = null

    internal override fun prepare(task: SceneFileTask): FileOperation? {
        val project = scope?.project ?: return null
        val idStr = requestId?.interpretString(scope) ?: ""
        val fileStr = fileName?.interpretString(scope) ?: ""
        val paramStr = parameterName?.interpretString(scope) ?: "file"
        val mimeStr = mimeType?.interpretString(scope) ?: "application/octet-stream"

        if (idStr.isEmpty() || fileStr.isEmpty()) return null
        val request = NewCatroidHttpManager.request(idStr) ?: return null
        return {
            val file = project.getFile(fileStr)
            if (file.isFile) onComplete = {
                if (NewCatroidHttpManager.request(idStr) === request) {
                    NewCatroidHttpManager.attachFile(idStr, file, paramStr, mimeStr)
                }
            }
        }
    }

    override fun reset() {
        super.reset()
        requestId = null
        fileName = null
        parameterName = null
        mimeType = null
    }
}
