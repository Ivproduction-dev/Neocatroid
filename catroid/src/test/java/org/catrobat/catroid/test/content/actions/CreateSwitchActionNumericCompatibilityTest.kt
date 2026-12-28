/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 *
 * Licensed under the GNU Affero General Public License, version 3.
 */
package org.catrobat.catroid.test.content.actions

import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.actions.CreateSwitchAction
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Functions
import org.catrobat.catroid.formulaeditor.Operators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateSwitchActionNumericCompatibilityTest {
    private val action = CreateSwitchAction()
    private val scope = Scope(null, Sprite("sprite"), null)
    private val interpretBoolean = CreateSwitchAction::class.java.getDeclaredMethod(
        "interpretSafeBoolean", Formula::class.java, Scope::class.java
    ).apply { isAccessible = true }

    @Test
    fun numberLiteralsAndEquivalentArithmeticKeepNonzeroTruthiness() {
        for (value in listOf("1", "1.0", "2", "-2", "0", "0.0")) {
            val number = literal(ElementType.NUMBER, value)
            val arithmetic = FormulaElement(ElementType.OPERATOR, Operators.PLUS.name, null,
                literal(ElementType.NUMBER, value), literal(ElementType.NUMBER, "0"))
            val expected = value.toDouble() != 0.0

            assertEquals("NUMBER $value", expected, isChecked(Formula(number)))
            assertEquals("$value + 0", expected, isChecked(Formula(arithmetic)))
        }
    }

    @Test
    fun explicitNumericStringsKeepTextTruthiness() {
        assertTrue(isChecked(Formula(literal(ElementType.STRING, "1"))))
        for (value in listOf("1.0", "2", "-2", "0", "0.0")) {
            assertFalse(value, isChecked(Formula(literal(ElementType.STRING, value))))
        }
    }

    @Test
    fun recognizedTextAndJoinResultsKeepTextTruthiness() {
        for (value in listOf("true", "истина", "ДА", "  YES  ")) {
            assertTrue(value, isChecked(Formula(value)))
        }
        val join = FormulaElement(ElementType.FUNCTION, Functions.JOIN.name, null,
            literal(ElementType.STRING, "1"), literal(ElementType.STRING, ".0"))

        assertFalse(isChecked(Formula(join)))
        assertFalse(isChecked(Formula("false")))
        assertFalse(isChecked(null))
    }

    @Test
    fun bracketsAndConditionalBranchesPreserveTheDefaultStateType() {
        val bracket = FormulaElement(ElementType.BRACKET, null, null, null,
            literal(ElementType.NUMBER, "2"))
        val conditional = FormulaElement(ElementType.FUNCTION, Functions.IF_THEN_ELSE.name, null,
            literal(ElementType.NUMBER, "1"), literal(ElementType.NUMBER, "2"))
        conditional.addAdditionalChild(literal(ElementType.STRING, "2"))

        assertTrue(isChecked(Formula(bracket)))
        assertTrue(isChecked(Formula(conditional)))
        conditional.leftChild.value = "0"
        assertFalse(isChecked(Formula(conditional)))
    }

    private fun isChecked(formula: Formula?): Boolean = interpretBoolean.invoke(action, formula, scope) as Boolean

    private fun literal(type: ElementType, value: String) = FormulaElement(type, value, null)
}
