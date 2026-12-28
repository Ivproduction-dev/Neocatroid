/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2023 The Catrobat Team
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
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.formulaeditor;

import android.content.Context;

import org.catrobat.catroid.CatroidApplication;
import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.formulaeditor.FormulaElement.ElementType;
import org.catrobat.catroid.utils.PerformanceTracker;
import org.jetbrains.annotations.NotNull;

import java.io.Serializable;
import java.util.Set;

import static org.catrobat.catroid.formulaeditor.common.FormulaElementOperations.normalizeDegeneratedDoubleValues;
import static org.catrobat.catroid.utils.NumberFormats.trimTrailingCharacters;

import com.danvexteam.lunoscript_annotations.LunoClass;

@LunoClass
public class Formula implements Serializable {

	private static final long serialVersionUID = 1L;
	private static final String ERROR_STRING = "NaN";
	private FormulaElement formulaTree;

	private transient InternFormula internFormula = null;

	private boolean sceneFirstStart = false;

    private Double cachedNumberValue = null;
    private String cachedStringValue = null;
    private transient ElementType cachedNumberRootType = null;
    private transient String cachedNumberRootValue = null;
    private transient FormulaElement cachedNumberChild = null;
    private transient String cachedNumberChildValue = null;
    private transient String cachedStringRootValue = null;
    private transient boolean cachedStringValid = false;
    private transient boolean cachedNumberFromInit = false;
    private transient boolean cachedStringFromInit = false;

	private Formula() {
	}

	public Formula(FormulaElement formulaElement) {
		if (formulaElement == null) {
			formulaElement = new FormulaElement(ElementType.NUMBER, "0", null);
		}
		formulaTree = formulaElement;
		internFormula = new InternFormula(formulaTree.getInternTokenList());
	}

	public Formula(Integer value) {
		if (value < 0) {
			initInverted(Long.toString(Math.abs((long) value)));
		} else {
			init(ElementType.NUMBER, value.toString());
		}
	}

	public Formula(Double value) {
		if (value < 0) {
			initInverted(Double.toString(Math.abs(value)));
		} else {
			init(ElementType.NUMBER, value.toString());
		}
	}

	public Formula(Float value) {
		this(Double.valueOf(value));
	}

	public Formula(boolean value) {
		this((value) ? 1 : 0);
	}

	public Formula(String value) {
		if (value.equalsIgnoreCase(Functions.ARDUINOANALOG.toString())) {
			formulaTree = new FormulaElement(ElementType.SENSOR, Functions.ARDUINOANALOG.toString(), null);
		} else if (value.equalsIgnoreCase(Functions.ARDUINODIGITAL.toString())) {
			formulaTree = new FormulaElement(ElementType.SENSOR, Functions.ARDUINODIGITAL.toString(), null);
		} else {
			init(ElementType.STRING, value);
		}
	}

	public FormulaElement getFormulaTree() {
		return formulaTree;
	}

	public void setFormulaTree(FormulaElement tree) {
		formulaTree = tree;
		cachedNumberValue = null;
		cachedStringValue = null;
		cachedNumberRootType = null;
		cachedNumberRootValue = null;
		cachedNumberChild = null;
		cachedNumberChildValue = null;
		cachedStringRootValue = null;
		cachedStringValid = false;
		cachedNumberFromInit = false;
		cachedStringFromInit = false;
	}

    private void init(ElementType number, String s) {
        formulaTree = new FormulaElement(number, s, null);
        internFormula = new InternFormula(formulaTree.getInternTokenList());

        if (number == ElementType.NUMBER) {
            try {
                cachedNumberValue = Double.valueOf(s);
                cachedNumberRootType = ElementType.NUMBER;
                cachedNumberRootValue = s;
                cachedNumberChild = null;
                cachedNumberChildValue = null;
                cachedNumberFromInit = true;
            } catch (Exception ignored) {
            }
        } else if (number == ElementType.STRING) {
            cachedStringValue = trimTrailingCharacters(s);
            cachedStringRootValue = s;
            cachedStringValid = true;
            cachedStringFromInit = true;
        }
    }

