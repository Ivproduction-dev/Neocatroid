package org.catrobat.catroid.content

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.actions.ListenServerAction
import org.catrobat.catroid.content.actions.ListenTcpServerAction
import org.catrobat.catroid.content.actions.ListenUdpAction
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.stage.StageListener
import java.util.IdentityHashMap

data class NetworkCursor(val generation: Long, val cursor: Long)

internal class NetworkMessage(val seq: Long, val text: String, val sceneId: Any? = NetworkEventDelivery.current?.id)

data class NetworkMessageBatch @JvmOverloads constructor(
    val generation: Long,
    val nextCursor: Long,
    val text: String?,
    internal val sceneId: Any? = NetworkEventDelivery.current?.id
)

object NetworkEventDelivery {
    const val MAX_EVENTS_PER_SECOND = 120
    const val MAX_DISCONNECT_EVENTS_PER_SECOND = 30
    const val MAX_QUEUED_PER_SCRIPT = 64

    private val lock = Any()
    private val eventTimes = mutableMapOf<String, ArrayDeque<Long>>()
    private val droppedCounts = mutableMapOf<String, Long>()
    private val queues = IdentityHashMap<UserVariable, QueueState>()
    private val listenerCaches = mutableMapOf<String, ListenerCache>()
    @Volatile internal var current: NetworkScene? = null
        private set

    @JvmStatic
    @Synchronized
    fun enterScene(stage: StageListener, project: Project, scene: Scene) {
        val previous = current
        if (previous != null && (previous.project !== project || previous.stage !== stage)) {
            shutdown(previous.stage)
        }
        synchronized(lock) {
            clearLocked(current == null)
            current = NetworkScene(stage, project, scene, Gdx.app)
        }
    }

    @JvmStatic
    @Synchronized
    fun shutdown(stage: StageListener) {
        synchronized(lock) {
            val previous = current
            if (previous != null && previous.stage !== stage) return
            clearLocked(true)
            current = null
        }
        ListenUdpAction.stopAll()
        ListenTcpServerAction.stopAll()
        ListenServerAction.stopAll()
        FirebaseSubscription.stopAll()
        LocalServer.shutdown()
        UdpManager.shutdown()
    }

    private fun clearLocked(newProject: Boolean) {
        current?.close()
        listenerCaches.clear()
        for (state in queues.values) {
            state.pending.clear()
            state.active = null
            state.activeSprite = null
        }
        queues.clear()
        if (newProject) {
            eventTimes.clear()
            droppedCounts.clear()
        }
    }

    internal fun post(
        key: String,
        limit: Int = MAX_EVENTS_PER_SECOND,
        sceneId: Any? = current?.id,
        deliver: (StageListener) -> Unit
    ) {
        synchronized(lock) {
            val target = current ?: return
            if (target.id !== sceneId || !allowEvent(key, limit)) return
            if (!target.offer(deliver)) {
                droppedCounts[key] = (droppedCounts[key] ?: 0L) + 1L
            }
        }
    }

    private class ListenerCache(
        val sprites: List<Sprite>,
        val version: Int,
        val spriteCount: Int,
        val scriptRevision: Int,
        val type: Class<out Script>,
        val listeners: List<Pair<Sprite, Script>>
    )

    fun <T : Script> listeners(
        key: String,
        sprites: List<Sprite>,
        version: Int,
        type: Class<T>
    ): List<Pair<Sprite, T>> {
        val scriptRevision = Sprite.getScriptRevision()
        val spriteCount = sprites.size
        synchronized(lock) {
            val cached = listenerCaches[key]
            if (cached != null && cached.type === type && cached.sprites === sprites &&
                cached.version == version && cached.spriteCount == spriteCount &&
                cached.scriptRevision == scriptRevision) {
                @Suppress("UNCHECKED_CAST")
                return cached.listeners as List<Pair<Sprite, T>>
            }
        }
        val found = mutableListOf<Pair<Sprite, T>>()
        for (sprite in sprites) {
            for (script in sprite.scriptList) {
                if (type.isInstance(script)) {
                    val listener = type.cast(script) ?: continue
                    found.add(sprite to listener)
                }
            }
        }
        synchronized(lock) {
            listenerCaches[key] = ListenerCache(sprites, version, spriteCount, scriptRevision, type, found)
        }
        return found
    }

