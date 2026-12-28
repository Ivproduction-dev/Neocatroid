package org.catrobat.catroid.ui.formulaeditor;

import android.content.Context;
import android.content.Intent;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Script;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.UserDefinedScript;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.catrobat.catroid.content.bricks.FormulaBrick;
import org.catrobat.catroid.content.bricks.UserDefinedBrick;
import org.catrobat.catroid.content.bricks.UserDefinedReceiverBrick;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.userbrick.UserDefinedBrickInput;
import org.catrobat.catroid.utils.ShowTextUtils.AndroidStringProvider;

import java.util.ArrayList;
import java.util.List;

public final class FormulaEditor2Scope {
    public static final String EXTRA_INPUTS = "extra_formula_inputs";

    private FormulaEditor2Scope() {
    }

    public static ArrayList<UserVariable> captureInputs(Context context, FormulaBrick formulaBrick) {
        ArrayList<UserVariable> inputs = new ArrayList<>();
        Script script = formulaBrick.getScript();
        if (!(script instanceof UserDefinedScript)) {
            return inputs;
        }
        UserDefinedBrick definition = ((UserDefinedReceiverBrick) script.getScriptBrick()).getUserDefinedBrick();
        if (definition == null) {
            Sprite sprite = ProjectManager.getInstance().getCurrentSprite();
            if (sprite != null) {
                definition = sprite.getUserDefinedBrickByID(((UserDefinedScript) script).getUserDefinedBrickID());
            }
        }
        if (definition != null) {
            for (UserDefinedBrickInput input : definition.getUserDefinedBrickInputs()) {
                inputs.add(new UserVariable(input.getName(),
                        input.getValue().getUserFriendlyString(new AndroidStringProvider(context), null)));
            }
        }
        return inputs;
    }

    public static Scope fromIntent(Intent intent, Project project, Sprite sprite) {
        Object captured = intent.getSerializableExtra(EXTRA_INPUTS);
        if (!(captured instanceof List)) {
            return new Scope(project, sprite, null);
        }
        List<Object> inputs = new ArrayList<>();
        for (Object input : (List<?>) captured) {
            if (input instanceof UserVariable) {
                inputs.add(new UserVariable((UserVariable) input));
            }
        }
        if (inputs.isEmpty()) {
            return new Scope(project, sprite, null);
        }
        UserDefinedScript script = new UserDefinedScript();
        script.setUserDefinedBrickInputs(inputs);
        return new Scope(project, sprite, new ScriptSequenceAction(script));
    }
}