    private void initInverted(String value) {
        formulaTree = new FormulaElement(ElementType.OPERATOR, Operators.MINUS.toString(), null);
        formulaTree.setRightChild(new FormulaElement(ElementType.NUMBER, value, formulaTree));
        internFormula = new InternFormula(formulaTree.getInternTokenList());

        try {
            cachedNumberValue = (Double) normalizeDegeneratedDoubleValues(-Double.valueOf(value));
            cachedNumberRootType = ElementType.OPERATOR;
            cachedNumberRootValue = formulaTree.getRawValue();
            cachedNumberChild = formulaTree.rightChild;
            cachedNumberChildValue = value;
            cachedNumberFromInit = true;
        } catch (Exception ignored) {
        }
    }

	private void ensureInternFormula() {
 		if (internFormula == null && formulaTree != null) {
 			internFormula = new InternFormula(formulaTree.getInternTokenList());
 		}
 	}

 	public void updateCollisionFormulas(String oldName, String newName, Context context) {
 		ensureInternFormula();
 		if (internFormula != null) {
 			internFormula.updateCollisionFormula(oldName, newName, context);
 		}
 		formulaTree.updateElementByName(oldName, newName, ElementType.COLLISION_FORMULA);
 	}

 	public void flattenAllLists() {
 		formulaTree.insertFlattenForAllUserLists(formulaTree, null);
 		formulaTree = formulaTree.getRoot();
 		ensureInternFormula();
 		internFormula.setInternTokenFormulaList(formulaTree.getInternTokenList());
 	}

 	public void updateCollisionFormulasToVersion() {
 		ensureInternFormula();
 		if (internFormula != null) {
 			internFormula.updateCollisionFormulaToVersion(CatroidApplication.getAppContext());
 		}
 		formulaTree.updateCollisionFormulaToVersion(ProjectManager.getInstance().getCurrentProject());
 	}

 	public void updateDirectionPropertyToVersion() {
 		String oldName = "OBJECT_ROTATION";
 		String newName = "MOTION_DIRECTION";
 		ensureInternFormula();
 		if (internFormula != null) {
 			internFormula.updateSensorTokens(oldName, newName, CatroidApplication.getAppContext());
 		}
 		formulaTree.updateElementByName(oldName, newName, ElementType.SENSOR);
 	}

 	public void updateVariableName(String oldName, String newName) {
 		ensureInternFormula();
 		if (internFormula != null) {
 			internFormula.updateVariableReferences(oldName, newName, CatroidApplication.getAppContext());
 		}
 		formulaTree.updateElementByName(oldName, newName, ElementType.USER_VARIABLE);
 	}

 	public void updateUserlistName(String oldName, String newName) {
 		ensureInternFormula();
 		if (internFormula != null) {
 			internFormula.updateListReferences(oldName, newName, CatroidApplication.getAppContext());
 		}
 		formulaTree.updateElementByName(oldName, newName, ElementType.USER_LIST);
 	}

	public boolean containsSpriteInCollision(String name) {
		return formulaTree.containsSpriteInCollision(name);
	}

	public Integer interpretInteger(Scope scope) throws InterpretationException {
		double d = interpretDouble(scope);
		if (d < Integer.MIN_VALUE) return Integer.MIN_VALUE;
		if (d > Integer.MAX_VALUE) return Integer.MAX_VALUE;
		return (int) d;
	}

    public Double interpretDouble(Scope scope) throws InterpretationException {
        if (PerformanceTracker.enabled) {
            PerformanceTracker.formulaEvaluations.incrementAndGet();
        }

        if (sceneFirstStart) {
            sceneFirstStart = false;
            return 0.0;
        }

        if (scope != null || cachedNumberFromInit) {
            Double constantValue = constantNumberValue();
            if (constantValue != null) {
                return assertNotNaN(constantValue);
            }
        }

        try {
            return assertNotNaN(interpretDoubleInternal(scope));
        } catch (ClassCastException | NumberFormatException exception) {
            throw new InterpretationException("Couldn't interpret Formula.", exception);
        }
    }

