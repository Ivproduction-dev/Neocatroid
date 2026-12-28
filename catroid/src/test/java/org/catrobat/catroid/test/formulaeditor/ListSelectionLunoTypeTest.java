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
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.utils.lunoscript.LunoValue;
import org.junit.Test;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.STRING;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ListSelectionLunoTypeTest {
    private final Sprite sprite = new Sprite("sprite");
    private final Scope scope = new Scope(null, sprite, null);
    private final UserList list = new UserList("items");

    public ListSelectionLunoTypeTest() {
        sprite.addUserList(list);
    }

    @Test
    public void getItemByNameUsesTheStoredNumericType() {
        add(new Formula(2));
        add(new Formula("007"));
        Formula number = getItem(1);
        Formula text = getItem(2);

        assertEquals("2", number.interpretObject(scope));
        assertEquals(2.0, number.interpretObjectForLuno(scope));
        assertEquals("007", text.interpretObjectForLuno(scope));
    }

    @Test
    public void randomItemPreservesTheNumberTypeWithoutChangingItsLexicalValue() {
        add(new Formula(2));
        Formula random = randomItem();

        assertEquals("2", random.interpretObject(scope));
        assertEquals(2.0, random.interpretObjectForLuno(scope));
    }

    @Test
    public void randomItemDoesNotParseAnExplicitNumericString() {
        add(new Formula("007"));

        assertEquals("007", randomItem().interpretObjectForLuno(scope));
    }

    @Test
    public void bareSingleNumberKeepsItsLexicalValueAndLunoNumberType() {
        add(new Formula(2));
        Formula bare = bareList();

        assertEquals("2", bare.interpretObject(scope));
        assertEquals("2", bare.interpretWithType(scope).getValue());
        LunoValue argument = LunoValue.Companion.fromKotlin(bare.interpretObjectForLuno(scope));
        assertTrue(argument instanceof LunoValue.Number);
        assertEquals(2.0, ((LunoValue.Number) argument).getValue(), 0.0);
    }

    @Test
    public void bareSingleExplicitNumericStringStaysText() {
        add(new Formula("007"));
        Formula bare = bareList();

        assertEquals("007", bare.interpretObject(scope));
        LunoValue argument = LunoValue.Companion.fromKotlin(bare.interpretObjectForLuno(scope));
        assertTrue(argument instanceof LunoValue.String);
        assertEquals("007", ((LunoValue.String) argument).getValue());
    }

    @Test
    public void bareSingleNumberCanBeAddedToAnotherListWithoutLosingItsType() {
        add(new Formula(2));
        UserList copy = new UserList("copy");
        sprite.addUserList(copy);

        add(copy, bareList());

        assertEquals(1, copy.getValue().size());
        assertEquals("2", copy.getValue().get(0));
        assertEquals(2.0, getItem(copy, 1).interpretObjectForLuno(scope));
    }

    @Test
    public void bareEmptyAndMultipleItemListsKeepTheirPocketCodeText() {
        Formula bare = bareList();
        assertEquals("", bare.interpretObject(scope));
        assertEquals("", bare.interpretObjectForLuno(scope));
        add(new Formula(2));
        add(new Formula(3));
        assertEquals("23", bare.interpretObject(scope));
        assertEquals("23", bare.interpretObjectForLuno(scope));
        list.getValue().clear();
        add(new Formula(2));
        add(new Formula("007"));
        assertEquals("2 007", bare.interpretObject(scope));
        assertEquals("2 007", bare.interpretObjectForLuno(scope));
    }

    @Test
    public void bareListLookupUsesTheRawListName() {
        list.setName("1.0");
        sprite.addUserList(new UserList("1"));
        add(new Formula(2));

        assertEquals("2", bareList().interpretObject(scope));
        assertEquals(2.0, bareList().interpretObjectForLuno(scope));
    }

    @Test
    public void bareMissingListKeepsThePocketCodeFallback() {
        sprite.getUserLists().clear();

        assertEquals(0.0, bareList().interpretObjectForLuno(scope));
        assertEquals(0.0, bareList().interpretObjectForLuno(null));
    }

    private void add(Formula formula) {
        add(list, formula);
    }

    private void add(UserList target, Formula formula) {
        AddItemToUserListAction action = new AddItemToUserListAction();
        action.setScope(scope);
        action.setUserList(target);
        action.setFormulaItemToAdd(formula);
        action.act(1f);
    }

    private Formula getItem(int index) {
        return getItem(list, index);
    }

    private Formula getItem(UserList target, int index) {
        return new Formula(new FormulaElement(FUNCTION, Functions.GET_ITEM.name(), null,
                new FormulaElement(NUMBER, Integer.toString(index), null),
                new FormulaElement(STRING, target.getName(), null)));
    }

    private Formula bareList() {
        return new Formula(new FormulaElement(USER_LIST, list.getName(), null));
    }

    private Formula randomItem() {
        return new Formula(new FormulaElement(FUNCTION, Functions.LIST_RANDOM_ITEM.name(), null,
                new FormulaElement(USER_LIST, list.getName(), null), null));
    }
}
