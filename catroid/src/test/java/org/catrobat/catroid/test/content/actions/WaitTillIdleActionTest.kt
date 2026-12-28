package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.actions.DelayAction
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import com.badlogic.gdx.utils.Array
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.actions.RepeatAction
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.content.actions.WaitTillIdleAction
import org.catrobat.catroid.stage.StageActivity
import org.catrobat.catroid.stage.StageListener
import org.catrobat.catroid.test.MockUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.powermock.api.mockito.PowerMockito
import org.powermock.core.classloader.annotations.PrepareForTest
import org.powermock.modules.junit4.PowerMockRunner

@RunWith(PowerMockRunner::class)
@PrepareForTest(StageActivity::class)
class WaitTillIdleActionTest {
    private lateinit var actors: Array<Actor>
    private lateinit var listener: StageListener
    private lateinit var wait: WaitTillIdleAction

    @Before
    fun setUp() {
        PowerMockito.mockStatic(StageActivity::class.java)
        listener = Mockito.mock(StageListener::class.java)
        val stage = Mockito.mock(Stage::class.java)
        actors = Array()
        Mockito.`when`(listener.stage).thenReturn(stage)
        Mockito.`when`(stage.actors).thenReturn(actors)
        PowerMockito.`when`(StageActivity.getActiveStageListener()).thenReturn(listener)
        MockUtil.mockContextForProject()
        wait = WaitTillIdleAction()
    }

    @Test
    fun busyScriptDoesNotTimeOutAfterFiveSeconds() {
        val actor = Actor()
        actor.addAction(DelayAction(60f))
        actors.add(actor)

        val finished = wait.act(6f)

        assertFalse(finished)
    }

    @Test
    fun completesWhenTheLongRunningScriptBecomesIdle() {
        val actor = Actor()
        actor.addAction(DelayAction(60f))
        actors.add(actor)
        assertFalse(wait.act(6f))
        actor.clearActions()

        val finished = wait.act(0f)

        assertTrue(finished)
    }

    @Test
    fun emptyStageIsAlreadyIdle() {
        assertTrue(wait.act(0f))
    }

    @Test
    fun absentStageDoesNotWaitForever() {
        PowerMockito.`when`(StageActivity.getActiveStageListener()).thenReturn(null)

        assertTrue(wait.act(0f))
    }

    @Test
    fun owningThreadDoesNotBlockItself() {
        val actor = Actor()
        actor.addAction(ScriptSequenceAction(wait, StartScript()))
        actors.add(actor)

        assertTrue(wait.act(0f))
    }

    @Test
    fun owningThreadIsRecognizedInsideNestedLoop() {
        val loop = RepeatAction().apply { action = SequenceAction(wait) }
        val actor = Actor()
        actor.addAction(ScriptSequenceAction(loop, StartScript()))
        actors.add(actor)

        assertTrue(wait.act(0f))
    }

    @Test
    fun anotherThreadOnTheSameActorStillBlocks() {
        val actor = Actor()
        actor.addAction(ScriptSequenceAction(wait, StartScript()))
        actor.addAction(DelayAction(60f))
        actors.add(actor)

        assertFalse(wait.act(6f))
    }

    @Test
    fun queuedStartOnAnotherLookBlocksBeforeItsFirstTick() {
        val owner = Sprite("waiting").look
        owner.addAction(ScriptSequenceAction(wait, StartScript()))
        val pending = Sprite("pending").look
        pending.startThread(ScriptSequenceAction(DelayAction(60f), StartScript()))
        actors.add(owner)
        actors.add(pending)
        assertEquals(0, pending.actions.size)

        val finished = wait.act(0f)

        assertFalse(finished)
    }

    @Test
    fun queuedStartOnTheOwningLookAlsoBlocks() {
        val owner = Sprite("waiting").look
        owner.addAction(ScriptSequenceAction(wait, StartScript()))
        owner.startThread(ScriptSequenceAction(DelayAction(60f), StartScript()))
        actors.add(owner)

        val finished = wait.act(0f)

        assertFalse(finished)
    }

    @Test
    fun queuedStartStopsBlockingAfterItsThreadFinishes() {
        val owner = Actor()
        owner.addAction(ScriptSequenceAction(wait, StartScript()))
        val pending = Sprite("pending").look
        pending.startThread(ScriptSequenceAction(DelayAction(60f), StartScript()))
        actors.add(owner)
        actors.add(pending)
        pending.act(0f)
        assertEquals(1, pending.actions.size)
        assertFalse(wait.act(6f))

        pending.act(60f)

        assertTrue(wait.act(0f))
    }

    @Test
    fun owningLookWithoutQueuedStartsDoesNotBlockItself() {
        val owner = Sprite("waiting").look
        owner.addAction(ScriptSequenceAction(wait, StartScript()))
        actors.add(owner)

        assertTrue(wait.act(0f))
    }
}