	@NotNull
	private Double interpretDoubleInternal(Scope scope) {
		Object o = formulaTree.interpretRecursive(scope);
		if (o instanceof Double) {
			return (Double) o;
		}
		if (o instanceof Integer) {
			return ((Integer) o).doubleValue();
		}
		return Double.valueOf(String.valueOf(o));
	}

	private Double assertNotNaN(Double doubleReturnValue) throws InterpretationException {
		if (doubleReturnValue.isNaN()) {
			throw new InterpretationException("NaN in interpretDouble()");
		}
		return doubleReturnValue;
	}

	public Float interpretFloat(Scope scope) throws InterpretationException {
		return interpretDouble(scope).floatValue();
	}

    public String interpretString(Scope scope) throws InterpretationException {
        if (PerformanceTracker.enabled) {
            PerformanceTracker.formulaEvaluations.incrementAndGet();
        }

        if (scope != null || cachedStringFromInit) {
            String constantValue = constantStringValue();
            if (constantValue != null) {
                return constantValue;
            }
        }

        Object interpretation = formulaTree.interpretRecursive(scope);

		if (interpretation instanceof Double && ((Double) interpretation).isNaN()) {
			throw new InterpretationException("NaN in interpretString()");
		}

		String value = interpretation == null ? "" : String.valueOf(interpretation);
		return trimTrailingCharacters(value);
	}

	public Object interpretObject(Scope scope) {
		return formulaTree.interpretRecursive(scope);
	}

	public FormulaEvaluation interpretWithType(Scope scope) {
		return FormulaEvaluation.interpret(formulaTree, scope);
	}

	public Object interpretObjectForLuno(Scope scope) {
		return FormulaLunoBridge.interpretArgument(formulaTree, scope);
	}

	public void setRoot(FormulaElement formula) {
		formulaTree = formula;
		internFormula = new InternFormula(formula.getInternTokenList());
		cachedNumberValue = null;
		cachedStringValue = null;
		cachedNumberRootType = null;
		cachedNumberRootValue = null;
		cachedNumberChild = null;
		cachedNumberChildValue = null;
		cachedStringRootValue = null;
		cachedStringValid = false;
		cachedNumberFromInit = false;
		cachedStringFromInit = false;
	}

    private Double constantNumberValue() {
        if (formulaTree == null) {
            return null;
        }
        if (cachedNumberValue != null) {
            if (cachedNumberRootType == ElementType.NUMBER
                    && formulaTree.type == ElementType.NUMBER
                    && formulaTree.getRawValue() == cachedNumberRootValue) {
                return cachedNumberValue;
            }
            if (cachedNumberRootType == ElementType.OPERATOR
                    && formulaTree.type == ElementType.OPERATOR
                    && formulaTree.getRawValue() == cachedNumberRootValue
                    && formulaTree.leftChild == null
                    && formulaTree.rightChild == cachedNumberChild
                    && cachedNumberChild != null
                    && cachedNumberChild.type == ElementType.NUMBER
                    && cachedNumberChild.getRawValue() == cachedNumberChildValue) {
                return cachedNumberValue;
            }
        }
        if (formulaTree.type == ElementType.NUMBER && formulaTree.getRawValue() != null) {
            double parsedValue;
            try {
                parsedValue = Double.valueOf(formulaTree.getRawValue());
            } catch (NumberFormatException e) {
                parsedValue = Double.NaN;
            }
            cachedNumberValue = parsedValue;
            cachedNumberRootType = ElementType.NUMBER;
            cachedNumberRootValue = formulaTree.getRawValue();
            cachedNumberChild = null;
            cachedNumberChildValue = null;
            cachedNumberFromInit = false;
            return cachedNumberValue;
        }
        if (formulaTree.type == ElementType.OPERATOR
                && Operators.MINUS.toString().equals(formulaTree.getRawValue())
                && formulaTree.leftChild == null
                && formulaTree.rightChild != null
                && formulaTree.rightChild.type == ElementType.NUMBER
                && formulaTree.rightChild.getRawValue() != null) {
            double parsedValue;
            try {
                parsedValue = (Double) normalizeDegeneratedDoubleValues(-Double.valueOf(formulaTree.rightChild.getRawValue()));
            } catch (NumberFormatException e) {
                parsedValue = Double.NaN;
            }
            cachedNumberValue = parsedValue;
            cachedNumberRootType = ElementType.OPERATOR;
            cachedNumberRootValue = formulaTree.getRawValue();
            cachedNumberChild = formulaTree.rightChild;
            cachedNumberChildValue = formulaTree.rightChild.getRawValue();
            cachedNumberFromInit = false;
            return cachedNumberValue;
        }
        cachedNumberValue = null;
        cachedNumberRootType = null;
        cachedNumberRootValue = null;
        cachedNumberChild = null;
        cachedNumberChildValue = null;
        return null;
    }

