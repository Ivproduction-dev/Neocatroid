package org.catrobat.catroid.content.actions

import org.catrobat.catroid.common.NewCatroidHttpManager
import org.catrobat.catroid.content.HttpRequestEventDispatcher
import org.catrobat.catroid.formulaeditor.Formula

class HttpSendAction : SceneFileAction() {
    var requestId: Formula? = null

    internal override fun prepare(task: SceneFileTask): FileOperation? {
        val id = requestId?.interpretString(scope)?.takeIf { it.isNotEmpty() } ?: return null
        val request = NewCatroidHttpManager.beginRequest(id)
        task.onDiscard { NewCatroidHttpManager.discardRequest(request) }
        return {
            val response = NewCatroidHttpManager.executeRequest(request)
            onComplete = {
                if (NewCatroidHttpManager.finishRequest(request, response)) {
                    HttpRequestEventDispatcher.dispatch(id, request.cancelled || response.code == -1)
                }
            }
        }
    }

    override fun reset() {
        super.reset()
        requestId = null
    }
}
