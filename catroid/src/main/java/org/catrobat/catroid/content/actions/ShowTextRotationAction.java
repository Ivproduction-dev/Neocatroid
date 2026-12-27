/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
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

package org.catrobat.catroid.content.actions;

import android.util.Log;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction;
import com.badlogic.gdx.utils.Array;

import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.InterpretationException;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.stage.ShowTextActor;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.utils.ShowTextUtils.AndroidStringProvider;

import java.io.File;
import java.util.Objects;

public class ShowTextRotationAction extends TemporalAction {

    public static final String TAG = ShowTextRotationAction.class.getSimpleName();

    private Formula xPosition;
    private Formula yPosition;
    private Formula relativeTextSize;
    private Formula color;
    private Formula text;

    private Formula file;
    private Formula name;

    private Formula rotation;
    private Scope scope;
    private int alignment;
    private ShowTextActor actor;

    private UserVariable variableToShow;

    AndroidStringProvider androidStringProvider;

    @Override
    protected void begin() {
        try {
            if (scope == null || name == null || text == null || file == null || rotation == null
                    || xPosition == null || yPosition == null || relativeTextSize == null || color == null) {
                return;
            }
            String nameStr = name.interpretString(scope);
            String textStr = text.interpretString(scope);
            String fileFont = file.interpretString(scope);
            Float rotationValue = rotation.interpretFloat(scope);
            if (nameStr == null) {
                nameStr = "dummyActor";
            }
            if (textStr == null) {
                textStr = "NaN";
            }
            if (fileFont == null) {
                fileFont = "font.ttf";
            }
            float rotationFl = rotationValue != null ? rotationValue : 0f;
            File fontFile = scope.getProject() != null ? scope.getProject().getFile(fileFont) : null;
            String fontPath = fontFile != null && fontFile.exists() ? fontFile.getAbsolutePath() : null;
            variableToShow = new UserVariable(nameStr, textStr);
            float xPos = xPosition.interpretFloat(scope);
            float yPos = yPosition.interpretFloat(scope);
            float relSize = relativeTextSize.interpretFloat(scope) / 100f;
            String colStr = color.interpretString(scope);
            var stageListener = StageActivity.getActiveStageListener();
            if (stageListener == null || stageListener.getStage() == null) {
                return;
            }
            ShowTextActor targetActor = null;
            for (Actor stageActor : new Array<>(stageListener.getStage().getActors())) {
                if (stageActor instanceof ShowTextActor) {
                    ShowTextActor showTextActor = (ShowTextActor) stageActor;
                    if (Objects.equals(showTextActor.getVariableNameToCompare(), nameStr)
                            && Objects.equals(showTextActor.getSprite(), scope.getSprite())) {
                        if (targetActor == null) {
                            targetActor = showTextActor;
                        } else {
                            showTextActor.remove();
                        }
                    }
                }
            }
            if (targetActor == null) {
                targetActor = new ShowTextActor(true, variableToShow, xPos, yPos, relSize,
                        colStr, scope.getSprite(), alignment, androidStringProvider);
                targetActor.setRawText(textStr);
                if (fontPath != null) {
                    targetActor.setFont(fontPath);
                }
                targetActor.setWrap(true);
                targetActor.setRotation(rotationFl);
                stageListener.addActor(targetActor);
            } else {
                targetActor.updateProperties(true, variableToShow, textStr, xPos, yPos, relSize, colStr, fontPath);
                targetActor.setAlignment(alignment);
                targetActor.setWrap(true);
                targetActor.setRotation(rotationFl);
            }
            actor = targetActor;
            variableToShow.setVisible(true);
        } catch (InterpretationException e) {
            Log.d(TAG, "InterpretationException: " + e);
        }
    }

    @Override
    protected void update(float percent) {
        if (scope == null || actor == null || xPosition == null || yPosition == null) return;
        try {
            actor.setPositionX(xPosition.interpretFloat(scope));
            actor.setPositionY(yPosition.interpretFloat(scope));
        } catch (InterpretationException e) {
            Log.d(TAG, "InterpretationException");
        }
    }

    public void setPosition(Formula xPosition, Formula yPosition) {
        this.xPosition = xPosition;
        this.yPosition = yPosition;
    }

    public void setRelativeTextSize(Formula relativeTextSize) {
        this.relativeTextSize = relativeTextSize;
    }

    public void setColor(Formula color) {
        this.color = color;
    }

    public void setScope(Scope scope) {
        this.scope = scope;
    }

    public void setText(Formula text) {
        this.text = text;
    }

    public void setRotation(Formula rotation) {
        this.rotation = rotation;
    }

    public void setFile(Formula file) {
        this.file = file;
    }

    public void setName(Formula name) {
        this.name = name;
    }

    public void setAlignment(int alignment) {
        this.alignment = alignment;
    }

    public void setAndroidStringProvider(AndroidStringProvider androidStringProvider) {
        this.androidStringProvider = androidStringProvider;
    }
}
