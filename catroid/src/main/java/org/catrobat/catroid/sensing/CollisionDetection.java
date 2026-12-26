package org.catrobat.catroid.sensing;

import android.graphics.PointF;
import android.util.Log;

import com.badlogic.gdx.math.Circle;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Polygon;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.common.Constants;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.utils.NativeLookOptimizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@LunoClass
public final class CollisionDetection {


	private static final Vector2 intersectV1 = new Vector2();
	private static final Vector2 intersectV2 = new Vector2();
	private static final Vector2 edgeFirstPoint = new Vector2();
	private static final Vector2 edgeSecondPoint = new Vector2();
	private static final Vector2 fingerStart = new Vector2();
	private static final Vector2 fingerEnd = new Vector2();
	private static final Vector2 fingerCenter = new Vector2();

	private static final Circle fingerCollisionCircle = new Circle();

	private static boolean nativeNotWorkingLogged;
	private static boolean nativeFailureLogged;

	private CollisionDetection() {
	}

	public static boolean checkCollisionBetweenLooks(Look firstLook, Look secondLook) {
		if (firstLook == null || secondLook == null ||
				!firstLook.isVisible() || !firstLook.isLookVisible() ||
				!secondLook.isVisible() || !secondLook.isLookVisible()) {
			return false;
		}

		Rectangle firstHitbox = firstLook.getHitbox();
		Rectangle secondHitbox = secondLook.getHitbox();
		if (firstHitbox == null || secondHitbox == null || !firstHitbox.overlaps(secondHitbox)) {
			return false;
		}

		Polygon[] firstPolygons = firstLook.getCurrentCollisionPolygon();
		Polygon[] secondPolygons = secondLook.getCurrentCollisionPolygon();

		if (firstPolygons == null || secondPolygons == null || firstPolygons.length == 0 || secondPolygons.length == 0) {
			return false;
		}

		if (NativeLookOptimizer.isWorking) {
			BoundingBoxScratch scratch = boundingBoxScratch.get();
			float[][] firstPreparedPolys = scratch.firstPolygons.prepare(firstPolygons);
			float[][] secondPreparedPolys = scratch.secondPolygons.prepare(secondPolygons);
			try {
				return firstPreparedPolys.length != 0 && secondPreparedPolys.length != 0
						&& NativeLookOptimizer.checkSingleCollision(firstPreparedPolys, secondPreparedPolys);
			} catch (Throwable t) {
				if (!nativeFailureLogged) {
					nativeFailureLogged = true;
					Log.w(CollisionDetection.class.getSimpleName(), "Native collision failed, using java fallback", t);
				}
			} finally {
				CollisionPolygons.release(firstPreparedPolys);
				CollisionPolygons.release(secondPreparedPolys);
			}
		} else if (!nativeNotWorkingLogged) {
			nativeNotWorkingLogged = true;
			Log.w(CollisionDetection.class.getSimpleName(), "NativeLookOptimizer is not working, using java fallback");
		}
		return checkCollisionBetweenPolygonArrays(firstPolygons, secondPolygons);
	}


	private static final CollisionGrid grid = new CollisionGrid(CollisionGrid.Bounds.HITBOX);
	private static final IntArray sortedCandidates = new IntArray();

	public static synchronized void invalidateGrid() {
		grid.clear();
	}

	private static boolean beginQuery(Look look) {
		Rectangle box = look.getHitbox();
		return grid.beginQuery(box.x, box.y, box.x + box.width, box.y + box.height);
	}

	public static boolean checkCollisionWithAny(Look firstLook, List<Sprite> candidates,
			boolean useGrid) {
		if (!useGrid || candidates.size() < CollisionGrid.MIN_SPRITES) {
			return checkCollisionWithAnyLinear(firstLook, candidates);
		}
		synchronized (CollisionDetection.class) {
			grid.prepare(candidates, Integer.MIN_VALUE);
			if (!beginQuery(firstLook)) {
				return checkCollisionWithAnyLinear(firstLook, candidates);
			}
			for (int index = grid.next(); index >= 0; index = grid.next()) {
				Look look = grid.sprite(index).look;
				if (look != firstLook && checkCollisionBetweenLooks(firstLook, look)) {
					return true;
				}
			}
			return false;
		}
	}

	private static boolean checkCollisionWithAnyLinear(Look firstLook, List<Sprite> candidates) {
		for (Sprite candidate : candidates) {
			Look look = candidate.look;
			if (look != firstLook && checkCollisionBetweenLooks(firstLook, look)) {
				return true;
			}
		}
		return false;
	}

