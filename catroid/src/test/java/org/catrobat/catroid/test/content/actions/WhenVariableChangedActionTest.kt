package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.content.actions.WhenVariableChangedAction
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.test.MockUtil
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class WhenVariableChangedActionTest {
    private lateinit var sprite: Sprite
    private lateinit var variable: UserVariable
    private lateinit var polling: WhenVariableChangedAction
    private var calls = 0

    @Before
    fun setUp() {
        val project = Project(MockUtil.mockContextForProject(), "variable polling")
        ProjectManager.getInstance().currentProject = project
        sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        variable = UserVariable("value", "1")
        sprite.addUserVariable(variable)
        val body = ScriptSequenceAction(StartScript())
        body.addAction(object : TemporalAction() {
            override fun update(percent: Float) { calls++ }
        })
        polling = WhenVariableChangedAction().apply {
            scope = Scope(project, sprite, null)
            monitoredVariable = variable
            innerAction = body
        }
        polling.act(0f)
    }

    @Test
    fun restartedEventBodyKeepsItsActions() {
        variable.value = "changed"

        polling.act(0f)
        sprite.look.act(1f)

        assertEquals(1, calls)
        assertEquals(1, polling.innerAction?.actions?.size)
    }

    @Test
    fun equalTextWithDifferentValueTypesIsAChange() {
        variable.value = 1

        polling.act(0f)
        sprite.look.act(1f)

        assertEquals(1, calls)
    }

    @Test
    fun equalValuesDoNotRestartTheBody() {
        variable.value = "1"

        polling.act(0f)
        sprite.look.act(1f)

        assertEquals(0, calls)
    }

    @Test
    fun restartDiscardsThePreviousObservation() {
        variable.value = "new baseline"
        polling.restart()

        polling.act(0f)
        sprite.look.act(1f)

        assertEquals(0, calls)
    }

    @Test
    fun changesBeforeTheFirstTickAreNotLost() {
        val replacement = UserVariable("replacement", 0.0)
        polling.monitoredVariable = replacement
        replacement.value = 1.0

        polling.act(0f)
        sprite.look.act(1f)

        assertEquals(1, calls)
    }
}
