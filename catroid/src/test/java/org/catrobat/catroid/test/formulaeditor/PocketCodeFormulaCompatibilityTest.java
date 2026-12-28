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
import org.catrobat.catroid.formulaeditor.InternFormulaParser;
import org.catrobat.catroid.formulaeditor.InternToken;
import org.catrobat.catroid.formulaeditor.InternTokenType;
import org.catrobat.catroid.formulaeditor.InterpretationException;
import org.catrobat.catroid.formulaeditor.Operators;
import org.catrobat.catroid.formulaeditor.UserList;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class PocketCodeFormulaCompatibilityTest {
    private final Scope scope = new Scope(null, new Sprite("sprite"), null);

    @Test
    public void numberKeepsItsLexicalRepresentation() {
        FormulaElement literal = number("1.50");

        Object actual = literal.interpretRecursive(scope);

        assertEquals("1.50", actual);
    }

    @Test
    public void letterCanReadTheDecimalPointOfANumber() {
        FormulaElement expression = function(Functions.LETTER, number("2"), number("1.50"));

        Object actual = expression.interpretRecursive(scope);

        assertEquals(".", actual);
    }

    @Test
    public void letterCanReadTheTrailingZeroOfANumber() {
        FormulaElement expression = function(Functions.LETTER, number("4"), number("1.50"));

        Object actual = expression.interpretRecursive(scope);

        assertEquals("0", actual);
    }

    @Test
    public void subtextKeepsTheLexicalNumberText() {
        FormulaElement expression = function(Functions.SUBTEXT, number("1"), number("4"));
        expression.addAdditionalChild(number("1.50"));

        Object actual = expression.interpretRecursive(scope);

        assertEquals("1.50", actual);
    }

    @Test
    public void lengthCountsTheLiteralDigitsWithoutScientificNotation() {
        FormulaElement expression = function(Functions.LENGTH, number("10000000"), null);

        Object actual = expression.interpretRecursive(scope);

        assertEquals(8.0, actual);
    }

    @Test
    public void numberInterpretationAsStringDoesNotIntroduceScientificNotation() throws InterpretationException {
        Formula formula = new Formula(number("10000000"));

        String actual = formula.interpretString(scope);

        assertEquals("10000000", actual);
    }

    @Test
    public void neoRgbToHexStillAcceptsNumberLiterals() {
        FormulaElement expression = function(Functions.RGB_TO_HEX, number("255"), number("128"));
        expression.addAdditionalChild(number("0"));

        Object actual = expression.interpretRecursive(scope);

        assertEquals("#FF8000", actual);
    }

    @Test
    public void neoListSliceStillAcceptsNumberLiterals() {
        Sprite sprite = new Sprite("sprite");
        sprite.addUserList(new UserList("items", new ArrayList<>(Arrays.asList("first", "second", "third"))));
        Scope listScope = new Scope(null, sprite, null);
        FormulaElement expression = function(Functions.LIST_SLICE,
                new FormulaElement(ElementType.USER_LIST, "items", null), number("2"));
        expression.addAdditionalChild(number("3"));

        Object actual = expression.interpretRecursive(listScope);

        assertEquals("second,third", actual);
    }

    @Test
    public void stringKeepsConsecutiveDots() {
        FormulaElement expression = new FormulaElement(ElementType.STRING, "a..b", null);

        Object actual = expression.interpretRecursive(scope);

        assertEquals("a..b", actual);
    }

    @Test
    public void constantStringCacheKeepsConsecutiveDotsAfterAnEdit() throws InterpretationException {
        Formula formula = new Formula("before");
        formula.interpretString(scope);
        formula.getRoot().replaceElement(ElementType.STRING, "a..b");

        String actual = formula.interpretString(scope);

        assertEquals("a..b", actual);
    }

    @Test
    public void constructorStringCacheUsesTheSameFormattingAsTheEvaluator() throws InterpretationException {
        Formula formula = new Formula("1.0");

        String actual = formula.interpretString(scope);

        assertEquals("1", actual);
    }

    @Test
    public void constructorUnaryNumberCacheClampsNegativeInfinity() throws InterpretationException {
        Formula formula = new Formula(Double.NEGATIVE_INFINITY);

        Double actual = formula.interpretDouble(scope);

        assertEquals(-Double.MAX_VALUE, actual, 0.0);
    }

    @Test
    public void editedUnaryNumberCacheClampsNegativeInfinity() throws InterpretationException {
        Formula formula = new Formula(-1);
        formula.interpretDouble(scope);
        formula.getRoot().rightChild.replaceElement(ElementType.NUMBER, "Infinity");

        Double actual = formula.interpretDouble(scope);

        assertEquals(-Double.MAX_VALUE, actual, 0.0);
    }

    @Test
    public void joinStillConcatenatesText() {
        FormulaElement expression = function(Functions.JOIN,
                new FormulaElement(ElementType.STRING, "a..", null),
                new FormulaElement(ElementType.STRING, "b", null));

        Object actual = expression.interpretRecursive(scope);

        assertEquals("a..b", actual);
    }

    @Test
    public void join3StillConcatenatesText() {
        FormulaElement expression = function(Functions.JOIN3,
                new FormulaElement(ElementType.STRING, "a", null),
                new FormulaElement(ElementType.STRING, "..", null));
        expression.addAdditionalChild(new FormulaElement(ElementType.STRING, "b", null));

        Object actual = expression.interpretRecursive(scope);

        assertEquals("a..b", actual);
    }

    @Test
    public void arithmeticDoesNotRequireASpriteScope() {
        FormulaElement expression = new FormulaElement(ElementType.OPERATOR, Operators.PLUS.name(), null,
                number("1"), number("2"));

        Object actual = expression.interpretRecursive(null);

        assertEquals(3.0, actual);
    }

    @Test(expected = InterpretationException.class)
    public void nonNumericStringCannotBeInterpretedAsDouble() throws InterpretationException {
        Formula formula = new Formula("abc");

        formula.interpretDouble(scope);
    }

    @Test(expected = InterpretationException.class)
    public void malformedNumberCannotBeHiddenByTheConstantCache() throws InterpretationException {
        Formula formula = new Formula(number("abc"));

        formula.interpretDouble(scope);
    }

    @Test(expected = InterpretationException.class)
    public void invalidArithmeticCannotBeInterpretedAsDouble() throws InterpretationException {
        FormulaElement division = new FormulaElement(ElementType.OPERATOR, Operators.DIVIDE.name(), null,
                number("0"), number("0"));
        Formula formula = new Formula(new FormulaElement(ElementType.OPERATOR, Operators.PLUS.name(), null,
                division, number("5")));

        formula.interpretDouble(scope);
    }

    @Test
    public void notEqualBindsMoreTightlyThanEqual() {
        FormulaElement expression = new InternFormulaParser(Arrays.asList(
                new InternToken(InternTokenType.NUMBER, "0"),
                new InternToken(InternTokenType.OPERATOR, Operators.EQUAL.name()),
                new InternToken(InternTokenType.NUMBER, "2"),
                new InternToken(InternTokenType.OPERATOR, Operators.NOT_EQUAL.name()),
                new InternToken(InternTokenType.NUMBER, "3"))).parseFormula(scope);
        assertNotNull(expression);

        Object actual = expression.interpretRecursive(scope);

        assertEquals(0.0, actual);
    }

    @Test
    public void notEqualHasTheSamePrecedenceAsTheRelationalOperators() {
        FormulaElement expression = new InternFormulaParser(Arrays.asList(
                new InternToken(InternTokenType.NUMBER, "1"),
                new InternToken(InternTokenType.OPERATOR, Operators.NOT_EQUAL.name()),
                new InternToken(InternTokenType.NUMBER, "2"),
                new InternToken(InternTokenType.OPERATOR, Operators.SMALLER_THAN.name()),
                new InternToken(InternTokenType.NUMBER, "1"))).parseFormula(scope);
        assertNotNull(expression);

        Object actual = expression.interpretRecursive(scope);

        assertEquals(0.0, actual);
    }

    private static FormulaElement number(String value) {
        return new FormulaElement(ElementType.NUMBER, value, null);
    }

    private static FormulaElement function(Functions function, FormulaElement first, FormulaElement second) {
        return new FormulaElement(ElementType.FUNCTION, function.name(), null, first, second);
    }
}