	public static Sprite findTouchingSprite(Look firstLook, Sprite self,
			List<Sprite> candidates, int candidatesVersion) {
		if (candidates.size() < CollisionGrid.MIN_SPRITES || firstLook.isPinnedToCamera()) {
			return findTouchingSpriteLinear(firstLook, self, candidates);
		}
		synchronized (CollisionDetection.class) {
			grid.prepare(candidates, candidatesVersion);
			if (!beginQuery(firstLook)) {
				return findTouchingSpriteLinear(firstLook, self, candidates);
			}
			sortedCandidates.clear();
			for (int index = grid.next(); index >= 0; index = grid.next()) {
				sortedCandidates.add(index);
			}
			sortedCandidates.sort();
			Rectangle opaque = firstLook.getOpaqueHitbox();
			for (int i = 0; i < sortedCandidates.size; i++) {
				Sprite sprite = grid.sprite(sortedCandidates.items[i]);
				if (sprite == self || !sprite.look.isLookVisible()) {
					continue;
				}
				if (opaque.overlaps(sprite.look.getOpaqueHitbox())
						&& checkCollisionBetweenLooks(firstLook, sprite.look)) {
					return sprite;
				}
			}
			return null;
		}
	}

	private static Sprite findTouchingSpriteLinear(Look firstLook, Sprite self,
			List<Sprite> candidates) {
		Rectangle opaque = null;
		for (Sprite sprite : candidates) {
			if (sprite == self || !sprite.look.isLookVisible()) {
				continue;
			}
			if (opaque == null) {
				opaque = firstLook.getOpaqueHitbox();
			}
			if (opaque.overlaps(sprite.look.getOpaqueHitbox())
					&& checkCollisionBetweenLooks(firstLook, sprite.look)) {
				return sprite;
			}
		}
		return null;
	}

	private static final class BoundingBoxScratch {
		private final CollisionPolygons firstPolygons = new CollisionPolygons();
		private final CollisionPolygons secondPolygons = new CollisionPolygons();
		private final ArrayList<Sprite> activeSprites = new ArrayList<>();
		private float[][][] allPolygons = new float[0][][];
		private Rectangle[] firstBoxes = new Rectangle[0];
		private Rectangle[] secondBoxes = new Rectangle[0];
		private final Rectangle fingerBox = new Rectangle();
	}

	private static final ThreadLocal<BoundingBoxScratch> boundingBoxScratch =
			new ThreadLocal<BoundingBoxScratch>() {
				@Override
				protected BoundingBoxScratch initialValue() {
					return new BoundingBoxScratch();
				}
			};

	private static boolean checkCollisionBetweenPolygonArrays(Polygon[] first, Polygon[] second) {

		BoundingBoxScratch scratch = boundingBoxScratch.get();
		scratch.firstBoxes = fillBoundingBoxesOfCollisionPolygons(first, scratch.firstBoxes);
		scratch.secondBoxes = fillBoundingBoxesOfCollisionPolygons(second, scratch.secondBoxes);
		Rectangle[] firstBoxes = scratch.firstBoxes;
		Rectangle[] secondBoxes = scratch.secondBoxes;


		for (int firstIndex = 0; firstIndex < first.length; firstIndex++) {
			for (int secondIndex = 0; secondIndex < second.length; secondIndex++) {

				if (firstBoxes[firstIndex].overlaps(secondBoxes[secondIndex])) {

					if (intersectPolygons(first[firstIndex], second[secondIndex])) {
						return true;
					}
				}
			}
		}



		if (checkContainment(first, second, firstBoxes, secondBoxes)) {
			return true;
		}

		return false;
	}



	private static boolean checkCollisionBetweenPolygonArraysSAT(Polygon[] first, Polygon[] second, Rectangle[] firstBoxes, Rectangle[] secondBoxes) {
		if (first == null || second == null) return false;

		for (int firstIndex = 0; firstIndex < first.length; firstIndex++) {
			Polygon firstPolygon = first[firstIndex];

			if (firstPolygon == null || firstPolygon.getTransformedVertices() == null || firstPolygon.getTransformedVertices().length < 6) {
				continue;
			}

			for (int secondIndex = 0; secondIndex < second.length; secondIndex++) {
				Polygon secondPolygon = second[secondIndex];
				if (secondPolygon == null || secondPolygon.getTransformedVertices() == null || secondPolygon.getTransformedVertices().length < 6) {
					continue;
				}


				if (firstBoxes[firstIndex] != null && secondBoxes[secondIndex] != null &&
						firstBoxes[firstIndex].overlaps(secondBoxes[secondIndex]))
				{


					if (Intersector.overlapConvexPolygons(firstPolygon, secondPolygon)) {
						return true;
					}
				}
			}
		}

		return false;
	}


