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
import org.catrobat.catroid.formulaeditor.Operators;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import static org.junit.Assert.assertEquals;

@RunWith(Parameterized.class)
public class PocketCodeArithmeticCompatibilityTest {
    @Parameterized.Parameter
    public Operators operator;
    @Parameterized.Parameter(1)
    public FormulaElement left;
    @Parameterized.Parameter(2)
    public FormulaElement right;
    @Parameterized.Parameter(3)
    public double expected;

    @Parameterized.Parameters(name = "{index}: {0} = {3}")
    public static Object[][] cases() {
        return new Object[][] {
                {Operators.PLUS, number("1"), number("2"), 3.0},
                {Operators.PLUS, text("1"), number("2"), 3.0},
                {Operators.PLUS, number("1"), text("2"), 3.0},
                {Operators.PLUS, text("1"), text("2"), 3.0},
                {Operators.PLUS, text("abc"), text("def"), Double.NaN},
                {Operators.PLUS, number("5"), text("abc"), Double.NaN},
                {Operators.PLUS, text(""), number("5"), Double.NaN},
                {Operators.PLUS, number("0.1"), number("0.2"), 0.3},
                {Operators.MINUS, number("0.3"), number("0.1"), 0.2},
                {Operators.MULT, number("0.1"), number("0.2"), 0.02},
                {Operators.DIVIDE, number("0.3"), number("0.1"), 3.0},
                {Operators.DIVIDE, number("1"), number("3"), 1.0 / 3.0},
                {Operators.DIVIDE, number("1"), number("0"), Double.NaN},
                {Operators.DIVIDE, number("0"), number("0"), Double.NaN},
                {Operators.DIVIDE, number("1"), number("-0.0"), Double.NaN},
                {Operators.MINUS, text("abc"), number("5"), Double.NaN},
                {Operators.MULT, text("abc"), number("0"), Double.NaN},
                {Operators.DIVIDE, text("abc"), number("5"), Double.NaN},
                {Operators.POW, text("abc"), number("0"), Double.NaN},
                {Operators.PLUS, number("NaN"), number("5"), Double.NaN},
                {Operators.MINUS, number("5"), number("NaN"), Double.NaN},
                {Operators.MULT, number("NaN"), number("0"), Double.NaN},
                {Operators.DIVIDE, number("5"), number("NaN"), Double.NaN},
                {Operators.PLUS, number("1.7976931348623157E308"), number("1.7976931348623157E308"),
                        Double.MAX_VALUE},
                {Operators.MINUS, number("-1.7976931348623157E308"), number("1.7976931348623157E308"),
                        -Double.MAX_VALUE},
                {Operators.MULT, number("1.7976931348623157E308"), number("2"), Double.MAX_VALUE},
                {Operators.DIVIDE, number("-1.7976931348623157E308"), number("0.1"), -Double.MAX_VALUE},
                {Operators.PLUS, number("Infinity"), number("5"), 5.0},
                {Operators.DIVIDE, number("5"), number("Infinity"), Double.NaN},
                {Operators.GREATER_THAN, number("NaN"), number("5"), 1.0},
                {Operators.SMALLER_THAN, number("5"), number("NaN"), 1.0},
                {Operators.SMALLER_THAN, number("-0.0"), number("0.0"), 1.0},
                {Operators.LOGICAL_AND, number("NaN"), number("1"), 1.0}
        };
    }

    @Test
    public void interpretsArithmeticLikePocketCode() {
        Scope scope = new Scope(null, new Sprite("sprite"), null);
        FormulaElement expression = new FormulaElement(ElementType.OPERATOR, operator.name(), null, left, right);

        Object actual = expression.interpretRecursive(scope);

        assertEquals(expected, (Double) actual, 0.0);
    }

    private static FormulaElement number(String value) {
        return new FormulaElement(ElementType.NUMBER, value, null);
    }

    private static FormulaElement text(String value) {
        return new FormulaElement(ElementType.STRING, value, null);
    }
}
