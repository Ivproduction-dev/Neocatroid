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
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;
import org.catrobat.catroid.utils.PerformanceTracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class TouchingSpriteTrigger {

	static final int TRIGGER_NOW = 0;
	static final int ALREADY_TRIGGERED = 1;

	private static final int GRID_MIN_SPRITES = 32;
	private static final int GRID_MAX_CELLS_PER_LOOK = 64;
	private static final long MAX_GRID_CELL_INDEX = 1000000000L;
	private static final long INVALID_CELL = Long.MIN_VALUE;

	private static List<Sprite> gridCandidates;
	private static int gridStageVersion;
	private static boolean gridUsable;
	private static Sprite[] gridSprites;
	private static Look[] gridLooks;
	private static float[] gridCenterX;
	private static float[] gridCenterY;
	private static float[] gridHalfWidth;
	private static float[] gridHalfHeight;
	private static Map<Long, List<Integer>> gridCells;
	private static List<Integer> gridOverflow;
	private static List<Integer> gridPinned;
	private static boolean[] gridPinnedFlags;
	private static IdentityHashMap<Look, Integer> gridIndexOfLook;
	private static IdentityHashMap<Sprite, Integer> gridIndexOfSprite;
	private static int[] gridSeen;
	private static int gridSeenStamp;
	private static float gridCellSize = 128f;

	private final String touchedSpriteName;
	private final boolean reactToBackground;

	private int status = TRIGGER_NOW;

	public static void invalidateGrid() {
		synchronized (TouchingSpriteTrigger.class) {
			gridCandidates = null;
			gridUsable = false;
		}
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
			if (sprites.size() < GRID_MIN_SPRITES) {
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
			if (gridCandidates != sprites || gridStageVersion != stageVersion) {
				if (!buildGrid(sprites, stageVersion)) {
					return isTouchingLinear(self, scene, sprites);
				}
			} else if (!gridUsable) {
				return isTouchingLinear(self, scene, sprites);
			} else if (!updateGridDirtyLooks()) {
				if (!buildGrid(sprites, stageVersion)) {
					return isTouchingLinear(self, scene, sprites);
				}
			}
			if (!gridUsable) {
				return isTouchingLinear(self, scene, sprites);
			}

			Look selfLook = self.look;
			if (selfLook == null || selfLook.isPinnedToCamera()) {
				return isTouchingLinear(self, scene, sprites);
			}
			float selfX = selfLook.getXInUserInterfaceDimensionUnit();
			float selfY = selfLook.getYInUserInterfaceDimensionUnit();
			float selfHalfWidth = selfLook.getWidthInUserInterfaceDimensionUnit() / 2f;
			float selfHalfHeight = selfLook.getHeightInUserInterfaceDimensionUnit() / 2f;
			if (!isBoundsSafe(selfX, selfY, selfHalfWidth, selfHalfHeight)) {
				return isTouchingLinear(self, scene, sprites);
			}

			long minCellX = cellOf(selfX - selfHalfWidth);
			long maxCellX = cellOf(selfX + selfHalfWidth);
			long minCellY = cellOf(selfY - selfHalfHeight);
			long maxCellY = cellOf(selfY + selfHalfHeight);
			if (minCellX == INVALID_CELL || maxCellX == INVALID_CELL
					|| minCellY == INVALID_CELL || maxCellY == INVALID_CELL) {
				return isTouchingLinear(self, scene, sprites);
			}
			long spanX = maxCellX - minCellX + 1;
			long spanY = maxCellY - minCellY + 1;
			if (spanX > GRID_MAX_CELLS_PER_LOOK || spanY > GRID_MAX_CELLS_PER_LOOK
					|| spanX * spanY > GRID_MAX_CELLS_PER_LOOK) {
				return isTouchingLinear(self, scene, sprites);
			}

			if (PerformanceTracker.enabled) {
				PerformanceTracker.gridTouchChecks++;
			}
			Sprite background = scene.getBackgroundSprite();
			for (int index : gridPinned) {
				if (matches(self, gridSprites[index], background, selfX, selfY,
						selfHalfWidth, selfHalfHeight)) {
					return true;
				}
			}
			for (int index : gridOverflow) {
				if (matches(self, gridSprites[index], background, selfX, selfY,
						selfHalfWidth, selfHalfHeight)) {
					return true;
				}
			}

			gridSeenStamp++;
			if (gridSeenStamp == Integer.MAX_VALUE) {
				Arrays.fill(gridSeen, 0);
				gridSeenStamp = 1;
			}
			for (long cellX = minCellX; cellX <= maxCellX; cellX++) {
				for (long cellY = minCellY; cellY <= maxCellY; cellY++) {
					List<Integer> cell = gridCells.get(cellKey(cellX, cellY));
					if (cell == null) {
						continue;
					}
					for (int i = 0; i < cell.size(); i++) {
						int index = cell.get(i);
						if (gridSeen[index] == gridSeenStamp) {
							continue;
						}
						gridSeen[index] = gridSeenStamp;
						if (matches(self, gridSprites[index], background, selfX, selfY,
								selfHalfWidth, selfHalfHeight)) {
							return true;
						}
					}
				}
			}
			return false;
		}
	}

	private static boolean buildGrid(List<Sprite> candidates, int stageVersion) {
		if (PerformanceTracker.enabled) {
			PerformanceTracker.gridRebuilds++;
		}
		gridCandidates = candidates;
		gridStageVersion = stageVersion;
		gridUsable = false;
		List<Look> consumedDirty = Look.consumeTouchingDirtyLooks();
		if (PerformanceTracker.enabled && consumedDirty != null) {
			PerformanceTracker.dirtyLooks += consumedDirty.size();
		}
		Look.releaseTouchingDirtyLooks(consumedDirty);
		int count = candidates.size();
		gridSprites = null;
		gridLooks = null;
		gridCenterX = null;
		gridCenterY = null;
		gridHalfWidth = null;
		gridHalfHeight = null;
		gridCells = null;
		gridOverflow = null;
		gridPinned = null;
		gridPinnedFlags = null;
		gridIndexOfLook = null;
		gridIndexOfSprite = null;
		gridSeen = null;
		if (count < GRID_MIN_SPRITES) {
			return false;
		}

		Sprite[] sprites = new Sprite[count];
		Look[] looks = new Look[count];
		float[] centerX = new float[count];
		float[] centerY = new float[count];
		float[] halfWidth = new float[count];
		float[] halfHeight = new float[count];
		float sizeSum = 0f;
		int indexedCount = 0;
		boolean[] pinnedFlags = new boolean[count];

		for (int i = 0; i < count; i++) {
			Sprite sprite = candidates.get(i);
			sprites[i] = sprite;
			if (sprite == null || sprite.look == null) {
				continue;
			}
			Look look = sprite.look;
			float x = look.getXInUserInterfaceDimensionUnit();
			float y = look.getYInUserInterfaceDimensionUnit();
			float halfW = look.getWidthInUserInterfaceDimensionUnit() / 2f;
			float halfH = look.getHeightInUserInterfaceDimensionUnit() / 2f;
			looks[i] = look;
			centerX[i] = x;
			centerY[i] = y;
			halfWidth[i] = halfW;
			halfHeight[i] = halfH;
			if (look.isPinnedToCamera()) {
				pinnedFlags[i] = true;
				continue;
			}
			if (!isBoundsSafe(x, y, halfW, halfH)) {
				return false;
			}
			sizeSum += Math.max(halfW * 2f, halfH * 2f);
			indexedCount++;
		}
		if (indexedCount > 0) {
			float averageSize = sizeSum / indexedCount;
			if (!Float.isFinite(averageSize)) {
				return false;
			}
			gridCellSize = Math.max(64f, Math.min(256f, averageSize));
		}

		gridSprites = sprites;
		gridLooks = looks;
		gridCenterX = centerX;
		gridCenterY = centerY;
		gridHalfWidth = halfWidth;
		gridHalfHeight = halfHeight;
		gridCells = new HashMap<>();
		gridOverflow = new ArrayList<>();
		gridPinned = new ArrayList<>();
		gridPinnedFlags = pinnedFlags;
		gridIndexOfLook = new IdentityHashMap<>();
		gridIndexOfSprite = new IdentityHashMap<>();
		gridSeen = new int[count];
		gridSeenStamp = 0;

		for (int i = 0; i < count; i++) {
			Sprite sprite = sprites[i];
			if (sprite != null) {
				gridIndexOfSprite.put(sprite, i);
			}
			Look look = looks[i];
			if (look == null) {
				continue;
			}
			gridIndexOfLook.put(look, i);
			if (pinnedFlags[i]) {
				gridPinned.add(i);
				continue;
			}
			if (!insertIntoGrid(i, centerX[i], centerY[i], halfWidth[i], halfHeight[i])) {
				return false;
			}
		}
		gridUsable = true;
		return true;
	}

	private static boolean updateGridDirtyLooks() {
		List<Look> dirty = Look.consumeTouchingDirtyLooks();
		if (dirty == null) {
			return false;
		}
		if (PerformanceTracker.enabled) {
			PerformanceTracker.dirtyLooks += dirty.size();
		}
		try {
			return updateGridDirtyLooks(dirty);
		} finally {
			Look.releaseTouchingDirtyLooks(dirty);
		}
	}

	private static boolean updateGridDirtyLooks(List<Look> dirty) {
		if (dirty.isEmpty()) {
			return true;
		}
		for (Look look : dirty) {
			Integer indexObject = gridIndexOfLook.get(look);
			if (indexObject == null) {
				Sprite sprite = look.sprite;
				if (sprite != null && gridIndexOfSprite.containsKey(sprite)) {
					return false;
				}
				continue;
			}
			int index = indexObject;
			Sprite sprite = gridSprites[index];
			if (sprite == null || sprite.look != look
					|| look.isPinnedToCamera() != gridPinnedFlags[index]) {
				return false;
			}
			float x = look.getXInUserInterfaceDimensionUnit();
			float y = look.getYInUserInterfaceDimensionUnit();
			float halfW = look.getWidthInUserInterfaceDimensionUnit() / 2f;
			float halfH = look.getHeightInUserInterfaceDimensionUnit() / 2f;
			if (gridPinnedFlags[index]) {
				gridCenterX[index] = x;
				gridCenterY[index] = y;
				gridHalfWidth[index] = halfW;
				gridHalfHeight[index] = halfH;
				continue;
			}
			if (!isBoundsSafe(x, y, halfW, halfH)) {
				return false;
			}
			removeFromGrid(index, gridCenterX[index], gridCenterY[index],
					gridHalfWidth[index], gridHalfHeight[index]);
			gridCenterX[index] = x;
			gridCenterY[index] = y;
			gridHalfWidth[index] = halfW;
			gridHalfHeight[index] = halfH;
			if (!insertIntoGrid(index, x, y, halfW, halfH)) {
				return false;
			}
		}
		return true;
	}

	private static boolean isBoundsSafe(float x, float y, float halfWidth, float halfHeight) {
		if (!Float.isFinite(x) || !Float.isFinite(y)
				|| !Float.isFinite(halfWidth) || !Float.isFinite(halfHeight)
				|| halfWidth < 0f || halfHeight < 0f) {
			return false;
		}
		return Float.isFinite(x - halfWidth) && Float.isFinite(x + halfWidth)
				&& Float.isFinite(y - halfHeight) && Float.isFinite(y + halfHeight);
	}

	private static long cellOf(float value) {
		double scaled = Math.floor((double) value / (double) gridCellSize);
		if (!(scaled >= -MAX_GRID_CELL_INDEX && scaled <= MAX_GRID_CELL_INDEX)) {
			return INVALID_CELL;
		}
		return (long) scaled;
	}

	private static long cellKey(long cellX, long cellY) {
		return (cellX << 32) ^ (cellY & 0xffffffffL);
	}

	private static boolean insertIntoGrid(int index, float centerX, float centerY,
			float halfWidth, float halfHeight) {
		long minX = cellOf(centerX - halfWidth);
		long maxX = cellOf(centerX + halfWidth);
		long minY = cellOf(centerY - halfHeight);
		long maxY = cellOf(centerY + halfHeight);
		if (minX == INVALID_CELL || maxX == INVALID_CELL
				|| minY == INVALID_CELL || maxY == INVALID_CELL) {
			return false;
		}
		long spanX = maxX - minX + 1;
		long spanY = maxY - minY + 1;
		if (spanX > GRID_MAX_CELLS_PER_LOOK || spanY > GRID_MAX_CELLS_PER_LOOK
				|| spanX * spanY > GRID_MAX_CELLS_PER_LOOK) {
			gridOverflow.add(index);
			return true;
		}
		for (long cellX = minX; cellX <= maxX; cellX++) {
			for (long cellY = minY; cellY <= maxY; cellY++) {
				long key = cellKey(cellX, cellY);
				List<Integer> cell = gridCells.get(key);
				if (cell == null) {
					cell = new ArrayList<>();
					gridCells.put(key, cell);
				}
				cell.add(index);
			}
		}
		return true;
	}

	private static void removeIndex(List<Integer> list, int index) {
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i) == index) {
				int last = list.size() - 1;
				list.set(i, list.get(last));
				list.remove(last);
				return;
			}
		}
	}

	private static void removeFromGrid(int index, float centerX, float centerY,
			float halfWidth, float halfHeight) {
		long minX = cellOf(centerX - halfWidth);
		long maxX = cellOf(centerX + halfWidth);
		long minY = cellOf(centerY - halfHeight);
		long maxY = cellOf(centerY + halfHeight);
		if (minX == INVALID_CELL || maxX == INVALID_CELL
				|| minY == INVALID_CELL || maxY == INVALID_CELL) {
			removeIndex(gridOverflow, index);
			return;
		}
		long spanX = maxX - minX + 1;
		long spanY = maxY - minY + 1;
		if (spanX > GRID_MAX_CELLS_PER_LOOK || spanY > GRID_MAX_CELLS_PER_LOOK
				|| spanX * spanY > GRID_MAX_CELLS_PER_LOOK) {
			removeIndex(gridOverflow, index);
			return;
		}
		for (long cellX = minX; cellX <= maxX; cellX++) {
			for (long cellY = minY; cellY <= maxY; cellY++) {
				List<Integer> cell = gridCells.get(cellKey(cellX, cellY));
				if (cell != null) {
					removeIndex(cell, index);
				}
			}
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
