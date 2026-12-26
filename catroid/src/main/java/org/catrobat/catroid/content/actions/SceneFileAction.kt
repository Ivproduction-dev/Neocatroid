package org.catrobat.catroid.content.actions

import android.util.Log
import com.badlogic.gdx.scenes.scene2d.Action
import com.badlogic.gdx.scenes.scene2d.Actor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.InterpretationException
import java.util.concurrent.atomic.AtomicReference

internal typealias FileOperation = suspend SceneFileTask.() -> Unit

internal class SceneFileTask(val scene: Job) {
    lateinit var job: Job
    var onComplete: (() -> Unit)? = null
    private var cleanup: (() -> Unit)? = null
    private var sceneEnd: DisposableHandle? = null

    fun onDiscard(action: () -> Unit) {
        cleanup = action
        sceneEnd = scene.invokeOnCompletion { action() }
    }

    fun finish(deliver: Boolean) {
        sceneEnd?.dispose()
        if (deliver && scene.isActive && !job.isCancelled) onComplete?.invoke() else cleanup?.invoke()
        onComplete = null
        cleanup = null
    }
}

abstract class SceneFileAction(private val reportProgress: Boolean = false) : Action() {
    var scope: Scope? = null
    private var pending: SceneFileTask? = null
    private var finished = false

    // Evaluate formulas on the script thread. Only captured arguments go to the worker.
    internal abstract fun prepare(task: SceneFileTask): FileOperation?

    final override fun act(delta: Float): Boolean {
        if (finished) return true
        val task = pending
        val waiting = if (task == null) startTask() else !task.job.isCompleted
        if (waiting) {
            InstantAction.fileWaitCount++
            return false
        }
        finished = true
        pending = null
        task?.finish(deliver = true)
        return true
    }

    private fun startTask(): Boolean {
        val task = SceneFileTask(scene.get())
        val tag = javaClass.simpleName
        val operation = try {
            prepare(task) ?: return false
        } catch (error: InterpretationException) {
            Log.e(tag, "Invalid file operation argument", error)
            return false
        }
        task.job = CoroutineScope(workers + task.scene).launch(start = CoroutineStart.LAZY) {
            try {
                operation(task)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isActive) Log.e(tag, "File operation failed", error)
            }
        }
        pending = task
        if (reportProgress) DownloadState.track(task.job)
        task.job.start()
        return true
    }

    override fun setActor(actor: Actor?) {
        if (actor == null) discard()
        super.setActor(actor)
    }

    private fun discard() {
        pending?.job?.cancel()
        pending?.finish(deliver = false)
        pending = null
    }

    final override fun restart() {
        discard()
        finished = false
        super.restart()
    }

    override fun reset() {
        super.reset()
        scope = null
    }

    companion object {
        private val workers = Dispatchers.IO.limitedParallelism(4)
        private val scene = AtomicReference(SupervisorJob())

        @JvmStatic
        fun cancelScene() {
            scene.getAndSet(SupervisorJob()).cancel()
        }
    }
}