    fun allowEvent(key: String, limit: Int = MAX_EVENTS_PER_SECOND): Boolean {
        val now = System.nanoTime()
        synchronized(lock) {
            val times = eventTimes.getOrPut(key) { ArrayDeque() }
            while (times.isNotEmpty() && now - times.first() >= 1_000_000_000L) {
                times.removeFirst()
            }
            if (times.size >= limit) {
                droppedCounts[key] = (droppedCounts[key] ?: 0L) + 1L
                return false
            }
            times.addLast(now)
            return true
        }
    }

    fun droppedCount(key: String): Long {
        synchronized(lock) {
            var total = 0L
            for ((droppedKey, count) in droppedCounts) {
                if (droppedKey == key || droppedKey.startsWith("$key:")) {
                    total += count
                }
            }
            return total
        }
    }

    fun snapshotValues(message: String, variableCount: Int): List<String> {
        if (variableCount <= 0) {
            return emptyList()
        }
        val values = MutableList(variableCount) { "" }
        if (variableCount > 1 && message.contains(LocalServer.VALUE_SEPARATOR)) {
            val parts = message.split(LocalServer.VALUE_SEPARATOR)
            for (i in values.indices) {
                parts.getOrNull(i)?.let { values[i] = it }
            }
        } else {
            values[0] = message
        }
        return values
    }

    fun writeValues(variables: List<UserVariable>, message: String) {
        val values = snapshotValues(message, variables.size)
        for (i in variables.indices) {
            variables[i].value = values[i]
        }
    }

    fun enqueue(
        sprite: Sprite,
        sequence: ScriptSequenceAction,
        variables: List<UserVariable>,
        message: String,
        dropKey: String
    ) {
        if (variables.isEmpty()) {
            sprite.look.addAction(sequence)
            return
        }
        val values = snapshotValues(message, variables.size)
        sequence.actions.insert(0, SnapshotAction(variables, values))
        val key = variables.first()
        synchronized(lock) {
            pruneDeadLocked()
            val state = queues.getOrPut(key) { QueueState() }
            sequence.addAction(CompletionAction { finish(key, state, sequence) })
            if (state.active != null && !isActiveLocked(state)) {
                state.active = null
                state.activeSprite = null
            }
            state.pending.addLast(Pending(sprite, sequence))
            while (state.pending.size > MAX_QUEUED_PER_SCRIPT) {
                state.pending.removeFirst()
                droppedCounts[dropKey] = (droppedCounts[dropKey] ?: 0L) + 1L
            }
            pumpLocked(key, state)
        }
    }

    private fun finish(key: UserVariable, state: QueueState, sequence: ScriptSequenceAction) {
        synchronized(lock) {
            if (queues[key] !== state || state.active !== sequence) return
            state.active = null
            state.activeSprite = null
            pumpLocked(key, state)
        }
    }

    private fun pumpLocked(key: UserVariable, state: QueueState) {
        if (state.active != null) {
            return
        }
        val next = state.pending.removeFirstOrNull()
        if (next == null) {
            if (queues[key] === state) {
                queues.remove(key)
            }
            return
        }
        state.active = next.sequence
        state.activeSprite = next.sprite
        next.sprite.look.addAction(next.sequence)
    }

    private fun isActiveLocked(state: QueueState): Boolean {
        val active = state.active ?: return false
        val look = state.activeSprite?.look ?: return false
        return look.actions.contains(active, true)
    }

    private fun pruneDeadLocked() {
        val entries = queues.values.iterator()
        while (entries.hasNext()) {
            val state = entries.next()
            if (state.active != null && state.pending.isEmpty() && !isActiveLocked(state)) {
                entries.remove()
            }
        }
    }

    private class Pending(val sprite: Sprite, val sequence: ScriptSequenceAction)

    private class QueueState {
        var active: ScriptSequenceAction? = null
        var activeSprite: Sprite? = null
        val pending = ArrayDeque<Pending>()
    }

    private class SnapshotAction(
        private val variables: List<UserVariable>,
        private val values: List<String>
    ) : Action() {
        override fun act(delta: Float): Boolean {
            for (i in variables.indices) {
                variables[i].value = values[i]
            }
            return true
        }
    }

    private class CompletionAction(private val onDone: () -> Unit) : Action() {
        private var done = false

        override fun act(delta: Float): Boolean {
            if (!done) {
                done = true
                onDone()
            }
            return true
        }

        override fun restart() {
            done = false
            super.restart()
        }
    }
}
