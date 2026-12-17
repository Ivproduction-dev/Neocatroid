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
import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.content.eventids.TouchingSpriteEventId;
import org.catrobat.catroid.physics.PhysicsLook;
import org.catrobat.catroid.stage.StageActivity;
import org.catrobat.catroid.stage.StageListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public class TouchingSpriteTrigger {

	static final int TRIGGER_NOW = 0;
	static final int ALREADY_TRIGGERED = 1;

	private final String touchedSpriteName;
	private final boolean reactToBackground;
	private int status = TRIGGER_NOW;

	private static final int GRID_MIN_CANDIDATES = 32;
	private static final int MAX_CELLS_PER_ENTRY = 64;
	private static final int MAX_SAMPLES = 65536;
	private static List<Sprite> gridList;
	private static Sprite[] gridSprites;
	private static float[][] gridBounds;
	private static boolean[] gridPinned;
	private static boolean[] gridPhysics;
	private static boolean gridHasDuplicates;
	private static int[] gridSeen;
	private static int gridSeenStamp;
	private static int[] gridRefreshSeen;
	private static int gridRefreshStamp;
	private static float gridCellSize = 128f;
	private static final Map<Long, ArrayList<Integer>> gridCells = new HashMap<>();
	private static final ArrayList<Integer> gridOverflow = new ArrayList<>();
	private static final ArrayList<Integer> gridPinnedIndices = new ArrayList<>();
	private static final ArrayList<Integer> gridPhysicsIndices = new ArrayList<>();
	private static final IdentityHashMap<Look, Integer> gridIndexByLook = new IdentityHashMap<>();
	private static final IdentityHashMap<Sprite, Integer> gridIndexBySprite = new IdentityHashMap<>();
	private static final float[] gridTempBounds = new float[4];

	public static void invalidateGrid() {
		synchronized (TouchingSpriteTrigger.class) {
			gridList = null;
		}
	}

	TouchingSpriteTrigger(String touchedSpriteName, boolean reactToBackground) {
		this.touchedSpriteName = touchedSpriteName == null ? "" : touchedSpriteName;
		this.reactToBackground = reactToBackground;
	}

	void evaluateAndTriggerActions(Sprite sprite) {
		if (isTouchingAny(sprite, getStageSprites())) {
			if (status == TRIGGER_NOW) {
				EventWrapper eventWrapper = new EventWrapper(new TouchingSpriteEventId(sprite, touchedSpriteName), false);
				sprite.look.fire(eventWrapper);
				status = ALREADY_TRIGGERED;
			}
		} else {
			status = TRIGGER_NOW;
		}
	}

	private List<Sprite> getStageSprites() {
		StageActivity stageActivity = StageActivity.activeStageActivity != null
				? StageActivity.activeStageActivity.get() : null;
		if (stageActivity != null) {
			StageListener stageListener = stageActivity.stageListener;
			if (stageListener != null) {
				return stageListener.getSpritesFromStage();
			}
		}
		return ProjectManager.getInstance().getCurrentProject().getSpriteListWithClones();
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

	private boolean isTouchingAny(Sprite sprite, List<Sprite> sprites) {
		if (sprite == null || sprite.look == null || !sprite.look.isVisible()
				|| sprites == null || sprites.isEmpty()) {
			return false;
		}
		Scene scene = ProjectManager.getInstance().getCurrentlyPlayingScene();
		if (scene == null) {
			return false;
		}
		Sprite background = scene.getBackgroundSprite();
		float[] selfBounds = new float[4];
		if (!computeUiBounds(sprite.look, selfBounds)) {
			return false;
		}
		synchronized (TouchingSpriteTrigger.class) {
			if (sprites.size() >= GRID_MIN_CANDIDATES && ensureGrid(sprites)) {
				return queryGrid(sprite, sprites, selfBounds, background);
			}
			Look.consumeTouchingDirtyLooks();
			return touchesAnyLinear(sprite, sprites, selfBounds, background);
		}
	}

	private boolean touchesAnyLinear(Sprite sprite, List<Sprite> sprites, float[] selfBounds, Sprite background) {
		for (Sprite candidate : sprites) {
			if (accepts(sprite, candidate, background) && touchesInUi(sprite.look, selfBounds, candidate.look)) {
				return true;
			}
		}
		return false;
	}

	private boolean accepts(Sprite sprite, Sprite candidate, Sprite background) {
		if (candidate == null || candidate == sprite || candidate.look == null
				|| !candidate.look.isVisible()) {
			return false;
		}
		if (!reactToBackground && touchedSpriteName.isEmpty() && candidate == background) {
			return false;
		}
		if (touchedSpriteName.isEmpty()) {
			return true;
		}
		if (touchedSpriteName.equals(candidate.getName())) {
			return true;
		}
		return candidate.isClone && candidate.myOriginal != null
				&& touchedSpriteName.equals(candidate.myOriginal.getName());
	}

	private static boolean computeUiBounds(Look look, float[] out) {
		float centerX = look.getXInUserInterfaceDimensionUnit();
		float centerY = look.getYInUserInterfaceDimensionUnit();
		float width = Math.abs(look.getWidthInUserInterfaceDimensionUnit());
		float height = Math.abs(look.getHeightInUserInterfaceDimensionUnit());
		if (!Float.isFinite(centerX) || !Float.isFinite(centerY)
				|| !Float.isFinite(width) || !Float.isFinite(height)) {
			return false;
		}
		float halfW = width * 0.5f;
		float halfH = height * 0.5f;
		double rad = Math.toRadians(look.getRotation());
		double cos = Math.abs(Math.cos(rad));
		double sin = Math.abs(Math.sin(rad));
		float extentX = (float) (halfW * cos + halfH * sin);
		float extentY = (float) (halfW * sin + halfH * cos);
		float originOffsetX = (look.getOriginX() - look.getWidth() * 0.5f) * look.getScaleX();
		float originOffsetY = (look.getOriginY() - look.getHeight() * 0.5f) * look.getScaleY();
		float originPad = (float) Math.hypot(originOffsetX, originOffsetY);
		if (!Float.isFinite(originPad)) {
			originPad = 0f;
		}
		out[0] = centerX - extentX - originPad;
		out[1] = centerY - extentY - originPad;
		out[2] = centerX + extentX + originPad;
		out[3] = centerY + extentY + originPad;
		return Float.isFinite(out[0]) && Float.isFinite(out[1])
				&& Float.isFinite(out[2]) && Float.isFinite(out[3]);
	}

	private static boolean overlaps(float[] a, float[] b) {
		return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
	}

	private boolean touchesInUi(Look self, float[] selfBounds, Look other) {
		float[] otherBounds = new float[4];
		if (!computeUiBounds(other, otherBounds) || !overlaps(selfBounds, otherBounds)) {
			return false;
		}
		LookData.AlphaMask selfMask = self.getUiAlphaMask();
		LookData.AlphaMask otherMask = other.getUiAlphaMask();
		if ((selfMask != null && selfMask.isEmpty()) || (otherMask != null && otherMask.isEmpty())) {
			return false;
		}
		if (selfMask == null || otherMask == null) {
			return true;
		}
		float[] selfOpaque = new float[4];
		float[] otherOpaque = new float[4];
		if (!computeOpaqueUiBounds(self, selfMask, selfOpaque)
				|| !computeOpaqueUiBounds(other, otherMask, otherOpaque)
				|| !overlaps(selfOpaque, otherOpaque)) {
			return false;
		}
		if (!isCenteredOrigin(self) || !isCenteredOrigin(other)) {
			return true;
		}
		float left = Math.max(selfOpaque[0], otherOpaque[0]);
		float bottom = Math.max(selfOpaque[1], otherOpaque[1]);
		float right = Math.min(selfOpaque[2], otherOpaque[2]);
		float top = Math.min(selfOpaque[3], otherOpaque[3]);
		float step = Math.max(1f, Math.min(maskStep(self, selfMask), maskStep(other, otherMask)));
		int columns = Math.max(1, (int) Math.ceil((right - left) / step));
		int rows = Math.max(1, (int) Math.ceil((top - bottom) / step));
		while ((long) columns * rows > MAX_SAMPLES) {
			step *= 2f;
			columns = Math.max(1, (int) Math.ceil((right - left) / step));
			rows = Math.max(1, (int) Math.ceil((top - bottom) / step));
		}
		selfMaskTransform.set(self, selfMask);
		otherMaskTransform.set(other, otherMask);
		for (int row = 0; row < rows; row++) {
			float y = bottom + (row + 0.5f) * step;
			for (int column = 0; column < columns; column++) {
				float x = left + (column + 0.5f) * step;
				if (selfMaskTransform.isOpaqueAt(x, y)
						&& otherMaskTransform.isOpaqueAt(x, y)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean isCenteredOrigin(Look look) {
		return Math.abs(look.getOriginX() - look.getWidth() * 0.5f) < 0.01f
				&& Math.abs(look.getOriginY() - look.getHeight() * 0.5f) < 0.01f;
	}

	private static float maskStep(Look look, LookData.AlphaMask mask) {
		float stepX = Math.abs(look.getWidthInUserInterfaceDimensionUnit()) / Math.max(1, mask.getMaskWidth());
		float stepY = Math.abs(look.getHeightInUserInterfaceDimensionUnit()) / Math.max(1, mask.getMaskHeight());
		return Math.max(1f, Math.min(stepX, stepY));
	}

	private static boolean computeOpaqueUiBounds(Look look, LookData.AlphaMask mask, float[] out) {
		float centerX = look.getXInUserInterfaceDimensionUnit();
		float centerY = look.getYInUserInterfaceDimensionUnit();
		float width = look.getWidthInUserInterfaceDimensionUnit();
		float height = look.getHeightInUserInterfaceDimensionUnit();
		float imageWidth = mask.getImageWidth();
		float imageHeight = mask.getImageHeight();
		if (!(imageWidth > 0f) || !(imageHeight > 0f) || width == 0f || height == 0f) {
			return false;
		}
		float minFractionX = mask.getMinX() / imageWidth;
		float maxFractionX = (mask.getMaxX() + 1f) / imageWidth;
		if (look.isCollisionFlippedX()) {
			float swap = 1f - maxFractionX;
			maxFractionX = 1f - minFractionX;
			minFractionX = swap;
		}
		float localLeft = (minFractionX - 0.5f) * width;
		float localRight = (maxFractionX - 0.5f) * width;
		float localBottom = (0.5f - (mask.getMaxY() + 1f) / imageHeight) * height;
		float localTop = (0.5f - mask.getMinY() / imageHeight) * height;
		double rad = Math.toRadians(look.getRotation());
		double cos = Math.cos(rad);
		double sin = Math.sin(rad);
		float minX = Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		float[] xs = {localLeft, localRight, localRight, localLeft};
		float[] ys = {localBottom, localBottom, localTop, localTop};
		for (int i = 0; i < 4; i++) {
			float rotatedX = (float) (xs[i] * cos - ys[i] * sin) + centerX;
			float rotatedY = (float) (xs[i] * sin + ys[i] * cos) + centerY;
			minX = Math.min(minX, rotatedX);
			maxX = Math.max(maxX, rotatedX);
			minY = Math.min(minY, rotatedY);
			maxY = Math.max(maxY, rotatedY);
		}
		float originOffsetX = (look.getOriginX() - look.getWidth() * 0.5f) * look.getScaleX();
		float originOffsetY = (look.getOriginY() - look.getHeight() * 0.5f) * look.getScaleY();
		float originPad = (float) Math.hypot(originOffsetX, originOffsetY);
		if (!Float.isFinite(originPad)) {
			originPad = 0f;
		}
		out[0] = minX - originPad;
		out[1] = minY - originPad;
		out[2] = maxX + originPad;
		out[3] = maxY + originPad;
		return Float.isFinite(out[0]) && Float.isFinite(out[1])
				&& Float.isFinite(out[2]) && Float.isFinite(out[3]);
	}

	private static final class UiMaskTransform {
		private LookData.AlphaMask mask;
		private final float[] center = new float[2];
		private float centerX;
		private float centerY;
		private float width;
		private float height;
		private double cos;
		private double sin;
		private float imageWidth;
		private float imageHeight;
		private boolean flipped;

		private void set(Look look, LookData.AlphaMask alphaMask) {
			mask = alphaMask;
			width = look.getWidthInUserInterfaceDimensionUnit();
			height = look.getHeightInUserInterfaceDimensionUnit();
			look.getCenterInUserInterfaceDimensionUnit(center);
			centerX = center[0];
			centerY = center[1];
			double rad = Math.toRadians(look.getRotation());
			cos = Math.cos(rad);
			sin = Math.sin(rad);
			imageWidth = alphaMask.getImageWidth();
			imageHeight = alphaMask.getImageHeight();
			flipped = look.isCollisionFlippedX();
		}

		private boolean isOpaqueAt(float x, float y) {
			float deltaX = x - centerX;
			float deltaY = y - centerY;
			float localX = (float) (deltaX * cos + deltaY * sin);
			float localY = (float) (-deltaX * sin + deltaY * cos);
			float pixelX = (localX / width + 0.5f) * imageWidth;
			if (flipped) {
				pixelX = imageWidth - pixelX;
			}
			float pixelY = (0.5f - localY / height) * imageHeight;
			return mask.isOpaqueAtImagePoint(pixelX, pixelY);
		}
	}

	private static final UiMaskTransform selfMaskTransform = new UiMaskTransform();
	private static final UiMaskTransform otherMaskTransform = new UiMaskTransform();

	private static boolean ensureGrid(List<Sprite> sprites) {
		if (gridList != sprites || gridSprites == null || gridSprites.length != sprites.size()) {
			Look.consumeTouchingDirtyLooks();
			rebuildGrid(sprites);
			return true;
		}
		gridRefreshStamp++;
		if (gridRefreshStamp == Integer.MAX_VALUE) {
			java.util.Arrays.fill(gridRefreshSeen, 0);
			gridRefreshStamp = 1;
		}
		if (gridHasDuplicates) {
			Look.consumeTouchingDirtyLooks();
			return refreshAllEntries(sprites);
		}
		List<Look> dirty = Look.consumeTouchingDirtyLooks();
		if (dirty == null) {
			return refreshAllEntries(sprites);
		}
		for (int i = 0; i < dirty.size(); i++) {
			Look look = dirty.get(i);
			Integer index = gridIndexByLook.get(look);
			if (index == null) {
				if (look.sprite != null && gridIndexBySprite.containsKey(look.sprite)) {
					rebuildGrid(sprites);
					return true;
				}
				continue;
			}
			Sprite sprite = sprites.get(index);
			if (gridSprites[index] != sprite || sprite == null || sprite.look != look) {
				rebuildGrid(sprites);
				return true;
			}
			updateEntry(index, sprite);
			gridRefreshSeen[index] = gridRefreshStamp;
		}
		return refreshPinnedAndPhysicsEntries(sprites);
	}

	private static boolean refreshAllEntries(List<Sprite> sprites) {
		for (int i = 0; i < sprites.size(); i++) {
			if (gridSprites[i] != sprites.get(i)) {
				rebuildGrid(sprites);
				return true;
			}
		}
		for (int i = 0; i < sprites.size(); i++) {
			updateEntry(i, sprites.get(i));
			gridRefreshSeen[i] = gridRefreshStamp;
		}
		return true;
	}

	private static boolean refreshPinnedAndPhysicsEntries(List<Sprite> sprites) {
		for (int i = gridPinnedIndices.size() - 1; i >= 0; i--) {
			int index = gridPinnedIndices.get(i);
			if (gridRefreshSeen[index] == gridRefreshStamp) {
				continue;
			}
			if (gridSprites[index] != sprites.get(index)) {
				rebuildGrid(sprites);
				return true;
			}
			updateEntry(index, sprites.get(index));
			gridRefreshSeen[index] = gridRefreshStamp;
		}
		for (int i = gridPhysicsIndices.size() - 1; i >= 0; i--) {
			int index = gridPhysicsIndices.get(i);
			if (gridRefreshSeen[index] == gridRefreshStamp) {
				continue;
			}
			if (gridSprites[index] != sprites.get(index)) {
				rebuildGrid(sprites);
				return true;
			}
			updateEntry(index, sprites.get(index));
			gridRefreshSeen[index] = gridRefreshStamp;
		}
		return true;
	}

	private static void rebuildGrid(List<Sprite> sprites) {
		gridList = sprites;
		gridSprites = new Sprite[sprites.size()];
		gridBounds = new float[sprites.size()][4];
		gridPinned = new boolean[sprites.size()];
		gridPhysics = new boolean[sprites.size()];
		gridHasDuplicates = false;
		gridSeen = new int[sprites.size()];
		gridSeenStamp = 0;
		gridRefreshSeen = new int[sprites.size()];
		gridRefreshStamp = 0;
		gridPinnedIndices.clear();
		gridPhysicsIndices.clear();
		gridIndexByLook.clear();
		gridIndexBySprite.clear();
		double totalSize = 0;
		int counted = 0;
		for (int i = 0; i < sprites.size(); i++) {
			Sprite sprite = sprites.get(i);
			gridSprites[i] = sprite;
			if (sprite != null) {
				if (gridIndexBySprite.put(sprite, i) != null) {
					gridHasDuplicates = true;
				}
				if (sprite.look != null && gridIndexByLook.put(sprite.look, i) != null) {
					gridHasDuplicates = true;
				}
				gridPinned[i] = sprite.look != null && sprite.look.isPinnedToCamera();
				gridPhysics[i] = sprite.look instanceof PhysicsLook;
				if (gridPinned[i]) {
					gridPinnedIndices.add(i);
				}
				if (gridPhysics[i]) {
					gridPhysicsIndices.add(i);
				}
			}
			if (sprite != null && sprite.look != null && computeUiBounds(sprite.look, gridBounds[i])) {
				totalSize += Math.max(gridBounds[i][2] - gridBounds[i][0],
						gridBounds[i][3] - gridBounds[i][1]);
				counted++;
			} else {
				gridBounds[i][0] = Float.NaN;
			}
		}
		gridCellSize = counted == 0 ? 128f
				: Math.max(64f, Math.min(256f, (float) (totalSize / counted)));
		gridCells.clear();
		gridOverflow.clear();
		for (int i = 0; i < sprites.size(); i++) {
			insertEntry(i);
		}
	}

	private static void updateEntryFlags(int index, boolean pinned, boolean physics) {
		if (gridPinned[index] != pinned) {
			gridPinned[index] = pinned;
			if (pinned) {
				gridPinnedIndices.add(index);
			} else {
				gridPinnedIndices.remove(Integer.valueOf(index));
			}
		}
		if (gridPhysics[index] != physics) {
			gridPhysics[index] = physics;
			if (physics) {
				gridPhysicsIndices.add(index);
			} else {
				gridPhysicsIndices.remove(Integer.valueOf(index));
			}
		}
	}

	private static void updateEntry(int index, Sprite sprite) {
		boolean valid = sprite != null && sprite.look != null
				&& computeUiBounds(sprite.look, gridTempBounds);
		boolean pinned = sprite != null && sprite.look != null && sprite.look.isPinnedToCamera();
		boolean physics = sprite != null && sprite.look instanceof PhysicsLook;
		float[] bounds = gridBounds[index];
		boolean unchanged = gridSprites[index] == sprite
				&& ((valid && bounds[0] == gridTempBounds[0] && bounds[1] == gridTempBounds[1]
						&& bounds[2] == gridTempBounds[2] && bounds[3] == gridTempBounds[3])
						|| (!valid && !Float.isFinite(bounds[0])));
		if (unchanged) {
			updateEntryFlags(index, pinned, physics);
			return;
		}
		removeEntry(index);
		gridSprites[index] = sprite;
		if (valid) {
			bounds[0] = gridTempBounds[0];
			bounds[1] = gridTempBounds[1];
			bounds[2] = gridTempBounds[2];
			bounds[3] = gridTempBounds[3];
		} else {
			bounds[0] = Float.NaN;
		}
		insertEntry(index);
		updateEntryFlags(index, pinned, physics);
	}

	private static long cellKey(int cellX, int cellY) {
		return ((long) cellX << 32) ^ (cellY & 0xffffffffL);
	}

	private static void insertEntry(int index) {
		float[] bounds = gridBounds[index];
		if (!Float.isFinite(bounds[0]) || !Float.isFinite(bounds[1])
				|| !Float.isFinite(bounds[2]) || !Float.isFinite(bounds[3])
				|| bounds[2] < bounds[0] || bounds[3] < bounds[1]) {
			gridOverflow.add(index);
			return;
		}
		int minCellX = (int) Math.floor(bounds[0] / gridCellSize);
		int maxCellX = (int) Math.floor(bounds[2] / gridCellSize);
		int minCellY = (int) Math.floor(bounds[1] / gridCellSize);
		int maxCellY = (int) Math.floor(bounds[3] / gridCellSize);
		long cells = (long) (maxCellX - minCellX + 1) * (maxCellY - minCellY + 1);
		if (cells <= 0 || cells > MAX_CELLS_PER_ENTRY) {
			gridOverflow.add(index);
			return;
		}
		for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
			for (int cellY = minCellY; cellY <= maxCellY; cellY++) {
				gridCells.computeIfAbsent(cellKey(cellX, cellY), key -> new ArrayList<>()).add(index);
			}
		}
	}

	private static void removeEntry(int index) {
		gridOverflow.remove(Integer.valueOf(index));
		float[] bounds = gridBounds[index];
		if (!Float.isFinite(bounds[0]) || !Float.isFinite(bounds[1])
				|| !Float.isFinite(bounds[2]) || !Float.isFinite(bounds[3])) {
			return;
		}
		int minCellX = (int) Math.floor(bounds[0] / gridCellSize);
		int maxCellX = (int) Math.floor(bounds[2] / gridCellSize);
		int minCellY = (int) Math.floor(bounds[1] / gridCellSize);
		int maxCellY = (int) Math.floor(bounds[3] / gridCellSize);
		long cells = (long) (maxCellX - minCellX + 1) * (maxCellY - minCellY + 1);
		if (cells <= 0 || cells > MAX_CELLS_PER_ENTRY) {
			return;
		}
		for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
			for (int cellY = minCellY; cellY <= maxCellY; cellY++) {
				ArrayList<Integer> entries = gridCells.get(cellKey(cellX, cellY));
				if (entries != null) {
					entries.remove(Integer.valueOf(index));
				}
			}
		}
	}

	private boolean queryGrid(Sprite sprite, List<Sprite> sprites, float[] selfBounds, Sprite background) {
		int minCellX = (int) Math.floor(selfBounds[0] / gridCellSize);
		int maxCellX = (int) Math.floor(selfBounds[2] / gridCellSize);
		int minCellY = (int) Math.floor(selfBounds[1] / gridCellSize);
		int maxCellY = (int) Math.floor(selfBounds[3] / gridCellSize);
		long cells = (long) (maxCellX - minCellX + 1) * (maxCellY - minCellY + 1);
		if (cells <= 0 || cells > MAX_CELLS_PER_ENTRY) {
			return touchesAnyLinear(sprite, sprites, selfBounds, background);
		}
		gridSeenStamp++;
		if (gridSeenStamp == Integer.MAX_VALUE) {
			java.util.Arrays.fill(gridSeen, 0);
			gridSeenStamp = 1;
		}
		for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
			for (int cellY = minCellY; cellY <= maxCellY; cellY++) {
				ArrayList<Integer> entries = gridCells.get(cellKey(cellX, cellY));
				if (entries == null) {
					continue;
				}
				for (int i = 0; i < entries.size(); i++) {
					int index = entries.get(i);
					if (index >= sprites.size() || gridSeen[index] == gridSeenStamp) {
						continue;
					}
					gridSeen[index] = gridSeenStamp;
					Sprite candidate = sprites.get(index);
					if (gridSprites[index] != candidate) {
						gridList = null;
						return touchesAnyLinear(sprite, sprites, selfBounds, background);
					}
					if (accepts(sprite, candidate, background)
							&& overlaps(selfBounds, gridBounds[index])
							&& touchesInUi(sprite.look, selfBounds, candidate.look)) {
						return true;
					}
				}
			}
		}
		for (int i = 0; i < gridOverflow.size(); i++) {
			int index = gridOverflow.get(i);
			if (index >= sprites.size() || gridSeen[index] == gridSeenStamp) {
				continue;
			}
			gridSeen[index] = gridSeenStamp;
			Sprite candidate = sprites.get(index);
			if (gridSprites[index] != candidate) {
				gridList = null;
				return touchesAnyLinear(sprite, sprites, selfBounds, background);
			}
			if (accepts(sprite, candidate, background) && touchesInUi(sprite.look, selfBounds, candidate.look)) {
				return true;
			}
		}
		return false;
	}
}
