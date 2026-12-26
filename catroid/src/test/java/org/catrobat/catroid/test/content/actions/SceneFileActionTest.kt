package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.catrobat.catroid.content.actions.FileOperation
import org.catrobat.catroid.content.actions.InstantAction
import org.catrobat.catroid.content.actions.SceneFileAction
import org.catrobat.catroid.content.actions.SceneFileTask
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SceneFileActionTest {
    private class ControlledAction : SceneFileAction() {
        val tasks = mutableListOf<SceneFileTask>()
        val entered = CompletableDeferred<Thread>()
        val release = CompletableDeferred<Unit>()
        val deliveries = mutableListOf<Thread>()

        override fun prepare(task: SceneFileTask): FileOperation {
            tasks.add(task)
            return {
                entered.complete(Thread.currentThread())
                release.await()
                onComplete = { deliveries.add(Thread.currentThread()) }
            }
        }
    }

    @After
    fun resetScene() = SceneFileAction.cancelScene()

    @Test(timeout = 5000)
    fun nestedInstantScriptsYieldAndDeliverOnceOnTheScriptThread() = runBlocking {
        val scriptThread = Thread.currentThread()
        val action = ControlledAction()
        val sequence = SequenceAction(action)
        val inner = InstantAction().also { it.action = sequence }
        val outer = InstantAction().also { it.action = inner }
        assertFalse(outer.act(0f))
        assertNotSame(scriptThread, action.entered.await())
        assertFalse(outer.act(0f))
        assertEquals(1, action.tasks.size)
        action.release.complete(Unit)
        action.tasks.single().job.join()
        assertTrue(action.deliveries.isEmpty())
        assertTrue(outer.act(0f))
        assertTrue(action.act(0f))
        assertSame(scriptThread, action.deliveries.single())
    }

    @Test(timeout = 5000)
    fun restartAndResetCancelTheOldRunAndNeverDeliverItsResult() = runBlocking {
        val action = ControlledAction()
        assertFalse(action.act(0f))
        action.entered.await()
        action.restart()
        val old = action.tasks.single().job
        old.join()
        assertTrue(old.isCancelled)
        assertFalse(action.act(0f))
        val next = action.tasks.last().job
        action.reset()
        next.join()
        assertTrue(next.isCancelled)
        action.release.complete(Unit)
        assertFalse(action.act(0f))
        action.tasks.last().job.join()
        assertTrue(action.act(0f))
        assertEquals(1, action.deliveries.size)
    }

    @Test(timeout = 5000)
    fun leavingSceneCancelsRunningWorkAndTheNextSceneCanStart() = runBlocking {
        val action = ControlledAction()
        assertFalse(action.act(0f))
        action.entered.await()
        SceneFileAction.cancelScene()
        val pending = action.tasks.single().job
        pending.join()
        assertTrue(pending.isCancelled)
        assertTrue(action.act(0f))
        assertTrue(action.deliveries.isEmpty())
        val next = ControlledAction()
        next.release.complete(Unit)
        assertFalse(next.act(0f))
        next.tasks.single().job.join()
        assertTrue(next.act(0f))
        assertEquals(1, next.deliveries.size)
    }

    @Test(timeout = 5000)
    fun leavingSceneDropsEvenACompletedResultBeforeTheNextTick() = runBlocking {
        val action = ControlledAction()
        assertFalse(action.act(0f))
        action.release.complete(Unit)
        action.tasks.single().job.join()
        SceneFileAction.cancelScene()
        assertTrue(action.act(0f))
        assertTrue(action.deliveries.isEmpty())
    }

    @Test(timeout = 5000)
    fun ioFailureReleasesTheScript() = runBlocking {
        val action = ControlledAction()
        assertFalse(action.act(0f))
        action.release.completeExceptionally(IOException("no data"))
        action.tasks.single().job.join()
        assertTrue(action.act(0f))
        assertTrue(action.deliveries.isEmpty())
    }
}
