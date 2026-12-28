/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.test.backpack

import com.badlogic.gdx.utils.GdxNativesLoader
import com.google.gson.Gson
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.common.Backpack
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.StartScript
import org.catrobat.catroid.content.actions.AddItemToUserListAction
import org.catrobat.catroid.content.bricks.AddItemToUserListBrick
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.Functions
import org.catrobat.catroid.formulaeditor.UserList
import org.catrobat.catroid.formulaeditor.UserListSnapshot
import org.catrobat.catroid.test.MockUtil
import org.catrobat.catroid.ui.controller.BackpackListManager
import org.catrobat.catroid.ui.recyclerview.controller.ScriptController
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.Mockito.`when`
import org.powermock.api.mockito.PowerMockito
import org.powermock.core.classloader.annotations.PrepareForTest
import org.powermock.modules.junit4.PowerMockRunner

@RunWith(PowerMockRunner::class)
@PrepareForTest(GdxNativesLoader::class, ProjectManager::class, BackpackListManager::class)
class BackpackListTypeTransportTest {
    private lateinit var backpack: Backpack
    private lateinit var list: UserList
    private lateinit var scope: Scope
    private lateinit var controller: ScriptController

    @Before
    fun setUp() {
        PowerMockito.mockStatic(GdxNativesLoader::class.java)
        val project = Project(MockUtil.mockContextForProject(), "list-types")
        val sprite = Sprite("sprite")
        project.defaultScene.addSprite(sprite)
        list = UserList("items")
        sprite.addUserList(list)
        scope = Scope(project, sprite, null)
        val projectManager = PowerMockito.mock(ProjectManager::class.java)
        `when`(projectManager.currentProject).thenReturn(project)
        `when`(projectManager.currentSprite).thenReturn(sprite)
        `when`(projectManager.currentlyEditedScene).thenReturn(project.defaultScene)
        PowerMockito.mockStatic(ProjectManager::class.java)
        `when`(ProjectManager.getInstance()).thenReturn(projectManager)
        backpack = Backpack()
        val backpackManager = PowerMockito.mock(BackpackListManager::class.java)
        `when`(backpackManager.backpack).thenAnswer { backpack }
        `when`(backpackManager.backpackedScriptSounds).thenAnswer { backpack.backpackedScriptSounds }
        `when`(backpackManager.backpackedVariableValues).thenAnswer { backpack.backpackedVariableValues }
        `when`(backpackManager.backpackedListValues).thenAnswer { backpack.backpackedListValues }
        startKoin {
            modules(module {
                single { projectManager }
                single { backpackManager }
            })
        }
        controller = ScriptController()
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun packAndUnpackRestoreTheNumberTypeAfterJsonTransport() {
        val add = AddItemToUserListAction()
        add.scope = scope
        add.userList = list
        add.formulaItemToAdd = Formula(2)
        add.act(1f)
        list.addListItem("007")
        val script = script()
        val bricks = ArrayList<Brick>()
        bricks.add(script.scriptBrick)
        bricks.addAll(script.brickList)
        controller.pack("group", bricks, false, true)
        backpack = Gson().fromJson(Gson().toJson(backpack), Backpack::class.java)
        list.reset()

        controller.unpack("group", script, scope.sprite)

        assertEquals(listOf("2", "007"), list.value)
        assertEquals(2.0, argument(1))
        assertEquals("007", argument(2))
    }

    @Test
    fun unpackingLegacyCsvKeepsNumericTextAsText() {
        backpack.backpackedListValues["group"] = hashMapOf("items" to "2,007")

        controller.unpack("group", script(), scope.sprite)

        assertEquals(listOf("2", "007"), list.value)
        assertEquals("2", argument(1))
        assertEquals("007", argument(2))
    }

    @Test
    fun incompleteSnapshotFallsBackToLegacyCsv() {
        list.addListItem("keep until restored")
        backpack.backpackedListValues["group"] = hashMapOf("items" to "2,007")
        storeSnapshot("{\"numericItems\":[true,false]}")

        controller.unpack("group", script(), scope.sprite)

        assertEquals(listOf("2", "007"), list.value)
        assertEquals("2", argument(1))
        assertEquals("007", argument(2))
    }

    @Test
    fun nullSnapshotValuesFallBackToLegacyCsv() {
        list.addListItem("keep until restored")
        backpack.backpackedListValues["group"] = hashMapOf("items" to "2,007")
        storeSnapshot("{\"values\":null}")

        controller.unpack("group", script(), scope.sprite)

        assertEquals(listOf("2", "007"), list.value)
    }

    @Test
    fun incompleteSnapshotWithoutCsvPreservesTheExistingList() {
        list.addListItem("keep")
        storeSnapshot("{}")

        controller.unpack("group", script(), scope.sprite)

        assertEquals(listOf("keep"), list.value)
    }

    @Test
    fun validEmptySnapshotTakesPriorityOverLegacyCsv() {
        list.addListItem("replace")
        backpack.backpackedListValues["group"] = hashMapOf("items" to "2,007")
        storeSnapshot("{\"values\":[]}")

        controller.unpack("group", script(), scope.sprite)

        assertEquals(emptyList<Any>(), list.value)
    }

    private fun storeSnapshot(json: String) {
        val snapshot = Gson().fromJson(json, UserListSnapshot::class.java)
        backpack.backpackedListSnapshots["group"] = hashMapOf("items" to snapshot)
    }

    private fun script(): StartScript {
        val script = StartScript()
        val brick = AddItemToUserListBrick(Formula(0))
        brick.userList = list
        script.addBrick(brick)
        return script
    }

    private fun argument(index: Int): Any? {
        return Formula(FormulaElement(FormulaElement.ElementType.FUNCTION, Functions.LIST_ITEM.name, null,
            FormulaElement(FormulaElement.ElementType.NUMBER, index.toString(), null),
            FormulaElement(FormulaElement.ElementType.USER_LIST, "items", null))).interpretObjectForLuno(scope)
    }
}
