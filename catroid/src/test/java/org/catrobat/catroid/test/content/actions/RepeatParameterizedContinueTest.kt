package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction
import org.catrobat.catroid.common.ParameterizedData
import org.catrobat.catroid.content.actions.ContinueAction
import org.catrobat.catroid.content.actions.RepeatParameterizedAction
import org.catrobat.catroid.formulaeditor.UserList
import org.catrobat.catroid.formulaeditor.UserVariable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatParameterizedContinueTest {
    @Test
    fun assertionProgressAndContinueDoNotAdvanceTheSameRowTwice() {
        val data = ParameterizedData()
        val input = UserList("input").apply {
            addListItem(10.0)
            addListItem(20.0)
            addListItem(30.0)
        }
        val variable = UserVariable("input")
        val visited = mutableListOf<Any>()
        val loop = RepeatParameterizedAction().apply {
            parameterizedData = data
            parameters = listOf(input to variable)
            isLoopDelay = false
        }
        val assertion = object : TemporalAction() {
            override fun update(percent: Float) {
                visited.add(variable.value)
                data.currentPosition++
            }
        }
        loop.action = SequenceAction(assertion, ContinueAction().apply { setLoopControl(loop) })
        Actor().addAction(loop)

        repeat(20) { loop.act(0.025f) }

        assertEquals(listOf(10.0, 20.0, 30.0), visited)
        assertEquals(3, data.currentPosition)
        assertTrue(loop.act(0f))
    }
}
