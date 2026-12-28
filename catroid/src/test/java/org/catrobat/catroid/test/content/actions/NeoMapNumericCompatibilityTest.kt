/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 *
 * Licensed under the GNU Affero General Public License, version 3.
 */
package org.catrobat.catroid.test.content.actions

import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.actions.ChangeVariableAction
import org.catrobat.catroid.content.actions.MapCreateAction
import org.catrobat.catroid.content.actions.MapGetAction
import org.catrobat.catroid.content.actions.MapSetAction
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType
import org.catrobat.catroid.formulaeditor.Functions
import org.catrobat.catroid.formulaeditor.Operators
import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.test.MockUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NeoMapNumericCompatibilityTest {
    private val scope = Scope(null, Sprite("sprite"), null)
    private var previousProject: Project? = null

    @Before
    fun setUp() {
        MockUtil.mockContextForProject()
        previousProject = ProjectManager.getInstance().currentProject
        ProjectManager.getInstance().currentProject = Project()
    }

    @After
    fun tearDown() {
        ProjectManager.getInstance().currentProject = previousProject
    }

    @Test
    fun numberLiteralSurvivesTheMapRoundTripAndCanBeIncremented() {
        assertMapRoundTrip(Formula(literal(ElementType.NUMBER, "10")), 10.0, 11.0)
    }

    @Test
    fun arithmeticSurvivesTheMapRoundTripAndCanBeIncremented() {
        val sum = FormulaElement(ElementType.OPERATOR, Operators.PLUS.name, null,
            literal(ElementType.NUMBER, "10"), literal(ElementType.NUMBER, "0"))

        assertMapRoundTrip(Formula(sum), 10.0, 11.0)
    }

    @Test
    fun bracketedNumberSurvivesTheMapRoundTripAndCanBeIncremented() {
        val bracket = FormulaElement(ElementType.BRACKET, null, null, null,
            literal(ElementType.NUMBER, "10.0"))

        assertMapRoundTrip(Formula(bracket), 10.0, 11.0)
    }

    @Test
    fun explicitNumericStringStaysAStringThroughTheMapRoundTrip() {
        assertMapRoundTrip(Formula(literal(ElementType.STRING, "10")), "10", "10")
    }

    @Test
    fun numericTextProducedByJoinStaysAStringThroughTheMapRoundTrip() {
        val join = FormulaElement(ElementType.FUNCTION, Functions.JOIN.name, null,
            literal(ElementType.STRING, "1"), literal(ElementType.STRING, "0"))

        assertMapRoundTrip(Formula(join), "10", "10")
    }

    @Test
    fun conditionalBranchesKeepTheirNumericOrExplicitStringType() {
        val conditional = FormulaElement(ElementType.FUNCTION, Functions.IF_THEN_ELSE.name, null,
            literal(ElementType.NUMBER, "1"), literal(ElementType.NUMBER, "10"))
        conditional.addAdditionalChild(literal(ElementType.STRING, "10"))
        assertMapRoundTrip(Formula(conditional), 10.0, 11.0)

        conditional.leftChild.value = "0"
        assertMapRoundTrip(Formula(conditional), "10", "10")
    }

    private fun assertMapRoundTrip(formula: Formula, storedValue: Any, changedValue: Any) {
        val mapVariable = UserVariable("map")
        val destination = UserVariable("value")
        val create = MapCreateAction().apply {
            scope = this@NeoMapNumericCompatibilityTest.scope
            userVariable = mapVariable
        }
        val set = MapSetAction().apply {
            scope = this@NeoMapNumericCompatibilityTest.scope
            userVariable = mapVariable
            keyFormula = Formula("key")
            valueFormula = formula
        }
        val get = MapGetAction().apply {
            scope = this@NeoMapNumericCompatibilityTest.scope
            userVariable = mapVariable
            destVariable = destination
            keyFormula = Formula("key")
        }
        val change = ChangeVariableAction().apply {
            scope = this@NeoMapNumericCompatibilityTest.scope
            userVariable = destination
            changeVariable = Formula(1)
        }

        assertTrue(create.act(1f))
        assertTrue(set.act(1f))
        assertEquals(storedValue, (mapVariable.value as Map<*, *>)["key"])
        assertTrue(get.act(1f))
        assertEquals(storedValue, destination.value)
        assertTrue(change.act(1f))
        assertEquals(changedValue, destination.value)
    }

    private fun literal(type: ElementType, value: String) = FormulaElement(type, value, null)
}
