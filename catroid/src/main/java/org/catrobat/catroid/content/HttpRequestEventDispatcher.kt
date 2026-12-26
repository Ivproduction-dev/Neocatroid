package org.catrobat.catroid.content

import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.stage.StageActivity

object HttpRequestEventDispatcher {
    fun dispatch(requestId: String, failed: Boolean) {
        val listener = StageActivity.getActiveStageListener() ?: return
        val project = ProjectManager.getInstance().currentProject ?: return
        val scripts = if (failed) {
            NetworkEventDelivery.listeners("http-failure", listener.spritesFromStage, listener.spritesVersion,
                WhenHttpRequestFailedScript::class.java)
        } else {
            NetworkEventDelivery.listeners("http-response", listener.spritesFromStage, listener.spritesVersion,
                WhenHttpResponseReceivedScript::class.java)
        }
        for ((sprite, script) in scripts) {
            val matches = when (script) {
                is WhenHttpRequestFailedScript -> script.matches(project, sprite, requestId)
                is WhenHttpResponseReceivedScript -> script.matches(project, sprite, requestId)
                else -> false
            }
            if (matches) sprite.look.addAction(sprite.createSequenceAction(script))
        }
    }
}
