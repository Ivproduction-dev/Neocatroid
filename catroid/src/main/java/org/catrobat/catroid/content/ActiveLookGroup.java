package org.catrobat.catroid.content;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.utils.SnapshotArray;

import java.util.BitSet;

/** The stage still processes input and draws every layer. Only the act traversal is sparse. */
public final class ActiveLookGroup extends Group {
	private final BitSet active = new BitSet();
	private final Thread owner = Thread.currentThread();
	private volatile boolean dirty = true;
	private int indexedSize;
	private int frame = -1;

	@Override
	protected void childrenChanged() {
		dirty = true;
	}

	void wake(Look look) {
		if (Thread.currentThread() != owner) {
			dirty = true;
		} else if (look.updateSlot >= 0) {
			active.set(look.updateSlot);
		}
	}

	@Override
	public void act(float delta) {
		if (getActions().size != 0) {
			dirty = true;
			super.act(delta);
			return;
		}
		SnapshotArray<Actor> children = getChildren();
		Actor[] actors = children.begin();
		try {
			int size = children.size;
			if (dirty || size != indexedSize || frame != Look.getGlobalFrameTicker()) {
				dirty = false;
				indexedSize = size;
				frame = Look.getGlobalFrameTicker();
				active.clear();
				for (int i = 0; i < size; i++) {
					if (actors[i] instanceof Look) {
						Look look = (Look) actors[i];
						look.updateSlot = i;
						if (!look.needsAct()) continue;
					}
					active.set(i);
				}
			}
			// A broadcast can wake a later actor in this same snapshot, in layer order.
			for (int i = active.nextSetBit(0); i >= 0 && i < size; i = active.nextSetBit(i + 1)) {
				Actor actor = actors[i];
				actor.act(delta);
				if (actor instanceof Look && !((Look) actor).needsAct()) active.clear(i);
			}
		} finally {
			children.end();
		}
	}
}
