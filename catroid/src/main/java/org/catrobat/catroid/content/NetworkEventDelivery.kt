package org.catrobat.catroid.content

import com.badlogic.gdx.scenes.scene2d.Action
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.formulaeditor.UserVariable
import java.util.IdentityHashMap

data class NetworkCursor(val generation: Long, val cursor: Long)

data class NetworkMessageBatch(
    val generation: Long,
    val nextCursor: Long,
    val text: String?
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

    private class ListenerCache(
        val sprites: List<Sprite>,
        val version: Int,
        val spriteCount: Int,
        val scriptCount: Int,
        val fingerprint: Int,
        val listeners: List<Pair<Sprite, Script>>
    )

    fun <T : Script> listeners(
        key: String,
        sprites: List<Sprite>,
        version: Int,
        type: Class<T>
    ): List<Pair<Sprite, T>> {
        var scriptCount = 0
        var fingerprint = 0
        for (sprite in sprites) {
            scriptCount += sprite.scriptList.size
            fingerprint = fingerprint * 31 + System.identityHashCode(sprite)
            fingerprint = fingerprint * 31 +
                System.identityHashCode(sprite.scriptList.firstOrNull())
        }
        synchronized(lock) {
            val cached = listenerCaches[key]
            if (cached != null && cached.sprites === sprites && cached.version == version &&
                cached.spriteCount == sprites.size && cached.scriptCount == scriptCount &&
                cached.fingerprint == fingerprint) {
                @Suppress("UNCHECKED_CAST")
                return cached.listeners as List<Pair<Sprite, T>>
            }
        }
        val found = mutableListOf<Pair<Sprite, Script>>()
        for (sprite in sprites) {
            for (script in sprite.scriptList) {
                if (type.isInstance(script)) {
                    found.add(sprite to script)
                }
            }
        }
        synchronized(lock) {
            listenerCaches[key] = ListenerCache(sprites, version, sprites.size, scriptCount, fingerprint, found)
        }
        @Suppress("UNCHECKED_CAST")
        return found as List<Pair<Sprite, T>>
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
            if (state.active === sequence) {
                state.active = null
                state.activeSprite = null
            }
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
        val dead = mutableListOf<UserVariable>()
        for ((key, state) in queues) {
            if (state.active != null && state.pending.isEmpty() && !isActiveLocked(state)) {
                dead.add(key)
            }
        }
        for (key in dead) {
            queues.remove(key)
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
