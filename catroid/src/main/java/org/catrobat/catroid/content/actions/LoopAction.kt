package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.RepeatAction
import org.catrobat.catroid.utils.LoopUtil

abstract class LoopAction : RepeatAction(), LoopControl {
    var isLoopDelay = true
    protected open var currentTime = 0f
    @Volatile override var breakLoop = false
    @Volatile override var continueLoop = false
    private var bodyFinished = false

    final override fun delegate(delta: Float): Boolean {
        if (breakLoop) {
            breakLoop = false
            continueLoop = false
            bodyFinished = false
            return true
        }
        val finished = loopDelegate(delta)
        if (breakLoop) {
            breakLoop = false
            continueLoop = false
            bodyFinished = false
            return true
        }
        return finished
    }

    protected fun isIterationFinished(delta: Float): Boolean {
        if (!bodyFinished) {
            val body = action ?: return false
            val finished = continueLoop || body.act(delta)
            if (breakLoop || (!finished && !continueLoop)) {
                return false
            }
            continueLoop = false
            bodyFinished = true
        }
        if (isLoopDelayNeeded()) {
            return false
        }
        bodyFinished = false
        return true
    }

    protected abstract fun loopDelegate(delta: Float): Boolean

    protected fun isLoopDelayNeeded(): Boolean = currentTime < LOOP_DELAY &&
        isLoopDelay && !LoopUtil.isAnyStitchRunning()

    override fun restart() {
        breakLoop = false
        continueLoop = false
        bodyFinished = false
        super.restart()
    }

    override fun reset() {
        bodyFinished = false
        super.reset()
    }

    companion object {
        private const val LOOP_DELAY = 0.02f
    }
}
