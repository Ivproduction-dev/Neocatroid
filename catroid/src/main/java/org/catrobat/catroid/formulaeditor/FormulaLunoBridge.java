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
package org.catrobat.catroid.formulaeditor;

import org.catrobat.catroid.content.Scope;

import static org.catrobat.catroid.formulaeditor.common.Conversions.convertArgumentToDouble;
import static org.catrobat.catroid.formulaeditor.common.FormulaElementOperations.normalizeDegeneratedDoubleValues;

final class FormulaLunoBridge {
    private FormulaLunoBridge() {
    }

    static Object interpretArgument(FormulaElement element, Scope scope) {
        switch (element.getElementType()) {
            case NUMBER:
                Object literal = element.interpretRecursive(scope);
                try {
                    return normalizeDegeneratedDoubleValues(Double.valueOf(String.valueOf(literal)));
                } catch (NumberFormatException exception) {
                    return literal;
                }
            case BRACKET:
                FormulaElement child = element.additionalChildren.isEmpty() ? element.rightChild
                        : element.additionalChildren.get(element.additionalChildren.size() - 1);
                return child != null ? interpretArgument(child, scope) : 0.0;
            case FUNCTION:
                if (Functions.getFunctionByValue(element.getValue()) == Functions.IF_THEN_ELSE) {
                    Double condition = convertArgumentToDouble(element.leftChild != null
                            ? element.leftChild.interpretRecursive(scope) : null);
                    if (condition == null || condition.isNaN()) return Double.NaN;
                    FormulaElement branch = condition != 0 ? element.rightChild
                            : (element.additionalChildren.isEmpty() ? null : element.additionalChildren.get(0));
                    return branch != null ? interpretArgument(branch, scope) : 0.0;
                }
                break;
            default:
                break;
        }
        return element.interpretRecursive(scope);
    }
}
