package org.catrobat.catroid.io.asynctask

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.function.BooleanSupplier

internal object ProjectSaveQueue {
    @Volatile private var writer: Thread? = null
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ProjectSaver").apply {
            isDaemon = true
            writer = this
        }
    }
    private val dispatcher = executor.asCoroutineDispatcher()

    fun enqueue(
        scope: CoroutineScope,
        operation: BooleanSupplier,
        onComplete: (Boolean) -> Unit,
        callbackDispatcher: CoroutineDispatcher = Dispatchers.Main
    ) = scope.launch(dispatcher) {
        val saved = perform(operation)
        withContext(callbackDispatcher) { onComplete(saved) }
    }

    @JvmStatic
    fun save(operation: BooleanSupplier): Boolean {
        // ProjectSaver calls the synchronous serializer from inside its own queue entry.
        if (Thread.currentThread() === writer) return perform(operation)
        return CompletableFuture.supplyAsync({ perform(operation) }, executor).join()
    }

    private fun perform(operation: BooleanSupplier): Boolean = try {
        operation.asBoolean
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.e("ProjectSaver", "Could not save project", error)
        false
    }
}
