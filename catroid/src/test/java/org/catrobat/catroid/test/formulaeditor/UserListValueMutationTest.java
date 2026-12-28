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
package org.catrobat.catroid.test.formulaeditor;

import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.actions.AddItemToUserListAction;
import org.catrobat.catroid.content.actions.ReverseListAction;
import org.catrobat.catroid.content.actions.ShuffleListAction;
import org.catrobat.catroid.content.actions.SortListAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.UserList;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.ListIterator;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

public class UserListValueMutationTest {
    private final Sprite sprite = new Sprite("sprite");
    private final Scope scope = new Scope(null, sprite, null);
    private final UserList list = new UserList("items");

    @Before
    public void setUp() {
        sprite.addUserList(list);
        AddItemToUserListAction action = new AddItemToUserListAction();
        action.setScope(scope);
        action.setUserList(list);
        action.setFormulaItemToAdd(new Formula(2));
        action.act(1f);
        list.getValue().addAll(Arrays.asList("2", "007"));
    }

    @Test
    public void directInsertSetAndRemoveDoNotReuseAnotherItemsProvenance() {
        List<Object> values = list.getValue();

        values.add(0, "9");
        values.remove(2);
        values.set(0, "007");

        assertEquals(Arrays.asList("007", "2", "007"), values);
        assertEquals("007", argument(1));
        assertEquals(2.0, argument(2));
        assertEquals("007", argument(3));
    }

    @Test
    public void replacingANumberWithTheSameTextMakesItAString() {
        list.getValue().set(0, "2");

        assertEquals("2", argument(1));
    }

    @Test
    public void subListRemovalAndIteratorMutationsKeepRemainingMetadataAligned() {
        list.getValue().subList(1, 2).clear();
        ListIterator<Object> iterator = list.getValue().listIterator();
        iterator.next();
        iterator.add("5");
        iterator.next();
        iterator.set("009");

        assertEquals(2.0, argument(1));
        assertEquals("5", argument(2));
        assertEquals("009", argument(3));
    }

    @Test
    public void removeIfKeepsTheSurvivingNumberType() {
        list.getValue().removeIf("007"::equals);

        assertEquals(2.0, argument(1));
        assertEquals("2", argument(2));
    }

    @Test
    public void sortingMovesTypesTogetherWithEqualLookingValues() {
        list.getValue().sort(Comparator.comparing(Object::toString));

        assertEquals(Arrays.asList("007", "2", "2"), list.getValue());
        assertEquals("007", argument(1));
        assertEquals(2.0, argument(2));
        assertEquals("2", argument(3));
    }

    @Test
    public void subListSortingKeepsTypesAttachedToTheirValues() {
        list.getValue().subList(0, 2).add("001");

        list.getValue().subList(0, 3).sort(Comparator.comparing(Object::toString));

        assertEquals("001", argument(1));
        assertEquals(2.0, argument(2));
        assertEquals("2", argument(3));
        assertEquals("007", argument(4));
    }

    @Test
    public void addAllFromATypedSubListCopiesMetadata() {
        list.getValue().addAll(list.getValue().subList(0, 2));

        assertEquals(2.0, argument(4));
        assertEquals("2", argument(5));
    }

    @Test
    public void resetClearsMetadataBeforeDirectRuntimeWrites() {
        list.reset();

        list.getValue().add("007");

        assertEquals("007", argument(1));
    }

    @Test
    public void copyForCloneKeepsTypesButDoesNotShareMutableStorage() {
        UserList clone = list.copyForClone();
        UserList copy = new UserList(list);
        assertEquals(list.getDeviceKey(), clone.getDeviceKey());
        assertNotEquals(list.getDeviceKey(), copy.getDeviceKey());
        assertNotSame(list.getValue(), clone.getValue());

        clone.getValue().remove(0);
        list.getValue().set(0, "2");

        assertEquals("2", argument(1));
        sprite.getUserLists().clear();
        sprite.addUserList(copy);
        assertEquals(2.0, argument(1));
        sprite.getUserLists().clear();
        sprite.addUserList(clone);
        assertEquals("2", argument(1));
        assertEquals("007", argument(2));
    }

    @Test
    public void setValueCopiesTypedStorageWithoutAliasingIt() {
        UserList copy = new UserList("copy");
        copy.setValue(list.getValue());
        list.getValue().clear();
        sprite.getUserLists().clear();
        copy.setName("items");
        sprite.addUserList(copy);

        assertEquals(2.0, argument(1));
        assertEquals("2", argument(2));
    }

    @Test
    public void reverseActionMovesTheNumberTypeWithItsItem() {
        ReverseListAction action = new ReverseListAction();
        action.setUserList(list);

        action.act(1f);

        assertEquals("007", argument(1));
        assertEquals("2", argument(2));
        assertEquals(2.0, argument(3));
    }

    @Test
    public void sortActionPreservesTypesWhenEqualLookingItemsAreReordered() {
        SortListAction action = new SortListAction();
        action.setUserList(list);
        action.ascending = false;

        action.act(1f);

        assertEquals("007", argument(1));
        assertEquals(2.0, argument(2));
        assertEquals("2", argument(3));
    }

    @Test
    public void shuffleActionPreservesBothTypesRegardlessOfTheChosenOrder() {
        ShuffleListAction action = new ShuffleListAction();
        action.setUserList(list);

        action.act(1f);

        List<Object> arguments = Arrays.asList(argument(1), argument(2), argument(3));
        assertTrue(arguments.contains(2.0));
        assertTrue(arguments.contains("2"));
        assertTrue(arguments.contains("007"));
    }

    private Object argument(int index) {
        Formula formula = new Formula(new FormulaElement(FUNCTION, Functions.LIST_ITEM.name(), null,
                new FormulaElement(NUMBER, Integer.toString(index), null),
                new FormulaElement(USER_LIST, "items", null)));
        return formula.interpretObjectForLuno(scope);
    }
}
