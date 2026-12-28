package org.catrobat.catroid.test.content.actions

import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.WhenVariableChangedScript
import org.catrobat.catroid.content.eventids.WhenVariableChangedEventId
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.io.XstreamSerializer
import org.catrobat.catroid.test.MockUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

class VariableChangedEventIdTest {
    private lateinit var project: Project
    private lateinit var sprite: Sprite

    @Before
    fun setUp() {
        project = Project(MockUtil.mockContextForProject(), "event ids")
        sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        ProjectManager.getInstance().currentProject = project
    }

    @Test
    fun equalNamesInDifferentScopesHaveDifferentRuntimeIds() {
        val first = UserVariable("score")
        val second = UserVariable("score")

        val firstId = WhenVariableChangedEventId.forVariable(first)
        val secondId = WhenVariableChangedEventId.forVariable(second)

        assertNotEquals(firstId, secondId)
        assertEquals(firstId, WhenVariableChangedEventId.forVariable(first))
        assertEquals(firstId.hashCode(), WhenVariableChangedEventId.forVariable(first).hashCode())
    }

    @Test
    fun renamingDoesNotChangeTheIdentityOfAnExistingRuntimeSubscription() {
        val variable = UserVariable("before")
        val existingId = WhenVariableChangedEventId.forVariable(variable)
        variable.name = "after"

        val nextId = WhenVariableChangedEventId.forVariable(variable)

        assertEquals(existingId, nextId)
        assertEquals(existingId.hashCode(), nextId.hashCode())
        assertEquals("before", existingId.variableName)
        assertEquals("after", nextId.variableName)
    }

    @Test
    fun cachedVariableIdMatchesTheScriptSubscription() {
        val variable = UserVariable("score")
        sprite.addUserVariable(variable)
        val script = WhenVariableChangedScript().apply { monitoredVariable = variable }

        val eventId = script.createEventId(sprite)

        assertEquals(variable.changedEventId(), eventId)
    }

    @Test
    fun loadedScriptResolvesTheDeserializedSceneVariable() {
        val variable = UserVariable("scene value")
        project.defaultScene.addSceneVariable(variable)
        sprite.addScript(WhenVariableChangedScript().apply { monitoredVariable = variable })
        val serializer = XstreamSerializer.getInstance().xstream
        val xml = serializer.toXML(project)

        val loaded = serializer.fromXML(xml) as Project
        ProjectManager.getInstance().currentProject = loaded
        val loadedSprite = loaded.defaultScene.spriteList.first { it.name == "sprite" }
        val script = loadedSprite.scriptList.single() as WhenVariableChangedScript
        val loadedVariable = loaded.defaultScene.getSceneVariable("scene value")

        assertSame(loadedVariable, script.monitoredVariable)
        assertEquals(WhenVariableChangedEventId.forVariable(loadedVariable), script.createEventId(loadedSprite))
    }

    @Test
    fun legacyNameOnlySelectionResolvesToTheCanonicalSceneVariable() {
        val variable = UserVariable("scene value")
        project.defaultScene.addSceneVariable(variable)
        val xml = """
            <script type="WhenVariableChangedScript">
                <brickList/>
                <monitoredVariable>scene value</monitoredVariable>
            </script>
        """.trimIndent()
        val serializer = XstreamSerializer.getInstance().xstream

        val script = serializer.fromXML(xml) as WhenVariableChangedScript

        assertEquals(WhenVariableChangedEventId.forVariable(variable), script.createEventId(sprite))
    }

    @Test
    fun legacySceneSelectionOnACloneUsesItsOriginalsScene() {
        val variable = UserVariable("scene value")
        project.defaultScene.addSceneVariable(variable)
        val clone = Sprite("clone").apply { isClone = true; myOriginal = sprite }
        val script = WhenVariableChangedScript().apply {
            monitoredVariable = UserVariable("scene value")
        }

        val eventId = script.createEventId(clone)

        assertEquals(WhenVariableChangedEventId.forVariable(variable), eventId)
    }

    @Test
    fun clonedSharedSubscriptionDoesNotBindToASameNamedCloneLocal() {
        val shared = UserVariable("score")
        project.addUserVariable(shared)
        val originalScript = WhenVariableChangedScript().apply { monitoredVariable = shared }
        val clone = Sprite("clone").apply {
            isClone = true
            addUserVariable(UserVariable("score"))
        }

        val clonedScript = originalScript.clone() as WhenVariableChangedScript

        assertEquals(WhenVariableChangedEventId.forVariable(shared), clonedScript.createEventId(clone))
    }
}
