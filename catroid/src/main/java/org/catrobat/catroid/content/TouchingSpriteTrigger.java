/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2025 The Catrobat Team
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
package org.catrobat.catroid.content;

import com.google.common.base.Objects;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.content.eventids.TouchingSpriteEventId;
import org.catrobat.catroid.sensing.CollisionDetection;
import org.catrobat.catroid.sensing.CollisionGrid;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;
import org.catrobat.catroid.utils.PerformanceTracker;

import java.util.List;

public class TouchingSpriteTrigger {

	static final int TRIGGER_NOW = 0;
	static final int ALREADY_TRIGGERED = 1;

	private static final CollisionGrid grid = new CollisionGrid(CollisionGrid.Bounds.TOUCH);

	private final String touchedSpriteName;
	private final boolean reactToBackground;

	private int status = TRIGGER_NOW;

	public static void invalidateGrid() {
		synchronized (TouchingSpriteTrigger.class) {
			grid.clear();
		}
		CollisionDetection.invalidateGrid();
	}

	TouchingSpriteTrigger(String touchedSpriteName, boolean reactToBackground) {
		this.touchedSpriteName = touchedSpriteName == null ? "" : touchedSpriteName;
		this.reactToBackground = reactToBackground;
	}

	void evaluateAndTriggerActions(Sprite sprite) {
		if (isTouching(sprite)) {
			if (status == TRIGGER_NOW) {
				EventWrapper eventWrapper = new EventWrapper(new TouchingSpriteEventId(sprite, touchedSpriteName), false);
				sprite.look.fire(eventWrapper);
				status = ALREADY_TRIGGERED;
			}
		} else {
			status = TRIGGER_NOW;
		}
	}

	private boolean isTouching(Sprite self) {
		if (self == null || self.look == null || !self.look.isVisible()) {
			return false;
		}

		Scene scene = ProjectManager.getInstance().getCurrentlyPlayingScene();
		if (scene == null) {
			return false;
		}

		StageListener stageListener = getActiveStageListener();
		if (stageListener != null) {
			List<Sprite> sprites = stageListener.getSpritesFromStage();
			if (sprites == null) {
				return false;
			}
			if (sprites.size() < CollisionGrid.MIN_SPRITES) {
				return isTouchingLinear(self, scene, sprites);
			}
			return isTouchingWithGrid(self, scene, sprites, stageListener.getSpritesVersion());
		}

		List<Sprite> sprites = ProjectManager.getInstance().getCurrentProject().getSpriteListWithClones();
		if (sprites == null) {
			return false;
		}
		return isTouchingLinear(self, scene, sprites);
	}

	private StageListener getActiveStageListener() {
		StageActivity stageActivity = StageActivity.activeStageActivity != null
				? StageActivity.activeStageActivity.get() : null;
		return stageActivity != null ? stageActivity.stageListener : null;
	}

	private boolean isTouchingLinear(Sprite self, Scene scene, List<Sprite> sprites) {
		if (PerformanceTracker.enabled) {
			PerformanceTracker.linearTouchChecks++;
		}
		float selfX = self.look.getXInUserInterfaceDimensionUnit();
		float selfY = self.look.getYInUserInterfaceDimensionUnit();
		float selfHalfWidth = self.look.getWidthInUserInterfaceDimensionUnit() / 2f;
		float selfHalfHeight = self.look.getHeightInUserInterfaceDimensionUnit() / 2f;
		Sprite background = scene.getBackgroundSprite();
		for (Sprite other : sprites) {
			if (matches(self, other, background, selfX, selfY, selfHalfWidth, selfHalfHeight)) {
				return true;
			}
		}
		return false;
	}

	private boolean matches(Sprite self, Sprite other, Sprite background,
			float selfX, float selfY, float selfHalfWidth, float selfHalfHeight) {
		if (other == null || other == self || other.look == null || !other.look.isVisible()) {
			return false;
		}
		if (!reactToBackground && touchedSpriteName.isEmpty() && other == background) {
			return false;
		}
		if (!matchesTargetName(other)) {
			return false;
		}
		float dx = Math.abs(selfX - other.look.getXInUserInterfaceDimensionUnit());
		float dy = Math.abs(selfY - other.look.getYInUserInterfaceDimensionUnit());
		float halfWidths = selfHalfWidth + other.look.getWidthInUserInterfaceDimensionUnit() / 2f;
		float halfHeights = selfHalfHeight + other.look.getHeightInUserInterfaceDimensionUnit() / 2f;
		return dx < halfWidths && dy < halfHeights;
	}

	private boolean isTouchingWithGrid(Sprite self, Scene scene, List<Sprite> sprites, int stageVersion) {
		synchronized (TouchingSpriteTrigger.class) {
			grid.prepare(sprites, stageVersion);
			Look selfLook = self.look;
			if (selfLook == null || selfLook.isPinnedToCamera()) {
				return isTouchingLinear(self, scene, sprites);
			}
			float selfX = selfLook.getXInUserInterfaceDimensionUnit();
			float selfY = selfLook.getYInUserInterfaceDimensionUnit();
			float selfHalfWidth = selfLook.getWidthInUserInterfaceDimensionUnit() / 2f;
			float selfHalfHeight = selfLook.getHeightInUserInterfaceDimensionUnit() / 2f;
			if (!grid.beginQuery(selfX - selfHalfWidth, selfY - selfHalfHeight,
					selfX + selfHalfWidth, selfY + selfHalfHeight)) {
				return isTouchingLinear(self, scene, sprites);
			}
			if (PerformanceTracker.enabled) {
				PerformanceTracker.gridTouchChecks++;
			}
			Sprite background = scene.getBackgroundSprite();
			for (int index = grid.next(); index >= 0; index = grid.next()) {
				if (matches(self, grid.sprite(index), background, selfX, selfY,
						selfHalfWidth, selfHalfHeight)) {
					return true;
				}
			}
			return false;
		}
	}

	private boolean matchesTargetName(Sprite other) {
		if (touchedSpriteName.isEmpty()) {
			return true;
		}
		if (touchedSpriteName.equals(other.getName())) {
			return true;
		}
		return other.isClone && other.myOriginal != null && touchedSpriteName.equals(other.myOriginal.getName());
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof TouchingSpriteTrigger)) {
			return false;
		}
		TouchingSpriteTrigger that = (TouchingSpriteTrigger) o;
		return reactToBackground == that.reactToBackground
				&& Objects.equal(touchedSpriteName, that.touchedSpriteName);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(touchedSpriteName, reactToBackground);
	}
}
