package org.catrobat.catroid.content.actions

import org.catrobat.catroid.content.NetworkEventDelivery
import org.catrobat.catroid.content.PingResult
import org.catrobat.catroid.formulaeditor.UserVariable
import kotlin.concurrent.thread

internal class NetworkPing(private val target: UserVariable?, measure: Boolean, probe: () -> PingResult?) {
    private val sceneId = NetworkEventDelivery.current?.id
    @Volatile private var done = false
    @Volatile private var deferred: String? = null

    init {
        thread(name = "NetworkPing") {
            val result = try {
                probe()
            } catch (_: Exception) {
                null
            }
            val value = if (measure) result?.ms?.toString() ?: "-1" else (result?.ok == true).toString()
            val scene = NetworkEventDelivery.current
            if (done || scene?.id !== sceneId) return@thread
            if (scene == null) {
                complete(value)
            } else if (!scene.offer { complete(value) }) {
                // A full event queue must not leave a waiting script suspended.
                deferred = value
            }
        }
    }

    @Synchronized
    private fun complete(value: String) {
        if (!done && sceneId === NetworkEventDelivery.current?.id) {
            target?.value = value
            done = true
        }
    }

    fun finished(): Boolean {
        if (done || sceneId !== NetworkEventDelivery.current?.id) return true
        deferred?.let { complete(it) }
        return done
    }

    @Synchronized
    fun cancel() {
        done = true
    }
}
