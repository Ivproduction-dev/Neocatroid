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
import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.utils.NativeLookOptimizer;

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

	public interface SpriteFilter {
		boolean accept(Sprite sprite);
	}

	private static final class MaskTransform {
		private LookData.AlphaMask mask;
		private float centerX;
		private float centerY;
		private float originX;
		private float originY;
		private float cos;
		private float sin;
		private float inverseScaleX;
		private float inverseScaleY;
		private float imageScaleX;
		private float imageScaleY;
		private float width;
		private float height;
		private boolean flipped;

		private void set(Look look, LookData.AlphaMask alphaMask) {
			mask = alphaMask;
			centerX = look.getX() + look.getOriginX();
			centerY = look.getY() + look.getOriginY();
			originX = look.getOriginX();
			originY = look.getOriginY();
			double radians = Math.toRadians(look.getRotation());
			cos = (float) Math.cos(radians);
			sin = (float) Math.sin(radians);
			inverseScaleX = 1f / look.getScaleX();
			inverseScaleY = 1f / look.getScaleY();
			width = look.getWidth();
			height = look.getHeight();
			imageScaleX = (float) alphaMask.getImageWidth() / width;
			imageScaleY = (float) alphaMask.getImageHeight() / height;
			flipped = look.isCollisionFlippedX();
		}

		private float cellWorldSize(Look look) {
			float cellWidth = Math.abs(look.getScaleX()) * width / mask.getMaskWidth();
			float cellHeight = Math.abs(look.getScaleY()) * height / mask.getMaskHeight();
			return Math.min(cellWidth, cellHeight);
		}

		private boolean isOpaqueAt(float worldX, float worldY) {
			float deltaX = worldX - centerX;
			float deltaY = worldY - centerY;
			float localX = originX + (cos * deltaX + sin * deltaY) * inverseScaleX;
			float localY = originY + (-sin * deltaX + cos * deltaY) * inverseScaleY;
			float pixelX = flipped ? (width - localX) * imageScaleX : localX * imageScaleX;
			float pixelY = (height - localY) * imageScaleY;
			return mask.isOpaqueAtImagePoint(pixelX, pixelY);
		}
	}

	private static final MaskTransform firstMaskTransform = new MaskTransform();
	private static final MaskTransform secondMaskTransform = new MaskTransform();

	private CollisionDetection() {
	}

	public static boolean checkCollisionBetweenLooks(Look firstLook, Look secondLook) {
		if (firstLook == null || secondLook == null ||
				!firstLook.isVisible() || !firstLook.isLookVisible() ||
				!secondLook.isVisible() || !secondLook.isLookVisible()) {
			return false;
		}

		LookData.AlphaMask firstMask = firstLook.getCollisionAlphaMask();
		LookData.AlphaMask secondMask = secondLook.getCollisionAlphaMask();
		if ((firstMask != null && firstMask.isEmpty()) || (secondMask != null && secondMask.isEmpty())) {
			return false;
		}
		Rectangle firstHitbox = firstLook.getOpaqueHitbox();
		Rectangle secondHitbox = secondLook.getOpaqueHitbox();
		if (firstHitbox == null || secondHitbox == null || !firstHitbox.overlaps(secondHitbox)) {
			return false;
		}
		if (firstMask != null && secondMask != null) {
			return checkAlphaMaskCollision(firstLook, firstMask, firstHitbox,
					secondLook, secondMask, secondHitbox);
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


	private static final int MAX_MASK_SAMPLES = 65536;

	private static boolean checkAlphaMaskCollision(Look firstLook, LookData.AlphaMask firstMask,
			Rectangle firstHitbox, Look secondLook, LookData.AlphaMask secondMask,
			Rectangle secondHitbox) {
		float intersectionX = Math.max(firstHitbox.x, secondHitbox.x);
		float intersectionY = Math.max(firstHitbox.y, secondHitbox.y);
		float intersectionWidth = Math.min(firstHitbox.x + firstHitbox.width,
				secondHitbox.x + secondHitbox.width) - intersectionX;
		float intersectionHeight = Math.min(firstHitbox.y + firstHitbox.height,
				secondHitbox.y + secondHitbox.height) - intersectionY;
		if (!(intersectionWidth > 0f) || !(intersectionHeight > 0f)) {
			return false;
		}
		firstMaskTransform.set(firstLook, firstMask);
		secondMaskTransform.set(secondLook, secondMask);
		float step = Math.min(firstMaskTransform.cellWorldSize(firstLook),
				secondMaskTransform.cellWorldSize(secondLook));
		if (!(step > 0f) || !Float.isFinite(step)) {
			return false;
		}
		int samplesX = Math.max(1, (int) Math.ceil(intersectionWidth / step));
		int samplesY = Math.max(1, (int) Math.ceil(intersectionHeight / step));
		long totalSamples = (long) samplesX * samplesY;
		if (totalSamples > MAX_MASK_SAMPLES) {
			double shrink = Math.sqrt((double) MAX_MASK_SAMPLES / totalSamples);
			samplesX = Math.max(1, (int) (samplesX * shrink));
			samplesY = Math.max(1, (int) (samplesY * shrink));
		}
		float stepX = intersectionWidth / samplesX;
		float stepY = intersectionHeight / samplesY;
		for (int sampleY = 0; sampleY < samplesY; sampleY++) {
			float worldY = intersectionY + (sampleY + 0.5f) * stepY;
			for (int sampleX = 0; sampleX < samplesX; sampleX++) {
				float worldX = intersectionX + (sampleX + 0.5f) * stepX;
				if (firstMaskTransform.isOpaqueAt(worldX, worldY)
						&& secondMaskTransform.isOpaqueAt(worldX, worldY)) {
					return true;
				}
			}
		}
		return false;
	}

	private static final int GRID_MIN_CANDIDATES = 32;
	private static final int GRID_MAX_CELLS_PER_LOOK = 64;
	private static List<Sprite> gridCandidates;
	private static List<Sprite> gridPinnedCandidates;
	private static Look[] gridLooks;
	private static Sprite[] gridSprites;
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
			return checkCollisionWithAnyLinear(firstLook, candidates, null);
		}
		synchronized (CollisionDetection.class) {
			if (gridPinnedCandidates == candidates) {
				return checkCollisionWithAnyLinear(firstLook, candidates, null);
			}
			if (gridCandidates != candidates || !updateGridDirtyLooks()) {
				if (!buildGrid(candidates)) {
					gridPinnedCandidates = candidates;
					return checkCollisionWithAnyLinear(firstLook, candidates, null);
				}
			}
			return queryGrid(firstLook, null);
		}
	}

	public static boolean checkCollisionWithAnyFiltered(Look firstLook, List<Sprite> candidates,
			SpriteFilter filter) {
		if (candidates == null || candidates.size() < GRID_MIN_CANDIDATES) {
			return candidates != null && checkCollisionWithAnyLinear(firstLook, candidates, filter);
		}
		synchronized (CollisionDetection.class) {
			if (gridPinnedCandidates == candidates) {
				return checkCollisionWithAnyLinear(firstLook, candidates, filter);
			}
			if (gridCandidates == candidates) {
				if (!updateGridDirtyLooks()) {
					if (!buildGrid(candidates)) {
						gridPinnedCandidates = candidates;
						return checkCollisionWithAnyLinear(firstLook, candidates, filter);
					}
				}
				return queryGrid(firstLook, filter);
			}
			if (gridCandidates == null) {
				if (!buildGrid(candidates)) {
					gridPinnedCandidates = candidates;
					return checkCollisionWithAnyLinear(firstLook, candidates, filter);
				}
				return queryGrid(firstLook, filter);
			}
			return checkCollisionWithAnyLinear(firstLook, candidates, filter);
		}
	}

	private static boolean checkCollisionWithAnyLinear(Look firstLook, List<Sprite> candidates,
			SpriteFilter filter) {
		Rectangle firstHitbox = firstLook.getOpaqueHitbox();
		for (Sprite candidate : candidates) {
			if (candidate == null || candidate.look == null) {
				continue;
			}
			Look look = candidate.look;
			if (look == firstLook || (filter != null && !filter.accept(candidate))) {
				continue;
			}
			if (!look.isVisible() || !look.isLookVisible()
					|| !firstHitbox.overlaps(look.getOpaqueHitbox())) {
				continue;
			}
			if (checkCollisionBetweenLooks(firstLook, look)) {
				return true;
			}
		}
		return false;
	}

	private static boolean buildGrid(List<Sprite> candidates) {
		Look.consumeCollisionDirtyLooks();
		int count = candidates.size();
		Look[] looks = new Look[count];
		Sprite[] sprites = new Sprite[count];
		Rectangle[] hitboxes = new Rectangle[count];
		float sizeSum = 0f;
		for (int i = 0; i < count; i++) {
			Look look = candidates.get(i).look;
			if (look.isPinnedToCamera()) {
				return false;
			}
			looks[i] = look;
			sprites[i] = candidates.get(i);
			Rectangle hitbox = look.getOpaqueHitbox();
			hitboxes[i] = new Rectangle(hitbox);
			sizeSum += Math.max(Math.abs(hitbox.width), Math.abs(hitbox.height));
		}
		float averageSize = sizeSum / count;
		gridCellSize = Math.max(64f, Math.min(256f, averageSize));
		gridCandidates = candidates;
		gridPinnedCandidates = null;
		gridLooks = looks;
		gridSprites = sprites;
		gridHitboxes = hitboxes;
		gridCells = new HashMap<>();
		gridOverflow = new ArrayList<>();
		gridIndex = new IdentityHashMap<>();
		gridSeen = new int[count];
		gridQueryStamp = 0;
		for (int i = 0; i < count; i++) {
			gridIndex.put(looks[i], i);
			insertIntoGrid(i, hitboxes[i]);
		}
		return true;
	}

	private static boolean updateGridDirtyLooks() {
		List<Look> dirty = Look.consumeCollisionDirtyLooks();
		if (dirty == null) {
			return false;
		}
		for (Look look : dirty) {
			Integer index = gridIndex.get(look);
			if (index == null) {
				continue;
			}
			removeFromGrid(index, gridHitboxes[index]);
			Rectangle hitbox = new Rectangle(look.getOpaqueHitbox());
			gridHitboxes[index] = hitbox;
			insertIntoGrid(index, hitbox);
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

	private static void insertIntoGrid(int index, Rectangle hitbox) {
		if (isGridOverflow(hitbox)) {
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

	private static void removeFromGrid(int index, Rectangle hitbox) {
		if (isGridOverflow(hitbox)) {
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

	private static boolean queryGrid(Look firstLook, SpriteFilter filter) {
		for (int index : gridOverflow) {
			Look look = gridLooks[index];
			if (look != firstLook && (filter == null || filter.accept(gridSprites[index]))
					&& checkCollisionBetweenLooks(firstLook, look)) {
				return true;
			}
		}
		Rectangle hitbox = firstLook.getOpaqueHitbox();
		if (isGridOverflow(hitbox)) {
			for (int index = 0; index < gridLooks.length; index++) {
				Look look = gridLooks[index];
				if (look != firstLook && (filter == null || filter.accept(gridSprites[index]))
						&& checkCollisionBetweenLooks(firstLook, look)) {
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
					if (look != firstLook && (filter == null || filter.accept(gridSprites[index]))
							&& checkCollisionBetweenLooks(firstLook, look)) {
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