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
package org.catrobat.catroid.test.backpack;

import com.google.gson.Gson;

import org.catrobat.catroid.common.Backpack;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.AddItemToUserListAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.formulaeditor.UserListSnapshot;
import org.catrobat.catroid.io.BackpackSerializer;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class BackpackListTypePersistenceTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void backpackJsonRestoresTypedListSnapshotsWithoutChangingLegacyCsv() throws Exception {
        Sprite sprite = new Sprite("sprite");
        Scope scope = new Scope(null, sprite, null);
        UserList list = new UserList("items");
        sprite.addUserList(list);
        AddItemToUserListAction add = new AddItemToUserListAction();
        add.setScope(scope);
        add.setUserList(list);
        add.setFormulaItemToAdd(new Formula(2));
        add.act(1f);
        list.addListItem("007");
        Backpack backpack = new Backpack();
        HashMap<String, UserListSnapshot> snapshots = new HashMap<>();
        snapshots.put("items", new UserListSnapshot(list));
        backpack.backpackedListSnapshots.put("group", snapshots);
        list.reset();
        list.addListItem("changed after capture");
        HashMap<String, String> csv = new HashMap<>();
        csv.put("items", "2,007");
        backpack.backpackedListValues.put("group", csv);
        BackpackSerializer serializer = new BackpackSerializer(temporaryFolder.newFile());

        assertTrue(serializer.saveBackpack(backpack));
        Backpack restored = serializer.loadBackpack();
        list.reset();
        restored.backpackedListSnapshots.get("group").get("items").restoreTo(list);

        assertEquals("2,007", restored.backpackedListValues.get("group").get("items"));
        assertEquals(Arrays.asList("2", "007"), list.getValue());
        assertEquals(2.0, argument(scope, 1));
        assertEquals("007", argument(scope, 2));
    }

    @Test
    public void snapshotWithoutValuesPreservesAnExistingList() {
        UserList list = new UserList("items", Collections.singletonList("keep"));
        UserListSnapshot snapshot = new Gson().fromJson("{\"numericItems\":[true]}", UserListSnapshot.class);

        snapshot.restoreTo(list);

        assertEquals(Collections.singletonList("keep"), list.getValue());
    }

    @Test
    public void snapshotWithNullValuesPreservesAnExistingList() {
        UserList list = new UserList("items", Collections.singletonList("keep"));
        UserListSnapshot snapshot = new Gson().fromJson("{\"values\":null}", UserListSnapshot.class);

        snapshot.restoreTo(list);

        assertEquals(Collections.singletonList("keep"), list.getValue());
    }

    @Test
    public void explicitEmptySnapshotRestoresAnEmptyList() {
        UserList list = new UserList("items", Collections.singletonList("replace"));
        UserListSnapshot snapshot = new Gson().fromJson("{\"values\":[]}", UserListSnapshot.class);

        snapshot.restoreTo(list);

        assertEquals(Collections.emptyList(), list.getValue());
    }

    @Test
    public void backpackJsonPreservesNonFiniteNumbersWithoutParsingExplicitStrings() throws Exception {
        UserList list = new UserList("items", Arrays.asList(Double.NaN, "NaN",
                Double.POSITIVE_INFINITY, "Infinity", Double.NEGATIVE_INFINITY, "-Infinity"));
        Backpack backpack = new Backpack();
        HashMap<String, UserListSnapshot> snapshots = new HashMap<>();
        snapshots.put("items", new UserListSnapshot(list));
        backpack.backpackedListSnapshots.put("group", snapshots);
        BackpackSerializer serializer = new BackpackSerializer(temporaryFolder.newFile());

        assertTrue(serializer.saveBackpack(backpack));
        Backpack restored = serializer.loadBackpack();
        list.reset();
        restored.backpackedListSnapshots.get("group").get("items").restoreTo(list);

        assertTrue(Double.isNaN((Double) list.getValue().get(0)));
        assertEquals("NaN", list.getValue().get(1));
        assertEquals(Double.POSITIVE_INFINITY, list.getValue().get(2));
        assertEquals("Infinity", list.getValue().get(3));
        assertEquals(Double.NEGATIVE_INFINITY, list.getValue().get(4));
        assertEquals("-Infinity", list.getValue().get(5));
    }

    private Object argument(Scope scope, int index) {
        return new Formula(new FormulaElement(FUNCTION, Functions.LIST_ITEM.name(), null,
                new FormulaElement(NUMBER, Integer.toString(index), null),
                new FormulaElement(USER_LIST, "items", null))).interpretObjectForLuno(scope);
    }
}
