package org.catrobat.catroid.content

import android.util.Log
import com.badlogic.gdx.Application
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.stage.StageListener
import java.lang.ref.WeakReference

internal class NetworkScene(
    val stage: StageListener,
    val project: Project,
    val scene: Scene,
    private val app: Application
) {
    // Messages keep only this token, never the stage or a saved scene.
    val id = Any()
    private val drain: Runnable = WeakReference(this).let { ref -> Runnable { ref.get()?.drainFrame() } }
    private val pending = ArrayDeque<(StageListener) -> Unit>()
    private var scheduled = false
    private var closed = false

    @Synchronized
    fun offer(deliver: (StageListener) -> Unit): Boolean {
        if (closed || pending.size >= MAX_PENDING) return false
        pending.addLast(deliver)
        if (!scheduled) {
            scheduled = true
            app.postRunnable(drain)
        }
        return true
    }

    @Synchronized
    fun close() {
        closed = true
        pending.clear()
    }

    private fun drainFrame() {
        if (NetworkEventDelivery.current !== this) return
        val manager = ProjectManager.getInstance()
        if (manager.currentProject !== project || manager.currentlyPlayingScene !== scene) {
            close()
            return
        }
        // Leave a busy socket's remaining work for the next frame.
        repeat(MAX_PER_FRAME) {
            val deliver = synchronized(this) {
                if (pending.isEmpty()) {
                    scheduled = false
                    return
                }
                pending.removeFirst()
            }
            try {
                deliver(stage)
            } catch (error: Exception) {
                Log.e("NetworkEventDelivery", "Cannot deliver network event", error)
            }
        }
        synchronized(this) {
            scheduled = pending.isNotEmpty()
            if (scheduled) app.postRunnable(drain)
        }
    }

    private companion object {
        const val MAX_PENDING = 512
        const val MAX_PER_FRAME = 64
    }
}
