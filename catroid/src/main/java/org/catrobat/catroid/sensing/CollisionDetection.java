package org.catrobat.catroid.sensing;

import android.graphics.PointF;
import android.util.Log;

import com.badlogic.gdx.math.Circle;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Polygon;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.common.Constants;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.utils.NativeLookOptimizer;
import org.catrobat.catroid.utils.PerformanceTracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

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
			float[][] firstPreparedPolys = new float[firstPolygons.length][];
			int firstCount = 0;
			for (int i = 0; i < firstPolygons.length; i++) {
				float[] verts = (firstPolygons[i] != null) ? firstPolygons[i].getTransformedVertices() : null;
				if (verts != null && verts.length >= 6) {
					firstPreparedPolys[firstCount++] = verts;
				}
			}
			if (firstCount < firstPolygons.length) {
				firstPreparedPolys = Arrays.copyOf(firstPreparedPolys, firstCount);
			}

			float[][] secondPreparedPolys = new float[secondPolygons.length][];
			int secondCount = 0;
			for (int i = 0; i < secondPolygons.length; i++) {
				float[] verts = (secondPolygons[i] != null) ? secondPolygons[i].getTransformedVertices() : null;
				if (verts != null && verts.length >= 6) {
					secondPreparedPolys[secondCount++] = verts;
				}
			}
			if (secondCount < secondPolygons.length) {
				secondPreparedPolys = Arrays.copyOf(secondPreparedPolys, secondCount);
			}

			if (firstCount == 0 || secondCount == 0) {
				return false;
			}
			try {
				return NativeLookOptimizer.checkSingleCollision(firstPreparedPolys, secondPreparedPolys);
			} catch (Throwable t) {
				if (!nativeFailureLogged) {
					nativeFailureLogged = true;
					Log.w(CollisionDetection.class.getSimpleName(), "Native collision failed, using java fallback", t);
				}
			}
		} else if (!nativeNotWorkingLogged) {
			nativeNotWorkingLogged = true;
			Log.w(CollisionDetection.class.getSimpleName(), "NativeLookOptimizer is not working, using java fallback");
		}
		return checkCollisionBetweenPolygonArrays(firstPolygons, secondPolygons);
	}


	private static final int GRID_MIN_CANDIDATES = 32;
	private static final int GRID_MAX_CELLS_PER_LOOK = 64;
	private static List<Sprite> gridCandidates;
	private static int gridCandidatesVersion = Integer.MIN_VALUE;
	private static Sprite[] gridSprites;
	private static boolean[] gridPinned;
	private static Look[] gridLooks;
	private static Rectangle[] gridHitboxes;
	private static Map<Long, List<Integer>> gridCells;
	private static List<Integer> gridOverflow;
	private static Map<Look, Integer> gridIndex;
	private static int[] gridSeen;
	private static int gridQueryStamp;
	private static float gridCellSize = 128f;

	public static boolean checkCollisionWithAny(Look firstLook, List<Sprite> candidates,
			boolean useGrid) {
		if (!useGrid || candidates.size() < GRID_MIN_CANDIDATES) {
			return checkCollisionWithAnyLinear(firstLook, candidates);
		}
		synchronized (CollisionDetection.class) {
			if (gridCandidates != candidates
					|| gridCandidatesVersion != Integer.MIN_VALUE
					|| !updateGridDirtyLooks()) {
				buildGrid(candidates, Integer.MIN_VALUE);
			}
			return queryGrid(firstLook);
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
		if (candidates.size() < GRID_MIN_CANDIDATES || firstLook.isPinnedToCamera()) {
			return findTouchingSpriteLinear(firstLook, self, candidates);
		}
		synchronized (CollisionDetection.class) {
			if (gridCandidates != candidates
					|| gridCandidatesVersion != candidatesVersion
					|| !updateGridDirtyLooks()) {
				buildGrid(candidates, candidatesVersion);
			}
			Rectangle hitbox = firstLook.getHitbox();
			if (isGridOverflow(hitbox)) {
				return findTouchingSpriteLinear(firstLook, self, candidates);
			}
			List<Integer> indices = new ArrayList<>(gridOverflow);
			gridQueryStamp++;
			if (gridQueryStamp == Integer.MAX_VALUE) {
				Arrays.fill(gridSeen, 0);
				gridQueryStamp = 1;
			}
			for (int index : gridOverflow) {
				gridSeen[index] = gridQueryStamp;
			}
			long minX = cellOf(hitbox.x);
			long maxX = cellOf(hitbox.x + hitbox.width);
			long minY = cellOf(hitbox.y);
			long maxY = cellOf(hitbox.y + hitbox.height);
			for (long cellX = minX; cellX <= maxX; cellX++) {
				for (long cellY = minY; cellY <= maxY; cellY++) {
					List<Integer> cell = gridCells.get(cellKey(cellX, cellY));
					if (cell == null) {
						continue;
					}
					for (int index : cell) {
						if (gridSeen[index] != gridQueryStamp) {
							gridSeen[index] = gridQueryStamp;
							indices.add(index);
						}
					}
				}
			}
			indices.sort(null);
			Rectangle opaque = firstLook.getOpaqueHitbox();
			for (int index : indices) {
				Sprite sprite = gridSprites[index];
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

	private static boolean buildGrid(List<Sprite> candidates, int candidatesVersion) {
		List<Look> consumedDirty = Look.consumeCollisionDirtyLooks();
		if (PerformanceTracker.enabled && consumedDirty != null) {
			PerformanceTracker.dirtyLooks += consumedDirty.size();
		}
		Look.releaseCollisionDirtyLooks(consumedDirty);
		int count = candidates.size();
		Sprite[] sprites = new Sprite[count];
		boolean[] pinned = new boolean[count];
		Look[] looks = new Look[count];
		Rectangle[] hitboxes = new Rectangle[count];
		float sizeSum = 0f;
		for (int i = 0; i < count; i++) {
			Sprite sprite = candidates.get(i);
			Look look = sprite.look;
			sprites[i] = sprite;
			pinned[i] = look.isPinnedToCamera();
			looks[i] = look;
			Rectangle hitbox = look.getHitbox();
			hitboxes[i] = new Rectangle(hitbox);
			sizeSum += Math.max(Math.abs(hitbox.width), Math.abs(hitbox.height));
		}
		float averageSize = sizeSum / count;
		gridCellSize = Math.max(64f, Math.min(256f, averageSize));
		gridCandidates = candidates;
		gridCandidatesVersion = candidatesVersion;
		gridSprites = sprites;
		gridPinned = pinned;
		gridLooks = looks;
		gridHitboxes = hitboxes;
		gridCells = new HashMap<>();
		gridOverflow = new ArrayList<>();
		gridIndex = new IdentityHashMap<>();
		gridSeen = new int[count];
		gridQueryStamp = 0;
		for (int i = 0; i < count; i++) {
			gridIndex.put(looks[i], i);
			insertIntoGrid(i, hitboxes[i], pinned[i]);
		}
		return true;
	}

	private static boolean updateGridDirtyLooks() {
		List<Look> dirty = Look.consumeCollisionDirtyLooks();
		if (dirty == null) {
			return false;
		}
		if (PerformanceTracker.enabled) {
			PerformanceTracker.dirtyLooks += dirty.size();
		}
		try {
			return updateGridDirtyLooks(dirty);
		} finally {
			Look.releaseCollisionDirtyLooks(dirty);
		}
	}

	private static boolean updateGridDirtyLooks(List<Look> dirty) {
		for (Look look : dirty) {
			Integer index = gridIndex.get(look);
			if (index == null) {
				continue;
			}
			removeFromGrid(index, gridHitboxes[index], gridPinned[index]);
			Rectangle hitbox = new Rectangle(look.getHitbox());
			gridHitboxes[index] = hitbox;
			gridPinned[index] = look.isPinnedToCamera();
			insertIntoGrid(index, hitbox, gridPinned[index]);
		}
		return true;
	}

	private static boolean isGridOverflow(Rectangle hitbox) {
		if (!Float.isFinite(hitbox.x) || !Float.isFinite(hitbox.y)
				|| !Float.isFinite(hitbox.width) || !Float.isFinite(hitbox.height)
				|| hitbox.width < 0 || hitbox.height < 0) {
			return true;
		}
		long cellsX = cellOf(hitbox.x + hitbox.width) - cellOf(hitbox.x) + 1;
		long cellsY = cellOf(hitbox.y + hitbox.height) - cellOf(hitbox.y) + 1;
		return cellsX > GRID_MAX_CELLS_PER_LOOK || cellsY > GRID_MAX_CELLS_PER_LOOK
				|| cellsX * cellsY > GRID_MAX_CELLS_PER_LOOK;
	}

	private static long cellOf(float value) {
		return (long) Math.floor(value / gridCellSize);
	}

	private static long cellKey(long cellX, long cellY) {
		return (cellX << 32) ^ (cellY & 0xffffffffL);
	}

	private static void insertIntoGrid(int index, Rectangle hitbox, boolean pinned) {
		if (pinned || isGridOverflow(hitbox)) {
			gridOverflow.add(index);
			return;
		}
		long minX = cellOf(hitbox.x);
		long maxX = cellOf(hitbox.x + hitbox.width);
		long minY = cellOf(hitbox.y);
		long maxY = cellOf(hitbox.y + hitbox.height);
		for (long cellX = minX; cellX <= maxX; cellX++) {
			for (long cellY = minY; cellY <= maxY; cellY++) {
				long key = cellKey(cellX, cellY);
				List<Integer> cell = gridCells.get(key);
				if (cell == null) {
					cell = new ArrayList<>();
					gridCells.put(key, cell);
				}
				cell.add(index);
			}
		}
	}

	private static void removeFromGrid(int index, Rectangle hitbox, boolean pinned) {
		if (pinned || isGridOverflow(hitbox)) {
			gridOverflow.remove(Integer.valueOf(index));
			return;
		}
		long minX = cellOf(hitbox.x);
		long maxX = cellOf(hitbox.x + hitbox.width);
		long minY = cellOf(hitbox.y);
		long maxY = cellOf(hitbox.y + hitbox.height);
		for (long cellX = minX; cellX <= maxX; cellX++) {
			for (long cellY = minY; cellY <= maxY; cellY++) {
				List<Integer> cell = gridCells.get(cellKey(cellX, cellY));
				if (cell != null) {
					cell.remove(Integer.valueOf(index));
				}
			}
		}
	}

	private static boolean queryGrid(Look firstLook) {
		for (int index : gridOverflow) {
			Look look = gridLooks[index];
			if (look != firstLook && checkCollisionBetweenLooks(firstLook, look)) {
				return true;
			}
		}
		Rectangle hitbox = firstLook.getHitbox();
		if (isGridOverflow(hitbox)) {
			for (Look look : gridLooks) {
				if (look != firstLook && checkCollisionBetweenLooks(firstLook, look)) {
					return true;
				}
			}
			return false;
		}
		gridQueryStamp++;
		if (gridQueryStamp == Integer.MAX_VALUE) {
			Arrays.fill(gridSeen, 0);
			gridQueryStamp = 1;
		}
		long minX = cellOf(hitbox.x);
		long maxX = cellOf(hitbox.x + hitbox.width);
		long minY = cellOf(hitbox.y);
		long maxY = cellOf(hitbox.y + hitbox.height);
		for (long cellX = minX; cellX <= maxX; cellX++) {
			for (long cellY = minY; cellY <= maxY; cellY++) {
				List<Integer> cell = gridCells.get(cellKey(cellX, cellY));
				if (cell == null) {
					continue;
				}
				for (int index : cell) {
					if (gridSeen[index] == gridQueryStamp) {
						continue;
					}
					gridSeen[index] = gridQueryStamp;
					Look look = gridLooks[index];
					if (look != firstLook && checkCollisionBetweenLooks(firstLook, look)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static final class BoundingBoxScratch {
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
		if (sprites == null || sprites.size() < 2) {
			return new ArrayList<>();
		}



		List<Sprite> activeSprites = new ArrayList<>();
		for (Sprite sprite : sprites) {
			if (sprite != null && sprite.look != null && sprite.look.isVisible() && sprite.look.isLookVisible()) {
				activeSprites.add(sprite);
			}
		}

		if (activeSprites.size() < 2) {
			return new ArrayList<>();
		}

		float[][][] allPolygons = new float[activeSprites.size()][][];
		for (int i = 0; i < activeSprites.size(); i++) {
			Polygon[] lookPolygons = activeSprites.get(i).look.getCurrentCollisionPolygon();
			if (lookPolygons == null || lookPolygons.length == 0) {
				allPolygons[i] = new float[0][];
				continue;
			}
			float[][] spritePolys = new float[lookPolygons.length][];
			int polyCount = 0;
			for (int j = 0; j < lookPolygons.length; j++) {
				if (lookPolygons[j] != null) {
					float[] verts = lookPolygons[j].getTransformedVertices();
					if (verts != null && verts.length >= 6) {
						spritePolys[polyCount++] = verts;
					}
				}
			}
			if (polyCount < lookPolygons.length) {
				spritePolys = Arrays.copyOf(spritePolys, polyCount);
			}
			allPolygons[i] = spritePolys;
		}

		int[] collidingPairs = NativeLookOptimizer.checkAllCollisions(allPolygons);


		List<Sprite[]> result = new ArrayList<>();
		if (collidingPairs != null) {
			for (int i = 0; i < collidingPairs.length; i += 2) {
				Sprite sprite1 = activeSprites.get(collidingPairs[i]);
				Sprite sprite2 = activeSprites.get(collidingPairs[i+1]);
				result.add(new Sprite[]{sprite1, sprite2});
			}
		}
		return result;
	}
}