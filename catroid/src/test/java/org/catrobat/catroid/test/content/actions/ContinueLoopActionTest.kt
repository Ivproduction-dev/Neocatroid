package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.Action
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.common.ParameterizedData
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.actions.AsyncRepeatAction
import org.catrobat.catroid.content.actions.ContinueAction
import org.catrobat.catroid.content.actions.CountLoopAction
import org.catrobat.catroid.content.actions.ForItemInUserListAction
import org.catrobat.catroid.content.actions.ForVariableFromToAction
import org.catrobat.catroid.content.actions.LoopAction
import org.catrobat.catroid.content.actions.RepeatAction
import org.catrobat.catroid.content.actions.RepeatParameterizedAction
import org.catrobat.catroid.content.actions.RepeatUntilAction
import org.catrobat.catroid.content.actions.RepeatWhileAction
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Operators
import org.catrobat.catroid.formulaeditor.UserList
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.test.MockUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class ContinueLoopActionTest(private val kind: Kind, private val continueLast: Boolean) {
    enum class Kind { REPEAT, LIST, ASCENDING, DESCENDING, UNTIL, WHILE, COUNT, ASYNC, PARAMETERIZED }

    private val completed = UserVariable("completed", 0.0)
    private val control = UserVariable("control", 0.0)
    private lateinit var scope: Scope
    private var bodyRuns = 0
    private var skippedRuns = 0

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}, continueLast={1}")
        fun parameters(): List<Array<Any>> = Kind.values().flatMap { kind ->
            listOf(arrayOf<Any>(kind, true), arrayOf<Any>(kind, false))
        }
    }

    @Before
    fun setUp() {
        val project = Project(MockUtil.mockContextForProject(), "continue")
        val sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        project.addUserVariable(completed)
        ProjectManager.getInstance().currentProject = project
        scope = Scope(project, sprite, null)
    }

    @Test
    fun continueFinishesExactlyThreeIterationsAndSkipsRemainingBody() {
        val loop = createLoop()
        val body = SequenceAction()
        body.addAction(runOnce {
            bodyRuns++
            completed.value = bodyRuns.toDouble()
        })
        body.addAction(ContinueAction().apply { setLoopControl(loop) })
        if (!continueLast) {
            body.addAction(runOnce { skippedRuns++ })
        }
        loop.action = body
        loop.isLoopDelay = false
        Actor().addAction(loop)

        val finished = finish(loop)

        assertTrue("$kind did not terminate after continue", finished)
        assertEquals(3, bodyRuns)
        assertEquals(0, skippedRuns)
    }

    @Test
    fun restartingContinuedLoopResetsItsIterationState() {
        val loop = createLoop()
        loop.isLoopDelay = false
        loop.action = SequenceAction(runOnce {
            bodyRuns++
            completed.value = (completed.value as Double) + 1.0
        }, ContinueAction().apply { setLoopControl(loop) })
        Actor().addAction(loop)
        assertTrue(finish(loop))
        completed.value = 0.0
        loop.restart()

        val finished = finish(loop)

        assertTrue("$kind did not terminate after restart", finished)
        assertEquals(6, bodyRuns)
    }

    private fun createLoop(): LoopAction = when (kind) {
        Kind.REPEAT -> RepeatAction().apply { repeatCount = Formula(3); scope = this@ContinueLoopActionTest.scope }
        Kind.LIST -> ForItemInUserListAction().apply {
            setUserList(inputList())
            setCurrentItemVariable(control)
        }
        Kind.ASCENDING, Kind.DESCENDING -> ForVariableFromToAction().apply {
            setScope(this@ContinueLoopActionTest.scope)
            setControlVariable(control)
            if (kind == Kind.ASCENDING) setRange(Formula(1), Formula(3)) else setRange(Formula(3), Formula(1))
        }
        Kind.UNTIL -> RepeatUntilAction().apply {
            scope = this@ContinueLoopActionTest.scope
            repeatCondition = condition(Operators.SMALLER_OR_EQUAL, true)
        }
        Kind.WHILE -> RepeatWhileAction().apply {
            scope = this@ContinueLoopActionTest.scope
            repeatCondition = condition(Operators.SMALLER_THAN, false)
        }
        Kind.COUNT -> CountLoopAction().apply { count = Formula(3); scope = this@ContinueLoopActionTest.scope }
        Kind.ASYNC -> AsyncRepeatAction().apply { repeatCount = Formula(3); scope = this@ContinueLoopActionTest.scope }
        Kind.PARAMETERIZED -> RepeatParameterizedAction().apply {
            parameterizedData = ParameterizedData(listSize = 3)
            parameters = listOf(inputList() to control)
        }
    }

    private fun condition(operator: Operators, numberFirst: Boolean): Formula = Formula(
        FormulaElement(ElementType.OPERATOR, operator.name, null,
            FormulaElement(if (numberFirst) ElementType.NUMBER else ElementType.USER_VARIABLE,
                if (numberFirst) "3" else completed.name, null),
            FormulaElement(if (numberFirst) ElementType.USER_VARIABLE else ElementType.NUMBER,
                if (numberFirst) completed.name else "3", null))
    )

    private fun inputList(): UserList = UserList("input").apply {
        addListItem(1.0)
        addListItem(2.0)
        addListItem(3.0)
    }

    private fun finish(action: Action): Boolean {
        for (frame in 0 until 100) {
            if (action.act(0.025f)) return true
        }
        return false
    }

    private fun runOnce(block: () -> Unit): Action = object : TemporalAction() {
        override fun update(percent: Float) = block()
    }
}
