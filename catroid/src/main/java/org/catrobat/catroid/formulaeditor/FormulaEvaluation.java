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

import java.io.Serializable;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.catrobat.catroid.formulaeditor.common.Conversions.convertArgumentToDouble;
import static org.catrobat.catroid.formulaeditor.common.FormulaElementOperations.normalizeDegeneratedDoubleValues;
import static org.catrobat.catroid.formulaeditor.common.FormulaElementOperations.tryParseIntFromObject;

public final class FormulaEvaluation implements Serializable {
    private static final long serialVersionUID = 1L;

    private final Object value;
    private final boolean numberLiteral;

    private FormulaEvaluation(Object value, boolean numberLiteral) {
        this.value = value;
        this.numberLiteral = numberLiteral;
    }

    public static FormulaEvaluation of(Object value) {
        return new FormulaEvaluation(value, false);
    }

    static FormulaEvaluation withNumberLiteral(Object value, boolean numberLiteral) {
        return new FormulaEvaluation(value, numberLiteral && value instanceof String);
    }

    public Object getValue() {
        return value;
    }

    boolean isNumeric() {
        return numberLiteral || value instanceof Number;
    }

    Object forLuno() {
        if (numberLiteral) {
            try {
                return normalizeDegeneratedDoubleValues(Double.valueOf((String) value));
            } catch (NumberFormatException exception) {
                return value;
            }
        }
        return value;
    }

    private FormulaEvaluation normalized() {
        return withNumberLiteral(normalizeDegeneratedDoubleValues(value), numberLiteral);
    }

    static FormulaEvaluation interpret(FormulaElement element, Scope scope) {
        switch (element.getElementType()) {
            case NUMBER:
                return withNumberLiteral(element.interpretRecursive(scope), true);
            case BRACKET:
                FormulaElement child = element.additionalChildren.isEmpty() ? element.rightChild
                        : element.additionalChildren.get(element.additionalChildren.size() - 1);
                return child != null ? interpret(child, scope) : of(0.0);
            case USER_LIST:
                UserList list = UserDataWrapper.getUserList(element.getRawValue(), scope);
                if (list != null && list.getValue().size() == 1) {
                    return list.getItemWithType(0).normalized();
                }
                break;
            case FUNCTION:
                Functions function = Functions.getFunctionByValue(element.getValue());
                if (function == Functions.IF_THEN_ELSE) {
                    return interpretConditional(element, scope);
                }
                if (function == Functions.LIST_ITEM || function == Functions.GET_ITEM
                        || function == Functions.LIST_RANDOM_ITEM) {
                    return interpretListSelection(element, function, scope);
                }
                break;
            default:
                break;
        }
        return of(element.interpretRecursive(scope));
    }

    private static FormulaEvaluation interpretConditional(FormulaElement element, Scope scope) {
        Double condition = convertArgumentToDouble(element.leftChild != null
                ? element.leftChild.interpretRecursive(scope) : null);
        if (condition == null || condition.isNaN()) {
            return of(Double.NaN);
        }
        FormulaElement branch = condition != 0 ? element.rightChild
                : (element.additionalChildren.isEmpty() ? null : element.additionalChildren.get(0));
        FormulaEvaluation selected = branch != null ? interpret(branch, scope) : of(0.0);
        if (selected.value instanceof String) {
            return selected;
        }
        Double number = convertArgumentToDouble(selected.value);
        return of(number != null ? number : 0.0);
    }

    private static FormulaEvaluation interpretListSelection(FormulaElement element, Functions function, Scope scope) {
        boolean leftIsList = element.leftChild != null && element.leftChild.getElementType() == USER_LIST;
        boolean rightIsList = element.rightChild != null && element.rightChild.getElementType() == USER_LIST;
        Object left = element.leftChild == null || (function == Functions.LIST_RANDOM_ITEM && leftIsList)
                ? null : element.leftChild.interpretRecursive(scope);
        Object right = element.rightChild == null || (function == Functions.LIST_ITEM && rightIsList)
                ? null : element.rightChild.interpretRecursive(scope);
        for (int i = 0; i < Math.min(2, element.additionalChildren.size()); i++) {
            FormulaElement child = element.additionalChildren.get(i);
            if (child != null) {
                child.interpretRecursive(scope);
            }
        }
        switch (function) {
            case LIST_ITEM:
                return listItem(element.rightChild, left, scope).normalized();
            case GET_ITEM:
                if (left == null || right == null || scope == null || String.valueOf(right).isEmpty()) {
                    return of("");
                }
                return itemAt(UserDataWrapper.getUserList(String.valueOf(right), scope), left).normalized();
            case LIST_RANDOM_ITEM:
                UserList list = left instanceof UserList ? (UserList) left : (leftIsList
                        ? UserDataWrapper.getUserList(element.leftChild.getRawValue(), scope) : null);
                if (list == null || list.getValue().isEmpty()) {
                    return of("");
                }
                return list.getItemWithType((int) (Math.random() * list.getValue().size())).normalized();
            default:
                throw new IllegalArgumentException("Not a list selection: " + function);
        }
    }

    static FormulaEvaluation listItem(FormulaElement listElement, Object indexValue, Scope scope) {
        if (indexValue == null || listElement == null || listElement.getElementType() != USER_LIST) {
            return of("");
        }
        return itemAt(UserDataWrapper.getUserList(listElement.getRawValue(), scope), indexValue);
    }

    private static FormulaEvaluation itemAt(UserList list, Object indexValue) {
        if (list == null || indexValue == null) {
            return of("");
        }
        int index = tryParseIntFromObject(indexValue) - 1;
        if (index < 0 || index >= list.getValue().size()) {
            return of("");
        }
        return list.getItemWithType(index);
    }
}
