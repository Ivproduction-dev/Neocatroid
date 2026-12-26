package org.catrobat.catroid.sensing;

import com.badlogic.gdx.math.Polygon;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class CollisionPolygonsTest {
	@Test
	public void reusesExactSizedRowsAndDoesNotRetainOldVertices() {
		CollisionPolygons first = new CollisionPolygons();
		CollisionPolygons second = new CollisionPolygons();
		Polygon a = new Polygon(new float[] {0, 0, 1, 0, 0, 1});
		Polygon b = new Polygon(new float[] {4, 4, 5, 4, 4, 5});
		float[][] rows = first.prepare(new Polygon[] {null, a});
		assertEquals(1, rows.length);
		assertSame(a.getTransformedVertices(), rows[0]);
		assertNotSame(rows, second.prepare(new Polygon[] {b, null}));
		CollisionPolygons.release(rows);
		assertNull(rows[0]);
		assertSame(rows, first.prepare(new Polygon[] {b, null}));
		assertSame(b.getTransformedVertices(), rows[0]);
		CollisionPolygons.release(rows);
		float[][] both = first.prepare(new Polygon[] {a, b});
		assertEquals(2, both.length);
		assertSame(a.getTransformedVertices(), both[0]);
		assertSame(b.getTransformedVertices(), both[1]);
		CollisionPolygons.release(both);
		assertEquals(0, first.prepare(new Polygon[] {null, null}).length);
	}
}
