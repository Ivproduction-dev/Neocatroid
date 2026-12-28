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
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import static org.junit.Assert.assertEquals;

@RunWith(Parameterized.class)
public class PocketCodeNumericFunctionCompatibilityTest {
    @Parameterized.Parameter
    public Functions function;
    @Parameterized.Parameter(1)
    public String first;
    @Parameterized.Parameter(2)
    public String second;
    @Parameterized.Parameter(3)
    public double expected;

    @Parameterized.Parameters(name = "{0}({1}, {2}) = {3}")
    public static Object[][] cases() {
        return new Object[][] {
                {Functions.COS, "abc", null, 0.0},
                {Functions.COS, "", null, 0.0},
                {Functions.COS, "0", null, 1.0},
                {Functions.COS, "NaN", null, Double.NaN},
                {Functions.LN, "abc", null, 0.0},
                {Functions.LOG, "abc", null, 0.0},
                {Functions.MAX, "5", "abc", 0.0},
                {Functions.MAX, "abc", "5", 0.0},
                {Functions.MIN, "-5", "abc", 0.0},
                {Functions.POWER, "5", "abc", 0.0},
                {Functions.POWER, "abc", "0", 0.0},
                {Functions.ROUNDTO, "5", "abc", 0.0},
                {Functions.RAND, "5", "abc", 0.0},
                {Functions.RAND, "3", "3", 3.0},
                {Functions.PI, null, null, Math.PI},
                {Functions.TRUE, null, null, 1.0},
                {Functions.FALSE, null, null, 0.0},
                {Functions.EXP, "1000", null, Double.MAX_VALUE},
                {Functions.LN, "0", null, -Double.MAX_VALUE},
                {Functions.SQRT, "-1", null, Double.NaN}
        };
    }

    @Test
    public void rejectsInvalidFunctionArgumentsWithoutReplacingThemWithZero() {
        Scope scope = new Scope(null, new Sprite("sprite"), null);
        FormulaElement expression = new FormulaElement(ElementType.FUNCTION, function.name(), null,
                argument(first), argument(second));

        Object actual = expression.interpretRecursive(scope);

        assertEquals(expected, (Double) actual, 0.0);
    }

    private static FormulaElement argument(String value) {
        return value == null ? null : new FormulaElement(ElementType.STRING, value, null);
    }
}
