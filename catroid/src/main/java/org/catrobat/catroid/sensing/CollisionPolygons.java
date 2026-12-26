package org.catrobat.catroid.sensing;

import com.badlogic.gdx.math.Polygon;

import java.util.Arrays;

/** JNI reads the entire outer array, so every row must be a live polygon. */
final class CollisionPolygons {
	private static final float[][] EMPTY = new float[0][];
	private static final int LARGE_POLYGON_COUNT = 16;
	private final float[][][] bySize = new float[LARGE_POLYGON_COUNT + 1][][];

	float[][] prepare(Polygon[] polygons) {
		int slot = Math.min(polygons.length, LARGE_POLYGON_COUNT);
		bySize[slot] = prepare(polygons, bySize[slot]);
		return bySize[slot];
	}

	static float[][] prepare(Polygon[] polygons, float[][] rows) {
		if (polygons == null || polygons.length == 0) {
			return EMPTY;
		}
		if (rows == null) {
			rows = EMPTY;
		}
		int count = 0;
		for (Polygon polygon : polygons) {
			float[] vertices = polygon == null ? null : polygon.getTransformedVertices();
			if (vertices != null && vertices.length >= 6) {
				if (count == rows.length) {
					rows = Arrays.copyOf(rows, polygons.length);
				}
				rows[count++] = vertices;
			}
		}
		if (count == 0) {
			return EMPTY;
		}
		return count == rows.length ? rows : Arrays.copyOf(rows, count);
	}

	static void release(float[][] rows) {
		if (rows != null) {
			Arrays.fill(rows, null);
		}
	}
}