	private static Rectangle[] fillBoundingBoxesOfCollisionPolygons(Polygon[] polygons,
			Rectangle[] boundingBoxes) {
		if (boundingBoxes.length < polygons.length) {
			boundingBoxes = Arrays.copyOf(boundingBoxes,
					Math.max(polygons.length, boundingBoxes.length * 2));
		}
		for (int i = 0; i < polygons.length; i++) {
			if (boundingBoxes[i] == null) {
				boundingBoxes[i] = new Rectangle();
			}
			if (polygons[i] != null) {
				computeBoundingRectangle(polygons[i], boundingBoxes[i]);
			} else {
				boundingBoxes[i].set(0f, 0f, 0f, 0f);
			}
		}
		return boundingBoxes;
	}

	private static void computeBoundingRectangle(Polygon polygon, Rectangle out) {
		float[] vertices = polygon.getTransformedVertices();
		float minX = vertices[0];
		float minY = vertices[1];
		float maxX = vertices[0];
		float maxY = vertices[1];
		for (int i = 2; i < vertices.length; i += 2) {
			float x = vertices[i];
			float y = vertices[i + 1];
			if (x < minX) {
				minX = x;
			}
			if (x > maxX) {
				maxX = x;
			}
			if (y < minY) {
				minY = y;
			}
			if (y > maxY) {
				maxY = y;
			}
		}
		out.set(minX, minY, maxX - minX, maxY - minY);
	}

	public static boolean intersectPolygons(Polygon first, Polygon second) {
		if (first == null || second == null) return false;

		float[] firstVertices = first.getTransformedVertices();
		int firstLength = firstVertices.length;


		if (firstLength < 4) {
			return false;
		}


		Vector2 v1 = CollisionDetection.intersectV1;
		Vector2 v2 = CollisionDetection.intersectV2;

		for (int firstIndex = 0; firstIndex < firstLength; firstIndex += 2) {
			v1.x = firstVertices[firstIndex];
			v1.y = firstVertices[firstIndex + 1];

			v2.x = firstVertices[(firstIndex + 2) % firstLength];
			v2.y = firstVertices[(firstIndex + 3) % firstLength];


			if (Intersector.intersectSegmentPolygon(v1, v2, second)) {
				return true;
			}
		}
		return false;
	}


	private static boolean checkVertexContainment(Polygon[] inner, Polygon[] outer, Rectangle[] innerBoxes, Rectangle[] outerBoxes) {
		for (int i = 0; i < inner.length; i++) {
			Polygon innerPolygon = inner[i];
			if (innerPolygon == null) continue;

			float[] innerVertices = innerPolygon.getTransformedVertices();

			if (innerVertices.length < 2) {
				continue;
			}
			float testX = innerVertices[0];
			float testY = innerVertices[1];




			boolean potentiallyContained = false;
			for (int outerIndex = 0; outerIndex < outer.length; outerIndex++) {
				Rectangle outerBox = outerBoxes[outerIndex];
				if (outerBox != null && outerBox.contains(testX, testY)) {
					potentiallyContained = true;
					break;
				}
			}
			if (!potentiallyContained) continue;


			for (int j = 0; j < outer.length; j++) {
				Polygon outerPolygon = outer[j];
				if (outerPolygon == null) continue;


				if (innerBoxes[i] != null && outerBoxes[j] != null && innerBoxes[i].overlaps(outerBoxes[j])) {

					if (outerPolygon.contains(testX, testY)) {




						return true;
					}
				}
			}
		}
		return false;
	}

	private static boolean checkContainment(Polygon[] first, Polygon[] second, Rectangle[] firstBoxes, Rectangle[] secondBoxes) {

		if (checkVertexContainment(first, second, firstBoxes, secondBoxes)) {
			return true;
		}

		if (checkVertexContainment(second, first, secondBoxes, firstBoxes)) {
			return true;
		}
		return false;
	}





	public static String getSecondSpriteNameFromCollisionFormulaString(String formula, Project currentProject) {
		if (currentProject == null || formula == null) return null;

		int indexOfSpriteInFormula = formula.length();
		String secondSpriteName = null;



		for (Scene scene : currentProject.getSceneList()) {
			if (scene == null) continue;
			for (Sprite sprite : scene.getSpriteList()) {
				if (sprite == null || sprite.getName() == null) continue;

				if (formula.endsWith(sprite.getName())) {
					int index = formula.lastIndexOf(sprite.getName());


					if (index >= 0 && index < indexOfSpriteInFormula) {
						indexOfSpriteInFormula = index;
						secondSpriteName = sprite.getName();
					}
				}
			}
		}

		return secondSpriteName;
	}

