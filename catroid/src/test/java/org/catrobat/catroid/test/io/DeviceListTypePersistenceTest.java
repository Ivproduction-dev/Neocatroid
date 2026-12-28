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
package org.catrobat.catroid.test.io;

import com.google.gson.Gson;

import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.AddItemToUserListAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.io.DeviceListAccessor;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DeviceListTypePersistenceTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private final Sprite sprite = new Sprite("sprite");
    private final Scope scope = new Scope(null, sprite, null);
    private final UserList list = new UserList("items");

    @Test
    public void deviceRoundTripPreservesLexicalValuesAndTheirNumericProvenance() throws Exception {
        sprite.addUserList(list);
        AddItemToUserListAction add = new AddItemToUserListAction();
        add.setScope(scope);
        add.setUserList(list);
        add.setFormulaItemToAdd(new Formula(2));
        add.act(1f);
        list.addListItem("007");
        DeviceListAccessor writer = new DeviceListAccessor(temporaryFolder.getRoot());
        writer.writeUserData(list);
        list.reset();

        boolean restored = new DeviceListAccessor(temporaryFolder.getRoot()).readUserData(list);

        assertTrue(restored);
        assertEquals(Arrays.asList("2", "007"), list.getValue());
        assertEquals(2.0, argument(1));
        assertEquals("007", argument(2));
    }

    @Test
    public void legacyStringsAreNotGuessedAsNumbers() throws Exception {
        sprite.addUserList(list);
        File file = temporaryFolder.newFile();
        String json = new Gson().toJson(Collections.singletonMap(list.getDeviceKey(),
                Arrays.asList("2", "007", 5.0)));
        Files.write(file.toPath(), json.getBytes(StandardCharsets.UTF_8));
        DeviceListAccessor accessor = new DeviceListAccessor(temporaryFolder.getRoot());
        accessor.setDeviceFile(file);

        assertTrue(accessor.readUserData(list));

        assertEquals("2", argument(1));
        assertEquals("007", argument(2));
        assertEquals(5.0, argument(3));
    }

    @Test
    public void writingAndRemovingAnotherListKeepTheFirstListsTypes() {
        sprite.addUserList(list);
        AddItemToUserListAction add = new AddItemToUserListAction();
        add.setScope(scope);
        add.setUserList(list);
        add.setFormulaItemToAdd(new Formula(2));
        add.act(1f);
        UserList other = new UserList("other", Arrays.asList("007"));
        DeviceListAccessor accessor = new DeviceListAccessor(temporaryFolder.getRoot());
        accessor.writeUserData(list);

        accessor.writeUserData(other);
        accessor.removeDeviceValue(other);
        list.reset();

        assertTrue(accessor.readUserData(list));
        assertEquals(2.0, argument(1));
        assertFalse(accessor.readUserData(other));
    }

    @Test
    public void snapshotWithoutTypeMetadataTreatsStringsAsStrings() throws Exception {
        sprite.addUserList(list);
        Map<String, Object> stored = Collections.singletonMap("values", Arrays.asList("2", "007"));

        restoreStored(stored);

        assertEquals("2", argument(1));
        assertEquals("007", argument(2));
    }

    @Test
    public void misalignedTypeMetadataCannotBeAppliedToDifferentItems() throws Exception {
        sprite.addUserList(list);
        Map<String, Object> stored = new HashMap<>();
        stored.put("values", Arrays.asList("2", "007"));
        stored.put("numericItems", Collections.singletonList(true));

        restoreStored(stored);

        assertEquals("2", argument(1));
        assertEquals("007", argument(2));
    }

    @Test
    public void deviceJsonRestoresNumericNanWithoutChangingExplicitText() {
        sprite.addUserList(list);
        list.addListItem(Double.NaN);
        list.addListItem("NaN");
        DeviceListAccessor accessor = new DeviceListAccessor(temporaryFolder.getRoot());
        accessor.writeUserData(list);
        list.reset();

        assertTrue(accessor.readUserData(list));

        assertTrue(Double.isNaN((Double) argument(1)));
        assertEquals("NaN", argument(2));
    }

    @Test
    public void encodedNumberShapeWithoutNumericMetadataRemainsPlainData() throws Exception {
        sprite.addUserList(list);
        Map<String, String> encoded = Collections.singletonMap("nonFiniteNumber", "NaN");
        Map<String, Object> stored = new HashMap<>();
        stored.put("values", Collections.singletonList(encoded));
        stored.put("numericItems", Collections.singletonList(false));

        restoreStored(stored);

        assertEquals(encoded, list.getValue().get(0));
    }

    private void restoreStored(Map<String, Object> stored) throws Exception {
        File file = temporaryFolder.newFile();
        String json = new Gson().toJson(Collections.singletonMap(list.getDeviceKey(), stored));
        Files.write(file.toPath(), json.getBytes(StandardCharsets.UTF_8));
        DeviceListAccessor accessor = new DeviceListAccessor(temporaryFolder.getRoot());
        accessor.setDeviceFile(file);
        assertTrue(accessor.readUserData(list));
    }

    private Object argument(int index) {
        return new Formula(new FormulaElement(FUNCTION, Functions.LIST_ITEM.name(), null,
                new FormulaElement(NUMBER, Integer.toString(index), null),
                new FormulaElement(USER_LIST, list.getName(), null))).interpretObjectForLuno(scope);
    }
}
