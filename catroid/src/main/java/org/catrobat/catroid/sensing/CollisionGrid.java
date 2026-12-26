package org.catrobat.catroid.sensing;

import com.badlogic.gdx.math.Rectangle;

import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.physics.PhysicsLook;
import org.catrobat.catroid.utils.PerformanceTracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

/** Each kind of collision has its own dirty queue and its own coordinate convention. */
public final class CollisionGrid {
	public static final int MIN_SPRITES = 32;
	public enum Bounds { HITBOX, TOUCH }

	private static final class Slot {
		final int index;
		Sprite sprite;
		Look look;
		boolean pinned;
		float left;
		float bottom;
		float right;
		float top;

		Slot(int index) {
			this.index = index;
		}

		float readBounds(Bounds bounds) {
			pinned = look.isPinnedToCamera();
			if (bounds == Bounds.HITBOX) {
				Rectangle box = look.getHitbox();
				left = box.x;
				bottom = box.y;
				right = left + box.width;
				top = bottom + box.height;
				return Math.max(Math.abs(box.width), Math.abs(box.height));
			}
			float x = look.getXInUserInterfaceDimensionUnit();
			float y = look.getYInUserInterfaceDimensionUnit();
			float halfWidth = look.getWidthInUserInterfaceDimensionUnit() / 2f;
			float halfHeight = look.getHeightInUserInterfaceDimensionUnit() / 2f;
			left = x - halfWidth;
			bottom = y - halfHeight;
			right = x + halfWidth;
			top = y + halfHeight;
			return Math.max(halfWidth * 2f, halfHeight * 2f);
		}
	}

	private final Bounds bounds;
	private CollisionCells cells = new CollisionCells();
	private final IdentityHashMap<Look, Slot> byLook = new IdentityHashMap<>();
	private final IdentityHashMap<Sprite, Slot> bySprite = new IdentityHashMap<>();
	private final ArrayList<Slot> physicsSlots = new ArrayList<>();
	private static volatile long physicsStep;
	private long indexedPhysicsStep;
	private Slot[] slots = new Slot[0];
	private List<Sprite> candidates;
	private int version;
	private int count;

	public CollisionGrid(Bounds bounds) {
		this.bounds = bounds;
	}

	// Simulation moves bodies without calling Look setters. Refresh before the next query,
	// including queries made before draw() or for actors outside the camera.
	public static void physicsStepped() {
		physicsStep++;
	}

	public void clear() {
		candidates = null;
		byLook.clear();
		bySprite.clear();
		physicsSlots.clear();
		if (slots.length > 0) {
			slots = new Slot[0];
			cells = new CollisionCells();
		}
		count = 0;
		if (bounds == Bounds.TOUCH) {
			Look.releaseTouchingDirtyLooks(Look.consumeTouchingDirtyLooks());
		} else {
			Look.releaseCollisionDirtyLooks(Look.consumeCollisionDirtyLooks());
		}
	}

	public void prepare(List<Sprite> sprites, int stageVersion) {
		List<Look> dirty = bounds == Bounds.TOUCH
				? Look.consumeTouchingDirtyLooks() : Look.consumeCollisionDirtyLooks();
		try {
			if (PerformanceTracker.enabled && dirty != null) {
				PerformanceTracker.dirtyLooks += dirty.size();
			}
			if (candidates == null || dirty == null) {
				indexSprites(sprites, stageVersion, true);
				indexedPhysicsStep = physicsStep;
				return;
			}
			if (sprites != candidates || version != stageVersion || count != sprites.size()) {
				indexSprites(sprites, stageVersion, false);
			}
			boolean moved = indexedPhysicsStep != physicsStep;
			indexedPhysicsStep = physicsStep;
			for (int i = 0; i < dirty.size(); i++) {
				Look look = dirty.get(i);
				Slot slot = byLook.get(look);
				if (slot == null) {
					slot = bySprite.get(look.sprite);
				}
				if (slot == null) {
					continue;
				}
				if (slot.look != slot.sprite.look) {
					indexSprites(sprites, stageVersion, false);
				} else if (slot.look != null && !(moved && slot.look instanceof PhysicsLook)) {
					slot.readBounds(bounds);
					update(slot);
				}
			}
			if (moved) {
				for (int i = 0; i < physicsSlots.size(); i++) {
					Slot slot = physicsSlots.get(i);
					slot.readBounds(bounds);
					update(slot);
				}
			}
		} finally {
			if (bounds == Bounds.TOUCH) {
				Look.releaseTouchingDirtyLooks(dirty);
			} else {
				Look.releaseCollisionDirtyLooks(dirty);
			}
		}
	}

	private void indexSprites(List<Sprite> sprites, int stageVersion, boolean rebuild) {
		int size = sprites.size();
		if (size > slots.length) {
			int start = slots.length;
			slots = Arrays.copyOf(slots, Math.max(size, start * 2));
			for (int i = start; i < slots.length; i++) {
				slots[i] = new Slot(i);
			}
		}
		cells.ensureCapacity(size);
		byLook.clear();
		bySprite.clear();
		physicsSlots.clear();
		for (int i = size; i < count; i++) {
			if (!rebuild) {
				cells.remove(i);
			}
			slots[i].look = null;
			slots[i].sprite = null;
		}
		float sizeSum = 0;
		int measured = 0;
		for (int i = 0; i < size; i++) {
			Slot slot = slots[i];
			Sprite sprite = sprites.get(i);
			Look look = sprite == null ? null : sprite.look;
			if (sprite != null) {
				bySprite.put(sprite, slot);
			}
			if (look != null) {
				byLook.put(look, slot);
				if (look instanceof PhysicsLook) {
					physicsSlots.add(slot);
				}
			}
			if (!rebuild && slot.sprite == sprite && slot.look == look) {
				continue;
			}
			slot.sprite = sprite;
			slot.look = look;
			if (look == null) {
				cells.remove(i);
				continue;
			}
			float extent = slot.readBounds(bounds);
			if (!rebuild) {
				update(slot);
			} else if ((bounds == Bounds.HITBOX || !slot.pinned) && Float.isFinite(extent)) {
				sizeSum += extent;
				measured++;
			}
		}
		if (rebuild) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.gridRebuilds++;
			}
			float average = measured == 0 ? 128f : sizeSum / measured;
			cells.reset(size, Math.max(64f, Math.min(256f, average)));
			for (int i = 0; i < size; i++) {
				if (slots[i].look != null) {
					update(slots[i]);
				}
			}
		}
		candidates = sprites;
		count = size;
		version = stageVersion;
	}

	private void update(Slot slot) {
		cells.update(slot.index, slot.left, slot.bottom, slot.right, slot.top, slot.pinned);
	}

	public boolean beginQuery(float left, float bottom, float right, float top) {
		return cells.beginQuery(left, bottom, right, top);
	}

	public int next() {
		return cells.next();
	}

	public Sprite sprite(int index) {
		return slots[index].sprite;
	}
}
