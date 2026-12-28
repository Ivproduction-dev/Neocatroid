package org.catrobat.catroid.content.eventids;

import org.catrobat.catroid.formulaeditor.UserVariable;

public class WhenVariableChangedEventId extends EventId {

    public static final int VARIABLE_CHANGED = EventId.VARIABLE_CHANGED;

    private final String variableName;
    private final UserVariable variable;

    public WhenVariableChangedEventId(String variableName) {
        this(variableName, null);
    }

    private WhenVariableChangedEventId(String variableName, UserVariable variable) {
        super(EventId.VARIABLE_CHANGED);
        this.variableName = variableName;
        this.variable = variable;
    }

    public static WhenVariableChangedEventId forVariable(UserVariable variable) {
        return new WhenVariableChangedEventId(variable != null ? variable.getName() : "", variable);
    }

    public String getVariableName() {
        return variableName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof WhenVariableChangedEventId)) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }
        WhenVariableChangedEventId that = (WhenVariableChangedEventId) o;
        if (variable != null || that.variable != null) {
            return variable == that.variable;
        }
        return variableName != null ? variableName.equals(that.variableName) : that.variableName == null;
    }

    @Override
    public int hashCode() {
        int result = super.hashCode();
        result = 31 * result + (variable != null ? System.identityHashCode(variable)
                : variableName != null ? variableName.hashCode() : 0);
        return result;
    }
}
