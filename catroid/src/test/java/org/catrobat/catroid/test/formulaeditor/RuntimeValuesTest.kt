package org.catrobat.catroid.test.formulaeditor

import org.catrobat.catroid.formulaeditor.UserVariable
import org.catrobat.catroid.formulaeditor.UserList
import org.catrobat.catroid.formulaeditor.common.FormulaElementOperations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RuntimeValuesTest {
    @Test fun cloneDataUsesOriginalDeviceKeysAndIndependentStorage() {
        val list = UserList("letters")
        list.addListItem("a")
        val copy = list.copyForClone()
        copy.addListItem("b")
        assertEquals(list.deviceKey, copy.deviceKey)
        assertEquals(listOf("a"), list.value)
        val score = UserVariable("score", 10.0)
        val clonedScore = score.copyForClone()
        clonedScore.value = 20.0
        assertEquals(score.deviceKey, clonedScore.deviceKey)
        assertEquals(10.0, score.value)
    }

    @Test fun listSearchPreservesTextAndNumericEquality() {
        val items = listOf("cat", 2, "0x1.8p1", Double.NaN, -0.0, " 1.5e2 ")
        for (value in listOf("cat", "CAT", "2.00", 3.0, "NaN", 0.0, 150.0, "nothing")) {
            val expected = items.any { item ->
                try {
                    FormulaElementOperations.equalsDoubleIEEE754(item.toString().toDouble(), value.toString().toDouble())
                } catch (e: NumberFormatException) {
                    item.toString() == value.toString()
                }
            }
            assertEquals(value.toString(), expected, FormulaElementOperations.listContains(items, value))
        }
    }

    @Test fun variableEventsKeepTheirOriginalName() {
        val variable = UserVariable("a")
        val first = variable.changedEventId()
        variable.value = 1.0
        assertSame(first, variable.changedEventId())
        variable.name = "b"
        assertEquals("a", first.variableName)
        assertEquals("b", variable.changedEventId().variableName)
    }
}