    private String constantStringValue() {
        if (formulaTree == null || formulaTree.type != ElementType.STRING) {
            return null;
        }
        if (cachedStringValid && cachedStringValue != null
                && formulaTree.getRawValue() == cachedStringRootValue) {
            return cachedStringValue;
        }
        String rawValue = formulaTree.getRawValue();
        cachedStringValue = trimTrailingCharacters(rawValue);
        cachedStringRootValue = rawValue;
        cachedStringValid = true;
        cachedStringFromInit = false;
        return cachedStringValue;
    }

	public FormulaElement getRoot() {
		return formulaTree;
	}

 	public String getTrimmedFormulaString(Context context) {
 		ensureInternFormula();
 		return internFormula.trimExternFormulaString(context);
 	}

 	public InternFormulaState getInternFormulaState() {
 		ensureInternFormula();
 		return internFormula.getInternFormulaState();
 	}

	public boolean containsElement(FormulaElement.ElementType elementType) {
		return formulaTree.containsElement(elementType);
	}

	public boolean isNumber() {
		return formulaTree.isNumber();
	}

	@Override
	public Formula clone() {
		if (formulaTree != null) {
			Formula clone = new Formula();
			clone.formulaTree = formulaTree.clone();
			return clone;
		}

		return new Formula(0);
	}

	public void addRequiredResources(final Set<Integer> requiredResourcesSet) {
		formulaTree.addRequiredResources(requiredResourcesSet);
	}

	public String getUserFriendlyString(StringProvider stringProvider, Scope scope) {
		if (formulaTree.isBoolean(scope)) {
			return tryInterpretBooleanToString(stringProvider, scope);
		} else {
			return tryInterpretString(scope);
		}
	}

	private String tryInterpretString(Scope scope) {
		try {
			return interpretString(scope);
		} catch (InterpretationException interpretationException) {
			return ERROR_STRING;
		}
	}

	private String tryInterpretBooleanToString(StringProvider stringProvider, Scope scope) {
		try {
			return interpretBooleanToString(scope, stringProvider);
		} catch (InterpretationException interpretationException) {
			return ERROR_STRING;
		}
	}

	public String interpretBooleanToString(Scope scope,
			StringProvider stringProvider) throws InterpretationException {
		boolean booleanValue = interpretBoolean(scope);
		return toLocalizedString(booleanValue, stringProvider);
	}

	public boolean interpretBoolean(Scope scope) throws InterpretationException {
		return interpretDouble(scope).intValue() != 0;
	}

	private String toLocalizedString(boolean value, StringProvider stringProvider) {
		return stringProvider.getTrueOrFalse(value);
	}

	public interface StringProvider {
		String getTrueOrFalse(Boolean value);
	}

	public void sceneFirstStart(boolean sceneFirstStart) {
		this.sceneFirstStart = sceneFirstStart;
	}
}
