package org.catrobat.catroid.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.LocalServer
import org.catrobat.catroid.content.NetworkEventDelivery
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.UdpManager
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class ListenUdpAction() : Action() {
    companion object {
        private const val POLL_INTERVAL_MS = 30L
        private var sharedScheduler: ScheduledExecutorService? = null
        private val tasks = mutableListOf<ScheduledFuture<*>>()

        @Synchronized
        private fun scheduler(): ScheduledExecutorService {
            var scheduler = sharedScheduler
            if (scheduler == null || scheduler.isShutdown) {
                scheduler = Executors.newSingleThreadScheduledExecutor()
                sharedScheduler = scheduler
            }
            return scheduler
        }

        @Synchronized
        private fun pruneTasks() {
            tasks.removeAll { it.isCancelled || it.isDone }
        }

        @Synchronized
        private fun register(action: ListenUdpAction) {
            pruneTasks()
            action.future = scheduler().scheduleAtFixedRate(
                { action.poll() }, 0, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)
            action.future?.let { tasks.add(it) }
        }

        @Synchronized
        private fun registerOneShot(action: ListenUdpAction) {
            pruneTasks()
            action.future = scheduler().scheduleAtFixedRate({
                if (action.pollOnce()) {
                    action.future?.cancel(false)
                }
            }, 0, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)
            action.future?.let { tasks.add(it) }
        }

        @Synchronized
        fun stopAll() {
            for (task in tasks) {
                task.cancel(false)
            }
            tasks.clear()
            sharedScheduler?.shutdownNow()
            sharedScheduler = null
        }
    }

    var scope: Scope? = null
    var variables: List<UserVariable>? = null
    var listenMode: Int = 0
    var serverName: Formula? = null

    @Volatile private var future: ScheduledFuture<*>? = null
    private var listenName = ""
    private var generation = 0L
    private var cursor = 0L

    @Synchronized
    override fun act(delta: Float): Boolean {
        val vars = variables?.filterNotNull() ?: return true
        if (vars.isEmpty()) {
            return true
        }
        future?.cancel(false)
        future = null
        listenName = LocalServer.normServerKey(serverName?.interpretString(scope))
        val current = UdpManager.node(listenName).currentCursor()
        generation = current.generation
        cursor = current.cursor
        if (listenMode == 1) {
            registerOneShot(this)
        } else {
            register(this)
        }
        return true
    }

    fun poll() {
        pollOnce()
    }

    @Synchronized
    private fun pollOnce(): Boolean {
        val vars = variables?.filterNotNull() ?: return false
        if (vars.isEmpty()) {
            return false
        }
        val batch = UdpManager.node(listenName).nextMessageAfter(generation, cursor)
        generation = batch.generation
        cursor = batch.nextCursor
        val text = batch.text ?: return false
        NetworkEventDelivery.writeValues(vars, text)
        return true
    }
}
