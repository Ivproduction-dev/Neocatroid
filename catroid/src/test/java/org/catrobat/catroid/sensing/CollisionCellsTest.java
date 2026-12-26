package org.catrobat.catroid.sensing;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CollisionCellsTest {
	private final CollisionCells cells = new CollisionCells();

	@Test
	public void onlyChangedCellsAreUpdatedAndOverlappingQueriesDoNotRepeatIndices() {
		cells.reset(2, 64f);
		cells.update(0, -63, 1, 65, 20, false);
		cells.update(1, 1, 1, 3, 4, false);
		assertFalse(cells.update(0, -61, 5, 80, 30, false));
		assertTrue(cells.update(0, 1, 5, 128, 30, false));
		assertTrue(cells.beginQuery(-31, 0, -1, 20));
		assertEquals(-1, cells.next());
		assertTrue(cells.beginQuery(0, 0, 128, 30));
		assertEquals(0, cells.next());
		assertEquals(1, cells.next());
		assertEquals(-1, cells.next());
		assertTrue(cells.beginQuery(128, 0, 129, 1));
		assertEquals(0, cells.next());
	}

	@Test
	public void pinnedAndOversizedBoundsCanReturnToRegularCells() {
		cells.reset(1, 64f);
		cells.update(0, 1, 1, 5, 7, false);
		assertFalse(foundFarAway());
		cells.update(0, 1, 1, 5, 7, true);
		assertTrue(foundFarAway());
		cells.update(0, 0, 0, 64 * 64, 1, false);
		assertTrue(foundFarAway());
		cells.update(0, 0, 0, 64 * 64 - 1, 1, false);
		assertFalse(foundFarAway());
		cells.remove(0);
		assertTrue(cells.beginQuery(0, 0, 3, 3));
		assertEquals(-1, cells.next());
	}

	@Test
	public void unsafeQueriesFallBackAndResetDropsOldEntries() {
		cells.reset(1, 64f);
		cells.update(0, Float.NaN, 0, 1, 1, false);
		assertTrue(foundFarAway());
		assertFalse(cells.beginQuery(0, 0, Float.POSITIVE_INFINITY, 0));
		assertFalse(cells.beginQuery(Float.MAX_VALUE, 0, Float.MAX_VALUE, 0));
		assertFalse(cells.beginQuery(0, 0, 64 * 64, 0));
		cells.reset(1, 128f);
		assertFalse(foundFarAway());
	}

	private boolean foundFarAway() {
		assertTrue(cells.beginQuery(-5000, 1, -4990, 7));
		return cells.next() == 0;
	}
}
