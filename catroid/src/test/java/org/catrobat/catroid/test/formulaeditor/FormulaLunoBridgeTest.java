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
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.Operators;
import org.catrobat.catroid.utils.lunoscript.LunoValue;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FormulaLunoBridgeTest {
    private final Scope scope = new Scope(null, new Sprite("sprite"), null);

    @Test
    public void numberLiteralIsPassedAsALunoNumber() {
        Formula formula = new Formula(new FormulaElement(ElementType.NUMBER, "1.50", null));

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.Number);
        assertEquals(1.5, ((LunoValue.Number) argument).getValue(), 0.0);
    }

    @Test
    public void explicitNumericStringIsPassedAsALunoString() {
        Formula formula = new Formula(new FormulaElement(ElementType.STRING, "1.50", null));

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.String);
        assertEquals("1.50", ((LunoValue.String) argument).getValue());
    }

    @Test
    public void bracketsPreserveTheNumberArgumentType() {
        Formula formula = new Formula(new FormulaElement(ElementType.BRACKET, null, null, null,
                new FormulaElement(ElementType.NUMBER, "1.50", null)));

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.Number);
        assertEquals(1.5, ((LunoValue.Number) argument).getValue(), 0.0);
    }

    @Test
    public void bracketsPreserveTheExplicitStringArgumentType() {
        Formula formula = new Formula(new FormulaElement(ElementType.BRACKET, null, null, null,
                new FormulaElement(ElementType.STRING, "1.50", null)));

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.String);
        assertEquals("1.50", ((LunoValue.String) argument).getValue());
    }

    @Test
    public void numericTextReturnedByJoinIsStillALunoString() {
        Formula formula = new Formula(new FormulaElement(ElementType.FUNCTION, Functions.JOIN.name(), null,
                new FormulaElement(ElementType.STRING, "1", null),
                new FormulaElement(ElementType.STRING, "50", null)));

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.String);
        assertEquals("150", ((LunoValue.String) argument).getValue());
    }

    @Test
    public void arithmeticIsPassedAsALunoNumber() {
        Formula formula = new Formula(new FormulaElement(ElementType.OPERATOR, Operators.PLUS.name(), null,
                new FormulaElement(ElementType.NUMBER, "0.1", null),
                new FormulaElement(ElementType.NUMBER, "0.2", null)));

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.Number);
        assertEquals(0.3, ((LunoValue.Number) argument).getValue(), 0.0);
    }

    @Test
    public void conditionalNumberBranchIsPassedAsALunoNumber() {
        FormulaElement conditional = new FormulaElement(ElementType.FUNCTION, Functions.IF_THEN_ELSE.name(), null,
                new FormulaElement(ElementType.NUMBER, "1", null),
                new FormulaElement(ElementType.NUMBER, "1.50", null));
        conditional.addAdditionalChild(new FormulaElement(ElementType.STRING, "unused", null));
        Formula formula = new Formula(conditional);

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.Number);
        assertEquals(1.5, ((LunoValue.Number) argument).getValue(), 0.0);
    }

    @Test
    public void conditionalStringBranchIsPassedAsALunoString() {
        FormulaElement conditional = new FormulaElement(ElementType.FUNCTION, Functions.IF_THEN_ELSE.name(), null,
                new FormulaElement(ElementType.NUMBER, "0", null),
                new FormulaElement(ElementType.NUMBER, "2", null));
        conditional.addAdditionalChild(new FormulaElement(ElementType.STRING, "1.50", null));
        Formula formula = new Formula(conditional);

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertTrue(argument instanceof LunoValue.String);
        assertEquals("1.50", ((LunoValue.String) argument).getValue());
    }

    @Test
    public void argumentExpressionIsEvaluatedOnlyOnce() {
        AtomicInteger evaluations = new AtomicInteger();
        FormulaElement expression = new FormulaElement(ElementType.FUNCTION, Functions.RAND.name(), null) {
            @Override
            public Object interpretRecursive(Scope scope) {
                return (double) evaluations.incrementAndGet();
            }
        };
        Formula formula = new Formula(expression);

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertEquals(1, evaluations.get());
        assertEquals(1.0, ((LunoValue.Number) argument).getValue(), 0.0);
    }

    @Test
    public void unselectedConditionalBranchIsNotEvaluated() {
        AtomicInteger evaluations = new AtomicInteger();
        FormulaElement unselected = new FormulaElement(ElementType.FUNCTION, Functions.RAND.name(), null) {
            @Override
            public Object interpretRecursive(Scope scope) {
                evaluations.incrementAndGet();
                return 9.0;
            }
        };
        FormulaElement conditional = new FormulaElement(ElementType.FUNCTION, Functions.IF_THEN_ELSE.name(), null,
                new FormulaElement(ElementType.NUMBER, "1", null),
                new FormulaElement(ElementType.NUMBER, "1.50", null));
        conditional.addAdditionalChild(unselected);
        Formula formula = new Formula(conditional);

        LunoValue argument = LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(scope));

        assertEquals(0, evaluations.get());
        assertEquals(1.5, ((LunoValue.Number) argument).getValue(), 0.0);
    }
}
