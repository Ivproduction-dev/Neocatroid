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
import org.junit.Test;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.STRING;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;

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

    private void add(Formula formula) {
        AddItemToUserListAction action = new AddItemToUserListAction();
        action.setScope(scope);
        action.setUserList(list);
        action.setFormulaItemToAdd(formula);
        action.act(1f);
    }

    private Formula getItem(int index) {
        return new Formula(new FormulaElement(FUNCTION, Functions.GET_ITEM.name(), null,
                new FormulaElement(NUMBER, Integer.toString(index), null),
                new FormulaElement(STRING, list.getName(), null)));
    }

    private Formula randomItem() {
        return new Formula(new FormulaElement(FUNCTION, Functions.LIST_RANDOM_ITEM.name(), null,
                new FormulaElement(USER_LIST, list.getName(), null), null));
    }
}
