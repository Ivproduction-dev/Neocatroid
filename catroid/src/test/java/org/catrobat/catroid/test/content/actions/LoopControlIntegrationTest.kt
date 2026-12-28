package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.actions.BreakAction
import org.catrobat.catroid.content.actions.ContinueAction
import org.catrobat.catroid.content.actions.ForVariableFromToAction
import org.catrobat.catroid.content.actions.RepeatAction
import org.catrobat.catroid.content.actions.RepeatParameterizedAction
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.content.bricks.ChangeVariableBrick
import org.catrobat.catroid.content.bricks.ContinueBrick
import org.catrobat.catroid.content.bricks.ForVariableFromToBrick
import org.catrobat.catroid.content.bricks.ParameterizedBrick
import org.catrobat.catroid.content.bricks.ParameterizedEndBrick
import org.catrobat.catroid.content.bricks.RepeatBrick
import org.catrobat.catroid.content.eventids.EventId
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserList
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.test.MockUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LoopControlIntegrationTest {
    private lateinit var project: Project
    private lateinit var sprite: Sprite

    @Before
    fun setUp() {
        project = Project(MockUtil.mockContextForProject(), "nested continue")
        sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        ProjectManager.getInstance().currentProject = project
        ProjectManager.getInstance().currentSprite = sprite
    }

    @Test
    fun continueOnlyAdvancesTheNearestNestedLoop() {
        val inside = UserVariable("inside")
        val afterInner = UserVariable("after inner")
        val skipped = UserVariable("skipped")
        val index = UserVariable("index")
        listOf(inside, afterInner, skipped, index).forEach { sprite.addUserVariable(it) }
        val inner = ForVariableFromToBrick(1, 3).apply {
            userVariable = index
            addBrick(ChangeVariableBrick(Formula(1), inside))
            addBrick(ContinueBrick())
            addBrick(ChangeVariableBrick(Formula(1), skipped))
        }
        val outer = RepeatBrick(Formula(2)).apply {
            addBrick(inner)
            addBrick(ChangeVariableBrick(Formula(1), afterInner))
        }
        sprite.addScript(StartScript().apply { addBrick(outer) })

        sprite.initializeEventThreads(EventId.START)
        repeat(100) { sprite.look.act(0.025f) }

        assertTrue(sprite.look.haveAllThreadsFinished())
        assertEquals(6.0, inside.value)
        assertEquals(2.0, afterInner.value)
        assertEquals(0.0, skipped.value)
    }

    @Test
    fun continuedIterationsStillRespectTheLoopDelay() {
        val loop = RepeatAction().apply {
            repeatCount = Formula(2)
            isLoopDelay = true
        }
        loop.action = ContinueAction().apply { setLoopControl(loop) }
        Actor().addAction(loop)

        repeat(7) { assertFalse(loop.act(0.005f)) }
        val finished = loop.act(0.005f)

        assertTrue(finished)
    }

    @Test
    fun continueInsideNestedSequenceSkipsTheRestOfBothSequences() {
        var skipped = 0
        val loop = RepeatAction().apply {
            repeatCount = Formula(1)
            isLoopDelay = false
        }
        val continuation = ContinueAction().apply { setLoopControl(loop) }
        fun tail() = object : TemporalAction() {
            override fun update(percent: Float) { skipped++ }
        }
        loop.action = SequenceAction(SequenceAction(continuation, tail()), tail())
        Actor().addAction(loop)

        val finished = loop.act(0.025f)

        assertTrue(finished)
        assertEquals(0, skipped)
    }

    @Test
    fun breakAtTheEndOfTheBodyDoesNotAdvanceTheControlVariable() {
        val control = UserVariable("control")
        val loop = ForVariableFromToAction().apply {
            setControlVariable(control)
            setRange(Formula(1), Formula(3))
            isLoopDelay = false
        }
        loop.action = BreakAction().apply { setLoopControl(loop) }
        Actor().addAction(loop)

        val finished = loop.act(0.025f)

        assertTrue(finished)
        assertEquals(1.0, control.value)
    }

    @Test
    fun parameterizedBrickBindsContinueAndAdvancesSkippedAssertions() {
        val input = UserList("input").apply {
            addListItem(10.0)
            addListItem(20.0)
            addListItem(30.0)
        }
        val expected = UserList("expected").apply {
            addListItem(10.0)
            addListItem(20.0)
            addListItem(30.0)
        }
        val linked = UserVariable("input")
        sprite.addUserVariable(linked)
        val brick = ParameterizedBrick().apply {
            userLists = mutableListOf(input)
            addBrick(ContinueBrick())
        }
        (brick.allParts.last() as ParameterizedEndBrick).userList = expected
        val sequence = ScriptSequenceAction(StartScript())
        brick.addActionToSequence(sprite, sequence)
        val loop = sequence.actions.first() as RepeatParameterizedAction
        val body = loop.action as ScriptSequenceAction
        val continuation = body.actions.first() as ContinueAction
        Actor().addAction(sequence)

        repeat(20) { sequence.act(0.025f) }

        assertSame(loop, continuation.getLoopControl())
        assertEquals(3, brick.parameterizedData.currentPosition)
        assertEquals(30.0, linked.value)
        assertTrue(sequence.act(0f))
    }
}
