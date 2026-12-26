package org.catrobat.catroid.content.actions

import org.catrobat.catroid.content.NetworkCursor
import org.catrobat.catroid.content.NetworkEventDelivery
import org.catrobat.catroid.content.NetworkMessageBatch
import org.catrobat.catroid.content.NetworkScene
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.UserVariable
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

internal class NetworkListeners(private val maxTasks: Int = Int.MAX_VALUE) {
    private var scheduler: ScheduledExecutorService? = null
    private val tasks = mutableListOf<ScheduledFuture<*>>()

    @Synchronized
    fun listen(
        scope: Scope?,
        variables: List<UserVariable>,
        once: Boolean,
        cursor: NetworkCursor,
        next: (Long, Long) -> NetworkMessageBatch
    ): NetworkListener? {
        val owner = NetworkEventDelivery.current
        if (owner != null && scope?.project != null && scope.project !== owner.project) return null
        val sprite = scope?.sprite
        val global = sprite != null && (sprite.isGlobal ||
            owner?.project?.globalScene?.spriteList?.contains(sprite) == true)
        val listener = NetworkListener(owner, global, variables, once, cursor, next)
        val executor = scheduler ?: Executors.newSingleThreadScheduledExecutor().also { scheduler = it }
        tasks.removeAll { it.isDone || it.isCancelled }
        while (tasks.size >= maxTasks) tasks.removeAt(0).cancel(false)
        tasks.add(listener.start(executor))
        return listener
    }

    @Synchronized
    fun stopAll() {
        for (task in tasks) task.cancel(false)
        tasks.clear()
        scheduler?.shutdownNow()
        scheduler = null
    }
}

internal class NetworkListener(
    owner: NetworkScene?,
    global: Boolean,
    private val variables: List<UserVariable>,
    private val once: Boolean,
    start: NetworkCursor,
    private val next: (Long, Long) -> NetworkMessageBatch
) : Runnable {
    private val project = owner?.project
    private val scene = if (global) null else owner?.scene
    private var generation = start.generation
    private var cursor = start.cursor
    private var queuedOnce: Any? = null
    private lateinit var future: ScheduledFuture<*>

    @Synchronized
    fun start(executor: ScheduledExecutorService): ScheduledFuture<*> {
        future = executor.scheduleAtFixedRate(this, 0, POLL_INTERVAL_MS, TimeUnit.MILLISECONDS)
        return future
    }

    fun cancel() {
        future.cancel(false)
    }

    @Synchronized
    override fun run() {
        if (future.isCancelled) return
        val target = NetworkEventDelivery.current
        if (project !== target?.project) {
            cancel()
            return
        }
        if (target != null && queuedOnce === target.id) return
        val batch = next(generation, cursor)
        val text = batch.text
        if (text != null) {
            if (target == null) {
                // Standalone callers do not have a libGDX render loop.
                deliver(text)
            } else if (scene == null || (scene === target.scene && batch.sceneId === target.id)) {
                if (!target.offer { deliver(text) }) return
                if (once) queuedOnce = target.id
            }
        }
        generation = batch.generation
        cursor = batch.nextCursor
    }

    private fun deliver(text: String) {
        if (future.isCancelled) return
        NetworkEventDelivery.writeValues(variables, text)
        if (once) cancel()
    }

    private companion object {
        const val POLL_INTERVAL_MS = 30L
    }
}
