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

import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Array;

import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;

public class WaitTillIdleAction extends Action {

	private static final float TIMEOUT = 5.0f;
	private float totalTime = 0f;

	@Override
	public boolean act(float delta) {
		totalTime += delta;
		
		if (totalTime >= TIMEOUT) {
			return true;
		}
		
		return allActorsIdle();
	}

	private boolean allActorsIdle() {
		StageListener stageListener = StageActivity.getActiveStageListener();
		if (stageListener == null || stageListener.getStage() == null) {
			return false;
		}
		
		Array<Actor> actors = stageListener.getStage().getActors();
		for (int i = 0; i < actors.size; i++) {
			Array<Action> actions = actors.get(i).getActions();
			if (actions.size == 0) continue;
			if (actions.size != 1 || !(actions.first() instanceof ScriptSequenceAction)
					|| !((ScriptSequenceAction) actions.first()).getActions().contains(this, true)) {
				return false;
			}
		}
		return true;
	}
	
	@Override
	public void restart() {
		totalTime = 0f;
		super.restart();
	}
}
