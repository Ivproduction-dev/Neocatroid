package org.catrobat.catroid.stage;

import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.eventids.BroadcastEventId;
import org.catrobat.catroid.content.eventids.EventId;
import org.catrobat.catroid.formulaeditor.FormulaElement;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.RandomAccess;

/** Append clones in place. Publish one ordered snapshot on demand for readers across threads. */
public final class StageSprites extends AbstractList<Sprite> implements RandomAccess {
	private final ArrayList<Sprite> sprites;
	private List<Sprite> snapshot;
	private final Map<String, Integer> cloneCounts = new HashMap<>();
	private int namesRevision = Sprite.getNameRevision();
	private final Map<BroadcastEventId, List<Sprite>> receivers = new HashMap<>();
	private int scriptsRevision;
	private boolean indexed;

	StageSprites(List<Sprite> initial) {
		sprites = new ArrayList<>(initial);
		for (Sprite sprite : sprites) count(sprite, 1);
	}

	@Override public synchronized int size() { return sprites.size(); }
	@Override public synchronized Sprite get(int index) { return sprites.get(index); }

	private synchronized List<Sprite> snapshot() {
		if (snapshot == null) snapshot = Collections.unmodifiableList(new ArrayList<>(sprites));
		return snapshot;
	}

	@Override public Iterator<Sprite> iterator() { return snapshot().iterator(); }
	@Override public ListIterator<Sprite> listIterator(int index) { return snapshot().listIterator(index); }
	@Override public synchronized Object[] toArray() { return sprites.toArray(); }
	@Override public synchronized <T> T[] toArray(T[] dest) { return sprites.toArray(dest); }

	@Override public synchronized boolean add(Sprite sprite) {
		sprites.add(sprite);
		count(sprite, 1);
		invalidate();
		return true;
	}

	@Override public synchronized boolean remove(Object sprite) {
		int index = sprites.indexOf(sprite);
		if (index < 0) return false;
		count(sprites.remove(index), -1);
		invalidate();
		return true;
	}

	synchronized void removeClones() {
		sprites.removeIf(sprite -> sprite.isClone);
		cloneCounts.clear();
		invalidate();
	}

	private void invalidate() {
		snapshot = null;
		if (indexed) receivers.clear();
		indexed = false;
	}

	private void count(Sprite sprite, int change) {
		if (!sprite.isClone) return;
		String name = sprite.getName();
		String base = FormulaElement.cloneBaseName(name);
		adjust(name, change);
		if (!base.equals(name)) adjust(base, change);
	}

	private void adjust(String name, int change) {
		int next = cloneCounts.getOrDefault(name, 0) + change;
		if (next <= 0) cloneCounts.remove(name);
		else cloneCounts.put(name, next);
	}

	synchronized int cloneCount(String name) {
		int revision = Sprite.getNameRevision();
		if (namesRevision != revision) {
			cloneCounts.clear();
			for (Sprite sprite : sprites) count(sprite, 1);
			namesRevision = revision;
		}
		return cloneCounts.getOrDefault(name, 0);
	}

	public synchronized List<Sprite> receiversFor(EventId id) {
		if (!(id instanceof BroadcastEventId)) return this;
		int revision = Sprite.getScriptRevision();
		if (!indexed || scriptsRevision != revision) {
			receivers.clear();
			for (Sprite sprite : sprites) {
				if (sprite.getIdToEventThreadMap() == null) continue;
				for (EventId key : sprite.getIdToEventThreadMap().keySet()) {
					if (key instanceof BroadcastEventId) {
						receivers.computeIfAbsent((BroadcastEventId) key, ignored -> new ArrayList<>()).add(sprite);
					}
				}
			}
			indexed = true;
			scriptsRevision = revision;
		}
		return receivers.getOrDefault(id, Collections.emptyList());
	}
}
