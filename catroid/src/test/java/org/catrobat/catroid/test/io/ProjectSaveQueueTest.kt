package org.catrobat.catroid.test.io

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.catrobat.catroid.io.asynctask.ProjectSaveQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ProjectSaveQueueTest {
    @Test(timeout = 5000)
    fun asyncAndSynchronousSavesShareOneFifoIncludingNestedSerializerCalls() = runBlocking {
        val order = mutableListOf<String>()
        val callbacks = mutableListOf<Boolean>()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = ProjectSaveQueue.enqueue(this, {
            order.add("settings")
            entered.countDown()
            check(release.await(2, TimeUnit.SECONDS))
            ProjectSaveQueue.save { order.add("xml") }
        }, { callbacks.add(it) }, Dispatchers.Unconfined)
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        val unchanged = ProjectSaveQueue.enqueue(this, {
            order.add("unchanged")
            false
        }, { callbacks.add(it) }, Dispatchers.Unconfined)
        val cancelled = ProjectSaveQueue.enqueue(this, {
            order.add("cancelled")
        }, { callbacks.add(it) }, Dispatchers.Unconfined)
        cancelled.cancel()
        release.countDown()
        assertTrue(ProjectSaveQueue.save { order.add("synchronous") })
        joinAll(first, unchanged, cancelled)
        assertEquals(listOf("settings", "xml", "unchanged", "synchronous"), order)
        assertEquals(listOf(true, false), callbacks)
    }

    @Test(timeout = 5000)
    fun failedWriteDoesNotStopNextSave() {
        assertFalse(ProjectSaveQueue.save { throw IOException("write failed") })
        assertTrue(ProjectSaveQueue.save { true })
    }
}
