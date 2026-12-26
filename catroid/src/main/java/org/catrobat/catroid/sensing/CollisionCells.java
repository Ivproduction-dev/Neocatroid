package org.catrobat.catroid.sensing;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.LongMap;

import java.util.ArrayDeque;
import java.util.Arrays;

/** Broad phase only. The caller holds its grid lock through the entire query. */
final class CollisionCells {
	private static final int MAX_CELLS = 64;
	private static final int MAX_COORDINATE = 1_000_000_000;

	private enum Kind { EMPTY, NORMAL, PINNED, OVERFLOW }

	private static final class Range {
		Kind kind = Kind.EMPTY;
		int left;
		int bottom;
		int right;
		int top;

		boolean contains(int x, int y) {
			return kind == Kind.NORMAL && x >= left && x <= right && y >= bottom && y <= top;
		}

		boolean sameAs(Range other) {
			return kind == other.kind && (kind != Kind.NORMAL || (left == other.left && right == other.right
					&& bottom == other.bottom && top == other.top));
		}
	}

	private final LongMap<IntArray> cells = new LongMap<>();
	private final ArrayDeque<IntArray> spare = new ArrayDeque<>();
	private final IntArray pinned = new IntArray(false, 4);
	private final IntArray overflow = new IntArray(false, 4);
	private Range[] ranges = new Range[0];
	private Range work = new Range();
	private float cellSize;
	private int[] seen = new int[0];
	private int stamp;
	private int queryX;
	private int queryY;
	private IntArray bucket;
	private int cursor;

	void reset(int count, float size) {
		for (IntArray cell : cells.values()) {
			cell.clear();
			spare.add(cell);
		}
		cells.clear();
		pinned.clear();
		overflow.clear();
		cellSize = size;
		ensureCapacity(count);
		for (Range range : ranges) {
			range.kind = Kind.EMPTY;
		}
	}

	void ensureCapacity(int count) {
		if (count <= ranges.length) {
			return;
		}
		int previous = ranges.length;
		ranges = Arrays.copyOf(ranges, Math.max(count, previous * 2));
		seen = Arrays.copyOf(seen, ranges.length);
		for (int i = previous; i < ranges.length; i++) {
			ranges[i] = new Range();
		}
	}

	private Kind bounds(float left, float bottom, float right, float top) {
		if (!(left <= right && bottom <= top)) {
			return Kind.OVERFLOW;
		}
		work.left = (int) Math.floor((double) left / cellSize);
		work.right = (int) Math.floor((double) right / cellSize);
		work.bottom = (int) Math.floor((double) bottom / cellSize);
		work.top = (int) Math.floor((double) top / cellSize);
		if (work.left < -MAX_COORDINATE || work.right > MAX_COORDINATE
				|| work.bottom < -MAX_COORDINATE || work.top > MAX_COORDINATE) {
			return Kind.OVERFLOW;
		}
		long width = work.right - work.left + 1L;
		long height = work.top - work.bottom + 1L;
		return width * height > MAX_CELLS ? Kind.OVERFLOW : Kind.NORMAL;
	}

	boolean update(int index, float left, float bottom, float right, float top, boolean pinnedToCamera) {
		work.kind = pinnedToCamera ? Kind.PINNED : bounds(left, bottom, right, top);
		Range previous = ranges[index];
		if (previous.sameAs(work)) {
			return false;
		}
		changeMembership(index, previous, work, false);
		changeMembership(index, work, previous, true);
		ranges[index] = work;
		work = previous;
		return true;
	}

	void remove(int index) {
		work.kind = Kind.EMPTY;
		changeMembership(index, ranges[index], work, false);
		ranges[index].kind = Kind.EMPTY;
	}

	private static long key(int x, int y) {
		return ((long) x << 32) | (y & 0xffffffffL);
	}

	private void changeMembership(int index, Range range, Range retained, boolean add) {
		if (range.kind == Kind.EMPTY) {
			return;
		}
		if (range.kind != Kind.NORMAL) {
			IntArray list = range.kind == Kind.PINNED ? pinned : overflow;
			if (add) {
				list.add(index);
			} else {
				list.removeValue(index);
			}
			return;
		}
		for (int x = range.left; x <= range.right; x++) {
			for (int y = range.bottom; y <= range.top; y++) {
				if (retained.contains(x, y)) {
					continue;
				}
				long key = key(x, y);
				IntArray cell = cells.get(key);
				if (add) {
					if (cell == null) {
						cell = spare.isEmpty() ? new IntArray(false, 4) : spare.removeLast();
						cells.put(key, cell);
					}
					cell.add(index);
				} else if (cell.removeValue(index) && cell.size == 0) {
					cells.remove(key);
					spare.add(cell);
				}
			}
		}
	}

	boolean beginQuery(float left, float bottom, float right, float top) {
		if (bounds(left, bottom, right, top) != Kind.NORMAL) {
			return false;
		}
		if (++stamp == Integer.MAX_VALUE) {
			Arrays.fill(seen, 0);
			stamp = 1;
		}
		queryX = work.left;
		queryY = work.bottom;
		bucket = pinned;
		cursor = 0;
		return true;
	}

	int next() {
		while (true) {
			while (bucket != null && cursor < bucket.size) {
				int index = bucket.items[cursor++];
				if (seen[index] != stamp) {
					seen[index] = stamp;
					return index;
				}
			}
			cursor = 0;
			if (bucket == pinned) {
				bucket = overflow;
			} else if (queryX > work.right) {
				return -1;
			} else {
				bucket = cells.get(key(queryX, queryY));
				if (++queryY > work.top) {
					queryY = work.bottom;
					queryX++;
				}
			}
		}
	}
}
