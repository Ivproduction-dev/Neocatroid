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
import org.catrobat.catroid.content.bricks.Brick;
import org.catrobat.catroid.content.bricks.FormulaBrick;
import org.catrobat.catroid.content.bricks.ScriptBrick;
import org.catrobat.catroid.content.bricks.UserDefinedBrick;
import org.catrobat.catroid.content.bricks.UserDefinedReceiverBrick;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.userbrick.UserDefinedBrickInput;
import org.catrobat.catroid.utils.ShowTextUtils.AndroidStringProvider;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FormulaEditor2Scope {
    public static final String EXTRA_INPUTS = "extra_formula_inputs";

    private FormulaEditor2Scope() {
    }

    public static HashMap<String, String> captureInputs(Context context, FormulaBrick formulaBrick) {
        HashMap<String, String> inputs = new HashMap<>();
        Brick owner = formulaBrick;
        while (owner != null && !(owner instanceof ScriptBrick)) {
            owner = owner.getParent();
        }
        if (owner == null) {
            return inputs;
        }
        Script script = owner.getScript();
        if (!(script instanceof UserDefinedScript)) {
            return inputs;
        }
        UserDefinedBrick definition = ((UserDefinedReceiverBrick) script.getScriptBrick()).getUserDefinedBrick();
        if (definition == null) {
            Sprite sprite = ProjectManager.getInstance().getCurrentSprite();
            if (sprite != null) {
                Brick registered = sprite.getUserDefinedBrickByID(((UserDefinedScript) script).getUserDefinedBrickID());
                if (registered instanceof UserDefinedBrick) {
                    definition = (UserDefinedBrick) registered;
                }
            }
        }
        if (definition != null) {
            for (UserDefinedBrickInput input : definition.getUserDefinedBrickInputs()) {
                inputs.putIfAbsent(input.getName(),
                        input.getValue().getUserFriendlyString(new AndroidStringProvider(context), null));
            }
        }
        return inputs;
    }

    public static Scope fromIntent(Intent intent, Project project, Sprite sprite) {
        Object captured = intent.getSerializableExtra(EXTRA_INPUTS);
        if (!(captured instanceof Map)) {
            return new Scope(project, sprite, null);
        }
        List<Object> inputs = new ArrayList<>();
        for (Map.Entry<?, ?> input : ((Map<?, ?>) captured).entrySet()) {
            if (input.getKey() instanceof String && input.getValue() instanceof String) {
                inputs.add(new UserVariable((String) input.getKey(), input.getValue()));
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
