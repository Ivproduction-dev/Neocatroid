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
package org.catrobat.catroid.test.robolectric.savegame;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.AddItemToUserListAction;
import org.catrobat.catroid.content.actions.LoadGameAction;
import org.catrobat.catroid.content.actions.SaveGameAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.test.MockUtil;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
public class ListTypeSaveGameTest {
    private final Sprite sprite = new Sprite("sprite");
    private final UserList local = new UserList("local");
    private final UserList global = new UserList("global");
    private Scope scope;

    @Before
    public void setUp() {
        Project project = new Project(MockUtil.mockContextForProject(), "list-types");
        project.getDefaultScene().addSprite(sprite);
        sprite.addUserList(local);
        project.addUserList(global);
        scope = new Scope(project, sprite, null);
        ProjectManager.getInstance().setCurrentProject(project);
        ProjectManager.getInstance().setCurrentlyPlayingScene(project.getDefaultScene());
        ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
    }

    @After
    public void tearDown() {
        ProjectManager.getInstance().resetProjectManager();
    }

    @Test
    public void jsonSnapshotRestoresBothListScopesWithoutConvertingExplicitStrings() throws Exception {
        populate(local);
        populate(global);
        Method build = SaveGameAction.class.getDeclaredMethod("buildSnapshot");
        build.setAccessible(true);
        JSONObject snapshot = new JSONObject(build.invoke(new SaveGameAction()).toString());
        local.reset();
        global.reset();

        restore(snapshot);

        for (UserList list : Arrays.asList(local, global)) {
            assertEquals(Arrays.asList("2", "007", 5.0), list.getValue());
            assertEquals(2.0, argument(list, 1));
            assertEquals("007", argument(list, 2));
            assertEquals(5.0, argument(list, 3));
        }
    }

    @Test
    public void legacySnapshotDoesNotGuessNumericStringsInAList() throws Exception {
        JSONObject snapshot = new JSONObject();
        JSONObject variables = new JSONObject();
        variables.put("global", new JSONArray(Arrays.asList("2", "007", 5.0)));
        snapshot.put("projectVariables", variables);

        restore(snapshot);

        assertEquals("2", argument(global, 1));
        assertEquals("007", argument(global, 2));
        assertEquals(5.0, argument(global, 3));
    }

    @Test
    public void jsonSnapshotPreservesNumericNanWithoutChangingExplicitText() throws Exception {
        global.addListItem(Double.NaN);
        global.addListItem("NaN");
        local.addListItem(Double.NEGATIVE_INFINITY);
        local.addListItem("-Infinity");
        Method build = SaveGameAction.class.getDeclaredMethod("buildSnapshot");
        build.setAccessible(true);
        String json = build.invoke(new SaveGameAction()).toString();
        assertNotNull(json);
        global.reset();
        local.reset();

        restore(new JSONObject(json));

        assertTrue(Double.isNaN((Double) argument(global, 1)));
        assertEquals("NaN", argument(global, 2));
        assertEquals(Double.NEGATIVE_INFINITY, local.getValue().get(0));
        assertEquals("-Infinity", argument(local, 2));
    }

    private void populate(UserList list) {
        AddItemToUserListAction add = new AddItemToUserListAction();
        add.setScope(scope);
        add.setUserList(list);
        add.setFormulaItemToAdd(new Formula(2));
        add.act(1f);
        list.addListItem("007");
        list.addListItem(5.0);
    }

    private void restore(JSONObject snapshot) throws Exception {
        Method apply = LoadGameAction.class.getDeclaredMethod("applySnapshot", JSONObject.class);
        apply.setAccessible(true);
        apply.invoke(new LoadGameAction(), snapshot);
    }

    private Object argument(UserList list, int index) {
        return new Formula(new FormulaElement(FUNCTION, Functions.LIST_ITEM.name(), null,
                new FormulaElement(NUMBER, Integer.toString(index), null),
                new FormulaElement(USER_LIST, list.getName(), null))).interpretObjectForLuno(scope);
    }
}
