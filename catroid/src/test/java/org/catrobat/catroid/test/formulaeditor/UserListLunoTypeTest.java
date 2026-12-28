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
import org.catrobat.catroid.content.actions.ClearUserListAction;
import org.catrobat.catroid.content.actions.DeleteItemOfUserListAction;
import org.catrobat.catroid.content.actions.InsertItemIntoUserListAction;
import org.catrobat.catroid.content.actions.ReplaceItemInUserListAction;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.Operators;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.utils.lunoscript.LunoValue;
import org.junit.Test;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.BRACKET;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.OPERATOR;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.STRING;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class UserListLunoTypeTest {
    private final Sprite sprite = new Sprite("sprite");
    private final Scope scope = new Scope(null, sprite, null);
    private final UserList list = new UserList("items");

    public UserListLunoTypeTest() {
        sprite.addUserList(list);
    }

    @Test
    public void addPreservesNumberAndExplicitStringWithoutChangingPocketCodeValues() {
        add(new Formula(2));
        add(new Formula("007"));

        assertEquals(Arrays.asList("2", "007"), list.getValue());
        assertEquals("2", item(new Formula(1)).interpretObject(scope));
        assertEquals("007", item(new Formula(2)).interpretObject(scope));
        LunoValue number = LunoValue.Companion.fromKotlin(item(new Formula(1)).interpretObjectForLuno(scope));
        LunoValue text = LunoValue.Companion.fromKotlin(item(new Formula(2)).interpretObjectForLuno(scope));
        assertTrue(number instanceof LunoValue.Number);
        assertEquals(2.0, ((LunoValue.Number) number).getValue(), 0.0);
        assertTrue(text instanceof LunoValue.String);
        assertEquals("007", ((LunoValue.String) text).getValue());
    }

    @Test
    public void bracketsConditionalsAndArithmeticKeepTheirSelectedType() {
        add(new Formula(new FormulaElement(BRACKET, null, null, null,
                new FormulaElement(NUMBER, "2", null))));
        FormulaElement conditional = new FormulaElement(FUNCTION, Functions.IF_THEN_ELSE.name(), null,
                new FormulaElement(NUMBER, "0", null), new FormulaElement(NUMBER, "9", null));
        conditional.addAdditionalChild(new FormulaElement(STRING, "007", null));
        add(new Formula(conditional));
        add(new Formula(new FormulaElement(OPERATOR, Operators.PLUS.name(), null,
                new FormulaElement(NUMBER, "2", null), new FormulaElement(NUMBER, "3", null))));

        assertEquals(Arrays.asList("2", "007", 5.0), list.getValue());
        assertEquals(2.0, item(new Formula(1)).interpretObjectForLuno(scope));
        assertEquals("007", item(new Formula(2)).interpretObjectForLuno(scope));
        assertEquals(5.0, item(new Formula(3)).interpretObjectForLuno(scope));
    }

    @Test
    public void listItemCanBeAddedAgainWithoutLosingItsNumberType() {
        add(new Formula(2));

        add(item(new Formula(1)));

        assertEquals(Arrays.asList("2", "2"), list.getValue());
        assertEquals(2.0, item(new Formula(2)).interpretObjectForLuno(scope));
    }

    @Test
    public void conditionalNumberBranchStaysLexicalUntilTheLunoBoundary() {
        FormulaElement conditional = new FormulaElement(FUNCTION, Functions.IF_THEN_ELSE.name(), null,
                new FormulaElement(NUMBER, "1", null), new FormulaElement(NUMBER, "2", null));
        conditional.addAdditionalChild(new FormulaElement(STRING, "007", null));

        add(new Formula(conditional));

        assertEquals("2", list.getValue().get(0));
        assertEquals("2", item(new Formula(1)).interpretObject(scope));
        assertEquals(2.0, item(new Formula(1)).interpretObjectForLuno(scope));
    }

    @Test
    public void replaceActionCanReplaceTheSameTextWithANumberAndBack() {
        add(new Formula("2"));
        ReplaceItemInUserListAction replace = new ReplaceItemInUserListAction();
        replace.setScope(scope);
        replace.setUserList(list);
        replace.setFormulaIndexToReplace(new Formula(1));
        replace.setFormulaItemToInsert(new Formula(2));
        replace.act(1f);
        assertEquals(2.0, item(new Formula(1)).interpretObjectForLuno(scope));
        replace = new ReplaceItemInUserListAction();
        replace.setScope(scope);
        replace.setUserList(list);
        replace.setFormulaIndexToReplace(new Formula(1));
        replace.setFormulaItemToInsert(new Formula("2"));

        replace.act(1f);

        assertEquals("2", list.getValue().get(0));
        assertEquals("2", item(new Formula(1)).interpretObjectForLuno(scope));
    }

    @Test
    public void insertReplaceAndDeleteKeepTypesAtTheirNewIndices() {
        add(new Formula(2));
        add(new Formula("007"));
        InsertItemIntoUserListAction insert = new InsertItemIntoUserListAction();
        insert.setScope(scope);
        insert.setUserList(list);
        insert.setFormulaIndexToInsert(new Formula(1));
        insert.setFormulaItemToInsert(new Formula(5));
        insert.act(1f);
        ReplaceItemInUserListAction replace = new ReplaceItemInUserListAction();
        replace.setScope(scope);
        replace.setUserList(list);
        replace.setFormulaIndexToReplace(new Formula(2));
        replace.setFormulaItemToInsert(new Formula("2"));
        replace.act(1f);
        DeleteItemOfUserListAction delete = new DeleteItemOfUserListAction();
        delete.setScope(scope);
        delete.setUserList(list);
        delete.setFormulaIndexToDelete(new Formula(2));

        delete.act(1f);

        assertEquals(Arrays.asList("5", "007"), list.getValue());
        assertEquals(5.0, item(new Formula(1)).interpretObjectForLuno(scope));
        assertEquals("007", item(new Formula(2)).interpretObjectForLuno(scope));
    }

    @Test
    public void clearDoesNotLeaveANumericTypeAtAReusedIndex() {
        add(new Formula(2));
        ClearUserListAction clear = new ClearUserListAction();
        clear.setUserList(list);
        clear.act(1f);

        add(new Formula("007"));

        assertEquals("007", item(new Formula(1)).interpretObjectForLuno(scope));
    }

    @Test
    public void conditionalEvaluatesTheConditionAndSelectedBranchOnlyOnce() {
        AtomicInteger conditions = new AtomicInteger();
        AtomicInteger selected = new AtomicInteger();
        AtomicInteger unselected = new AtomicInteger();
        FormulaElement conditional = new FormulaElement(FUNCTION, Functions.IF_THEN_ELSE.name(), null,
                counting(conditions), counting(selected));
        conditional.addAdditionalChild(counting(unselected));

        add(new Formula(conditional));

        assertEquals(1, conditions.get());
        assertEquals(1, selected.get());
        assertEquals(0, unselected.get());
        assertEquals(1.0, item(new Formula(1)).interpretObjectForLuno(scope));
    }

    @Test
    public void listItemEvaluatesItsIndexOnlyOnce() {
        add(new Formula(2));
        add(new Formula("007"));
        AtomicInteger evaluations = new AtomicInteger();

        Object argument = item(new Formula(counting(evaluations))).interpretObjectForLuno(scope);

        assertEquals(1, evaluations.get());
        assertEquals(2.0, argument);
    }

    @Test
    public void missingListAndInvalidIndicesRemainEmptyStrings() {
        add(new Formula(2));

        assertEquals("", item(new Formula(0)).interpretObjectForLuno(scope));
        assertEquals("", item(new Formula(2)).interpretObjectForLuno(scope));
        assertEquals("", item(new Formula("invalid")).interpretObjectForLuno(scope));
        sprite.getUserLists().clear();
        assertEquals("", item(new Formula(1)).interpretObjectForLuno(scope));
    }

    @Test
    public void listLookupUsesTheUntrimmedListName() {
        list.setName("1.0");
        add(new Formula(2));

        assertEquals("2", item(new Formula(1)).interpretObject(scope));
        assertEquals(2.0, item(new Formula(1)).interpretObjectForLuno(scope));
    }

    private void add(Formula formula) {
        AddItemToUserListAction action = new AddItemToUserListAction();
        action.setScope(scope);
        action.setUserList(list);
        action.setFormulaItemToAdd(formula);
        action.act(1f);
    }

    private Formula item(Formula index) {
        return new Formula(new FormulaElement(FUNCTION, Functions.LIST_ITEM.name(), null,
                index.getRoot(), new FormulaElement(USER_LIST, list.getName(), null)));
    }

    private FormulaElement counting(AtomicInteger evaluations) {
        return new FormulaElement(FUNCTION, Functions.RAND.name(), null) {
            @Override
            public Object interpretRecursive(Scope ignored) {
                return (double) evaluations.incrementAndGet();
            }
        };
    }
}
