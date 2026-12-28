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
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.formulaeditor.common.FormulaElementOperations;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;

@RunWith(Parameterized.class)
public class PocketCodeListComparisonCompatibilityTest {
    @Parameterized.Parameter
    public Object stored;
    @Parameterized.Parameter(1)
    public Object needle;
    @Parameterized.Parameter(2)
    public boolean expected;

    private Scope scope;

    @Parameterized.Parameters(name = "{index}: {0} equals {1}: {2}")
    public static Object[][] cases() {
        return new Object[][] {
                {true, 1.0, true}, {1.0, true, true},
                {true, "1", true}, {"1", true, true},
                {true, "1.0", true}, {"1.0", true, true},
                {1.0, "1", true}, {"1", 1.0, true},
                {1, "1.0", true}, {"1.0", 1, true},
                {false, 0.0, true}, {0.0, false, true},
                {false, "0", true}, {"0", false, true},
                {false, -0.0, true}, {-0.0, false, true},
                {true, false, false}, {false, true, false},
                {true, "true", false}, {"true", true, false},
                {"abc", "abc", true}, {"abc", "ABC", false},
                {Double.NaN, "NaN", true}, {"NaN", Double.NaN, true},
                {"01", "1.0", true}, {"", 0.0, false}
        };
    }

    @Before
    public void setUp() {
        Sprite sprite = new Sprite("sprite");
        sprite.addUserList(new UserList("items", new ArrayList<>(Arrays.asList("sentinel", stored, stored))));
        sprite.addUserVariable(new UserVariable("needle", needle));
        scope = new Scope(null, sprite, null);
    }

    @Test
    public void equalityNormalizesBooleanAndNumericValues() {
        boolean actual = FormulaElementOperations.interpretOperatorEqual(stored, needle);

        assertEquals(expected, actual);
    }

    @Test
    public void containsUsesTheSameEqualityAsTheOperator() {
        FormulaElement expression = new FormulaElement(ElementType.FUNCTION, Functions.CONTAINS.name(), null,
                new FormulaElement(ElementType.USER_LIST, "items", null),
                new FormulaElement(ElementType.USER_VARIABLE, "needle", null));

        Object actual = expression.interpretRecursive(scope);

        assertEquals(expected ? 1.0 : 0.0, actual);
    }

    @Test
    public void indexOfItemReturnsTheFirstNumericallyEquivalentItem() {
        FormulaElement expression = new FormulaElement(ElementType.FUNCTION, Functions.INDEX_OF_ITEM.name(), null,
                new FormulaElement(ElementType.USER_VARIABLE, "needle", null),
                new FormulaElement(ElementType.USER_LIST, "items", null));

        Object actual = expression.interpretRecursive(scope);

        assertEquals(expected ? 2.0 : 0.0, actual);
    }
}
