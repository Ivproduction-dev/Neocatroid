package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.WhenVariableChangedScript
import org.catrobat.catroid.content.bricks.ChangeVariableBrick
import org.catrobat.catroid.content.eventids.EventId
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Operators
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.test.MockUtil
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class SetVariableChangedValuesTest(
    private val initialValue: Any?,
    private val formula: Formula,
    private val expectedCalls: Double
) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{index}: {0}")
        fun parameters(): List<Array<Any?>> = listOf(
            arrayOf<Any?>(1.0, Formula(1.0), 0.0),
            arrayOf<Any?>(Double.NaN, Formula(Double.NaN), 0.0),
            arrayOf<Any?>(-0.0, Formula(0.0), 1.0),
            arrayOf<Any?>("1", Formula(1.0), 1.0),
            arrayOf<Any?>(true, booleanFormula(), 0.0),
            arrayOf<Any?>("true", booleanFormula(), 1.0),
            arrayOf<Any?>(null, Formula(""), 1.0),
            arrayOf<Any?>("", Formula(""), 0.0)
        )

        private fun booleanFormula() = Formula(
            FormulaElement(ElementType.OPERATOR, Operators.EQUAL.name, null,
                FormulaElement(ElementType.NUMBER, "1", null),
                FormulaElement(ElementType.NUMBER, "1", null))
        )
    }

    @Test
    fun eventUsesValueEqualityRatherThanTextCoercion() {
        val project = Project(MockUtil.mockContextForProject(), "value equality")
        ProjectManager.getInstance().currentProject = project
        val sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        val variable = UserVariable("value", initialValue)
        val calls = UserVariable("calls")
        sprite.addUserVariable(variable)
        sprite.addUserVariable(calls)
        sprite.addScript(WhenVariableChangedScript().apply {
            monitoredVariable = variable
            addBrick(ChangeVariableBrick(Formula(1), calls))
        })
        sprite.initializeEventThreads(EventId.START)

        sprite.actionFactory.createSetVariableAction(sprite, SequenceAction(), formula, variable).act(1f)
        repeat(4) { sprite.look.act(1f) }

        assertEquals(expectedCalls, calls.value as Double, 0.0)
    }
}