	public static boolean collidesWithEdge(Polygon[] currentCollisionPolygon, Rectangle screen) {
		if (currentCollisionPolygon == null || screen == null) return false;


		Vector2 firstPoint = CollisionDetection.edgeFirstPoint;
		Vector2 secondPoint = CollisionDetection.edgeSecondPoint;


		for (Polygon polygon : currentCollisionPolygon) {
			if (polygon == null) continue;
			float[] transformedVertices = polygon.getTransformedVertices();
			int len = transformedVertices.length;

			if (len < 4) continue;

			for (int i = 0; i < len; i += 2) {
				firstPoint.set(transformedVertices[i], transformedVertices[i + 1]);

				secondPoint.set(transformedVertices[(i + 2) % len], transformedVertices[(i + 3) % len]);


				boolean firstIn = screen.contains(firstPoint);
				boolean secondIn = screen.contains(secondPoint);

				if (firstIn != secondIn) {
					return true;
				}




				if (!firstIn && !secondIn) {
					if (Intersector.intersectSegmentRectangle(firstPoint, secondPoint, screen)) {
						return true;
					}
				}
			}
		}
		return false;
	}


	public static double collidesWithFinger(Polygon[] currentCollisionPolygon, ArrayList<PointF> touchingPoints) {
		if (currentCollisionPolygon == null || touchingPoints == null || touchingPoints.isEmpty()) {
			return 0d;
		}


		Vector2 start = CollisionDetection.fingerStart;
		Vector2 end = CollisionDetection.fingerEnd;
		Vector2 center = CollisionDetection.fingerCenter;
		float touchRadius = Constants.COLLISION_WITH_FINGER_TOUCH_RADIUS;
		float touchRadiusSq = touchRadius * touchRadius;

		for (PointF point : touchingPoints) {
			if (point == null) continue;
			center.set(point.x, point.y);
			boolean intersected = false;
			int containedInCount = 0;

			for (Polygon polygon : currentCollisionPolygon) {
				if (polygon == null) continue;


				Rectangle boundingRectangle = boundingBoxScratch.get().fingerBox;
				computeBoundingRectangle(polygon, boundingRectangle);


				fingerCollisionCircle.set(center.x, center.y, touchRadius);
				if (!Intersector.overlaps(fingerCollisionCircle, boundingRectangle)) {
					continue;
				}



				float[] vertices = polygon.getTransformedVertices();
				int numVertices = vertices.length / 2;
				if (numVertices < 2) continue;

				for (int i = 0; i < numVertices; i++) {
					int i2 = (i + 1) % numVertices;
					start.set(vertices[i * 2], vertices[i * 2 + 1]);
					end.set(vertices[i2 * 2], vertices[i2 * 2 + 1]);

					if (Intersector.intersectSegmentCircle(start, end, center, touchRadiusSq)) {
						intersected = true;
						break;
					}
				}

				if (intersected) {
					break;
				}



				if (polygon.contains(center.x, center.y)) {
					containedInCount++;
				}
			}

			if (intersected) {
				return 1d;
			}



			if (containedInCount % 2 != 0) {
				return 1d;
			}

		}

		return 0d;
	}

	public static List<Sprite[]> findAllCollisions(List<Sprite> sprites) {
		List<Sprite[]> result = new ArrayList<>();
		if (sprites == null || sprites.size() < 2) {
			return result;
		}
		BoundingBoxScratch scratch = boundingBoxScratch.get();
		List<Sprite> active = scratch.activeSprites;
		try {
			for (Sprite sprite : sprites) {
				if (sprite != null && sprite.look != null && sprite.look.isVisible() && sprite.look.isLookVisible()) {
					active.add(sprite);
				}
			}
			if (active.size() < 2) {
				return result;
			}
			if (scratch.allPolygons.length != active.size()) {
				scratch.allPolygons = Arrays.copyOf(scratch.allPolygons, active.size());
			}
			float[][][] all = scratch.allPolygons;
			for (int i = 0; i < active.size(); i++) {
				all[i] = CollisionPolygons.prepare(active.get(i).look.getCurrentCollisionPolygon(), all[i]);
			}
			int[] pairs = NativeLookOptimizer.checkAllCollisions(all);
			if (pairs != null) {
				for (int i = 0; i < pairs.length; i += 2) {
					result.add(new Sprite[]{active.get(pairs[i]), active.get(pairs[i + 1])});
				}
			}
			return result;
		} finally {
			active.clear();
			for (float[][] rows : scratch.allPolygons) {
				CollisionPolygons.release(rows);
			}
		}
	}
}
