package org.catrobat.catroid.test.content.actions

import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.WhenVariableChangedScript
import org.catrobat.catroid.content.bricks.ChangeVariableBrick
import org.catrobat.catroid.content.eventids.EventId
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.test.MockUtil
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.mockito.Mockito

@RunWith(Parameterized::class)
class VariableChangedDispatchTest(private val mutation: Mutation) {
    enum class Mutation { SET, CHANGE }

    private lateinit var project: Project
    private lateinit var source: Sprite
    private val activeSprites = mutableListOf<Sprite>()

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun parameters(): List<Array<Any>> = Mutation.values().map { arrayOf<Any>(it) }
    }

    @Before
    fun setUp() {
        project = Mockito.spy(Project(MockUtil.mockContextForProject(), "events"))
        Mockito.doReturn(activeSprites).`when`(project).spriteListWithClones
        ProjectManager.getInstance().currentProject = project
        source = addSprite("source")
    }

    @Test
    fun sharedVariableNotifiesScriptsOnBothSprites() {
        val variable = UserVariable("shared")
        project.addUserVariable(variable)
        val other = addSprite("other")
        val ownCalls = listen(source, variable)
        val otherCalls = listen(other, variable)

        mutate(variable)

        assertEquals(1.0, ownCalls.value)
        assertEquals(1.0, otherCalls.value)
    }

    @Test
    fun assigningTheSameValueDoesNotTriggerAnEvent() {
        val variable = UserVariable("shared")
        project.addUserVariable(variable)
        val calls = listen(addSprite("other"), variable)

        mutate(variable, 0.0)

        assertEquals(0.0, calls.value)
    }

    @Test
    fun localVariableDoesNotNotifyAnotherSpritesSameNamedVariable() {
        val variable = UserVariable("score")
        source.addUserVariable(variable)
        val other = addSprite("other")
        val otherVariable = UserVariable("score")
        other.addUserVariable(otherVariable)
        val ownCalls = listen(source, variable)
        val otherCalls = listen(other, otherVariable)

        mutate(variable)

        assertEquals(1.0, ownCalls.value)
        assertEquals(0.0, otherCalls.value)
    }

    @Test
    fun selectedSharedVariableDoesNotBecomeALocalShadow() {
        val shared = UserVariable("score")
        project.addUserVariable(shared)
        val other = addSprite("other")
        val local = UserVariable("score")
        other.addUserVariable(local)
        val sharedCalls = listen(other, shared)
        val localCalls = listen(other, local)

        mutate(shared)

        assertEquals(1.0, sharedCalls.value)
        assertEquals(0.0, localCalls.value)
    }

    @Test
    fun sceneVariableDoesNotNotifyTheSameNameInAnotherScene() {
        val variable = UserVariable("score")
        project.defaultScene.addSceneVariable(variable)
        val other = addSprite("other")
        val calls = listen(other, variable)
        val anotherScene = Scene("another", project)
        project.addScene(anotherScene)
        val otherVariable = UserVariable("score")
        anotherScene.addSceneVariable(otherVariable)
        val outside = addSprite("outside", anotherScene)
        val outsideCalls = listen(outside, otherVariable)

        mutate(variable)

        assertEquals(1.0, calls.value)
        assertEquals(0.0, outsideCalls.value)
    }

    @Test
    fun sceneVariableNotifiesACloneOutsideTheSceneSpriteList() {
        val variable = UserVariable("scene score")
        project.defaultScene.addSceneVariable(variable)
        val clone = Sprite("clone").apply { isClone = true; myOriginal = source }
        activeSprites.add(clone)
        val calls = listen(clone, variable)

        mutate(variable)

        assertEquals(1.0, calls.value)
    }

    @Test
    fun clonedLocalListenerObservesItsOwnVariable() {
        val variable = UserVariable("score")
        source.addUserVariable(variable)
        val sourceCalls = listen(source, variable)
        val clone = Sprite("clone").apply { isClone = true; myOriginal = source }
        val clonedVariable = variable.copyForClone()
        clone.addUserVariable(clonedVariable)
        activeSprites.add(clone)
        val clonedScript = source.scriptList.single().clone() as WhenVariableChangedScript
        clonedScript.brickList.clear()
        val cloneCalls = UserVariable("clone calls")
        clone.addUserVariable(cloneCalls)
        clonedScript.addBrick(ChangeVariableBrick(Formula(1), cloneCalls))
        clone.addScript(clonedScript)
        clone.initializeEventThreads(EventId.START)

        mutate(clonedVariable, sender = clone)

        assertEquals(0.0, sourceCalls.value)
        assertEquals(1.0, cloneCalls.value)
    }

    @Test
    fun originalLocalChangeDoesNotNotifyTheClonesLocalListener() {
        val variable = UserVariable("score")
        source.addUserVariable(variable)
        val originalCalls = listen(source, variable)
        val clone = Sprite("clone").apply { isClone = true; myOriginal = source }
        clone.addUserVariable(variable.copyForClone())
        activeSprites.add(clone)
        val cloneCalls = listen(clone, variable)

        mutate(variable)

        assertEquals(1.0, originalCalls.value)
        assertEquals(0.0, cloneCalls.value)
    }

    private fun addSprite(name: String, scene: Scene = project.defaultScene): Sprite = Sprite(name).also {
        scene.addSprite(it)
        activeSprites.add(it)
    }

    private fun listen(sprite: Sprite, variable: UserVariable): UserVariable {
        val calls = UserVariable("calls ${sprite.scriptList.size}")
        sprite.addUserVariable(calls)
        val script = WhenVariableChangedScript()
        script.monitoredVariable = variable
        script.addBrick(ChangeVariableBrick(Formula(1), calls))
        sprite.addScript(script)
        sprite.initializeEventThreads(EventId.START)
        return calls
    }

    private fun mutate(variable: UserVariable, value: Double = 1.0, sender: Sprite = source) {
        val action = when (mutation) {
            Mutation.SET -> sender.actionFactory.createSetVariableAction(sender, SequenceAction(), Formula(value), variable)
            Mutation.CHANGE -> sender.actionFactory.createChangeVariableAction(sender, SequenceAction(), Formula(value), variable)
        }
        action.act(1f)
        repeat(10) {
            activeSprites.forEach { it.look.act(1f) }
        }
    }
}
