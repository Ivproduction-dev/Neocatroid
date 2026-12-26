package org.catrobat.catroid.stage;

import org.catrobat.catroid.common.TilemapLookData;
import org.catrobat.catroid.content.Sprite;

import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.TreeSet;

/** Keep stage insertion order, even when a later script starts drawing first. */
final class DrawingParticipants {
	private final IdentityHashMap<Sprite, Long> order = new IdentityHashMap<>();
	private final Comparator<Sprite> byOrder = Comparator.comparingLong(order::get);
	final Set<Sprite> pens = new TreeSet<>(byOrder);
	final Set<Sprite> plots = new TreeSet<>(byOrder);
	final Set<Sprite> tilemaps = new TreeSet<>(byOrder);
	private long next;

	void add(Sprite sprite) {
		order.put(sprite, next++);
		sprite.penConfiguration.whenUsed(() -> pens.add(sprite));
		sprite.plot.whenUsed(() -> plots.add(sprite));
		sprite.look.onTilemapChanged(() -> {
			if (sprite.look.getLookData() instanceof TilemapLookData) tilemaps.add(sprite);
			else tilemaps.remove(sprite);
		});
	}

	void remove(Sprite sprite) {
		if (!order.containsKey(sprite)) return;
		sprite.penConfiguration.whenUsed(null);
		sprite.plot.whenUsed(null);
		sprite.look.onTilemapChanged(null);
		pens.remove(sprite);
		plots.remove(sprite);
		tilemaps.remove(sprite);
		order.remove(sprite);
	}

	void clear() {
		for (Sprite sprite : order.keySet()) {
			if (sprite.penConfiguration != null) sprite.penConfiguration.whenUsed(null);
			if (sprite.plot != null) sprite.plot.whenUsed(null);
			if (sprite.look != null) sprite.look.onTilemapChanged(null);
		}
		order.clear();
		pens.clear();
		plots.clear();
		tilemaps.clear();
		next = 0;
	}
}
